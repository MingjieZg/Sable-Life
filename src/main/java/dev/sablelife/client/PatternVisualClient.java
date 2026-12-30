package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.module.*;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;
import java.util.*;

@EventBusSubscriber(modid=SableLife.MOD_ID,value=Dist.CLIENT)
public final class PatternVisualClient {
    public record Birth(PatternVisual packet,long born,SphericalShieldGeometry sphere){
        public Birth(PatternVisual packet,long born){this(packet,born,null);}
    }
    private static final Map<UUID,PoseTrail<Frame>> trails=new HashMap<>();
    private record Frame(Vec3 point, Vec3 normal, Vec3 up) {}
    private static final class Shield {
        final DeployableShieldAnimation animation;
        Frame lastFrame;
        private DeployableShieldGeometry geometry;
        private float geometrySize;
        private ShieldGrid grid;
        private SphericalShield sphere;
        private SphericalShieldGeometry shell;

        void layout(ShieldGrid next,SphericalShield shape) {
            if (!Objects.equals(sphere,shape)) {
                sphere=shape;
                shell=null;
                geometry=null;
            }
            if (!java.util.Objects.equals(grid, next)) {
                grid = next;
                geometry = null;
            }
        }

        Shield(ShieldVisualPacket packet, double now) {
            animation = new DeployableShieldAnimation(packet, now);
        }

        List<PatternGeometry.Stroke> strokes(double now) {
            float size = animation.visual().size();
            if (sphere!=null) {
                if(shell==null || size!=geometrySize){
                    shell=new SphericalShieldGeometry(size,sphere);
                    geometrySize=size;
                }
                return shell.strokes(animation.openness(now));
            }
            if (geometry == null || size != geometrySize) {
                geometry = grid == null ? new DeployableShieldGeometry(size) : new DeployableShieldGeometry(grid);
                geometrySize = size;
            }
            return geometry.strokes(animation.openness(now));
        }
    }

    private static final Map<UUID,Birth> effects=new LinkedHashMap<>();
    private static final Map<UUID,Shield> shields = new LinkedHashMap<>();
    private static ClientLevel world;

    private static ClientLevel currentWorld() {
        var level = Minecraft.getInstance().level;
        if (level != world) {
            SpriteVisualClient.clear();
            effects.clear();trails.clear();ModelTrailRenderer.clear();
            shields.clear();
            world = level;
        }
        return level;
    }

    public static void receiveSprite(SpriteVisual packet) {
        receiveSprite(packet,packet.size());
    }

    public static void receiveSprite(SpriteVisual packet, float height) {
        SpriteVisualClient.receive(currentWorld(),packet,height);
    }
    public static void receiveTrail(ModelTrail trail){
        receive(trail.effect());
        if(effects.containsKey(trail.effect().id())) ModelTrailRenderer.add(trail);
    }
    public static void receive(PatternVisual packet){ receive(packet,null); }
    public static void receive(PatternVisual packet,SphericalShield sphere){
        if(sphere!=null && packet.pattern()!=SphericalShield.PATTERN-2)return;
        var level=currentWorld();
        if(level==null||!packet.valid()||packet.pattern()==ShieldVisualPacket.GEOMETRY_PATTERN
                ||!level.dimension().location().equals(packet.dimension()))return;
        effects.put(packet.id(),new Birth(packet,level.getGameTime(),
                packet.pattern()==SphericalShield.PATTERN-2?new SphericalShieldGeometry(packet.size(),sphere):null));
        while(effects.size()>PatternVisual.MAX_EFFECTS)effects.remove(effects.keySet().iterator().next());
    }

    public static void receiveShield(ShieldVisualPacket packet) {
        receiveShield(packet, null);
    }

    public static void receiveShield(ShieldVisualPacket packet, ShieldGrid grid) {
        if(packet.valid())updateShield(packet,grid,null);
    }

    public static void receiveSphere(SphericalShield.State state) {
        var visual=state.sphere().visual();
        if(!visual.valid() || visual.pattern()!=SphericalShield.PATTERN-2)return;
        updateShield(new ShieldVisualPacket(visual,state.phase()),null,state.sphere().shape());
    }

    private static void updateShield(ShieldVisualPacket packet,ShieldGrid grid,SphericalShield sphere) {
        var level = currentWorld();
        if (level == null || !level.dimension().location().equals(packet.visual().dimension())) return;
        double now = level.getGameTime() + Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
        var id = packet.visual().id();
        var shield = shields.get(id);
        if (shield != null && shield.animation.advance(now)) {
            shields.remove(id);
            shield = null;
        }
        if (shield != null) {
            if (packet.phase() != ShieldVisualPacket.Phase.CLOSE) shield.layout(grid,sphere);
            shield.animation.update(packet, now);
        } else if (packet.phase() != ShieldVisualPacket.Phase.CLOSE && shields.size() < PatternVisual.MAX_EFFECTS) {
            shield = new Shield(packet, now);
            shield.layout(grid,sphere);
            shields.put(id, shield);
        }
    }

    public static void clear(){SpriteVisualClient.clear();effects.clear();trails.clear();ModelTrailRenderer.clear();shields.clear();world=null;PatternVisualRenderer.release();}
    @SubscribeEvent public static void tick(ClientTickEvent.Post event){
        var level=Minecraft.getInstance().level;
        if(level==null||level!=world){if(world!=null)clear();return;}
        SpriteVisualClient.tick(level.getGameTime());
        effects.values().removeIf(effect->level.getGameTime()-effect.born()>=effect.packet().duration());
        ModelTrailRenderer.retain(effects.keySet());
        trails.keySet().retainAll(effects.keySet());
        shields.values().removeIf(shield -> shield.animation.advance(level.getGameTime()));
    }
    @SubscribeEvent public static void render(RenderLevelStageEvent event){
        // Iris text programs must participate in the entity pass. Photon discards later
        // custom text-material geometry, even though ordinary font glyphs remain visible.
        var stage=ShaderParticleCompat.active()?RenderLevelStageEvent.Stage.AFTER_ENTITIES:RenderLevelStageEvent.Stage.AFTER_PARTICLES;
        if(event.getStage()!=stage)return;
        var mc=Minecraft.getInstance();if(world==null||world!=mc.level||effects.isEmpty()&&shields.isEmpty()&&SpriteVisualClient.empty())return;
        var camera=event.getCamera().getPosition();float partial=event.getPartialTick().getGameTimeDeltaPartialTick(false);
        double now=world.getGameTime()+partial;int strokes=0;
        ModelTrailRenderer.begin();
        for(var effect:List.copyOf(effects.values())){
            var packet=effect.packet();boolean symbol=packet.pattern()==6;
            double age=now-effect.born();if(age<0||age>=packet.duration())continue;
            var frame = frame(packet, partial);
            if(frame==null){effects.remove(packet.id());continue;}
            if(frame.point().distanceToSqr(camera)>packet.range()*packet.range())continue;
            if(symbol){PatternVisualRenderer.symbol(event,packet,frame.point(),age);continue;}
            if(packet.pattern()==15) {
                if(ModelTrailRenderer.draw(packet,event,age,partial))continue;
                var history=trails.computeIfAbsent(packet.id(),key->new PoseTrail<>());
                if(!history.moving(age,frame,(a,b)->Math.max(a.point().distanceTo(b.point()),
                        Math.max(a.normal().distanceTo(b.normal()),a.up().distanceTo(b.up()))/Math.toRadians(15))))continue;
                double interval=2.0/packet.speed();
                for(var sample:history.sample(now,interval,frame)) {
                    double alpha=Math.max(0,1-(now-sample.time())/(5*interval))*Math.min(1,(packet.duration()-age)/4);
                    var ghost=sample.pose();
                    var outline=PatternGeometry.outline(packet.size(),alpha);
                    if(strokes+outline.size()>8192)break;
                    if(!outline.isEmpty())PatternVisualRenderer.strokes(event,ghost.point(),ghost.normal(),ghost.up(),packet.rgb(),outline);
                    strokes+=outline.size();
                }
                continue;
            }
            var lines=effect.sphere()==null
                    ? PatternGeometry.strokes(packet.pattern(),age,packet.duration(),packet.speed(),packet.size())
                    : effect.sphere().strokes(age,packet.duration(),packet.speed());
            // Leave room for 32 closed 270-edge meshes without dropping the last two.
            if(strokes+lines.size()>(effect.sphere()==null?8192:270*PatternVisual.MAX_EFFECTS))break;
            PatternVisualRenderer.strokes(event,frame.point(),frame.normal(),frame.up(),packet.rgb(),lines,
                    PatternGeometry.glowPhase(packet.animatedShield(),now,packet.speed()));strokes+=lines.size();
        }
        for (var shield : shields.values()) {
            var animation = shield.animation;
            if (animation.advance(now)) continue;
            var packet = animation.visual();
            var frame = frame(packet, partial);
            if (frame != null) {
                shield.lastFrame = frame;
            } else if (animation.closing()) {
                frame = shield.lastFrame;
            }
            if (frame == null || frame.point().distanceToSqr(camera) > packet.range() * packet.range()) continue;
            var lines = shield.strokes(now);
            if (strokes + lines.size() > (shield.sphere==null?8192:270*PatternVisual.MAX_EFFECTS)) continue;
            if (lines.isEmpty()) continue;
            PatternVisualRenderer.strokes(event, frame.point(), frame.normal(), frame.up(), packet.rgb(), lines,
                    PatternGeometry.glowPhase(packet.animatedShield(),now,packet.speed()));
            strokes += lines.size();
        }
        PatternVisualRenderer.sprites(event,world,partial);
        PatternVisualRenderer.finish();
    }

    private static Frame frame(PatternVisual packet, float partial) {
        if (!packet.follow()) return new Frame(packet.point(), packet.normal(), packet.up());
        var container = SubLevelContainer.getContainer(world);
        var body = container == null ? null : container.getSubLevel(packet.anchor().bodyId());
        if (!(body instanceof ClientSubLevel client) || body.isRemoved()
                || world.getBlockState(packet.anchor().position(body)).isAir()) return null;
        var local = ModuleHealthBar.localPoint(packet.anchor(), body, packet.startDistance());
        var render = client.renderPose(partial);
        var point = render.transformPosition(local);
        if (packet.pattern()==16 || packet.pattern()==17)
            return new Frame(point,render.transformPosition(local.add(packet.normal())).subtract(point).normalize(),
                    render.transformPosition(local.add(packet.up())).subtract(point).normalize());
        var normal = Vec3.atLowerCornerOf(packet.anchor().face().getNormal());
        var right = normal.cross(Math.abs(normal.y) > .9 ? new Vec3(0,0,1) : new Vec3(0,1,0)).normalize();
        return new Frame(point, render.transformPosition(local.add(normal)).subtract(point).normalize(),
                render.transformPosition(local.add(normal.cross(right))).subtract(point).normalize());
    }

    private PatternVisualClient(){}
}
