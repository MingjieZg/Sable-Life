package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.module.BlockInteractionItemMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;

@EventBusSubscriber(modid = SableLife.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class BlockInteractionItemScreen extends AbstractContainerScreen<BlockInteractionItemMenu> {
    private Button clear;
    private Button back;

    public BlockInteractionItemScreen(BlockInteractionItemMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
        imageWidth = 182;
        imageHeight = 184;
    }

    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) {
        event.register(SableLife.BLOCK_INTERACTION_ITEM_MENU.get(), BlockInteractionItemScreen::new);
    }

    private static Component tr(String key) { return Component.translatable("interaction_item.sablelife." + key); }

    @Override protected void init() {
        super.init();
        clear = addRenderableWidget(LifeUiStyle.button(tr("clear"), leftPos + 10, topPos + 76, 78, 18, () -> send(1)));
        back = addRenderableWidget(LifeUiStyle.button(Component.translatable("dashboard.sablelife.back"),
                leftPos + 94, topPos + 76, 78, 18, () -> send(0)));
        updateButtons();
    }

    private void send(int action) {
        if (minecraft != null && minecraft.gameMode != null)
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, action);
    }

    private void updateButtons() {
        clear.visible = !menu.stockSlot();
        clear.active = clear.visible && menu.editable();
        back.setX(leftPos + (menu.stockSlot() ? 52 : 94));
    }

    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        g.fill(leftPos - 2, topPos - 2, leftPos + imageWidth + 2, topPos + imageHeight + 2, 0xFF19151D);
        g.fill(leftPos, topPos, leftPos + imageWidth, topPos + imageHeight, 0xFF9B614E);
        g.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 3, topPos + imageHeight - 3, 0xFF242632);
        frame(g, 81, 55, 0xFFAA79C8);
        for (int row = 0; row < 3; row++) for (int col = 0; col < 9; col++) frame(g, 9 + col * 18, 98 + row * 18, 0xFF706B78);
        for (int col = 0; col < 9; col++) frame(g, 9 + col * 18, 156, 0xFF706B78);
    }

    private void frame(GuiGraphics g, int x, int y, int edge) {
        g.fill(leftPos + x, topPos + y, leftPos + x + 18, topPos + y + 18, edge);
        g.fill(leftPos + x + 1, topPos + y + 1, leftPos + x + 17, topPos + y + 17, 0xFF403B49);
    }

    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        g.drawString(font, title, 10, 8, 0xE6D8EA, false);
        g.drawWordWrap(font, tr(menu.stockSlot() ? "stock_help" : "sample_help"), 10, 23, 162, 0xE6D8EA);
    }

    @Override public void render(GuiGraphics g, int mouseX, int mouseY, float partialTick) {
        updateButtons();
        renderBackground(g, mouseX, mouseY, partialTick);
        super.render(g, mouseX, mouseY, partialTick);
        renderTooltip(g, mouseX, mouseY);
    }
}
