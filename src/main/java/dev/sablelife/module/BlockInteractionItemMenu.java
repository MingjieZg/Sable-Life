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

/** One shared item slot, or a non-extractable sample for an ordinary Heart Core. */
public final class BlockInteractionItemMenu extends AbstractContainerMenu {
    public static final String OPEN = "interaction_item";
    private static final int HELD_SLOT = 0;
    private static final int INVENTORY_START = 1;
    private static final int INVENTORY_END = INVENTORY_START + 36;
    private static final int INVENTORY_MODE = 0;
    private static final int EDITABLE = 1;
    private static final int BACK = 0;
    private static final int CLEAR_SAMPLE = 1;

    private final HeartBlockEntity heart;
    private final VirtualModule module;
    private final Player viewer;
    private final ContainerData data = new SimpleContainerData(2);
    private final SimpleContainer itemSlot = new SimpleContainer(1);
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
        addSlot(new Slot(itemSlot, 0, 82, 56) {
            @Override public boolean mayPlace(ItemStack stack) {
                return stockSlot() && editable() && InteractionStock.supportedItem(stack);
            }

            @Override public boolean mayPickup(Player player) {
                return stockSlot() && (heart == null ? editable() : canEdit(player));
            }
        });
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++)
            addSlot(new Slot(inventory, 9 + row * 9 + col, 10 + col * 18, 99 + row * 18));
        for (int col = 0; col < 9; col++) addSlot(new Slot(inventory, col, 10 + col * 18, 157));
        refresh();
    }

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
        boolean stock = InteractionStock.usesInventory(heart);
        data.set(INVENTORY_MODE, stock ? 1 : 0);
        data.set(EDITABLE, canEdit(viewer) ? 1 : 0);
        if (!editingStock) itemSlot.setItem(0, stock ? heart.interactionStock().get(module.id()) : module.interactionSample());
    }

    @Override public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override public void clicked(int slot, int button, ClickType click, Player player) {
        if (!stillValid(player)) return;
        if (!stockSlot() && slot == HELD_SLOT) {
            if (heart != null && click == ClickType.PICKUP && (button == 0 || button == 1)
                    && InteractionStock.supportedItem(getCarried())) setSample(player, getCarried());
            return;
        }
        if (slot == HELD_SLOT && (click == ClickType.CLONE || click == ClickType.THROW
                || click == ClickType.PICKUP && !getCarried().isEmpty() && !InteractionStock.supportedItem(getCarried()))) return;
        if (!stockSlot() || slot != HELD_SLOT && click != ClickType.QUICK_MOVE && click != ClickType.PICKUP_ALL) {
            super.clicked(slot, button, click, player);
            return;
        }
        stockEdit(player, () -> { super.clicked(slot, button, click, player); return true; }, false);
    }

    @Override public boolean clickMenuButton(Player player, int button) {
        if (heart == null || !stillValid(player)) return false;
        if (button == BACK) {
            DashboardSelection.set(heart, player.getUUID(), module.id());
            heart.openDashboard(player);
            return true;
        }
        return button == CLEAR_SAMPLE && !stockSlot() && setSample(player, ItemStack.EMPTY);
    }

    private boolean setSample(Player player, ItemStack stack) {
        if (!canEdit(player)) return false;
        var before = module.interactionSample();
        boolean wasUnavailable = module.interactionSampleUnavailable();
        if (!module.interactionSample(stack)) return false;
        if (wasUnavailable || !ItemStack.matches(before, module.interactionSample())) {
            heart.modules().changed();
            heart.setChanged();
        }
        refresh();
        sendAllDataToRemote();
        return true;
    }

    @Override public ItemStack quickMoveStack(Player player, int slot) {
        if (!stillValid(player) || !stockSlot() || slot < HELD_SLOT || slot >= INVENTORY_END) return ItemStack.EMPTY;
        return stockEdit(player, () -> moveHeldItem(player, slot), ItemStack.EMPTY);
    }

    private ItemStack moveHeldItem(Player player, int index) {
        var slot = slots.get(index);
        var stack = slot.getItem();
        if (stack.isEmpty() || index == HELD_SLOT && !slot.mayPickup(player)
                || index != HELD_SLOT && !slots.get(HELD_SLOT).mayPlace(stack)) return ItemStack.EMPTY;
        var moved = stack.copy();
        if (!(index == HELD_SLOT ? moveItemStackTo(stack, INVENTORY_START, INVENTORY_END, true)
                : moveItemStackTo(stack, HELD_SLOT, INVENTORY_START, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) slot.set(ItemStack.EMPTY);
        else slot.setChanged();
        slot.onTake(player, stack);
        return moved;
    }

    private <T> T stockEdit(Player player, Supplier<T> edit, T rejected) {
        if (heart == null || editingStock) return edit.get();
        var stock = heart.interactionStock();
        var id = module.id();
        if (!canEdit(player) || stock.busy(id)) return rejected;
        var before = stock.get(id);
        itemSlot.setItem(0, before.copy());
        var inventory = player.getInventory();
        var saved = new ArrayList<ItemStack>(inventory.getContainerSize());
        for (int i = 0; i < inventory.getContainerSize(); i++) saved.add(inventory.getItem(i).copy());
        var cursor = getCarried().copy();
        editingStock = true;
        boolean committed = false;
        try {
            T result = edit.get();
            var updated = itemSlot.getItem(0);
            committed = ItemStack.matches(before, updated) || canEdit(player) && stock.compareAndSet(id, before, updated);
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

    @Override public boolean canDragTo(Slot slot) { return slot.index != HELD_SLOT; }
    @Override public boolean canTakeItemForPickAll(ItemStack stack, Slot slot) {
        return slot.index != HELD_SLOT || stockSlot() && editable();
    }
}
