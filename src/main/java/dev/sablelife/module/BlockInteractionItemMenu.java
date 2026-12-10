package dev.sablelife.module;

import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import java.util.ArrayList;
import java.util.function.Supplier;
import net.minecraft.network.chat.Component;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Physical stock and a non-extractable preview of the item the module will use. */
public final class BlockInteractionItemMenu extends AbstractContainerMenu {
    public static final String OPEN = "interaction_item";
    public static final int STOCK_SLOT = 0;
    private static final int INVENTORY_START = 1;
    private static final int INVENTORY_END = INVENTORY_START + 36;
    public static final int DISPLAY_SLOT = INVENTORY_END;
    private static final int STOCK_END = DISPLAY_SLOT + InteractionStock.SIZE;
    private static final int INVENTORY_MODE = 0;
    private static final int EDITABLE = 1;
    public static final int BACK = 0;

    private final HeartBlockEntity heart;
    private final VirtualModule module;
    private final Player viewer;
    private final ContainerData data = new SimpleContainerData(2);
    private final SimpleContainer stockSlots = new SimpleContainer(InteractionStock.SIZE);
    private final SimpleContainer displaySlot = new SimpleContainer(1);
    private boolean editingStock;

    public BlockInteractionItemMenu(int id, Inventory inventory) {
        this(id, inventory, null, null);
    }

    public BlockInteractionItemMenu(int id, Inventory inventory, HeartBlockEntity heart, VirtualModule module) {
        super(SableLife.BLOCK_INTERACTION_ITEM_MENU.get(), id);
        this.heart = heart;
        this.module = module;
        viewer = inventory.player;
        addDataSlots(data);
        addStockSlot(0);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, 9 + row * 9 + col, 10 + col * 18, 138 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 10 + col * 18, 196));
        addSlot(new Slot(displaySlot, 0, 83, 34) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
        });
        for (int slot = 1; slot < InteractionStock.SIZE; slot++) addStockSlot(slot);
        refresh();
    }

    private void addStockSlot(int slot) {
        addSlot(new Slot(stockSlots, slot, 10 + slot % InteractionStock.COLUMNS * 18,
                68 + slot / InteractionStock.COLUMNS * 18) {
            @Override public boolean mayPlace(ItemStack stack) {
                return editable() && InteractionStock.supportedItem(stack)
                        && (heart == null || !heart.interactionStock().busy(module.id(), slot));
            }

            @Override public boolean mayPickup(Player player) {
                return heart == null ? editable() : canEdit(player) && !heart.interactionStock().busy(module.id(), slot);
            }
        });
    }

    public Slot stockCell(int slot) { return slots.get(slot == 0 ? STOCK_SLOT : DISPLAY_SLOT + slot); }

    private static boolean isStockSlot(int slot) { return slot == STOCK_SLOT || slot > DISPLAY_SLOT && slot < STOCK_END; }

    static boolean open(Player player, HeartBlockEntity heart, VirtualModule module) {
        if (module == null || !module.type().equals("block_interaction") || !module.known()
                || module.value(ModuleFields.INTERACTION_USE_ITEM) != 1 || !heart.canEdit(player)
                || !ModuleAvailability.enabled(heart, module)) return false;
        player.openMenu(new SimpleMenuProvider((id, inventory, ignored) -> new BlockInteractionItemMenu(id, inventory, heart, module),
                Component.translatable("interaction_item.sablelife.title")));
        return true;
    }

    public boolean stockSlot() { return data.get(INVENTORY_MODE) != 0; }
    public boolean editable() { return data.get(EDITABLE) != 0; }

    @Override public boolean stillValid(Player player) {
        return heart == null || player == viewer && heart.canAccessEditor(player) && !heart.isRemoved()
                && player.level() == heart.getLevel() && heart.modules().find(module.id()) == module
                && module.type().equals("block_interaction") && module.value(ModuleFields.INTERACTION_USE_ITEM) == 1
                && heart.editorInRange(player, 64);
    }

    private boolean canEdit(Player player) {
        return stillValid(player) && heart.canEdit(player) && ModuleAvailability.enabled(heart, module);
    }

    private void refresh() {
        if (heart == null) return;
        boolean usingStock = InteractionStock.usesInventory(heart, module);
        data.set(INVENTORY_MODE, usingStock ? 1 : 0);
        data.set(EDITABLE, canEdit(viewer) ? 1 : 0);
        if (!editingStock) {
            var stock = heart.interactionStock();
            for (int slot = 0; slot < InteractionStock.SIZE; slot++) stockSlots.setItem(slot, stock.get(module.id(), slot));
            displaySlot.setItem(0, stock.itemForUse(module));
        }
    }

    @Override public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override public void clicked(int slot, int button, ClickType click, Player player) {
        if (!stillValid(player) || slot == DISPLAY_SLOT) return;
        boolean stock = isStockSlot(slot);
        if (stock && (click == ClickType.CLONE || click == ClickType.THROW
                || click == ClickType.PICKUP && !getCarried().isEmpty() && !InteractionStock.supportedItem(getCarried()))) return;
        if (!stock && click != ClickType.QUICK_MOVE && click != ClickType.PICKUP_ALL && click != ClickType.QUICK_CRAFT) {
            super.clicked(slot, button, click, player);
            return;
        }
        stockEdit(player, () -> { super.clicked(slot, button, click, player); return true; }, false);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (button != BACK || heart == null || !stillValid(player)) return false;
        DashboardSelection.set(heart, player.getUUID(), module.id());
        heart.openDashboard(player);
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) {
        if (!stillValid(player) || slot < STOCK_SLOT || slot >= STOCK_END || slot == DISPLAY_SLOT) return ItemStack.EMPTY;
        return stockEdit(player, () -> moveHeldItem(player, slot), ItemStack.EMPTY);
    }

    private ItemStack moveHeldItem(Player player, int index) {
        var slot = slots.get(index);
        var stack = slot.getItem();
        if (stack.isEmpty() || !slot.mayPickup(player)) return ItemStack.EMPTY;
        var moved = stack.copy();
        if (isStockSlot(index)) {
            if (!moveItemStackTo(stack, INVENTORY_START, INVENTORY_END, true)) return ItemStack.EMPTY;
        } else {
            if (!InteractionStock.supportedItem(stack)) return ItemStack.EMPTY;
            for (int cell = 0; cell < InteractionStock.SIZE && !stack.isEmpty(); cell++) {
                var target = stockCell(cell);
                if (ItemStack.isSameItemSameComponents(stack, target.getItem())) target.safeInsert(stack);
            }
            for (int cell = 0; cell < InteractionStock.SIZE && !stack.isEmpty(); cell++) {
                var target = stockCell(cell);
                if (!target.hasItem()) target.safeInsert(stack);
            }
            if (stack.getCount() == moved.getCount()) return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return moved;
    }

    private <T> T stockEdit(Player player, Supplier<T> edit, T rejected) {
        if (heart == null || editingStock) return edit.get();
        var stock = heart.interactionStock();
        var id = module.id();
        if (!canEdit(player) || stock.reserved(id)) return rejected;
        var before = new ArrayList<ItemStack>(InteractionStock.SIZE);
        for (int slot = 0; slot < InteractionStock.SIZE; slot++) {
            var stack = stock.get(id, slot);
            before.add(stack);
            stockSlots.setItem(slot, stack.copy());
        }
        var inventory = player.getInventory();
        var saved = new ArrayList<ItemStack>(inventory.getContainerSize());
        for (int i = 0; i < inventory.getContainerSize(); i++) saved.add(inventory.getItem(i).copy());
        var cursor = getCarried().copy();
        editingStock = true;
        boolean committed = false;
        try {
            T result = edit.get();
            committed = canEdit(player) && stock.compareAndSet(id, before, stockSlots.getItems());
            return committed ? result : rejected;
        } finally {
            if (!committed) {
                for (int i = 0; i < saved.size(); i++) inventory.setItem(i, saved.get(i));
                setCarried(cursor);
            }
            editingStock = false;
            refresh();
        }
    }

    @Override public boolean canDragTo(Slot slot) { return slot.index != DISPLAY_SLOT; }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.index != DISPLAY_SLOT && (!isStockSlot(slot.index) || editable());
    }
}
