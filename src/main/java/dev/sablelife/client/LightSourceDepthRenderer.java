package dev.sablelife.client;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.sablelife.SableLife;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;
import org.lwjgl.opengl.GL14;
import org.lwjgl.opengl.GL20;
import org.lwjgl.opengl.GL30;

import java.io.IOException;
import java.util.List;

/** Depth-based lighting on the main framebuffer after the level is composited. */
@EventBusSubscriber(modid = SableLife.MOD_ID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class LightSourceDepthRenderer {
    private static final VertexFormat FORMAT = DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP;
    private static final ScreenRect FULL_SCREEN = new ScreenRect(-1, -1, 1, 1);
    // Keep the encoded radius within signed UV2 shorts, matching light_source_depth.vsh.
    private static final int RADIUS_SCALE = 512;
    private static ShaderInstance shader;
    private static TextureTarget depthCopy;
    private static boolean failed;

    private LightSourceDepthRenderer() {}

    static boolean useFallback() {
        // Keep this path available with Iris installed even while the player has shaders turned off.
        return shader != null && !failed && ShaderParticleCompat.packStateAvailable()
                && usableDepth(Minecraft.getInstance().getMainRenderTarget());
    }

    private static boolean usableDepth(RenderTarget target) {
        return target != null && target.getDepthTextureId() > 0 && target.width > 0 && target.height > 0;
    }

    @SubscribeEvent
    public static void registerShader(RegisterShadersEvent event) {
        shader = null;
        if (!ShaderParticleCompat.reload()) return;
        try {
            var id = ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID, "light_source_depth");
            event.registerShader(new ShaderInstance(event.getResourceProvider(), id, FORMAT), loaded -> {
                shader = loaded;
                failed = false;
            });
        } catch (IOException | RuntimeException | LinkageError unavailable) {
            shader = null;
            LogUtils.getLogger().warn("Sable Life light source depth shader could not load", unavailable);
        }
    }

    static boolean hasDepthCopy() { return depthCopy != null; }

    static void release() {
        if (depthCopy == null) return;
        // RenderTarget.destroyBuffers unbinds both buffers, even if the copy was not bound.
        int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int texture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        try {
            destroyCopy();
        } finally {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            GlStateManager._bindTexture(texture);
        }
    }

    private static void destroyCopy() {
        var old = depthCopy;
        depthCopy = null;
        if (old != null) old.destroyBuffers();
    }

    static void render(RenderLevelStageEvent event, List<LightSourceClient.VisibleLight> visible, int count, double time) {
        if (shader == null || failed || count == 0) return;
        var target = Minecraft.getInstance().getMainRenderTarget();
        if (!usableDepth(target)
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING) != target.frameBufferId) return;

        var camera = event.getCamera().getPosition();
        var view = event.getModelViewMatrix();
        var projection = event.getProjectionMatrix();
        var batch = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, FORMAT);
        var center = new Vector4f();
        var corner = new Vector4f();
        for (int index = 0; index < count; index++) {
            var light = visible.get(index);
            float brightness = light.brightness(time);
            if (brightness <= 0) continue;
            var relative = light.position().subtract(camera);
            center.set((float) relative.x, (float) relative.y, (float) relative.z, 1).mul(view);
            float radius = light.state().radius();
            var rect = project(center, corner, radius, projection);
            if (rect == null) continue;
            int rgb = light.color(time);
            int encodedRadius = Math.round(radius * RADIUS_SCALE);
            int strength = Math.round(brightness * 255);
            vertex(batch, center, rgb, strength, encodedRadius, rect.minX(), rect.minY());
            vertex(batch, center, rgb, strength, encodedRadius, rect.maxX(), rect.minY());
            vertex(batch, center, rgb, strength, encodedRadius, rect.maxX(), rect.maxY());
            vertex(batch, center, rgb, strength, encodedRadius, rect.minX(), rect.maxY());
        }
        var mesh = batch.build();
        if (mesh == null) return;

        var old = new RenderState();
        try (mesh) {
            RenderSystem.disableScissor();
            boolean stencil = target.isStencilEnabled();
            if (depthCopy == null || depthCopy.width != target.width || depthCopy.height != target.height
                    || depthCopy.isStencilEnabled() != stencil) {
                destroyCopy();
                depthCopy = new TextureTarget(target.width, target.height, true, Minecraft.ON_OSX);
                // OpenGL requires matching formats when blitting depth. Some mods enable stencil on the main target.
                if (stencil) depthCopy.enableStencil();
            }
            depthCopy.copyDepthFrom(target);
            target.bindWrite(false);
            RenderSystem.viewport(0, 0, target.width, target.height);
            RenderSystem.disableDepthTest();
            RenderSystem.depthMask(false);
            RenderSystem.disableCull();
            RenderSystem.enableBlend();
            GL20.glBlendEquationSeparate(GL14.GL_FUNC_ADD, GL14.GL_FUNC_ADD);
            RenderSystem.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE, GL11.GL_ZERO, GL11.GL_ONE);
            shader.setSampler("SceneDepth", depthCopy.getDepthTextureId());
            shader.safeGetUniform("InverseProjection").set(new Matrix4f(projection).invert());
            shader.safeGetUniform("InverseViewport").set(1F / target.width, 1F / target.height);
            RenderSystem.setShader(() -> shader);
            BufferUploader.drawWithShader(mesh);
        } finally {
            old.restore();
        }
    }

    static void disable(Throwable failure) {
        failed = true;
        try {
            release();
        } catch (RuntimeException | LinkageError cleanupFailure) {
            if (cleanupFailure != failure) failure.addSuppressed(cleanupFailure);
        }
        LogUtils.getLogger().warn("Sable Life light source depth pass could not render", failure);
    }

    private static void vertex(VertexConsumer batch, Vector4f center, int rgb, int brightness, int radius, float x, float y) {
        batch.addVertex(center.x, center.y, center.z).setColor(rgb >> 16 & 255, rgb >> 8 & 255, rgb & 255, brightness)
                .setUv(x, y).setUv2(radius, 0);
    }

    private static ScreenRect project(Vector4f center, Vector4f corner, float radius, Matrix4f projection) {
        if (center.z >= radius) return null;
        float minX = Float.POSITIVE_INFINITY, minY = Float.POSITIVE_INFINITY;
        float maxX = Float.NEGATIVE_INFINITY, maxY = Float.NEGATIVE_INFINITY;
        for (int mask = 0; mask < 8; mask++) {
            float x = center.x + ((mask & 1) == 0 ? -radius : radius);
            float y = center.y + ((mask & 2) == 0 ? -radius : radius);
            float z = center.z + ((mask & 4) == 0 ? -radius : radius);
            corner.set(x, y, z, 1).mul(projection);
            // The sphere crosses the camera plane; use a conservative bound.
            if (corner.w <= 0.001F) return FULL_SCREEN;
            minX = Math.min(minX, corner.x / corner.w);
            minY = Math.min(minY, corner.y / corner.w);
            maxX = Math.max(maxX, corner.x / corner.w);
            maxY = Math.max(maxY, corner.y / corner.w);
        }
        if (maxX <= -1 || maxY <= -1 || minX >= 1 || minY >= 1) return null;
        return new ScreenRect(Math.max(-1, minX), Math.max(-1, minY), Math.min(1, maxX), Math.min(1, maxY));
    }

    private record ScreenRect(float minX, float minY, float maxX, float maxY) {}

    private static final class RenderState {
        private final ShaderInstance shader = RenderSystem.getShader();
        private final int draw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING);
        private final int read = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        private final int activeTexture = GL11.glGetInteger(GL13.GL_ACTIVE_TEXTURE);
        private final int textureBinding = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
        private final int textureZero;
        private final int[] viewport = new int[4];
        private final int[] scissorBox = new int[4];
        private final boolean depth = GL11.glIsEnabled(GL11.GL_DEPTH_TEST);
        private final boolean depthMask = GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        private final boolean blend = GL11.glIsEnabled(GL11.GL_BLEND);
        private final boolean cull = GL11.glIsEnabled(GL11.GL_CULL_FACE);
        private final boolean scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST);
        private final int blendSrc = GL11.glGetInteger(GL14.GL_BLEND_SRC_RGB);
        private final int blendDst = GL11.glGetInteger(GL14.GL_BLEND_DST_RGB);
        private final int blendSrcAlpha = GL11.glGetInteger(GL14.GL_BLEND_SRC_ALPHA);
        private final int blendDstAlpha = GL11.glGetInteger(GL14.GL_BLEND_DST_ALPHA);
        private final int equation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_RGB);
        private final int alphaEquation = GL11.glGetInteger(GL20.GL_BLEND_EQUATION_ALPHA);

        RenderState() {
            GL11.glGetIntegerv(GL11.GL_VIEWPORT, viewport);
            if (scissor) GL11.glGetIntegerv(GL11.GL_SCISSOR_BOX, scissorBox);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            textureZero = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D);
            GlStateManager._activeTexture(activeTexture);
        }

        void restore() {
            GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw);
            GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read);
            RenderSystem.viewport(viewport[0], viewport[1], viewport[2], viewport[3]);
            if (scissor) RenderSystem.enableScissor(scissorBox[0], scissorBox[1], scissorBox[2], scissorBox[3]);
            if (depth) RenderSystem.enableDepthTest();
            if (blend) RenderSystem.enableBlend(); else RenderSystem.disableBlend();
            if (cull) RenderSystem.enableCull();
            RenderSystem.depthMask(depthMask);
            GL20.glBlendEquationSeparate(equation, alphaEquation);
            RenderSystem.blendFuncSeparate(blendSrc, blendDst, blendSrcAlpha, blendDstAlpha);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            GlStateManager._bindTexture(textureZero);
            GlStateManager._activeTexture(activeTexture);
            GlStateManager._bindTexture(textureBinding);
            RenderSystem.setShader(() -> shader);
        }
    }
}
