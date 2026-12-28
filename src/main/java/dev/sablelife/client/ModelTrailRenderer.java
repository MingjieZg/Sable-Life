package dev.sablelife.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.VertexBuffer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.vanilla.VanillaChunkedSubLevelRenderData;
import dev.sablelife.module.*;
import java.util.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.*;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;

/** Only pose samples are retained. Section buffers belong to Sable and may be replaced at any time. */
final class ModelTrailRenderer {
    private record Pose(Vec3 origin, Matrix4f basis) {}
    private static final Map<UUID,Map<UUID,PoseTrail<Pose>>> trails=new HashMap<>();
    private static final List<RenderType> layers=List.of(RenderType.solid(),RenderType.cutout(),RenderType.cutoutMipped());
    static int draws,parts;
    private static boolean unavailable;
    static void begin(){draws=parts=0;}
    static void clear(){trails.clear(); unavailable=false;}
    static void retain(Set<UUID> active){trails.keySet().retainAll(active);}
    static void add(ModelTrail packet){
        var map=new LinkedHashMap<UUID,PoseTrail<Pose>>();
        for(var id:packet.bodies())map.put(id,new PoseTrail<>());
        trails.put(packet.effect().id(),map);
    }
    private static Pose pose(ClientSubLevel body,float partial){
        var p=body.renderPose(partial);
        var center=Vec3.atLowerCornerOf(body.getPlot().getCenterBlock());
        var origin=p.transformPosition(center);
        var mat=new Matrix4f();
        for(int i=0;i<3;i++){
            var axis=p.transformPosition(center.add(i==0?1:0,i==1?1:0,i==2?1:0)).subtract(origin);
            mat.setColumn(i,new org.joml.Vector4f((float)axis.x,(float)axis.y,(float)axis.z,0));
        }
        return new Pose(origin,mat);
    }
    private static double displacement(Pose a,Pose b){
        // A turn of ~15 degrees/s also counts, even when the pivot is stationary.
        double turn=a.basis.getUnnormalizedRotation(new org.joml.Quaternionf())
                .difference(b.basis.getUnnormalizedRotation(new org.joml.Quaternionf())).angle();
        return Math.max(a.origin.distanceTo(b.origin),Math.min(turn,Math.TAU-turn)/Math.toRadians(15));
    }
    static boolean draw(PatternVisual effect,RenderLevelStageEvent event,double age,float partial){
        var history=trails.get(effect.id());
        if(history==null||unavailable||ShaderParticleCompat.active())return false;
        var container=SubLevelContainer.getContainer(Minecraft.getInstance().level);
        if(container==null)return false;
        var camera=event.getCamera().getPosition();
        int rgb=effect.rgb();
        double interval=2./effect.speed();
        boolean supported=false;
        float[] prev=RenderSystem.getShaderColor().clone();
        try{
            RenderSystem.enableBlend();RenderSystem.defaultBlendFunc();
            RenderSystem.enableDepthTest();RenderSystem.depthMask(false);
            RenderSystem.enableCull();
            var shader=GameRenderer.getPositionShader();
            if(shader==null)return false;
            for(var entry:history.entrySet()){
                if(!(container.getSubLevel(entry.getKey()) instanceof ClientSubLevel body)||body.isRemoved()
                        ||!(body.getRenderData() instanceof VanillaChunkedSubLevelRenderData data))continue;
                supported=true;
                var center=body.getPlot().getCenterBlock();
                var current=pose(body,partial);
                if(!entry.getValue().moving(age,current,ModelTrailRenderer::displacement))continue;
                var sections=data.allRenderSections();
                int copies=sections.size()>192?1:sections.size()>48?2:4;
                int before=draws;
                for(var sample:entry.getValue().sample(age,interval,current)){
                    var saved=sample.pose();
                    if(saved.origin.distanceToSqr(current.origin)<.0001&&saved.basis.equals(current.basis,.001f))continue;
                    float opacity=(float)(.38*(1-(age-sample.time())/(interval*5))*Math.min(1,(effect.duration()-age)/4));
                    if(opacity<=.01 || copies--<=0)break;
                    RenderSystem.setShaderColor((rgb>>16&255)/255f,(rgb>>8&255)/255f,(rgb&255)/255f,opacity);
                    var shift=saved.origin.subtract(camera);
                    var base=new Matrix4f(event.getModelViewMatrix()).translate((float)shift.x,(float)shift.y,(float)shift.z).mul(saved.basis);
                    var frustum=new org.joml.FrustumIntersection(new Matrix4f(event.getProjectionMatrix()).mul(base));
                    var matrix=new Matrix4f();
                    for(var section:sections){
                        if(section==null)continue;
                        var pos=section.getOrigin();
                        int x=pos.getX()-center.getX(),y=pos.getY()-center.getY(),z=pos.getZ()-center.getZ();
                        // Test the historical pose, including one block of model overhang.
                        if(!frustum.testAab(x-1,y-1,z-1,x+17,y+17,z+17))continue;
                        matrix.set(base).translate(x,y,z);
                        for(var layer:layers){
                            if(section.getCompiled().isEmpty(layer))continue;
                            if(draws>=2048)return true;
                            var buffer=section.getBuffer(layer);
                            buffer.bind();
                            buffer.drawWithShader(matrix,event.getProjectionMatrix(),shader);
                            draws++;
                        }
                    }
                }
                if(draws>before)parts++;
            }
            return supported;
        }catch(RuntimeException|LinkageError error){
            unavailable=true;
            com.mojang.logging.LogUtils.getLogger().warn("Model trail unavailable, using marker outline",error);
            return false;
        }finally{
            VertexBuffer.unbind();RenderSystem.depthMask(true);RenderSystem.disableBlend();
            RenderSystem.setShaderColor(prev[0],prev[1],prev[2],prev[3]);
        }
    }
}
