package dev.sablelife.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.sablelife.module.SpriteVisual;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

import java.util.LinkedHashMap;
import java.util.UUID;

final class SpriteVisualClient {
    private record Active(SpriteVisual sprite, float height, long born, long expires) {}
    private static final LinkedHashMap<UUID,Active> active = new LinkedHashMap<>();
    private static final int LIMIT=256;

    static void receive(ClientLevel world, SpriteVisual packet, float height) {
        if (!(height >= .05F && height <= 8F)) return;
        if (world==null || !packet.valid() || !world.dimension().location().equals(packet.dimension())) return;
        if (packet.phase()==SpriteVisual.Phase.CLOSE) { active.remove(packet.id()); return; }
        long now=world.getGameTime();
        var last=active.get(packet.id());
        boolean preview=packet.phase()==SpriteVisual.Phase.PREVIEW;
        long born=!preview && last!=null && last.sprite.equals(packet) ? last.born : now;
        if (last==null && active.size()>=LIMIT) return;
        active.put(packet.id(),new Active(packet,height,born,now+(preview ? SpriteVisual.PREVIEW_TICKS : SpriteVisual.LEASE)));
    }

    static void tick(long now) { active.values().removeIf(effect -> now>=effect.expires); }
    static boolean empty() { return active.isEmpty(); }
    static void clear() { active.clear(); SpriteTextures.clear(); }

    static void render(RenderLevelStageEvent event, ClientLevel level, float partial, MultiBufferSource buffers) {
        if (active.isEmpty()) return;
        var container=SubLevelContainer.getContainer(level);
        if (container==null) return;
        var camera=event.getCamera();
        var matrix=event.getPoseStack().last().pose();
        boolean shaders=ShaderParticleCompat.active();
        for (var it=active.values().iterator();it.hasNext();) {
            var entry=it.next();
            var p=entry.sprite;
            var mark=p.anchor();
            try {
                var sub=container.getSubLevel(mark.bodyId());
                if (!(sub instanceof ClientSubLevel body) || body.isRemoved()) continue;
                if (level.getBlockState(mark.position(body)).isAir()) continue;
                var pose=body.renderPose(partial);
                var local=p.localPoint(body);
                var center=pose.transformPosition(local);
                var origin=center.subtract(camera.getPosition());
                if (!Double.isFinite(origin.lengthSqr()) || origin.lengthSqr()>p.range()*p.range() || p.opacity()==0) continue;
                var sheet=SpriteTextures.resolve(p.texture());
                if (sheet==null) continue;
                Vec3 right,up;
                if (p.billboard()) {
                    right=new Vec3(camera.getLeftVector()).scale(-1);
                    up=new Vec3(camera.getUpVector());
                } else {
                    var n=Vec3.atLowerCornerOf(mark.face().getNormal());
                    var x=(Math.abs(n.y)>.9 ? new Vec3(0,0,1) : new Vec3(0,1,0)).cross(n);
                    right=pose.transformPosition(local.add(x)).subtract(center);
                    up=pose.transformPosition(local.add(n.cross(x))).subtract(center);
                }
                double angle=Math.toRadians(p.roll()), a=Math.cos(angle), b=Math.sin(angle);
                var x=right.scale(a).add(up.scale(b)).scale(p.size()*.5);
                var y=up.scale(a).subtract(right.scale(b)).scale(entry.height*.5);
                int frame=p.period()==0 ? 0 : (int)(Math.max(0,level.getGameTime()-entry.born)/p.period()%sheet.frames());
                float v0=(float)frame/sheet.frames(),v1=(float)(frame+1)/sheet.frames();
                int light=p.bright() ? LightTexture.FULL_BRIGHT : LevelRenderer.getLightColor(level,BlockPos.containing(center));
                int color=(Math.round(255*p.opacity())<<24)|p.color();
                var out=buffers.getBuffer(shaders ? sheet.shader() : sheet.normal());
                vertex(out,matrix,origin.subtract(x).add(y),0,v0,color,light);
                vertex(out,matrix,origin.subtract(x).subtract(y),0,v1,color,light);
                vertex(out,matrix,origin.add(x).subtract(y),1,v1,color,light);
                vertex(out,matrix,origin.add(x).add(y),1,v0,color,light);
            } catch (RuntimeException error) {
                it.remove();
                com.mojang.logging.LogUtils.getLogger().warn("Unable to draw attached sprite {}",p.texture(),error);
            }
        }
    }

    private static void vertex(VertexConsumer out, Matrix4f matrix, Vec3 p, float u, float v, int color, int light) {
        out.addVertex(matrix,(float)p.x,(float)p.y,(float)p.z).setColor(color).setUv(u,v).setLight(light);
    }

    private SpriteVisualClient() {}
}
