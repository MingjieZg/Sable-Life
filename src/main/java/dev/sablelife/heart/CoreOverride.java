package dev.sablelife.heart;

import dev.sablelife.api.core.CoreOverrideSucceededEvent;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.module.CoreOverrideTargets;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/** Server authority for Override, with leases kept outside core and structure blueprint data. */
@EventBusSubscriber(modid = "sablelife")
public final class CoreOverride {
    private static final int TICKS_PER_SECOND = 20;
    private static final int MAX_ENTRIES = 8192;
    private static final int MIN_COOLDOWN_TICKS = CoreOverrideSettings.MIN_SECONDS * TICKS_PER_SECOND;
    private static final int MAX_COOLDOWN_TICKS = CoreOverrideSettings.MAX_SECONDS * TICKS_PER_SECOND;
    private static final String SAVE_KEY = "sablelife_core_overrides";
    private static final SavedData.Factory<Storage> FACTORY = new SavedData.Factory<>(Storage::new, Storage::load);
    private static final Status AVAILABLE = new Status(State.AVAILABLE, 0);

    public enum State { AVAILABLE, ACTIVE, COOLDOWN, UNAVAILABLE }
    public enum BlockReason {
        DISABLED("disabled"), CORE_INACTIVE("inactive"), OWNER("owner"), SAME_FACTION("same_faction"),
        ALLIED_FACTION("allied_faction"), WHITELIST("whitelist"), MODULE_ACTIVE("module_active"), BUSY("busy");

        private final String code;

        BlockReason(String code) { this.code = code; }

        public String code() { return code; }
    }

    public record Status(State state, int remainingSeconds, @Nullable BlockReason blockReason) {
        public Status(State state, int remainingSeconds) { this(state, remainingSeconds, null); }

        private static Status unavailable(@Nullable BlockReason reason) {
            return new Status(State.UNAVAILABLE, 0, reason);
        }
    }

    /** An optional captured faction and an expiry on the server overworld's game-time clock. */
    public record Lease(UUID player, @Nullable UUID faction, long expiresAt) {}

    private record Key(ResourceLocation dimension, UUID core) {
        Key(ServerLevel level, HeartBlockEntity heart) { this(level.dimension().location(), heart.creatureId()); }
    }
    private record Entry(@Nullable Lease lease, long readyAt, @Nullable CoreOverrideAudio audio) {
        Entry(@Nullable Lease lease, long readyAt) {
            this(lease, readyAt, lease == null ? null : new CoreOverrideAudio());
        }
    }

    private CoreOverride() {}

    /** Returns the effective lease on the server thread. A core with no live effect returns null. */
    public static @Nullable Lease active(HeartBlockEntity core) {
        if (core == null || !core.overrideSettings().enabled()) return null;
        var level = serverLevel(core);
        if (level == null || !eligibleCoreState(core)) return null;
        var records = storage(level.getServer()).entries;
        if (records.isEmpty()) return null;
        var entry = records.get(new Key(level, core));
        var lease = entry == null ? null : entry.lease();
        return lease != null && gameTime(level) < lease.expiresAt() && validFaction(level, lease) ? lease : null;
    }

    public static Status status(HeartBlockEntity core, ServerPlayer player) {
        var level = serverLevel(core);
        if (!validAttempt(level, core, player)) return Status.unavailable(null);
        var reason = blockReason(level, core, player);
        if (reason != null) return Status.unavailable(reason);
        long now = gameTime(level);
        var data = storage(level.getServer());
        var current = advance(level, core, data, new Key(level, core), now);
        if (current != null) {
            var lease = current.lease();
            return lease == null ? new Status(State.COOLDOWN, secondsUntil(now, current.readyAt()))
                    : new Status(State.ACTIVE, secondsUntil(now, lease.expiresAt()));
        }
        if (core.overrideProtectionActive()) return Status.unavailable(BlockReason.MODULE_ACTIVE);
        return hasCapacity(data, now) ? AVAILABLE : Status.unavailable(BlockReason.BUSY);
    }

    /**
     * Finishes an authorized Override interaction on the server thread. Add-ons supply their own
     * delivery, charge, and range checks. This method revalidates the actor, loaded core, hostility,
     * and timers before changing combat relations. No owner, faction membership, or edit rights are transferred.
     */
    public static boolean tryActivate(HeartBlockEntity core, ServerPlayer player) {
        return tryActivate(core, player, null);
    }

    /** The held tool supplies the server-validated strike point for the mechanical lock sound. */
    public static boolean tryActivate(HeartBlockEntity core, ServerPlayer player, @Nullable Vec3 hit) {
        var level = serverLevel(core);
        if (!validAttempt(level, core, player) || blockReason(level, core, player) != null) return false;
        long now = gameTime(level);
        var data = storage(level.getServer());
        var key = new Key(level, core);
        if (advance(level, core, data, key, now) != null || core.overrideProtectionActive() || !hasCapacity(data, now)) return false;
        var settings = core.overrideSettings();
        long expires = now + (long) settings.durationSeconds() * TICKS_PER_SECOND;
        long ready = expires + (long) settings.cooldownSeconds() * TICKS_PER_SECOND;
        UUID playerId = player.getUUID();
        UUID faction = FactionRegistry.get(level.getServer()).overrideFaction(playerId);
        var lease = new Lease(playerId, faction, expires);
        var entry = new Entry(lease, ready);
        data.entries.put(key, entry);
        data.setDirty();
        CoreOverrideTargets.reset(core);
        core.wireless().overrideSucceeded();
        entry.audio().observe(level, lease, now);
        CoreOverrideAudio.lock(level, core, hit);
        CoreEvents.post(new CoreOverrideSucceededEvent(level, key.core(), core.addonSettingsCore(),
                SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()), playerId, expires), key.core());
        return true;
    }

    /** Applies expiry, disable, and faction changes before the loaded core's combat tick. */
    static void tick(HeartBlockEntity core) {
        if (!core.supportsOverride()) return;
        var level = serverLevel(core);
        if (level == null) return;
        var data = storage(level.getServer());
        if (data.entries.isEmpty()) return;
        long now = gameTime(level);
        var entry = advance(level, core, data, new Key(level, core), now);
        if (entry != null && entry.lease() != null) entry.audio().observe(level, entry.lease(), now);
    }

    /** Ends an active lease when the core stops, retaining the configured cooldown. */
    static void end(HeartBlockEntity core) {
        stop(core, null);
    }

    /** Release rotates creature identity, so retain the cooldown on the same physical core. */
    static void release(HeartBlockEntity core, UUID nextCreature) {
        stop(core, nextCreature);
    }

    private static void stop(HeartBlockEntity core, @Nullable UUID nextCreature) {
        if (!core.supportsOverride()) return;
        var level = serverLevel(core);
        if (level == null) return;
        var data = storage(level.getServer());
        if (data.entries.isEmpty()) return;
        var key = new Key(level, core);
        var entry = data.entries.get(key);
        if (entry == null) return;
        long now = gameTime(level);
        if (entry.lease() != null) entry = finish(level, core, data, key, entry, entry.lease(), now, true);
        if (nextCreature == null || entry == null) return;
        data.entries.remove(key);
        if (now < entry.readyAt()) data.entries.put(new Key(key.dimension(), nextCreature), entry);
        data.setDirty();
    }

    private static @Nullable ServerLevel serverLevel(@Nullable HeartBlockEntity core) {
        return core != null && core.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() ? level : null;
    }

    private static boolean eligibleCoreState(@Nullable HeartBlockEntity core) {
        return core != null && core.supportsOverride() && core.overrideSettings().enabled()
                && !core.isRemoved() && core.health().state() == HeartState.ALIVE;
    }

    private static boolean validAttempt(@Nullable ServerLevel level, @Nullable HeartBlockEntity core, @Nullable ServerPlayer player) {
        return level != null && core != null && core.supportsOverride() && !core.isRemoved()
                && player != null && player.server == level.getServer() && player.level() == level
                && !player.isRemoved() && player.isAlive() && !player.isSpectator() && LoadedCoreIndex.isLoadedCore(level, core);
    }

    private static @Nullable BlockReason blockReason(ServerLevel level, HeartBlockEntity core, ServerPlayer player) {
        if (!core.overrideSettings().enabled()) return BlockReason.DISABLED;
        if (core.health().state() != HeartState.ALIVE || !core.operational()) return BlockReason.CORE_INACTIVE;
        var relations = core.relations();
        if (relations.isOwner(player)) return BlockReason.OWNER;
        var factions = FactionRegistry.get(level.getServer());
        if (factions.member(relations.faction(), player.getUUID())) return BlockReason.SAME_FACTION;
        if (factions.alliedPlayer(relations.faction(), player.getUUID())) return BlockReason.ALLIED_FACTION;
        if (relations.excludes(player.getGameProfile().getName())) return BlockReason.WHITELIST;
        return null;
    }

    private static boolean validFaction(ServerLevel level, Lease lease) {
        return lease.faction() == null || FactionRegistry.get(level.getServer()).member(lease.faction(), lease.player());
    }

    private static @Nullable Entry advance(ServerLevel level, HeartBlockEntity core, Storage data, Key key, long now) {
        var entry = data.entries.get(key);
        if (entry == null) return null;
        var lease = entry.lease();
        if (lease != null && (now >= lease.expiresAt() || !eligibleCoreState(core) || !core.operational()
                || !validFaction(level, lease)))
            return finish(level, core, data, key, entry, lease, now, false);
        if (now < entry.readyAt()) return entry;
        data.entries.remove(key);
        data.setDirty();
        return null;
    }

    private static @Nullable Entry finish(ServerLevel level, HeartBlockEntity core, Storage data, Key key, Entry entry,
                                          Lease lease, long now, boolean stopped) {
        long ready = Math.min(now, lease.expiresAt()) + (entry.readyAt() - lease.expiresAt());
        Entry cooldown = null;
        if (now >= ready) data.entries.remove(key);
        else {
            cooldown = new Entry(null, ready);
            data.entries.put(key, cooldown);
        }
        data.setDirty();
        CoreOverrideTargets.reset(core);
        entry.audio().finish(level, core, lease, now, stopped);
        return cooldown;
    }

    private static int secondsUntil(long now, long deadline) {
        long ticks = deadline - now;
        return (int) Math.min(Integer.MAX_VALUE, ticks <= 0 ? 0 : 1 + (ticks - 1) / TICKS_PER_SECOND);
    }

    private static long gameTime(ServerLevel level) { return level.getServer().overworld().getGameTime(); }
    private static Storage storage(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, SAVE_KEY);
    }

    private static boolean hasCapacity(Storage data, long now) {
        if (data.entries.size() >= MAX_ENTRIES) data.prune(now);
        return data.entries.size() < MAX_ENTRIES;
    }

    @SubscribeEvent
    public static void maintain(ServerTickEvent.Post event) {
        var server = event.getServer();
        long now = server.overworld().getGameTime();
        if (now % TICKS_PER_SECOND == 0) storage(server).prune(now);
    }

    private static final class Storage extends SavedData {
        private final Map<Key, Entry> entries = new HashMap<>();

        private void prune(long now) {
            if (!entries.isEmpty() && entries.values().removeIf(entry -> now >= entry.readyAt())) setDirty();
        }

        private static Storage load(CompoundTag tag, HolderLookup.Provider registries) {
            var result = new Storage();
            var rows = tag.getList("Entries", Tag.TAG_COMPOUND);
            for (int index = 0; index < Math.min(MAX_ENTRIES, rows.size()); index++) {
                var row = rows.getCompound(index);
                if (!row.hasUUID("Core") || !row.contains("Dimension", Tag.TAG_STRING)
                        || !row.contains("ReadyAt", Tag.TAG_LONG)) continue;
                var dimension = ResourceLocation.tryParse(row.getString("Dimension"));
                long ready = row.getLong("ReadyAt");
                if (dimension == null || ready <= 0) continue;
                Lease lease = null;
                if (row.contains("Player")) {
                    if (!row.hasUUID("Player") || !row.contains("ExpiresAt", Tag.TAG_LONG)
                            || row.contains("Faction") && !row.hasUUID("Faction")) continue;
                    long expires = row.getLong("ExpiresAt");
                    long cooldown = ready - expires;
                    if (expires <= 0 || cooldown < MIN_COOLDOWN_TICKS || cooldown > MAX_COOLDOWN_TICKS) continue;
                    UUID faction = row.hasUUID("Faction") ? row.getUUID("Faction") : null;
                    lease = new Lease(row.getUUID("Player"), faction, expires);
                }
                result.entries.putIfAbsent(new Key(dimension, row.getUUID("Core")), new Entry(lease, ready));
            }
            return result;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
            var rows = new ListTag();
            entries.forEach((key, entry) -> {
                var row = new CompoundTag();
                row.putUUID("Core", key.core());
                row.putString("Dimension", key.dimension().toString());
                row.putLong("ReadyAt", entry.readyAt());
                var lease = entry.lease();
                if (lease != null) {
                    row.putUUID("Player", lease.player());
                    if (lease.faction() != null) row.putUUID("Faction", lease.faction());
                    row.putLong("ExpiresAt", lease.expiresAt());
                }
                rows.add(row);
            });
            tag.put("Entries", rows);
            return tag;
        }
    }
}
