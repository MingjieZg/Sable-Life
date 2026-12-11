package dev.sablelife.client;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.api.client.CoreOverrideClientApi.View;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.item.OverridePreviewAim;
import dev.sablelife.item.OverrideToolItem;
import dev.sablelife.item.OverrideToolItem.Hud;
import dev.sablelife.item.OverrideToolItem.Input;
import dev.sablelife.item.OverrideToolItem.Phase;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

import java.util.Collection;

/** The HUD presents state supplied by the server; the use key only reports press and release. */
@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class OverrideToolClient {
    private static final double MAX_EYE_DRIFT_SQUARED = .125 * .125;
    private static final double PREVIEW_BOUNDS_PADDING = .8;
    private static Hud hud;
    private static ClientLevel hudLevel;
    private static long receivedAt;
    private static boolean pressed;
    private static Item pressedWeapon;
    private static int pressedSlot;
    private static DistantAim distantAim;

    private enum Reach { NONE, NEAR, FAR }

    private record AimHit(SubLevel body, Vec3 point) {}

    private record DistantAim(SubLevel root, Collection<SubLevel> connected, AimHit hit, int playerTick, Vec3 eye,
                              AABB bounds, Reach reach) {}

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
        pressedWeapon = player.getMainHandItem().getItem();
        pressedSlot = player.getInventory().selected;
        player.connection.send(new ServerboundMovePlayerPacket.Rot(player.getYRot(), player.getXRot(), player.onGround()));
        PacketDistributor.sendToServer(new Input(true));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.level != hudLevel) hud = null;
        updateDistantAim(mc);
        if (!pressed || holdingTool(mc) && matchesPressedWeapon(mc) && mc.options.keyUse.isDown()) return;
        pressed = false;
        pressedWeapon = null;
        if (connected(mc)) PacketDistributor.sendToServer(new Input(false));
    }

    @SubscribeEvent
    public static void render(RenderGuiEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (mc.player == null) return;
        var stack = mc.player.getMainHandItem();
        if (!(stack.getItem() instanceof OverrideToolItem tool) || !tool.showsDefaultOverrideHud(stack)) return;
        var view = view();
        if (view == null) return;

        var status = switch (view.phase()) {
            case UNAVAILABLE -> text("unavailable");
            case AVAILABLE -> text("available", view.seconds(), view.chargeTicks() / 20);
            case ACTIVE -> text("active", view.seconds());
            case COOLDOWN -> text("cooldown", view.seconds());
            case CHARGING -> text("charging", view.elapsedTicks() / 20 + "." + (view.elapsedTicks() % 20) / 2,
                    view.chargeTicks() / 20);
            case HIDDEN -> Component.empty();
        };
        var graphics = event.getGuiGraphics();
        int x = graphics.guiWidth() / 2;
        int y = graphics.guiHeight() / 2 + 14;
        String line = mc.font.plainSubstrByWidth(status.getString(), graphics.guiWidth() - 12);
        int color = switch (view.phase()) {
            case AVAILABLE -> 0xFFFFD269;
            case CHARGING -> 0xFFFFE5A0;
            case ACTIVE -> 0xFF84E9BB;
            default -> 0xFFD7D1CA;
        };
        int halfWidth = mc.font.width(line) / 2 + 3;
        graphics.fill(x - halfWidth, y - 2, x + halfWidth + 1, y + 10, 0xAA171317);
        graphics.drawCenteredString(mc.font, line, x, y, color);
        if (view.phase() == Phase.CHARGING && !view.name().isBlank()) {
            String name = mc.font.plainSubstrByWidth(view.name(), graphics.guiWidth() - 12);
            graphics.drawCenteredString(mc.font, name, x, y + 13, 0xFFD7D1CA);
        } else if (view.phase() == Phase.UNAVAILABLE && !hud.name().isBlank()) {
            String reason = mc.font.plainSubstrByWidth(text("reason_" + hud.name()).getString(), graphics.guiWidth() - 12);
            graphics.drawCenteredString(mc.font, reason, x, y + 13, 0xFFD7D1CA);
        } else if (view.phase() == Phase.AVAILABLE && !view.withinChargeReach()) {
            String hint = mc.font.plainSubstrByWidth(text("move_closer").getString(), graphics.guiWidth() - 12);
            graphics.drawCenteredString(mc.font, hint, x, y + 13, 0xFFD7D1CA);
        }
    }

    /** Derives the same visible state for the built-in HUD and client addon renderers. */
    public static View view() {
        var mc = Minecraft.getInstance();
        if (!mc.isSameThread() || !holdingTool(mc) || mc.options.hideGui || hud == null
                || mc.level != hudLevel || hud.phase() == Phase.HIDDEN) return null;
        Reach reach = Reach.NONE;
        if (hud.phase() == Phase.CHARGING) {
            if (!pressed || !matchesPressedWeapon(mc)) return null;
        } else {
            reach = previewReach(mc);
            if (reach == Reach.NONE) return null;
        }

        int elapsedTicks = hud.phase() == Phase.CHARGING
                ? (int) Math.clamp(hud.elapsedTicks() + mc.level.getGameTime() - receivedAt, 0, Math.max(0, hud.chargeTicks() - 1))
                : 0;
        return new View(hud.phase(), hud.body(), hud.seconds(), hud.chargeTicks(), elapsedTicks,
                hud.phase() == Phase.CHARGING || reach == Reach.NEAR, hud.phase() == Phase.CHARGING ? hud.name() : "");
    }

    private static void updateDistantAim(Minecraft mc) {
        distantAim = null;
        if (hud == null || hud.phase() == Phase.HIDDEN || hud.phase() == Phase.CHARGING
                || mc.options.hideGui || !holdingTool(mc) || mc.getCameraEntity() != mc.player) return;

        var player = mc.player;
        var container = SubLevelContainer.getContainer(mc.level);
        var root = container == null ? null : container.getSubLevel(hud.body());
        if (root == null || root.isRemoved()) return;

        var connected = SubLevelHelper.getConnectedChain(root);
        var hit = OverridePreviewAim.pick(player, candidate -> {
            var body = Sable.HELPER.getContaining(mc.level, candidate.getBlockPos());
            if (body == null || body.isRemoved() || (body != root && !connected.contains(body))) return null;
            return new AimHit(body, body.logicalPose().transformPosition(candidate.getLocation()));
        });
        if (hit == null) return;

        var box = hit.body().boundingBox();
        var bounds = new AABB(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())
                .inflate(PREVIEW_BOUNDS_PADDING);
        var eye = SableBodyProbe.toWorld(mc.level, player.getEyePosition());
        Reach reach = OverrideToolItem.withinReach(player, hit.point()) ? Reach.NEAR : Reach.FAR;
        distantAim = new DistantAim(root, connected, hit, player.tickCount, eye, bounds, reach);
    }

    private static Reach previewReach(Minecraft mc) {
        if (mc.getCameraEntity() != mc.player) return Reach.NONE;
        var aim = distantAim;
        var player = mc.player;
        if (aim == null || aim.playerTick() != player.tickCount || !aim.root().getUniqueId().equals(hud.body())
                || aim.root().isRemoved() || aim.hit().body().isRemoved()) return Reach.NONE;

        var eye = SableBodyProbe.toWorld(mc.level, player.getEyePosition());
        if (aim.eye().distanceToSqr(eye) > MAX_EYE_DRIFT_SQUARED) return Reach.NONE;

        if (mc.hitResult instanceof BlockHitResult crosshair && crosshair.getType() == HitResult.Type.BLOCK) {
            var body = Sable.HELPER.getContaining(mc.level, crosshair.getBlockPos());
            var point = SableBodyProbe.toWorld(mc.level, crosshair.getLocation());
            if (body != null && !body.isRemoved() && (body == aim.root() || aim.connected().contains(body))) {
                return OverrideToolItem.withinReach(player, point) ? Reach.NEAR : Reach.FAR;
            }
            if (eye.distanceToSqr(point) < eye.distanceToSqr(aim.hit().point())) return Reach.NONE;
        }

        // Between tick samples, follow the projected body rather than an angular threshold around the previous ray.
        var end = eye.add(player.getLookAngle().scale(OverrideToolItem.PREVIEW_RANGE));
        return aim.bounds().contains(eye) || aim.bounds().clip(eye, end).isPresent() ? aim.reach() : Reach.NONE;
    }

    private static boolean holdingTool(Minecraft mc) {
        return mc.level != null && mc.player != null && mc.screen == null && mc.player.isAlive() && !mc.player.isSpectator()
                && !HeartDashboardScreen.marking && mc.player.getMainHandItem().getItem() instanceof OverrideToolItem;
    }

    private static boolean matchesPressedWeapon(Minecraft mc) {
        return mc.player.getMainHandItem().is(pressedWeapon) && mc.player.getInventory().selected == pressedSlot;
    }

    private static boolean connected(Minecraft mc) {
        return mc.player != null && NetworkRegistry.hasChannel(mc.player.connection, Input.TYPE.id());
    }

    private static Component text(String key, Object... arguments) {
        return Component.translatable("hud.sablelife.override_" + key, arguments);
    }
}
