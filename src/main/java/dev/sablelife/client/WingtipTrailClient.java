package dev.sablelife.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.sablelife.SableLife;
import dev.sablelife.client.WingtipTrailState.Segment;
import dev.sablelife.module.WingtipTrailPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;

@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class WingtipTrailClient {
    private static final WingtipTrailState STATE = new WingtipTrailState();
    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 SIDE = new Vec3(1, 0, 0);
    private static ClientLevel world;

    public static void receive(WingtipTrailPacket packet) {
        var level = syncWorld();
        if (level == null || !level.dimension().location().equals(packet.dimension())) return;
        STATE.accept(packet, level.getGameTime());
    }

    private static ClientLevel syncWorld() {
        var level = Minecraft.getInstance().level;
        if (world != level) {
            STATE.clear();
            Material.release();
            world = level;
        }
        return level;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = syncWorld();
        if (level != null) STATE.tick(level.getGameTime());
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if (STATE.size() == 0 || world != Minecraft.getInstance().level) return;
        boolean shaders = ShaderParticleCompat.active();
        var stageForMaterial = shaders
                ? RenderLevelStageEvent.Stage.AFTER_ENTITIES : RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (stage != stageForMaterial) return;
        double now = world.getGameTime() + event.getPartialTick().getGameTimeDeltaPartialTick(false);
        var camera = event.getCamera().getPosition();
        var matrix = event.getPoseStack().last().pose();
        var material = Material.get(shaders);
        var vertices = BUFFERS.getBuffer(material);
        for (var trail : STATE.trails()) drawTrail(trail, vertices, matrix, camera, now);
        BUFFERS.endBatch(material);
    }

    private static void drawTrail(ArrayDeque<Segment> trail, VertexConsumer vertices, Matrix4f matrix,
                                  Vec3 camera, double now) {
        var iterator = trail.iterator();
        Segment previous = null;
        Segment current = iterator.next();
        while (iterator.hasNext()) {
            var next = iterator.next();
            draw(previous, current, next, vertices, matrix, camera, now);
            previous = current;
            current = next;
        }
        draw(previous, current, null, vertices, matrix, camera, now);
    }

    private static void draw(Segment previous, Segment current, Segment next, VertexConsumer vertices,
                             Matrix4f matrix, Vec3 camera, double now) {
        var packet = current.packet();
        double age = now - current.born();
        if (age < 0 || age >= packet.life() || packet.distanceToSqr(camera) > packet.range() * packet.range()) return;

        boolean joinsPrevious = continuous(previous, current);
        // A shared point ages identically on both sides, even when two packets arrive together.
        double startAge = joinsPrevious ? now - previous.born() : age + 1;
        double startRemaining = WingtipTrailState.remaining(startAge, packet.life());
        double endRemaining = WingtipTrailState.remaining(age, packet.life());
        int startAlpha = alpha(packet.opacity(), startRemaining);
        int endAlpha = alpha(packet.opacity(), endRemaining);
        if (endAlpha == 0) return;

        var start = packet.start();
        var end = packet.end();
        var direction = end.subtract(start).normalize();
        if (direction.lengthSqr() < 1e-8) return;
        var startDirection = joinsPrevious ? smooth(direction, direction(previous)) : direction;
        var endDirection = continuous(current, next) ? smooth(direction, direction(next)) : direction;
        var from = start.subtract(camera);
        var to = end.subtract(camera);
        var startWidth = side(startDirection, from).scale(packet.width() * .5 * startRemaining);
        var endWidth = side(endDirection, to).scale(packet.width() * .5 * endRemaining);
        vertex(vertices, matrix, from.add(startWidth), 0, startAlpha);
        vertex(vertices, matrix, from.subtract(startWidth), 1, startAlpha);
        vertex(vertices, matrix, to.subtract(endWidth), 1, endAlpha);
        vertex(vertices, matrix, to.add(endWidth), 0, endAlpha);
    }

    private static int alpha(double opacity, double remaining) {
        return (int) Math.round(255 * opacity * remaining * remaining);
    }

    private static boolean continuous(Segment first, Segment second) {
        if (first == null || second == null || second.born() - first.born() > 2) return false;
        var a = first.packet();
        var b = second.packet();
        return a.end().equals(b.start()) && a.width() == b.width()
                && a.life() == b.life() && a.opacity() == b.opacity();
    }

    private static Vec3 direction(Segment segment) {
        return segment.packet().end().subtract(segment.packet().start()).normalize();
    }

    private static Vec3 smooth(Vec3 direction, Vec3 adjacent) {
        // A reversal keeps its own edge instead of making a zero tangent or a flared corner.
        return direction.dot(adjacent) < -.75 ? direction : direction.add(adjacent).normalize();
    }

    private static Vec3 side(Vec3 axis, Vec3 pointFromCamera) {
        var side = axis.cross(pointFromCamera).normalize();
        if (side.lengthSqr() < 1e-8) side = axis.cross(Math.abs(axis.y) > .9 ? SIDE : UP).normalize();
        return side;
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 point, float v, int alpha) {
        out.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .setColor(255, 255, 255, alpha).setUv(.5f, v).setLight(LightTexture.FULL_BRIGHT);
    }

    private static final class Material extends RenderType {
        private static final ResourceLocation TEXTURE =
                ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "runtime/wingtip_trail");
        private static RenderType plain;
        private static RenderType shader;

        private static RenderType get(boolean useShaders) {
            if (plain == null && shader == null) registerTexture();
            if (useShaders) {
                if (shader == null) shader = create(true);
                return shader;
            }
            if (plain == null) plain = create(false);
            return plain;
        }

        private static void registerTexture() {
            int height = 16;
            var pixels = new NativeImage(4, height, false);
            for (int y = 0; y < height; y++) {
                double center = 1 - Math.abs(2.0 * y / (height - 1) - 1);
                double feather = center * center * (3 - 2 * center);
                int red = 255 - (int) Math.round(16 * (1 - feather));
                int green = 255 - (int) Math.round(7 * (1 - feather));
                int rgba = ((int) Math.round(255 * feather) << 24) | 0xFF0000 | green << 8 | red;
                for (int x = 0; x < pixels.getWidth(); x++) pixels.setPixelRGBA(x, y, rgba);
            }
            var texture = new DynamicTexture(pixels);
            Minecraft.getInstance().getTextureManager().register(TEXTURE, texture);
            texture.setFilter(true, false);
        }

        private static RenderType create(boolean useShaders) {
            return create(useShaders ? "sablelife_wingtip_trail_shader" : "sablelife_wingtip_trail",
                    DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP, VertexFormat.Mode.QUADS, 32768,
                    false, true, CompositeState.builder()
                            .setShaderState(new ShaderStateShard(GameRenderer::getRendertypeTextShader))
                            .setTextureState(new TextureStateShard(TEXTURE, true, false))
                            .setTransparencyState(TRANSLUCENT_TRANSPARENCY)
                            .setDepthTestState(LEQUAL_DEPTH_TEST)
                            .setCullState(NO_CULL)
                            .setLightmapState(LIGHTMAP)
                            // Iris TAA needs ribbon depth to reproject the world-space strip.
                            .setWriteMaskState(useShaders ? COLOR_DEPTH_WRITE : COLOR_WRITE)
                            .setOutputState(useShaders ? MAIN_TARGET : ITEM_ENTITY_TARGET)
                            .createCompositeState(false));
        }

        private static void release() {
            if (plain != null || shader != null) Minecraft.getInstance().getTextureManager().release(TEXTURE);
            plain = null;
            shader = null;
        }

        private Material() {
            super("sablelife_wingtip_trail", DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP,
                    VertexFormat.Mode.QUADS, 32768, false, true, () -> {}, () -> {});
        }
    }

    private WingtipTrailClient() {}
}
