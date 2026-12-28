package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.sablelife.module.ModuleParticles;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.particle.*;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.resources.ResourceLocation;
import java.util.Map;
import java.util.Set;

/** A single private particle. Never enqueue it in ParticleEngine or tick arbitrary mod providers. */
final class ParticleSample {
    private static final Set<String> SIMPLE = Set.of("flame","soul_fire_flame","small_flame",
            "smoke","large_smoke","heart","angry_villager","happy_villager","effect","instant_effect",
            "entity_effect","dust","crit","enchanted_hit","poof","explosion","portal","reverse_portal",
            "end_rod","totem_of_undying","witch","enchant","note","damage_indicator");
    private static final class View extends Camera {
        void at(double y) { setPosition(0,y,0); }
    }
    private final View camera = new View();
    private final QuadSink sink = new QuadSink();
    private ModuleParticles.Entry entry;
    private Particle particle;
    private ParticleProvider<?> factory;
    private SpriteSet sprites;
    private int revision, age;
    private boolean failed;
    private float scale;

    // Optional access to the already stitched atlas. A missing hook only disables the preview.
    private static Object lookup(ParticleEngine engine,String field,ResourceLocation id) throws ReflectiveOperationException {
        var member=ParticleEngine.class.getDeclaredField(field);
        if(!member.trySetAccessible()) return null;
        return ((Map<?,?>)member.get(engine)).get(id);
    }

    static SpriteSet spriteSet(ResourceLocation id) throws ReflectiveOperationException {
        return lookup(Minecraft.getInstance().particleEngine,"spriteSets",id) instanceof SpriteSet set ? set : null;
    }

    void show(ModuleParticles.Entry next) {
        if(next.equals(entry) && revision==SpriteTextures.generation()) return;
        entry=next;
        revision=SpriteTextures.generation();
        particle=null;
        factory=null;
        sprites=null;
        failed=false;
        age=0;
        try {
            var mc=Minecraft.getInstance();
            var id=ResourceLocation.parse(next.id());
            sprites=spriteSet(id);
            boolean bundled=ModuleParticles.BUNDLED.contains(next.id());
            if(mc.level==null || !(bundled || id.getNamespace().equals("minecraft") && SIMPLE.contains(id.getPath()))) return;
            var registered=lookup(mc.particleEngine,"providers",id);
            if(!(registered instanceof ParticleProvider<?> provider)) return;
            String name=provider.getClass().getName();
            if(bundled ? !name.startsWith(BundledParticles.class.getName()+"$") : !name.startsWith("net.minecraft.client.particle.")) return;
            factory=provider;
            create();
        } catch(ReflectiveOperationException | RuntimeException | LinkageError error) { fallback(error); }
    }

    @SuppressWarnings("unchecked")
    private void create() {
        var mc=Minecraft.getInstance();
        int y=mc.level.getMaxBuildHeight()+32;
        camera.at(y);
        var options=ModuleParticles.options(entry);
        if(options==null) return;
        // Above build height so collisions with the player's surroundings cannot affect this sample.
        var p=((ParticleProvider<ParticleOptions>)factory).createParticle(options,mc.level,0,y,0,0,0,0);
        if(!(p instanceof TextureSheetParticle)) return;
        ParticleVisualClient.color(p,entry);
        if(entry.ticks()>0) p.setLifetime(entry.ticks());
        p.scale(entry.size());
        scale=ModuleParticles.BUNDLED.contains(entry.id()) ? .50f : 1.25f;
        age=0;
        particle=p;
    }

    void tick() {
        if(entry==null || failed) return;
        age++;
        if(revision!=SpriteTextures.generation()) {show(entry);return;}
        if(particle==null) return;
        try {
            if(age<particle.getLifetime()) particle.tick();
            if(age>=particle.getLifetime() || !particle.isAlive()) {
                particle=null;
                create();
            }
        } catch(RuntimeException | LinkageError error) {fallback(error);}
    }

    private void fallback(Throwable error) {
        particle=null;
        failed=true;
        com.mojang.logging.LogUtils.getLogger().warn("Particle preview unavailable for {}",entry.id(),error);
    }

    boolean live() {return particle!=null;}
    boolean available() {return live() || sprites!=null;}
    void clear() {entry=null;particle=null;sprites=null;factory=null;}

    void draw(GuiGraphics g,int x,int y,int size,float partial) {
        if(!available() || revision!=SpriteTextures.generation()) return;
        g.flush();
        g.enableScissor(x,y,x+size,y+size);
        try {
            if(particle!=null) {
                sink.reset();
                particle.render(sink,camera,Math.max(.1f,partial));
                sink.draw(g,x,y,size,scale);
            } else {
                int duration=entry.ticks()>0 ? entry.ticks():24;
                var sprite=sprites.get(age%duration,duration);
                int edge=Math.clamp(Math.round(size*.55f*entry.size()),2,size);
                int offset=(size-edge)/2;
                int rgb=entry.color()<0 ? ModuleParticles.defaultColor(entry.id()) : entry.color();
                g.blit(x+offset,y+offset,0,edge,edge,sprite,((rgb>>16)&255)/255f,((rgb>>8)&255)/255f,(rgb&255)/255f,1);
            }
        } catch(RuntimeException | LinkageError error) {
            if(particle==null) sprites=null;
            fallback(error);
        } finally {
            try {g.flush();} finally {g.disableScissor();}
        }
    }

    /** Convert particle atlas vertices into full-bright GUI quads, ignoring scene depth. */
    private static final class QuadSink implements VertexConsumer {
        // Reuse one bounded local buffer so the full shape can be fitted before touching the GUI batch.
        private static final int LIMIT=2048;
        private final float[] xs=new float[LIMIT],ys=new float[LIMIT],us=new float[LIMIT],vs=new float[LIMIT];
        private final int[] colors=new int[LIMIT];
        private int n;
        private float left,right,top,bottom;

        void reset() {n=-1;}
        public VertexConsumer addVertex(float x,float y,float z) {
            if(++n>=LIMIT || !Float.isFinite(x) || !Float.isFinite(y)) throw new IllegalArgumentException("Particle geometry");
            xs[n]=x;
            ys[n]=-y;
            left=n==0?x:Math.min(left,x);
            right=n==0?x:Math.max(right,x);
            top=n==0?-y:Math.min(top,-y);
            bottom=n==0?-y:Math.max(bottom,-y);
            return this;
        }
        public VertexConsumer setColor(int r,int g,int b,int a){colors[n]=a<<24|r<<16|g<<8|b;return this;}
        public VertexConsumer setUv(float u,float v){us[n]=u;vs[n]=v;return this;}
        public VertexConsumer setUv1(int u,int v){return this;}
        public VertexConsumer setUv2(int u,int v){return this;}
        public VertexConsumer setNormal(float x,float y,float z){return this;}

        void draw(GuiGraphics g,int x,int y,int size,float scale) {
            if(n<0 || (n+1)%4!=0) return;
            float span=Math.max(right-left,bottom-top);
            float factor=Math.min(scale*size,size*.86f/Math.max(.01f,span));
            // Keep some travel visible, but follow fast particles before they leave the preview.
            float cx=x+size*.5f,cy=y+size*.55f;
            float pad=size*.04f;
            cx=Math.clamp(cx,x+pad-left*factor,x+size-pad-right*factor);
            cy=Math.clamp(cy,y+pad-top*factor,y+size-pad-bottom*factor);
            var out=g.bufferSource().getBuffer(RenderType.text(TextureAtlas.LOCATION_PARTICLES));
            for(int i=0;i<=n;i++) {
                out.addVertex(cx+xs[i]*factor,cy+ys[i]*factor,0).setColor(colors[i]).setUv(us[i],vs[i]).setLight(0xF000F0);
            }
        }
    }
}
