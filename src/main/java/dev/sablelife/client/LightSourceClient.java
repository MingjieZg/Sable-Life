package dev.sablelife.client;

import com.mojang.logging.LogUtils;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.module.LightSourceState;
import foundry.veil.api.client.render.VeilLevelPerspectiveRenderer;
import foundry.veil.api.client.render.VeilRenderSystem;
import foundry.veil.api.client.render.light.data.PointLightData;
import foundry.veil.api.client.render.light.renderer.LightRenderHandle;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT)
public final class LightSourceClient {
    private static final int MAX_TRACKED_LIGHTS = 512;
    private static final int MAX_RENDERED_LIGHTS = 24;
    private static final int EXPIRY_TICKS = 60;
    private static final double RENDER_DISTANCE = 64;
    private static final int BLINK = 1;
    // MarkingSessions refreshes a preview every five ticks. A lost refresh must not leave a lamp behind.
    private static final int PREVIEW_EXPIRY_TICKS = 7;
    private static TrackedLight editorPreview;
    private static final Map<UUID, TrackedLight> TRACKED = new LinkedHashMap<>(16, 0.75F, true);
    private static final ArrayList<VisibleLight> VISIBLE = new ArrayList<>();
    private static final Comparator<VisibleLight> DISTANCE_ORDER = Comparator.comparingDouble(VisibleLight::distanceSquared)
            .thenComparing(light -> light.state().id());
    private static ClientLevel world;
    private static VeilLights lights;
    private static boolean veilUnavailable;

    private LightSourceClient() {}

    private record TrackedLight(LightSourceState state, long lastSeen) {}
    record VisibleLight(LightSourceState state, Vec3 position, double distanceSquared) {
        private double age(double time) {
            return Math.max(0, time - state.startTick());
        }

        int color(double time) {
            return state.colorAt(time);
        }

        float brightness(double time) {
            int period = state.blinkTicks();
            if (state.mode() == BLINK && age(time) % period >= period / 2.0) return 0;
            return state.brightness() / 15F;
        }
    }

    public static void preview(LightSourceState state) {
        var level = syncWorld();
        if (level == null || !level.dimension().location().equals(state.dimension())) return;
        editorPreview = state.brightness() == 0 ? null : new TrackedLight(state, level.getGameTime());
    }

    private static boolean empty() {
        return editorPreview == null && TRACKED.isEmpty();
    }

    public static void receive(LightSourceState state) {
        var level = syncWorld();
        if (level == null || !level.dimension().location().equals(state.dimension())) return;
        if (state.brightness() == 0) {
            TRACKED.remove(state.id());
            return;
        }
        TRACKED.put(state.id(), new TrackedLight(state, level.getGameTime()));
        if (TRACKED.size() > MAX_TRACKED_LIGHTS) TRACKED.remove(TRACKED.keySet().iterator().next());
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        var level = syncWorld();
        if (level == null || empty()) return;
        long tick = level.getGameTime();
        if (editorPreview != null && tick - editorPreview.lastSeen() >= PREVIEW_EXPIRY_TICKS) editorPreview = null;
        TRACKED.values().removeIf(light -> tick - light.lastSeen() > EXPIRY_TICKS);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        world = null;
    }

    @SubscribeEvent
    public static void render(RenderLevelStageEvent event) {
        var stage = event.getStage();
        if (stage != RenderLevelStageEvent.Stage.AFTER_ENTITIES
                && stage != RenderLevelStageEvent.Stage.AFTER_LEVEL) return;
        var level = syncWorld();
        if (level == null || (empty() && lights == null && !LightSourceDepthRenderer.hasDepthCopy())) return;
        try {
            if (renderingAlternateView()) return;
            boolean depthFallback = LightSourceDepthRenderer.useFallback();
            if (stage != (depthFallback ? RenderLevelStageEvent.Stage.AFTER_LEVEL
                    : RenderLevelStageEvent.Stage.AFTER_ENTITIES)) return;
            if (!depthFallback) LightSourceDepthRenderer.release();
            if (depthFallback || empty()) releaseVeilLights();
            if (empty()) {
                LightSourceDepthRenderer.release();
                return;
            }
            // Veil's regular light pass can use incompatible textures when Iris owns the pipeline.
            if (!depthFallback && (veilUnavailable || ShaderParticleCompat.irisInstalled())) return;
            var camera = event.getCamera().getPosition();
            float partial = event.getPartialTick().getGameTimeDeltaPartialTick(false);
            var container = SubLevelContainer.getContainer(level);
            VISIBLE.clear();
            // Keep the live state up to date in the background without lighting the same lamp twice.
            if (editorPreview != null) addVisible(editorPreview.state(), container, partial, camera);
            for (var tracked : TRACKED.values()) {
                if (editorPreview != null && editorPreview.state().id().equals(tracked.state().id())) continue;
                addVisible(tracked.state(), container, partial, camera);
            }
            if (VISIBLE.size() > MAX_RENDERED_LIGHTS) VISIBLE.sort(DISTANCE_ORDER);
            double time = level.getGameTime() + (double) partial;
            int count = Math.min(MAX_RENDERED_LIGHTS, VISIBLE.size());
            if (depthFallback) {
                try {
                    LightSourceDepthRenderer.render(event, VISIBLE, count, time);
                } catch (LinkageError | RuntimeException failure) {
                    LightSourceDepthRenderer.disable(failure);
                }
            } else {
                if (lights == null) lights = new VeilLights();
                lights.update(count, time);
            }
        } catch (LinkageError | RuntimeException unsupportedRenderer) {
            disableVeil(unsupportedRenderer);
        } finally {
            VISIBLE.clear();
        }
    }

    private static void addVisible(LightSourceState state, SubLevelContainer container, float partial, Vec3 camera) {
        Vec3 position = state.position();
        if (state.bodyId() != null) {
            if (container == null || !(container.getSubLevel(state.bodyId()) instanceof ClientSubLevel body)
                    || body.isRemoved()) return;
            position = body.renderPose(partial).transformPosition(position);
        }
        double distanceSquared = camera.distanceToSqr(position);
        double range = RENDER_DISTANCE + state.radius();
        if (distanceSquared <= range * range) VISIBLE.add(new VisibleLight(state, position, distanceSquared));
    }

    private static ClientLevel syncWorld() {
        var level = Minecraft.getInstance().level;
        if (world != level) {
            clear();
            world = level;
        }
        return level;
    }

    private static void clear() {
        editorPreview = null;
        TRACKED.clear();
        VISIBLE.clear();
        LightSourceDepthRenderer.release();
        try {
            releaseVeilLights();
        } catch (LinkageError | RuntimeException unsupportedRenderer) {
            disableVeil(unsupportedRenderer);
        }
    }

    private static void releaseVeilLights() {
        if (lights == null) return;
        lights.clear();
        lights = null;
    }

    private static boolean renderingAlternateView() {
        if (veilUnavailable) return false;
        try {
            return VeilLights.renderingAlternateView();
        } catch (LinkageError | RuntimeException failure) {
            disableVeil(failure);
            return false;
        }
    }

    private static void disableVeil(Throwable failure) {
        if (veilUnavailable) return;
        veilUnavailable = true;
        if (lights != null) {
            try {
                lights.clear();
            } catch (LinkageError | RuntimeException cleanupFailure) {
                if (failure != cleanupFailure) failure.addSuppressed(cleanupFailure);
            }
        }
        lights = null;
        LogUtils.getLogger().warn("Sable Life could not use Veil light rendering", failure);
    }

    /** Veil references stay behind the client-only rendering and cleanup guards. */
    private static final class VeilLights {
        private final Map<UUID, Lamp> handles = new HashMap<>();
        private final HashSet<UUID> active = new HashSet<>();

        private record Lamp(LightRenderHandle<PointLightData> handle, PointLightData data) {
            void release() {
                if (handle.isValid()) handle.free();
            }
        }

        private static boolean renderingAlternateView() {
            return VeilLevelPerspectiveRenderer.isRenderingPerspective();
        }

        void update(int count, double time) {
            var renderer = VeilRenderSystem.renderer();
            if (renderer == null) return;
            var lightRenderer = renderer.getLightRenderer();
            active.clear();
            for (int index = 0; index < count; index++) active.add(VISIBLE.get(index).state().id());
            handles.entrySet().removeIf(entry -> {
                if (active.contains(entry.getKey())) return false;
                entry.getValue().release();
                return true;
            });
            for (int index = 0; index < count; index++) {
                var visible = VISIBLE.get(index);
                var state = visible.state();
                var lamp = handles.get(state.id());
                int rgb = visible.color(time);
                float brightness = visible.brightness(time);
                var pos = visible.position();

                if (lamp != null && lamp.handle().isValid()) {
                    var data = lamp.data();
                    var old = data.getPosition();
                    if (old.x() != pos.x || old.y() != pos.y || old.z() != pos.z) data.setPosition(pos.x, pos.y, pos.z);
                    if (data.getRadius() != state.radius()) data.setRadius(state.radius());
                    if (data.getBrightness() != brightness) data.setBrightness(brightness);
                    if ((data.getColor().rgb() & 0xFFFFFF) != rgb) data.setColor(rgb);
                } else {
                    var data = new PointLightData().setPosition(pos.x, pos.y, pos.z).setRadius(state.radius())
                            .setBrightness(brightness).setColor(rgb);
                    handles.put(state.id(), new Lamp(lightRenderer.addLight(data), data));
                }
            }
        }

        void clear() {
            try {
                for (var lamp : handles.values()) lamp.release();
            } finally {
                handles.clear();
            }
        }
    }
}
