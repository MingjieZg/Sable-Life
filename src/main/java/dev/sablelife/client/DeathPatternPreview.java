package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.sablelife.SableLife;
import dev.sablelife.heart.DeathPresentation;
import dev.sablelife.module.ModuleParticles;
import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix4f;

import java.util.List;
import java.util.Random;

/** Sample the particle atlas directly. No world particles, provider ticks or per-sprite draw calls. */
final class DeathPatternPreview implements VisualEffectPickerScreen.Preview {
    private static final int BUDGET=512;
    private final ItemStack core;
    private final boolean removal;
    private final int count;
    private final double spread, effectRadius, offset;
    private final List<ModuleParticles.Entry> entries;
    private final SpriteSet[] sprites;
    private final int cycle;
    private int generation=-1, last=-1;
    private boolean missing;
    private long start;
    private record Point(Vec3 position,Vec3 velocity) {}
    private Point[][] points;

    DeathPatternPreview(boolean removal,boolean survival,CompoundTag data) {
        this.removal=removal;
        core=(survival?SableLife.SURVIVAL_LIFE_CORE_ITEM:SableLife.HEART_ITEM).get().getDefaultInstance();
        String prefix=removal?"vanish":"death";
        count=Math.clamp(data.getInt(prefix+"Count"),0,256);
        spread=data.getDouble(prefix+"Spread");
        double radius=data.getDouble("deathEffectRadius");
        effectRadius=removal?0:radius>0?radius:Math.sqrt(3)/2;
        offset=removal?0:data.getDouble(DeathPresentation.OFFSET_Y);
        var rows=data.getList(prefix+"Entries",10);
        var ids=rows.stream().limit(ModuleParticles.LIMIT).map(row->((CompoundTag)row).getString("Id")).toList();
        entries=ModuleParticles.loadEntries(rows,ids);
        sprites=new SpriteSet[entries.size()];
        cycle=entries.stream().mapToInt(DeathPatternPreview::life).max().orElse(30)*50+700;
    }

    int types() { return entries.size(); }

    private static int life(ModuleParticles.Entry e) {
        if (e.ticks()>0) return e.ticks();
        return switch(e.id()) {
            case "minecraft:flash" -> 4;
            case "minecraft:firework" -> 54;
            case "minecraft:poof","minecraft:smoke" -> 16;
            default -> 24;
        };
    }

    private void prepare(int pattern) {
        points=new Point[types()][];
        var random=new Random(42);
        boolean scatter=pattern==0||pattern==5;
        for (int j=0;j<types();j++) {
            boolean flash=scatter && entries.get(j).id().equals("minecraft:flash");
            int n=Math.min(count,flash?1:BUDGET/types());
            points[j]=new Point[n];
            for (int i=0;i<n;i++) {
                // Interleave layers along the same contour instead of hiding smaller sprites.
                int slot=i*types()+j;
                int slots=n*types();
                Vec3 pos, velocity=Vec3.ZERO;
                if (flash) pos=Vec3.ZERO;
                else if (scatter) {
                    pos=DeathPresentation.patternOffset(1,slot,slots).scale(effectRadius)
                            .add(gaussian(random).scale(spread*(pattern==0?.1875:1)));
                    velocity=gaussian(random).scale(pattern==0?.35:.04);
                } else {
                    pos=DeathPresentation.patternOffset(pattern,slot,slots).scale(effectRadius>0?effectRadius:spread);
                }
                points[j][i]=new Point(pos,velocity);
            }
        }
    }

    private static Vec3 gaussian(Random random) {
        return new Vec3(random.nextGaussian(),random.nextGaussian(),random.nextGaussian());
    }

    private void refreshSprites() {
        generation=SpriteTextures.generation();
        missing=false;
        for(int i=0;i<types();i++) {
            sprites[i]=null;
            try {
                sprites[i]=ParticleSample.spriteSet(ResourceLocation.parse(entries.get(i).id()));
                missing |= sprites[i]==null;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError error) {
                missing=true;
                com.mojang.logging.LogUtils.getLogger().warn("Cannot preview particle {}",entries.get(i).id(),error);
            }
        }
    }

    @Override
    public void render(GuiGraphics g,Font font,int pattern,Component name,int x,int y,int width,int height) {
        long now=Util.getMillis();
        if (pattern!=last) {
            last=pattern;
            start=now;
            prepare(pattern);
        }
        if (generation!=SpriteTextures.generation()) refreshSprites();
        double age=((now-start)%cycle-350)/50.;
        int cx=x+width/2,cy=y+height/2;
        double radius=Math.min(height*.39,width*.19);
        double extent=pattern==0||pattern==5?effectRadius+spread*(pattern==0?.32:1.8)+(pattern==0?3:.4)
                :effectRadius>0?effectRadius:spread;
        double scale=radius/Math.max(1.6,extent+Math.abs(offset));
        g.fill(x,y,x+width,y+height,0xff131621);
        g.enableScissor(x,y,x+width,y+height);
        try {
            if (!removal || age<0) {
                g.pose().pushPose();
                try {
                    float coreScale=(float)Math.max(.65,scale/16);
                    g.pose().translate(cx,cy,0);
                    g.pose().scale(coreScale,coreScale,1);
                    g.renderItem(core,-8,-8);
                } finally { g.pose().popPose(); }
            }
            if (age>=0 && count>0 && types()>0) {
                burst(g,age,cx,cy-offset*scale,scale);
            }
            g.drawString(font,name,x+5,y+5,0xffd9c4ed,false);
            if (count==0 || entries.isEmpty() || missing) {
                var message=Component.translatable(count==0 || entries.isEmpty()
                        ?"core.sablelife.pattern_empty":"core.sablelife.pattern_missing");
                g.drawString(font,message,x+5,y+height-font.lineHeight-3,0xffecc58d,false);
            }
        } finally { g.disableScissor(); }
    }

    private void burst(GuiGraphics g,double age,int cx,double cy,double scale) {
        var pose=g.pose().last().pose();
        var out=g.bufferSource().getBuffer(RenderType.text(TextureAtlas.LOCATION_PARTICLES));
        double travel=6*(1-Math.exp(-age/6));
        for(int j=0;j<types();j++) {
            var entry=entries.get(j);
            int life=life(entry);
            if (age>=life) continue;
            var set=sprites[j];
            if(set==null) continue;
            try {
                var sprite=set.get((int)age,life);
                int rgb=entry.color()<0?ModuleParticles.defaultColor(entry.id()):entry.color();
                int color=((int)(255*Math.min(1,(life-age)/Math.min(6,life*.25)))<<24)|rgb;
                float size=(float)(Math.max(1.4,scale*.095)*entry.size());
                if(entry.id().equals("minecraft:flash")) size*=6;
                for(var point:points[j]) {
                    var p=point.position();
                    var v=point.velocity();
                    float x=(float)(cx+(p.x+v.x*travel)*scale);
                    float y=(float)(cy-(p.y+v.y*travel-.29*(p.z+v.z*travel))*scale);
                    vertex(out,pose,x-size,y-size,sprite.getU0(),sprite.getV0(),color);
                    vertex(out,pose,x-size,y+size,sprite.getU0(),sprite.getV1(),color);
                    vertex(out,pose,x+size,y+size,sprite.getU1(),sprite.getV1(),color);
                    vertex(out,pose,x+size,y-size,sprite.getU1(),sprite.getV0(),color);
                }
            } catch (RuntimeException | LinkageError error) {
                sprites[j]=null;
                missing=true;
                com.mojang.logging.LogUtils.getLogger().warn("Invalid preview sprite for {}",entry.id(),error);
            }
        }
        g.flush();
    }

    private static void vertex(VertexConsumer out,Matrix4f pose,float x,float y,float u,float v,int color) {
        out.addVertex(pose,x,y,330).setColor(color).setUv(u,v).setLight(0xF000F0);
    }
}
