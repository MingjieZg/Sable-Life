package dev.sablelife.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.client.WingtipTrailState.Segment;
import dev.sablelife.module.WingtipTrailPacket;
import dev.sablelife.module.WingtipTrailSyncPacket;
import dev.sablelife.module.WingtipTrailTintPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.ArrayDeque;
import java.util.UUID;

@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class WingtipTrailClient {
    private static final WingtipTrailState STATE = new WingtipTrailState();
    private static final WingtipTrailPlayback PLAYBACK = new WingtipTrailPlayback();
    private static final MultiBufferSource.BufferSource BUFFERS =
            MultiBufferSource.immediate(new ByteBufferBuilder(32768));
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 SIDE = new Vec3(1, 0, 0);
    private static ClientLevel world;
    private static boolean synchronizationAvailable = true;

    public static void receive(WingtipTrailPacket packet) {
        var level = syncWorld();
        if (level == null || !packet.valid() || !level.dimension().location().equals(packet.dimension())) return;
        PLAYBACK.stop(packet.module());
        STATE.accept(packet, level.getGameTime());
    }

    public static void receive(WingtipTrailSyncPacket packet) {
        var level = syncWorld();
        if (level == null || !packet.valid() || !level.dimension().location().equals(packet.segment().dimension())) return;
        PLAYBACK.accept(packet, level.getGameTime());
    }

    public static void receive(WingtipTrailTintPacket packet) {
        packet.trail().ifLeft(WingtipTrailClient::receive).ifRight(WingtipTrailClient::receive);
    }

    private static ClientLevel syncWorld() {
        var level = Minecraft.getInstance().level;
        if (world != level) {
            STATE.clear();
            PLAYBACK.clear();
            Material.release();
            world = level;
        }
        return level;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = syncWorld();
        if (level == null) return;
        long now = level.getGameTime();
        STATE.tick(now);
        if (PLAYBACK.size() > 0) PLAYBACK.advance(STATE, clock(0)::visible, now);
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && stage != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        if ((STATE.size() == 0 && PLAYBACK.size() == 0) || world != Minecraft.getInstance().level) return;
        boolean shaders = ShaderParticleCompat.active();
        var stageForMaterial = shaders
                ? RenderLevelStageEvent.Stage.AFTER_ENTITIES : RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if (stage != stageForMaterial) return;
        long tick = world.getGameTime();
        float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now = tick + partial;
        var clock = PLAYBACK.size() > 0 ? clock(partial) : null;
        if (clock != null) PLAYBACK.advance(STATE, clock::visible, tick);
        var camera = event.getCamera().getPosition();
        var matrix = event.getPoseStack().last().pose();
        var material = Material.get(shaders);
        var vertices = BUFFERS.getBuffer(material);
        for (var trail : STATE.trails()) {
            var head = clock == null ? null : liveHead(trail.getLast().packet().module(), clock, partial, tick);
            drawTrail(trail, head, vertices, matrix, camera, now);
        }
        if (clock != null) for (var emitter : PLAYBACK.emitters()) {
            if (STATE.hasTrail(emitter)) continue;
            var head = liveHead(emitter, clock, partial, tick);
            if (head != null) draw(null, head, null, vertices, matrix, camera, now);
        }
        BUFFERS.endBatch(material);
    }

    private static Clock clock(float partial) {
        if (synchronizationAvailable) {
            try {
                var container = SubLevelContainer.getContainer(world);
                if (container == null) return new Clock(null, Double.NEGATIVE_INFINITY);
                var interpolation = container.getInterpolation();
                return new Clock(container, Mth.lerp(partial, interpolation.lastInterpolationTick,
                        interpolation.mostRecentInterpolationTick));
            } catch (LinkageError incompatibleTrackingApi) {
                synchronizationAvailable = false;
            }
        }
        return new Clock(null, Double.POSITIVE_INFINITY);
    }

    private record Clock(ClientSubLevelContainer container, double frame) {
        ClientSubLevel body(UUID id) {
            return container != null && container.getSubLevel(id) instanceof ClientSubLevel body && !body.isRemoved()
                    ? body : null;
        }

        double visible(WingtipTrailSyncPacket packet) {
            if (!synchronizationAvailable || container == null) return frame;
            try {
                var body = body(packet.bodyId());
                if (body == null) return Double.NEGATIVE_INFINITY;
                // Info and pose may arrive separately. Do not reveal a segment ahead of this body's available snapshots.
                var snapshots = body.getInterpolator().buffer;
                synchronized (snapshots) {
                    return snapshots.isEmpty() ? Double.NEGATIVE_INFINITY : Math.min(frame, snapshots.getLast().gameTick());
                }
            } catch (LinkageError incompatibleTrackingApi) {
                synchronizationAvailable = false;
                return Double.POSITIVE_INFINITY;
            }
        }
    }

    private static Segment liveHead(UUID emitter, Clock clock, float partial, long tick) {
        var sample = PLAYBACK.first(emitter);
        if (sample == null) return null;
        var body = clock.body(sample.bodyId());
        if (body == null) return null;
        double visibleFrame = clock.visible(sample);
        if (visibleFrame < sample.startFrame()) return null;
        var visibleTip = body.renderPose(partial).transformPosition(sample.localTip());
        return WingtipTrailPlayback.liveHead(sample, visibleTip, visibleFrame, tick);
    }

    private static void drawTrail(ArrayDeque<Segment> trail, Segment head, VertexConsumer vertices, Matrix4f matrix,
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
        draw(previous, current, head, vertices, matrix, camera, now);
        if (head != null) draw(current, head, null, vertices, matrix, camera, now);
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
        int startColor = (startAlpha << 24) | packet.rgb();
        int endColor = (endAlpha << 24) | packet.rgb();
        vertex(vertices, matrix, from.add(startWidth), 0, startColor);
        vertex(vertices, matrix, from.subtract(startWidth), 1, startColor);
        vertex(vertices, matrix, to.subtract(endWidth), 1, endColor);
        vertex(vertices, matrix, to.add(endWidth), 0, endColor);
    }

    private static int alpha(double opacity, double remaining) {
        return (int) Math.round(255 * opacity * remaining * remaining);
    }

    private static boolean continuous(Segment first, Segment second) {
        if (first == null || second == null || second.born() - first.born() > 2) return false;
        var firstSync = first.synchronizedSample();
        var secondSync = second.synchronizedSample();
        if ((firstSync == null) != (secondSync == null)) return false;
        if (firstSync != null && (firstSync.endFrame() != secondSync.startFrame()
                || !firstSync.bodyId().equals(secondSync.bodyId()) || !firstSync.localTip().equals(secondSync.localTip()))) return false;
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

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 point, float v, int color) {
        out.addVertex(matrix, (float) point.x, (float) point.y, (float) point.z)
                .setColor(color).setUv(.5f, v).setLight(LightTexture.FULL_BRIGHT);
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
