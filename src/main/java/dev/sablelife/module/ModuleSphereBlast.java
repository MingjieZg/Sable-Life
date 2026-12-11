package dev.sablelife.module;

import dev.sablelife.attack.ModuleDamage;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.SurvivalLifeCorePolicy;
import dev.sablelife.heart.SurvivalTokens;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.server.level.*;
import net.minecraft.world.entity.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;
import java.util.function.Supplier;

/** A frozen spherical telegraph, followed by one hit per eligible target. No projectile or travel damage. */
public final class ModuleSphereBlast {
    public static final double BURST_SPEED=12;
    private static final class State {
        long due, fire, lastCharge = Long.MIN_VALUE;
        List<Vec3> points = List.of();
        VirtualModule cast;
        ModuleTargets.AttackAim aim;
    }
    private final Map<UUID,State> states=new HashMap<>();
    private ServerLevel level;
    public void clear(){if(level!=null)states.keySet().forEach(id->ModuleAudio.stop(level,id));states.clear();level=null;}
    public static Vec3 start(HeartBlockEntity heart, VirtualModule module) {
        if (module.emitter() != null) return module.emitter().position();
        if (TargetCastOrigin.targeted(module)) return TargetCastOrigin.searchOrigin(heart, module);
        return module.anchors().getFirst().world(heart, false)
                .add(ModuleCombat.direction(heart, module).scale(.55 + module.value("startDistance")));
    }
    public static Vec3 center(HeartBlockEntity heart, VirtualModule module) {
        if (TargetCastOrigin.targeted(module)) return TargetCastOrigin.point(heart, module);
        return start(heart, module).add(ModuleCombat.direction(heart, module).scale(module.value("sphereDistance")));
    }
    private static Vec3 shell(Vec3 center,double radius,int i,int count){double y=1-2*(i+.5)/count;double a=i*Math.PI*(3-Math.sqrt(5));double r=Math.sqrt(1-y*y);return center.add(Math.cos(a)*r*radius,y*radius,Math.sin(a)*r*radius);}
    /** All charging particles travel from the shell to its fixed world-space center. */
    public static List<ParticleTravelPacket> chargeParticles(VirtualModule m,Vec3 point,long remaining){
        var entries=m.movementParticles("Charge").particleEntries();if(remaining<=0||entries.isEmpty())return List.of();
        double radius=m.value("blastRadius"),distance=radius;int ticks=Math.max(1,(int)Math.ceil(distance*20/m.value("sphereChargeSpeed")));var result=new ArrayList<ParticleTravelPacket>();
        for(int i=0;i<96;i++){var entry=entries.get(i%entries.size());var from=shell(point,radius,i,96);var to=point;int life=(int)Math.max(1,Math.min(remaining,entry.ticks()>0?entry.ticks():ticks+1));result.add(new ParticleTravelPacket(entry.id(),from,to,ticks,life,entry.size(),entry.color()));}
        return List.copyOf(result);
    }
    /** Both selected stages burst from the gathered center out to the configured sphere boundary. */
    public static List<ParticleTravelPacket> burstParticles(VirtualModule m,Vec3 point){
        var entries=new ArrayList<ModuleParticles.Entry>(m.movementParticles("Charge").particleEntries());entries.addAll(m.movementParticles("Blast").particleEntries());if(entries.isEmpty())return List.of();double radius=m.value("blastRadius");int ticks=Math.max(1,(int)Math.ceil(radius*20/BURST_SPEED));var result=new ArrayList<ParticleTravelPacket>();
        for(int i=0;i<96;i++){var entry=entries.get(i%entries.size());var to=shell(point,radius,i,96);result.add(new ParticleTravelPacket(entry.id(),point,to,ticks,Math.max(ticks+1,entry.ticks()),entry.size(),entry.color()));}return List.copyOf(result);
    }
    private static void charge(ServerLevel level, VirtualModule module, Vec3 point, long remaining, ServerPlayer viewer) {
        sendTravel(level, () -> chargeParticles(module, point, remaining), point, viewer);
    }
    private static void sendTravel(ServerLevel level, Supplier<List<ParticleTravelPacket>> createPackets, Vec3 point, ServerPlayer viewer) {
        List<ParticleTravelPacket> packets = null;
        for (var player : viewer == null ? level.players() : List.of(viewer)) {
            if (viewer == null && SableBodyProbe.toWorld(level, player.position()).distanceToSqr(point) > 512 * 512) continue;
            if (packets == null) packets = createPackets.get();
            for (var packet : packets) {
                if (!VisualBudget.allow(player, 1)) break;
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }
    public void tick(HeartBlockEntity heart) {
        if (!(heart.getLevel() instanceof ServerLevel server)) return;
        level = server;
        long now = server.getGameTime();
        var active = new HashSet<UUID>();
        for (var module : heart.modules().all()) {
            if (!module.type().equals("sphere_blast") || !HeartModules.triggered(module, heart)) continue;
            active.add(module.id());
            tickCast(server, heart, module, now, true);
        }
        for (var it = states.entrySet().iterator(); it.hasNext();) {
            var entry = it.next();
            if (active.contains(entry.getKey())) continue;
            if (entry.getValue().cast != null) ModuleAudio.stop(server, entry.getKey());
            it.remove();
        }
    }

    public void tickEmitter(HeartBlockEntity heart, VirtualModule module, boolean mayStart) {
        if (!(heart.getLevel() instanceof ServerLevel server) || !module.type().equals("sphere_blast")
                || module.emitter() == null || !heart.operational()) return;
        level = server;
        tickCast(server, heart, module, server.getGameTime(), mayStart);
    }

    private void tickCast(ServerLevel server, HeartBlockEntity heart, VirtualModule module, long now, boolean mayStart) {
        var state = mayStart ? states.computeIfAbsent(module.audioId(), id -> new State()) : states.get(module.audioId());
        if (state == null) return;
        if (state.cast == null) {
            if (!mayStart || now < state.due) return;
            if (module.emitter() != null && !server.hasChunkAt(BlockPos.containing(module.emitter().position()))) return;
            boolean targeted = TargetCastOrigin.targeted(module);
            state.aim = targeted ? ModuleTargets.attackAim(heart, module) : null;
            var points = targeted ? TargetCastOrigin.castPoints(heart, module, state.aim) : List.of(center(heart, module));
            var loadedPoints = points.stream().filter(point -> server.hasChunkAt(BlockPos.containing(point))).toList();
            if (loadedPoints.isEmpty() || !EmitterRuntime.start(module, heart)
                    || !SurvivalTokens.chargeCast(heart, module, loadedPoints.size())) return;
            state.points = loadedPoints;
            state.cast = EmitterRuntime.copy(module);
            state.fire = now + (long) module.value("chargeTime");
            state.due = now + (long) module.value("interval");
            for (var point : state.points) {
                ModuleAudio.play(server, state.cast, "chargeSound", point);
                charge(server, state.cast, point, state.fire - now, null);
            }
            state.lastCharge = now;
        }
        if (now < state.fire) {
            if (now % 5 == 0 && state.lastCharge != now) {
                for (var point : state.points) charge(server, state.cast, point, state.fire - now, null);
                state.lastCharge = now;
            }
            return;
        }
        // Never generate or load remote terrain merely to execute an attack.
        if (TargetCastOrigin.releaseAllowed(server, heart, state.cast, state.aim)) {
            for (var point : state.points) {
                if (server.hasChunkAt(BlockPos.containing(point))) detonate(server, heart, state.cast, point);
            }
        } else ModuleAudio.stop(server, module.audioId());
        state.cast = null;
        EmitterRuntime.completed(module, heart);
    }
    public static void detonate(ServerLevel level,HeartBlockEntity heart,VirtualModule m,Vec3 point){
        double radius=m.value("blastRadius");float damage=(float)m.value("damage");
        for(var victim:ModuleTargets.damageQuery(level,heart.creatureId(),new AABB(point,point).inflate(radius),e->ModuleTargets.matches(e,m))){
            var b=victim.getBoundingBox();var closest=new Vec3(Math.clamp(point.x,b.minX,b.maxX),Math.clamp(point.y,b.minY,b.maxY),Math.clamp(point.z,b.minZ,b.maxZ));
            if(closest.distanceToSqr(point)>radius*radius)continue;
            if(damage==0||ModuleDamage.hurt(victim,ModuleDamage.named(ModuleDamage.blast(level,null),heart),damage,heart,m))ModuleEffects.apply(victim,ModuleEffects.forCore(heart,m),null);
        }
        // Block destruction uses the same vanilla TNT rules as existing explosive projectiles.
        // Entity damage is handled above once; vanilla damage/knockback is disabled.
        if (m.value("blastBlocks") == 1 && SurvivalLifeCorePolicy.allowsTerrainBreaking(heart)
                && (m.emitter() == null && m.value("sphereDistance") <= 128 || terrainLoaded(level, point, radius + 2))) level.explode(null,null,new ModuleTerrainExplosion(heart.creatureId()),point.x,point.y,point.z,(float)radius/2,false,Level.ExplosionInteraction.TNT,
          net.minecraft.core.particles.ParticleTypes.POOF,net.minecraft.core.particles.ParticleTypes.POOF,net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.EMPTY));
        sendTravel(level, () -> burstParticles(m, point), point, null);
        ModuleAudio.play(level,m,"blastSound",point);
    }
    private static boolean terrainLoaded(ServerLevel level, Vec3 point, double reach) {
        return level.hasChunksAt(BlockPos.containing(point.subtract(reach, 0, reach)),
                BlockPos.containing(point.add(reach, 0, reach)));
    }
    public static void preview(ServerPlayer player,HeartBlockEntity heart,VirtualModule m){
        var level=(ServerLevel)heart.getLevel();var start=start(heart,m);var points=TargetCastOrigin.targeted(m)?TargetCastOrigin.points(heart,m):List.of(center(heart,m));if(points.isEmpty()){player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.no_cast_target"),true);return;}var dust=new DustParticleOptions(new org.joml.Vector3f(1,.15F,.15F),1);
        for(var end:points){int count=Math.clamp((int)Math.ceil(start.distanceTo(end)*4),1,256);
        for(int i=0;i<=count;i++){var p=start.lerp(end,(double)i/count);level.sendParticles(player,dust,true,p.x,p.y,p.z,1,0,0,0,0);}
        charge(level,m,end,(long)m.value("chargeTime"),player);
        for(int i=0;i<128;i++){var p=shell(end,m.value("blastRadius"),i,128);level.sendParticles(player,dust,true,p.x,p.y,p.z,1,0,0,0,0);}
        }
    }
}
