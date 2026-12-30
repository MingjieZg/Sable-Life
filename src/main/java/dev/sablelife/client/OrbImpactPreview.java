package dev.sablelife.client;

import dev.sablelife.module.ImpactVisual;
import dev.sablelife.module.OrbBurst;
import dev.sablelife.module.OrbParticleBurst;
import dev.sablelife.module.ParticleTravelPacket;
import dev.sablelife.module.VirtualModule;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.world.phys.Vec3;
import java.util.List;

/** Shared impact playback for the style picker and the full flight preview. */
final class OrbImpactPreview {
    private final VirtualModule module;
    private final ImpactVisual impact;
    private final int impactTicks;
    private final List<ParticleTravelPacket> burstPaths=new java.util.ArrayList<>();
    private final java.util.Map<String, net.minecraft.client.particle.SpriteSet> sprites=new java.util.HashMap<>();
    private net.minecraft.client.particle.SpriteSet impactSprite(String id) {
        if(!sprites.containsKey(id)) {
            try {
                sprites.put(id,ParticleSample.spriteSet(net.minecraft.resources.ResourceLocation.parse(id)));
            } catch(ReflectiveOperationException | RuntimeException ex) {
                sprites.put(id,null);
                com.mojang.logging.LogUtils.getLogger().warn("Cannot preview impact particle {}",id,ex);
            }
        }
        return sprites.get(id);
    }
    OrbImpactPreview(VirtualModule module) {
        this.module=module;
        impact=ImpactVisual.of(this.module,this.module.value("blastRadius"));
        // Keep long-lived particle samples within the five-second preview window.
        if(OrbParticleBurst.selected(module)) {
            new OrbParticleBurst(Vec3.ZERO,OrbParticleBurst.radiusOf(module),(int)module.value("blastDuration"),
                    (int)module.value("blastParticleCount"),impact.particles()).forEachPath(burstPaths::add);
        }
        impactTicks=OrbParticleBurst.selected(module)
                ? burstPaths.stream().mapToInt(path->Math.min(101,path.life())).max().orElse(0)
                : impact.particles().stream().limit(impact.count())
                .mapToInt(p->p.ticks()>0 ? Math.min(100,p.ticks()) : 16).max().orElse(0);
    }

    int cycleTicks() {
        int life=module.value("blastStyle")==0 ? 0 : (int)module.value("blastDuration");
        return Math.max(impactTicks,life)+4;
    }

    void draw(GuiGraphics g,float elapsed,boolean reflected,float x,float y,float available) {
        var fx=OrbBurst.of(module,Vec3.ZERO,reflected);
        float unit=available/Math.max(6,OrbParticleBurst.selected(module)?fx.radius():Math.max(fx.valid()?fx.radius():0,impact.particles().isEmpty()?0:(float)impact.radius()));
        try {
            g.flush();
            if(fx.valid() && elapsed<fx.ticks()) {
                var matrix=new org.joml.Matrix4f(g.pose().last().pose()).translate(x,y,120).scale(fx.radius()*unit);
                var buffers=Minecraft.getInstance().renderBuffers().bufferSource();
                OrbBurstClient.draw(buffers.getBuffer(RadiantOrb.BURST),matrix,fx,elapsed/fx.ticks(),false);
                buffers.endBatch(RadiantOrb.BURST);
            }
            if(elapsed>=impactTicks) return;
            int count=burstPaths.isEmpty()?impact.count():burstPaths.size();
            for(int i=0;i<count;i++) {
                var path=burstPaths.isEmpty()?null:burstPaths.get(i);
                var particle=impact.particles().get(i%impact.particles().size());
                int life=path!=null ? path.life() : particle.ticks()>0 ? particle.ticks() : 16;
                if(elapsed>=life)continue;
                var set=impactSprite(particle.id());
                if(set==null)continue;
                var sprite=set.get((int)elapsed,life);
                var p=path==null ? impact.position(Vec3.ZERO,i)
                        : path.from().lerp(path.to(),Math.min(1,elapsed/path.ticks()));
                float px=x+(float)p.x*unit,py=y+(float)(path==null?p.z*.44:-p.y)*unit;
                // Keep individual sprites legible even with a full shell of 96 particles.
                double halfSize=path==null ? Math.max(2,unit*.6) : Math.max(1,unit*.12);
                float size=(float)(Math.min(available*.24,halfSize)*particle.size());
                int color=particle.color()<0 ? dev.sablelife.module.ModuleParticles.defaultColor(particle.id()) : particle.color();
                int alpha=(int)(255*(1-elapsed/life));
                g.setColor((color>>16&255)/255f,(color>>8&255)/255f,(color&255)/255f,alpha/255f);
                g.blit((int)(px-size),(int)(py-size),320,Math.max(1,(int)(size*2)),Math.max(1,(int)(size*2)),sprite);
            }
        } finally {
            g.setColor(1,1,1,1);
        }
    }

}
