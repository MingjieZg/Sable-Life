package dev.sablelife.client;

import dev.ryanhcode.sable.Sable;
import dev.sablelife.SableLife;
import dev.sablelife.item.OverrideToolItem.Hud;
import dev.sablelife.item.OverrideToolItem.Input;
import dev.sablelife.item.OverrideToolItem.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** The HUD presents state supplied by the server; the use key only reports press and release. */
@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class OverrideToolClient {
    private static Hud hud;
    private static ClientLevel hudLevel;
    private static long receivedAt;
    private static boolean pressed;

    private OverrideToolClient() {}

    public static void receive(Hud snapshot) {
        var level = Minecraft.getInstance().level;
        if (level == null) return;
        hud = snapshot;
        hudLevel = level;
        receivedAt = level.getGameTime();
    }

    @SubscribeEvent
    public static void click(InputEvent.InteractionKeyMappingTriggered event) {
        var mc = Minecraft.getInstance();
        if (!event.isUseItem() || !holdingTool(mc) || !connected(mc)) return;
        event.setCanceled(true);
        event.setSwingHand(false);
        if (pressed || event.getHand() != InteractionHand.MAIN_HAND) return;

        pressed = true;
        var player = mc.player;
        player.connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(), player.onGround()));
        PacketDistributor.sendToServer(new Input(true));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level != hudLevel) hud = null;
        if (!pressed || holdingTool(mc) && mc.options.keyUse.isDown()) return;
        pressed = false;
        if (connected(mc)) PacketDistributor.sendToServer(new Input(false));
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (!holdingTool(mc) || mc.options.hideGui || hud == null || mc.level != hudLevel || hud.phase() == Phase.HIDDEN) return;
        if (hud.phase() == Phase.CHARGING) {
            if (!pressed) return;
        } else {
            if (!(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK) return;
            var body = Sable.HELPER.getContaining(mc.level, hit.getBlockPos());
            if (body == null || !body.getUniqueId().equals(hud.body())) return;
        }

        int elapsedTicks = (int) Math.clamp(hud.elapsedTicks() + mc.level.getGameTime() - receivedAt,
                0, Math.max(0, hud.chargeTicks() - 1));
        var status = switch (hud.phase()) {
            case UNAVAILABLE -> text("unavailable");
            case AVAILABLE -> text("available", hud.seconds(), hud.chargeTicks() / 20);
            case ACTIVE -> text("active", hud.seconds());
            case COOLDOWN -> text("cooldown", hud.seconds());
            case CHARGING -> text("charging", elapsedTicks / 20 + "." + (elapsedTicks % 20) / 2, hud.chargeTicks() / 20);
            case HIDDEN -> Component.empty();
        };
        var graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + 14;
        String line = mc.font.plainSubstrByWidth(status.getString(), graphics.guiWidth() - 12);
        int color = switch (hud.phase()) {
            case AVAILABLE -> 0xFFFFD269;
            case CHARGING -> 0xFFFFE5A0;
            case ACTIVE -> 0xFF84E9BB;
            default -> 0xFFD7D1CA;
        };
        int halfWidth = mc.font.width(line) / 2 + 3;
        graphics.fill(x - halfWidth, y - 2, x + halfWidth + 1, y + 10, 0xAA171317);
        graphics.drawCenteredString(mc.font, line, x, y, color);
        if (hud.phase() == Phase.CHARGING && !hud.name().isBlank()) {
            String name = mc.font.plainSubstrByWidth(hud.name(), graphics.guiWidth() - 12);
            graphics.drawCenteredString(mc.font, name, x, y + 13, 0xFFD7D1CA);
        }
    }

    private static boolean holdingTool(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator()
                && !HeartDashboardScreen.marking && mc.player.getMainHandItem().is(SableLife.OVERRIDE_TOOL.get());
    }

    private static boolean connected(Minecraft mc) {
        return mc.player != null && NetworkRegistry.hasChannel(mc.player.connection, Input.TYPE.id());
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("hud.sablelife.override_" + key, arguments);
    }
}
