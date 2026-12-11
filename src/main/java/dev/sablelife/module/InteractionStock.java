package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.sablelife.SableLifeServerConfig;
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
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.UUID;

/** Real items owned by the loaded core, separate from portable module settings. */
public final class InteractionStock {
    public static final String TAG = "InteractionStock";
    public static final int COLUMNS = 9;
    public static final int ROWS = 3;
    public static final int SIZE = COLUMNS * ROWS;
    private final HeartBlockEntity core;
    private final Map<UUID, NavigableMap<Integer, Stored>> inventories = new LinkedHashMap<>();
    private final Map<UUID, Reservation> reservations = new HashMap<>();

    private record Stored(ItemStack item, @Nullable CompoundTag unreadable) {}

    public static final class Reservation {
        private final VirtualModule module;
        private final int slot;
        private final ItemStack unit;
        private final ServerLevel level;
        private final Vec3 origin;

        private Reservation(VirtualModule module, int slot, ItemStack unit, ServerLevel level, Vec3 origin) {
            this.module = module;
            this.slot = slot;
            this.unit = unit;
            this.level = level;
            this.origin = origin;
        }

        public ItemStack item() { return unit.copy(); }
    }

    public InteractionStock(HeartBlockEntity core) { this.core = core; }

    /** Core types that always use physical stock. */
    public static boolean usesInventory(HeartBlockEntity core) { return core.isSurvivalCore() || core.isControlCore(); }

    static boolean usesInventory(HeartBlockEntity core, VirtualModule module) {
        return usesInventory(core) || module.interactionUsesStock();
    }
    public static boolean supportedItem(ItemStack stack) {
        return !stack.isEmpty() && (stack.getItem() instanceof DyeItem || supportedBlockItem(stack));
    }

    public static boolean supportedBlockItem(ItemStack stack) {
        return !stack.isEmpty() && stack.getItem() instanceof BlockItem item
                && !(item instanceof PlaceOnWaterBlockItem) && !(item instanceof GameMasterBlockItem)
                && !(item.getBlock() instanceof GameMasterBlock);
    }

    public ItemStack get(UUID module) { return get(module, 0); }

    public ItemStack get(UUID module, int slot) { return item(module, slot).copy(); }

    ItemStack itemForUse(VirtualModule module) {
        boolean allowBlocks = SableLifeServerConfig.allowBlockInteractionPlacement();
        if (usesInventory(core, module)) {
            var first = firstOccupied(module.id(), allowBlocks);
            return first == null ? ItemStack.EMPTY : first.getValue().item().copy();
        }
        var sample = module.interactionSample();
        return allowBlocks || sample.getItem() instanceof DyeItem ? sample : ItemStack.EMPTY;
    }

    private @Nullable Map.Entry<Integer, Stored> firstOccupied(UUID module, boolean allowBlocks) {
        var inventory = inventories.get(module);
        if (inventory == null) return null;
        for (var entry : inventory.entrySet()) {
            var stack = entry.getValue().item();
            if (!stack.isEmpty() && (allowBlocks || stack.getItem() instanceof DyeItem)) return entry;
        }
        return null;
    }

    /** True while a native block callback owns one item, or if its saved item cannot currently be decoded. */
    public boolean busy(UUID module) { return busy(module, 0); }

    boolean busy(UUID module, int slot) {
        var stored = stored(module, slot);
        return reserved(module) || stored != null && stored.unreadable() != null;
    }

    boolean reserved(UUID module) { return reservations.containsKey(module); }

    public void set(UUID module, ItemStack stack) {
        set(module, 0, stack);
    }

    public void set(UUID module, int slot, ItemStack stack) {
        if (!canWrite(module, slot, stack)) return;
        store(module, slot, stack);
        if (!stack.isEmpty()) rememberStockSource(module);
    }

    /** Revalidate a detached slot snapshot before committing a vanilla inventory edit. */
    public boolean compareAndSet(UUID module, ItemStack expected, ItemStack update) {
        if (!canWrite(module, 0, update) || !ItemStack.matches(item(module, 0), expected)) return false;
        store(module, 0, update);
        if (!update.isEmpty()) rememberStockSource(module);
        return true;
    }

    boolean compareAndSet(UUID module, List<ItemStack> expected, List<ItemStack> updated) {
        if (liveLevel() == null || reserved(module) || module(module) == null) return false;
        for (int slot = 0; slot < SIZE; slot++) {
            if (!ItemStack.matches(item(module, slot), expected.get(slot))) return false;
            if (!ItemStack.matches(expected.get(slot), updated.get(slot))
                    && (busy(module, slot) || !validStack(updated.get(slot)))) return false;
        }
        for (int slot = 0; slot < SIZE; slot++) store(module, slot, updated.get(slot));
        if (firstOccupied(module, true) != null) rememberStockSource(module);
        return true;
    }

    private void rememberStockSource(UUID id) {
        if (usesInventory(core)) return;
        var module = module(id);
        if (module != null && module.interactionUsesStock(true)) {
            core.modules().changed();
            core.setChanged();
        }
    }

    /** Debit one item before running external interaction callbacks, then block ordinary writes until settlement. */
    public @Nullable Reservation reserveOne(UUID module, ItemStack expected) {
        var level = liveLevel();
        if (level == null || !supportedItem(expected) || reserved(module)) return null;
        var first = firstOccupied(module, SableLifeServerConfig.allowBlockInteractionPlacement());
        if (first == null || !ItemStack.matches(first.getValue().item(), expected)) return null;
        var settings = module(module);
        if (settings == null) return null;
        int slot = first.getKey();
        var reservation = new Reservation(settings, slot, expected.copyWithCount(1), level, worldCenter(level));
        reservations.put(module, reservation);
        store(module, slot, expected.copyWithCount(expected.getCount() - 1));
        return reservation;
    }

    /** Refund an unused item once. A removed module or core receives a drop in the ordinary world. */
    public void finish(Reservation reservation, boolean spent) {
        UUID module = reservation.module.id();
        if (!reservation.level.getServer().isSameThread() || !reservations.remove(module, reservation) || spent) return;
        var level = liveLevel();
        int slot = reservation.slot;
        var remaining = item(module, slot);
        if (level == reservation.level && module(module) == reservation.module && !busy(module, slot)
                && (remaining.isEmpty() || ItemStack.isSameItemSameComponents(remaining, reservation.unit)
                && remaining.getCount() < remaining.getMaxStackSize())) {
            store(module, slot, reservation.unit.copyWithCount(remaining.getCount() + 1));
            return;
        }
        drop(reservation.level, reservation.origin, reservation.unit);
    }

    void refundRemoved(UUID module, @Nullable Player player) {
        var level = serverLevel();
        if (level == null) return;
        var inventory = inventories.remove(module);
        if (inventory == null) return;
        core.setChanged();
        var point = worldCenter(level);
        for (var stored : inventory.values()) give(level, point, player, stored.item());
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
        if (inventories.isEmpty()) return;
        var removed = List.copyOf(inventories.values());
        inventories.clear();
        core.setChanged();
        if (!recover) return;
        var point = worldCenter(level);
        for (var inventory : removed)
            for (var stored : inventory.values()) give(level, point, player, stored.item());
    }

    public void save(CompoundTag tag, HolderLookup.Provider registries) {
        if (inventories.isEmpty()) return;
        var rows = new ListTag();
        inventories.forEach((module, inventory) -> inventory.forEach((slot, stored) -> {
            var row = new CompoundTag();
            row.putUUID("Module", module);
            if (slot != 0) row.putInt("Slot", slot);
            row.put("Stack", stored.unreadable() == null ? stored.item().save(registries) : stored.unreadable().copy());
            rows.add(row);
        }));
        tag.put(TAG, rows);
    }

    public void load(CompoundTag tag, HolderLookup.Provider registries) {
        inventories.clear();
        var rows = tag.getList(TAG, Tag.TAG_COMPOUND);
        for (int i = 0; i < Math.min(rows.size(), HeartModules.LIMIT * SIZE); i++) {
            var row = rows.getCompound(i);
            if (!row.hasUUID("Module") || !row.contains("Stack", Tag.TAG_COMPOUND)) continue;
            UUID module = row.getUUID("Module");
            int slot = row.getInt("Slot");
            var settings = module(module);
            if (!validSlot(slot) || stored(module, slot) != null || settings == null) continue;
            var raw = row.getCompound("Stack");
            if (raw.isEmpty()) continue;
            var item = ItemStack.parseOptional(registries, raw);
            if (supportedItem(item) && validStack(item)) {
                inventories.computeIfAbsent(module, ignored -> new TreeMap<>()).put(slot, new Stored(item, null));
                if (!usesInventory(core)) settings.interactionUsesStock(true);
            } else if (item.isEmpty() || supportedItem(item)) {
                inventories.computeIfAbsent(module, ignored -> new TreeMap<>()).put(slot, new Stored(ItemStack.EMPTY, raw.copy()));
                LogUtils.getLogger().warn("Could not read inventory for block interaction module {} at {}. Saved item was preserved.",
                        module, core.getBlockPos());
            }
        }
    }

    private void store(UUID module, int slot, ItemStack item) {
        if (ItemStack.matches(item(module, slot), item)) return;
        var inventory = inventories.computeIfAbsent(module, ignored -> new TreeMap<>());
        if (item.isEmpty()) {
            inventory.remove(slot);
            if (inventory.isEmpty()) inventories.remove(module);
        } else inventory.put(slot, new Stored(item.copy(), null));
        core.setChanged();
    }

    private @Nullable Stored stored(UUID module, int slot) {
        var inventory = inventories.get(module);
        return inventory == null ? null : inventory.get(slot);
    }

    private ItemStack item(UUID module, int slot) {
        var stored = stored(module, slot);
        return stored == null ? ItemStack.EMPTY : stored.item();
    }

    private @Nullable VirtualModule module(UUID id) {
        var module = core.modules().find(id);
        return module != null && module.type().equals("block_interaction") ? module : null;
    }

    private static boolean validStack(ItemStack stack) {
        return stack.isEmpty() || supportedItem(stack) && stack.getCount() <= stack.getMaxStackSize();
    }

    private static boolean validSlot(int slot) { return slot >= 0 && slot < SIZE; }

    private boolean canWrite(UUID module, int slot, ItemStack stack) {
        return validSlot(slot) && liveLevel() != null && !busy(module, slot) && validStack(stack) && module(module) != null;
    }

    private @Nullable ServerLevel serverLevel() {
        return core.getLevel() instanceof ServerLevel level && level.getServer().isSameThread() ? level : null;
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
