package dev.sablelife.heart;

import com.mojang.logging.LogUtils;
import dev.sablelife.api.core.*;
import dev.sablelife.api.core.OwnerChange.Source;
import dev.sablelife.module.ChatControl;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.ownership.LoadedCoreIndex;
import java.util.HashSet;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import org.jetbrains.annotations.Nullable;
import static dev.sablelife.api.core.OwnershipResult.*;

/** All live ownership changes execute synchronously on the server thread. */
@EventBusSubscriber(modid = "sablelife")
public final class OwnershipService {
    private OwnershipService() {}

    private static final Set<UUID> changing = new HashSet<>();
    private static final int KEEP = 0, REMOVE = 1, INHERIT = 2;

    /** Resolve only an authenticated session known to this server. No network lookup on the tick thread. */
    static void resolveOnline(HeartBlockEntity core, ServerLevel level) {
        var identity = core.relations().owner();
        if (!identity.present() || core.relations().malformedOwner() || !level.getServer().isSameThread()) return;
        var list = level.getServer().getPlayerList();
        var player = identity.resolved() ? list.getPlayer(identity.uuid()) : list.getPlayerByName(identity.name());
        if (player != null && !(player instanceof FakePlayer)) resolve(core, player);
    }

    @SubscribeEvent
    public static void login(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        for (var level : player.server.getAllLevels())
            for (var core : LoadedCoreIndex.all(level)) resolve(core, player);
    }

    private static void resolve(HeartBlockEntity core, ServerPlayer player) {
        var relations = core.relations();
        if (!relations.isOwner(player) || changing.contains(core.creatureId())) return;
        var identity = relations.owner();
        var current = player.getGameProfile().getName();
        if (identity.resolved() && identity.name().equalsIgnoreCase(current)) return;
        if (!CoreRelations.validOwnerName(current) || current.isEmpty()) return;
        String name = identity.resolved() ? current : identity.name();
        relations.owner(new OwnerIdentity(name, player.getUUID()));
        core.setChanged();
    }

    /** Persistent faction membership, independent of temporary Override leases or friendly fire. */
    public static boolean allied(HeartBlockEntity core, ServerPlayer player, boolean includeAllies) {
        if (!(core.getLevel() instanceof ServerLevel level) || player.level() != level) return false;
        var registry = FactionRegistry.get(level.getServer());
        UUID faction = core.relations().faction();
        return includeAllies ? registry.alliedPlayer(faction, player.getUUID())
                : registry.member(faction, player.getUUID());
    }

    static boolean manual(HeartBlockEntity core, Player player, String raw) {
        if (!(core.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || !(player instanceof ServerPlayer editor) || raw == null) return false;
        String name = raw.strip();
        if (!CoreRelations.validOwnerName(name)) return false;
        var online = name.isEmpty() ? null : level.getServer().getPlayerList().getPlayerByName(name);
        var next = new OwnerIdentity(name, online == null || online instanceof FakePlayer ? null : online.getUUID());
        var request = new Request(core, level, core.creatureId(), core.relations().owner(), next,
                editor, null, null, true, KEEP, Source.MANUAL,
                ResourceLocation.fromNamespaceAndPath("sablelife", "manual"));
        var result = commit(request);
        return result == SUCCESS || result == UNCHANGED;
    }

    public static OwnershipResult tryAddon(@Nullable HeartBlockEntity core, OwnerIdentity expected,
                                            ServerPlayer editor, @Nullable ServerPlayer candidate, boolean clear,
                                            boolean overwrite, ResourceLocation reason) {
        if (core == null || !(core.getLevel() instanceof ServerLevel level)
                || !level.getServer().isSameThread()) return UNAVAILABLE;
        if (expected == null || editor == null || reason == null || reason.toString().length() > 128) return INVALID;
        if (!clear && candidate == null) return NO_PLAYER;
        if (clear && candidate != null) return INVALID;
        return commit(new Request(core, level, core.creatureId(), expected, identity(candidate), editor,
                candidate, null, overwrite, KEEP, Source.ADDON, reason));
    }

    /** Called during the module's single-use authorization window. A reason never grants permission. */
    public static OwnershipResult tryModule(HeartBlockEntity core, VirtualModule module,
                                             @Nullable ServerPlayer candidate, boolean clear, boolean overwrite,
                                             int factionMode, String reason) {
        if (core == null || !(core.getLevel() instanceof ServerLevel level)
                || !level.getServer().isSameThread()) return UNAVAILABLE;
        if (module == null || !"change_owner".equals(module.type()) || reason == null
                || factionMode < KEEP || factionMode > INHERIT || clear && factionMode == INHERIT) return INVALID;
        var source = switch (reason) {
            case "chat" -> Source.CHAT;
            case "interaction" -> Source.INTERACTION;
            case "nearest" -> Source.NEAREST;
            case "damage" -> Source.DAMAGE;
            case "specified" -> Source.SPECIFIED;
            case "clear" -> Source.CLEAR;
            default -> null;
        };
        if (source == null || clear != (source == Source.CLEAR)) return INVALID;
        if (!clear && candidate == null) return NO_PLAYER;
        if (clear && candidate != null) return INVALID;
        var actor = source == Source.CHAT || source == Source.INTERACTION ? candidate : null;
        return commit(new Request(core, level, core.creatureId(), core.relations().owner(), identity(candidate),
                actor, candidate, module, overwrite, factionMode, source,
                ResourceLocation.fromNamespaceAndPath("sablelife", reason)));
    }

    private static OwnerIdentity identity(@Nullable ServerPlayer player) {
        return player == null ? OwnerIdentity.EMPTY
                : new OwnerIdentity(player.getGameProfile().getName(), player.getUUID());
    }

    private static boolean eligible(ServerLevel level, @Nullable ServerPlayer player) {
        return player != null && !(player instanceof FakePlayer) && player.level() == level
                && !player.isRemoved() && player.isAlive() && !player.isSpectator()
                && level.getServer().getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private record Request(HeartBlockEntity core, ServerLevel level, UUID id,
                           OwnerIdentity expected, OwnerIdentity next,
                           @Nullable ServerPlayer actor, @Nullable ServerPlayer candidate,
                           @Nullable VirtualModule module, boolean overwrite,
                           int factionMode, Source source, ResourceLocation reason) {
        OwnershipResult validate() {
            if (!id.equals(core.creatureId()) || !LoadedCoreIndex.isLoadedCore(level, core)) return UNAVAILABLE;
            if (module == null) {
                if (actor == null || !core.canAccessEditor(actor)
                        || !(core.isControlCore() ? core.canEdit(actor) : core.canToggleBreaking(actor))) return DENIED;
                if (source == Source.ADDON && (!eligible(level, actor) || !core.editorInRange(actor, 64))) return DENIED;
            } else if (!core.operational() || !module.enabled() || !core.modules().all().contains(module)
                    || !ChatControl.authorized(core, module, candidate, !next.present(),
                            overwrite, factionMode, reason.getPath())) return DENIED;
            if (source != Source.MANUAL && CoreOverride.active(core) != null) return OVERRIDDEN;
            if (candidate != null && (!eligible(level, candidate) || !identity(candidate).equals(next))) return NO_PLAYER;
            if (!CoreRelations.validOwnerName(next.name())) return INVALID;
            if (!expected.equals(core.relations().owner())) return STALE;
            if (!core.relations().malformedOwner() && sameOwner(expected, next)) return UNCHANGED;
            if (expected.present() && !overwrite) return ALREADY_OWNED;
            return SUCCESS;
        }

        @Nullable UUID nextFaction() {
            return switch (factionMode) {
                case KEEP -> core.relations().faction();
                case INHERIT -> FactionRegistry.get(level.getServer()).inheritableFaction(candidate);
                default -> null;
            };
        }

        boolean allowedFaction(@Nullable UUID next) {
            return factionMode == KEEP || (factionMode != INHERIT || next != null)
                    && FactionRegistry.get(level.getServer()).allowsAutomaticRemoval(core.relations().faction())
                    && !core.relations().hasPendingBlueprintFaction();
        }
    }

    private static boolean sameOwner(OwnerIdentity a, OwnerIdentity b) {
        if (a.resolved() && b.resolved()) return a.uuid().equals(b.uuid());
        return a.name().equalsIgnoreCase(b.name());
    }

    private static OwnershipResult commit(Request r) {
        if (!changing.add(r.id)) return BUSY;
        try {
            var status = r.validate();
            if (!status.success()) return status;
            var relations = r.core.relations();
            UUID nextFaction = r.nextFaction();
            if (!r.allowedFaction(nextFaction)) return FACTION_DENIED;
            var change = new OwnerChange(r.level, r.id, r.expected, r.next, relations.faction(), nextFaction,
                    r.actor == null ? null : r.actor.getUUID(), r.module == null ? null : r.module.id(), r.source, r.reason);
            var before = new OwnerChangingEvent(change);
            try {
                if (NeoForge.EVENT_BUS.post(before).isCanceled()) return CANCELLED;
            } catch (RuntimeException | LinkageError failure) {
                LogUtils.getLogger().error("OwnerChangingEvent failed for {}. Owner retained.", r.id, failure);
                return LISTENER_FAILED;
            }

            // Listeners can move/disconnect a player, unload a core or change faction membership.
            status = r.validate();
            if (!status.success()) return status;
            if (!Objects.equals(change.previousFaction(), relations.faction())
                    || !Objects.equals(nextFaction, r.nextFaction()) || !r.allowedFaction(nextFaction)) return STALE;
            relations.owner(r.next);
            if (r.factionMode != KEEP) relations.faction(nextFaction);
            if (r.module != null) r.module.markOwnershipUsed();
            r.core.ownerChanged();
            CoreEvents.post(new OwnerChangedEvent(change), r.id);
            return SUCCESS;
        } finally {
            changing.remove(r.id);
        }
    }
}
