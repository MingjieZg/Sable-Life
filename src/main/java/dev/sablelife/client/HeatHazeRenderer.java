package dev.sablelife.client;

import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.module.HeatHaze;
import dev.sablelife.module.SpriteVisual;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

import java.util.LinkedHashMap;
import java.util.UUID;

/** Depth-tested exhaust volumes, one analytical ray/box intersection per pixel. All visible vents sample one scene copy. */
@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class HeatHazeRenderer {
    private record Active(HeatHaze haze,long expires) {}
    private static final LinkedHashMap<UUID,Active> active=new LinkedHashMap<>();
    private static final org.slf4j.Logger LOG=com.mojang.logging.LogUtils.getLogger();
    private static ClientLevel world;
    private static ShaderInstance shader;
    private static TextureTarget copy;
    private static long renderedSheets;

    @EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT,bus=EventBusSubscriber.Bus.MOD)
    public static final class Shaders {
        @SubscribeEvent public static void register(RegisterShadersEvent event) {
            try {
                event.registerShader(new ShaderInstance(event.getResourceProvider(),
                        ResourceLocation.fromNamespaceAndPath(SableLife.MOD_ID,"heat_haze"),
                        DefaultVertexFormat.POSITION_TEX),s->shader=s);
            } catch (java.io.IOException | RuntimeException error) {
                shader=null;
                LOG.warn("Heat haze shader unavailable",error);
            }
        }
    }

    public static void receive(HeatHaze p) {
        var level=Minecraft.getInstance().level;
        if (level==null || !p.valid() || !p.dimension().equals(level.dimension().location())) return;
        if (world!=level) { active.clear(); world=level; }
        if (p.phase()==SpriteVisual.Phase.CLOSE || p.strength()==0) { active.remove(p.id()); return; }
        if (active.size()>=128 && !active.containsKey(p.id())) return;
        int ticks=p.phase()==SpriteVisual.Phase.PREVIEW ? SpriteVisual.PREVIEW_TICKS : SpriteVisual.LEASE;
        active.put(p.id(),new Active(p,level.getGameTime()+ticks));
    }

    private static void release() {
        if (copy!=null) { copy.destroyBuffers(); copy=null; }
    }

    @SubscribeEvent public static void tick(ClientTickEvent.Post event) {
        if (world!=null && world!=Minecraft.getInstance().level) { world=null; active.clear(); }
        if (!active.isEmpty()) active.values().removeIf(a->world.getGameTime()>=a.expires);
        if (active.isEmpty() || shader==null) release();
    }

    @SubscribeEvent public static void render(RenderLevelStageEvent event) {
        if (event.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL || active.isEmpty() || shader==null) return;
        var mc=Minecraft.getInstance();
        if (world==null || world!=mc.level) return;
        float scale=mc.options.screenEffectScale().get().floatValue();
        var target=mc.getMainRenderTarget();
        if (scale<=0 || target.width<=0 || target.height<=0 || target.width>8192 || target.height>8192
                || GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)!=target.frameBufferId) return;
        var bodies=SubLevelContainer.getContainer(world);
        if (bodies==null) return;
        var camera=event.getCamera();
        var matrix=new Matrix4f(event.getProjectionMatrix()).mul(event.getModelViewMatrix());
        float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        boolean depth=GL11.glIsEnabled(GL11.GL_DEPTH_TEST),mask=GL11.glGetBoolean(GL11.GL_DEPTH_WRITEMASK);
        boolean blend=GL11.glIsEnabled(GL11.GL_BLEND),cull=GL11.glIsEnabled(GL11.GL_CULL_FACE);
        var oldShader=RenderSystem.getShader();
        int read=GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        int[] viewport=new int[4];
        GL11.glGetIntegerv(GL11.GL_VIEWPORT,viewport);
        int count=0;
        try {
            for (var a:active.values()) {
                var p=a.haze;
                if (!(bodies.getSubLevel(p.anchor().bodyId()) instanceof ClientSubLevel body) || body.isRemoved()
                        || world.getBlockState(p.anchor().position(body)).isAir()) continue;
                var pose=body.renderPose(partial);
                var local=p.localPoint(body);
                var base=pose.transformPosition(local);
                var origin=base.subtract(camera.getPosition());
                double distance=origin.length();
                if (!Double.isFinite(distance) || distance>=p.range()) continue;
                var axis=pose.transformPosition(local.add(1,0,0)).subtract(base);
                if (axis.horizontalDistanceSqr()<1e-8) axis=pose.transformPosition(local.add(0,0,1)).subtract(base).yRot((float)Math.PI/2);
                // Horizontal footprint follows the body heading, but hot air always rises.
                var clip=new Matrix4f(matrix).translate((float)origin.x,(float)origin.y+p.height()*.5f,(float)origin.z)
                        .rotateY((float)Math.atan2(-axis.z,axis.x)).scale(p.width(),p.height(),p.depth());
                if (!clip.testAab(-.5f,-.5f,-.5f,.5f,.5f,.5f)) continue;
                float left=1,right=-1,bottom=1,top=-1;
                var corner=new org.joml.Vector4f();
                for(int k=0;k<8;k++) {
                    clip.transform(corner.set((k&1)-.5f,((k>>1)&1)-.5f,((k>>2)&1)-.5f,1));
                    if(corner.w<=0) { left=bottom=-1; right=top=1; break; }
                    float x=corner.x/corner.w,y=corner.y/corner.w;
                    left=Math.min(left,x); right=Math.max(right,x);
                    bottom=Math.min(bottom,y); top=Math.max(top,y);
                }
                if (count++==0) {
                    if (copy==null || copy.width!=target.width || copy.height!=target.height) {
                        release();
                        copy=new TextureTarget(target.width,target.height,false,Minecraft.ON_OSX);
                        copy.setFilterMode(GL11.GL_LINEAR);
                    }
                    GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,target.frameBufferId);
                    GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER,copy.frameBufferId);
                    GlStateManager._glBlitFrameBuffer(0,0,target.width,target.height,0,0,target.width,target.height,GL11.GL_COLOR_BUFFER_BIT,GL11.GL_NEAREST);
                    target.bindWrite(true);
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(false);
                    RenderSystem.disableCull();
                    RenderSystem.disableBlend();
                    RenderSystem.setShader(()->shader);
                    shader.setSampler("Scene",copy.getColorTextureId());
                    shader.safeGetUniform("ViewportSize").set((float)target.width,(float)target.height);
                }
                float power=p.strength()*scale*(float)Math.min(1,4*(1-distance/p.range()));
                float phase=(float)((((double)world.getGameTime()+partial)*.05*p.speed()+p.id().hashCode()*.00001)%(Math.PI*20));
                shader.safeGetUniform("Flow").set(phase,power);
                shader.safeGetUniform("Clip").set(clip);
                shader.safeGetUniform("InverseClip").set(clip.invert());
                var b=Tesselator.getInstance().begin(VertexFormat.Mode.QUADS,DefaultVertexFormat.POSITION_TEX);
                vertex(b,left,bottom);
                vertex(b,right,bottom);
                vertex(b,right,top);
                vertex(b,left,top);
                BufferUploader.drawWithShader(b.buildOrThrow());
                renderedSheets++;
                if (count>=32) break;
            }
        } catch (RuntimeException error) {
            shader=null;
            LOG.warn("Heat haze disabled until the next resource reload",error);
        } finally {
            if (count>0) {
                GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER,read);
                target.bindWrite(false);
                RenderSystem.viewport(viewport[0],viewport[1],viewport[2],viewport[3]);
                if (!depth) RenderSystem.disableDepthTest();
                RenderSystem.depthMask(mask);
                if (blend) RenderSystem.enableBlend();
                if (cull) RenderSystem.enableCull();
                RenderSystem.setShader(()->oldShader);
            }
        }
    }

    private static void vertex(BufferBuilder b,float x,float y) {
        b.addVertex(x,y,0).setUv(x,y);
    }
}
