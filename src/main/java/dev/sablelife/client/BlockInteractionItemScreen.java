package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.module.BlockInteractionItemMenu;
import dev.sablelife.module.InteractionStock;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = SableLife.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BlockInteractionItemScreen extends AbstractContainerScreen<BlockInteractionItemMenu> {
    private static final int HEADER_X = 10;
    private static final int BACK_X = 117;

    public BlockInteractionItemScreen(BlockInteractionItemMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 182;
        imageHeight = 222;
    }

    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) {
        event.register(SableLife.BLOCK_INTERACTION_ITEM_MENU.get(), BlockInteractionItemScreen::new);
    }

    private static Component tr(String key) { return Component.translatable("interaction_item.sablelife." + key); }

    @Override protected void init() {
        super.init();
        addRenderableWidget(LifeUiStyle.button(Component.translatable("dashboard.sablelife.back"),
                leftPos + BACK_X, topPos + 7, 54, 18, () -> {
                    if (minecraft != null && minecraft.gameMode != null)
                        minecraft.gameMode.handleInventoryButtonClick(menu.containerId, BlockInteractionItemMenu.BACK);
                }));
    }

    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos - 2, topPos - 2, leftPos + imageWidth + 2, topPos + imageHeight + 2, 0xFF19151D);
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF9B614E);
        g.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 3, topPos + imageHeight - 3, 0xFF242632);
        frame(g, menu.getSlot(BlockInteractionItemMenu.DISPLAY_SLOT), 0xFFAA79C8);
        for (int slot = 0; slot < InteractionStock.SIZE; slot++) frame(g, menu.stockCell(slot), 0xFF706B78);
        for (int slot = 1; slot < BlockInteractionItemMenu.DISPLAY_SLOT; slot++)
            frame(g, menu.getSlot(slot), 0xFF706B78);
    }

    private void frame(GuiGraphics g, Slot slot, int edge) {
        int x = slot.x - 1;
        int y = slot.y - 1;
        g.fill(leftPos + x, topPos + y, leftPos + x + 18, topPos + y + 18, edge);
        g.fill(leftPos + x + 1, topPos + y + 1, leftPos + x + 17, topPos + y + 17, 0xFF403B49);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        var header = Component.translatable("dashboard.sablelife.interactionUseItem");
        float scale = Math.min(1f, (BACK_X - HEADER_X - 6f) / Math.max(1, font.width(header)));
        g.pose().pushPose();
        g.pose().translate(HEADER_X, Math.round(16 - font.lineHeight * scale / 2), 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, header, 0, 0, 0xE6D8EA, false);
        g.pose().popPose();
        g.drawString(font, tr("stock_label"), 10, 55, 0xE6D8EA, false);
        g.drawString(font, Component.translatable("container.inventory"), 10, 125, 0xE6D8EA, false);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
        if (hoveredSlot != null && !hoveredSlot.hasItem() && menu.getCarried().isEmpty()) {
            if (hoveredSlot == menu.getSlot(BlockInteractionItemMenu.DISPLAY_SLOT))
                renderSlotHelp(g, "current_help", mouseX, mouseY);
            else if (hoveredSlot.container == menu.stockCell(0).container)
                renderSlotHelp(g, "stock_help", mouseX, mouseY);
        }
    }

    private void renderSlotHelp(GuiGraphics g, String key, int mouseX, int mouseY) {
        g.renderTooltip(font, font.split(tr(key), Math.min(180, width - 12)), mouseX, mouseY);
    }
}
