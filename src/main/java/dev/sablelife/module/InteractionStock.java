package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.GameMasterBlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.PlaceOnWaterBlockItem;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.GameMasterBlock;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Real items owned by the loaded core. Module configuration and its portable forms only contain samples. */
public final class InteractionStock {
    public static final String TAG = "InteractionStock";
    private final HeartBlockEntity core;
    private final Map<UUID, Stored> stacks = new LinkedHashMap<>();
    private final Map<UUID, Reservation> reservations = new HashMap<>();

    private record Stored(ItemStack item, @Nullable CompoundTag unreadable) {}

    public static final class Reservation {
        private final VirtualModule module;
        private final ItemStack unit;
        private final ServerLevel level;
        private final Vec3 origin;

        private Reservation(VirtualModule module, ItemStack unit, ServerLevel level, Vec3 origin) {
            this.module = module;
            this.unit = unit;
            this.level = level;
            this.origin = origin;
        }

        public ItemStack item() { return unit.copy(); }
    }

    public InteractionStock(HeartBlockEntity core) { this.core = core; }

    public static boolean usesInventory(HeartBlockEntity core) { return core.isSurvivalCore() || core.isControlCore(); }
    public static boolean supportedItem(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof DyeItem || supportedBlockItem(stack));
    }

    public static boolean supportedBlockItem(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && !(item instanceof PlaceOnWaterBlockItem) && !(item instanceof GameMasterBlockItem)
                && !(item.getBlock() instanceof GameMasterBlock);
    }

    public ItemStack get(UUID module) { return item(module).copy(); }

    /** True while a native block callback owns one item, or if its saved item cannot currently be decoded. */
    public boolean busy(UUID module) {
        var stored = stacks.get(module);
        return reservations.containsKey(module) || stored != null && stored.unreadable() != null;
    }

    public void set(UUID module, ItemStack stack) {
        if (canWrite(module, stack)) store(module, stack);
    }

    /** Revalidate a detached slot snapshot before committing a vanilla inventory edit. */
    public boolean compareAndSet(UUID module, ItemStack expected, ItemStack update) {
        if (!canWrite(module, update) || !ItemStack.matches(item(module), expected)) return false;
        store(module, update);
        return true;
    }

    /** Debit one item before running external interaction callbacks, then block ordinary writes until settlement. */
    public @Nullable Reservation reserveOne(UUID module, ItemStack expected) {
        var level = liveLevel();
        if (level == null || !supportedItem(expected) || busy(module) || !ItemStack.matches(item(module), expected)) return null;
        var settings = module(module);
        if (settings == null) return null;
        var reservation = new Reservation(settings, item(module).copyWithCount(1), level, worldCenter(level));
        reservations.put(module, reservation);
        store(module, expected.copyWithCount(expected.getCount() - 1));
        return reservation;
    }

    /** Refund an unused item once. A removed module or core receives a drop in the ordinary world. */
    public void finish(Reservation reservation, boolean spent) {
        UUID module = reservation.module.id();
        if (!reservation.level.getServer().isSameThread() || !reservations.remove(module, reservation) || spent) return;
        var level = liveLevel();
        var remaining = item(module);
        if (level == reservation.level && module(module) == reservation.module && !busy(module)
                && (remaining.isEmpty() || ItemStack.isSameItemSameComponents(remaining, reservation.unit)
                && remaining.getCount() < remaining.getMaxStackSize())) {
            store(module, reservation.unit.copyWithCount(remaining.getCount() + 1));
            return;
        }
        drop(reservation.level, reservation.origin, reservation.unit);
    }

    void refundRemoved(UUID module, @Nullable Player player) {
        var level = serverLevel();
        if (level == null) return;
        var stored = stacks.remove(module);
        if (stored == null) return;
        core.setChanged();
        give(level, worldCenter(level), player, stored.item());
    }

    /** A configuration paste replaces module IDs, so transfer the old physical inventory first. */
    public void refundConfiguration(Player player) {
        var level = liveLevel();
        if (level != null) refundAll(level, player, true);
    }

    public void dropOnBreak() {
        var level = serverLevel();
        if (level != null) refundAll(level, null, level.getGameRules().getBoolean(GameRules.RULE_DOBLOCKDROPS));
    }

    private void refundAll(ServerLevel level, @Nullable Player player, boolean recover) {
        if (stacks.isEmpty()) return;
        var removed = List.copyOf(stacks.values());
        stacks.clear();
        core.setChanged();
        if (!recover) return;
        var point = worldCenter(level);
        for (var stored : removed) give(level, point, player, stored.item());
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (!usesInventory(core) || stacks.isEmpty()) return;
        var rows = new ListTag();
        stacks.forEach((module, stored) -> {
            var row = new CompoundTag();
            row.putUUID("Module", module);
            row.put("Stack", stored.unreadable() == null ? stored.item().save(registries) : stored.unreadable().copy());
            rows.add(row);
        });
        tag.put(TAG, rows);
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        stacks.clear();
        if (!usesInventory(core)) return;
        var rows = tag.getList(TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(rows.size(), HeartModules.LIMIT); i++) {
            var row = rows.getCompound(i);
            if (!row.hasUUID("Module") || !row.contains("Stack", Tag.TAG_COMPOUND)) continue;
            UUID module = row.getUUID("Module");
            if (stacks.containsKey(module) || module(module) == null) continue;
            var raw = row.getCompound("Stack");
            if (raw.isEmpty()) continue;
            var item = ItemStack.parseOptional(registries, raw);
            if (supportedItem(item) && validStack(item)) stacks.put(module, new Stored(item, null));
            else if (item.isEmpty() || supportedItem(item)) {
                stacks.put(module, new Stored(ItemStack.EMPTY, raw.copy()));
                LogUtils.getLogger().warn("Could not read inventory for block interaction module {} at {}. Saved item was preserved.",
                        module, core.getBlockPos());
            }
        }
    }

    private void store(UUID module, ItemStack item) {
        if (ItemStack.matches(item(module), item)) return;
        if (item.isEmpty()) stacks.remove(module);
        else stacks.put(module, new Stored(item.copy(), null));
        core.setChanged();
    }

    private ItemStack item(UUID module) {
        var stored = stacks.get(module);
        return stored == null ? ItemStack.EMPTY : stored.item();
    }

    private @Nullable VirtualModule module(UUID id) {
        var module = core.modules().find(id);
        return module != null && module.type().equals("block_interaction") ? module : null;
    }

    private static boolean validStack(ItemStack stack) {
        return stack.isEmpty() || supportedItem(stack) && stack.getCount() <= stack.getMaxStackSize();
    }

    private boolean canWrite(UUID module, ItemStack stack) {
        return liveLevel() != null && !busy(module) && validStack(stack) && module(module) != null;
    }

    private @Nullable ServerLevel serverLevel() {
        return usesInventory(core) && core.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() ? level : null;
    }

    private @Nullable ServerLevel liveLevel() {
        var level = serverLevel();
        return level != null && LoadedCoreIndex.isLoadedCore(level, core) ? level : null;
    }

    private Vec3 worldCenter(ServerLevel level) { return SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()); }

    private static void give(ServerLevel level, Vec3 point, @Nullable Player player, ItemStack item) {
        if (item.isEmpty()) return;
        if (player != null && player.level() == level && !player.isRemoved()) player.getInventory().placeItemBackInInventory(item);
        else drop(level, point, item);
    }

    private static void drop(ServerLevel level, Vec3 point, ItemStack item) {
        if (!Double.isFinite(point.lengthSqr())) return;
        var drop = new ItemEntity(level, point.x, point.y, point.z, item);
        drop.setDefaultPickUpDelay();
        level.addFreshEntity(drop);
    }
}
