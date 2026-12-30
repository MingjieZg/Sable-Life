package dev.sablelife.module;

import dev.sablelife.attack.ModuleShot;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import java.util.*;

/** A finite formation per trigger session. Each member owns its lifetime, audio and attack clocks. */
public final class ModuleSummonedWeapon {
    private static final int MAX_MORTAR_SHELLS = 64;
    public static final Set<String> ATTACKS = Set.of("gun", "arrow", "flame", "laser", "slash", "ground_strike",
            "quake", "pull", "freeze", "pulse", "grab", "mortar", "sphere_blast", VirtualModule.SENSOR_MINE, "homing", "energy_orb");
    public record Frame(Vec3 item,Vec3 muzzle,Vec3 direction,Quaterniond aim,Quaterniond visual){}
    private static final class Visual extends Display.ItemDisplay {
        Visual(ServerLevel level){super(EntityType.ITEM_DISPLAY,level);}
        @Override public boolean shouldBeSaved(){return false;}
    }
    private static final class State {
        final UUID audioId;final VirtualModule attack;final long spawnAt,end,attackAt;
        final VirtualModule lifecycle;final Vec3 fixedPoint,fixedDirection,localOffset;final ModuleCombat combat=new ModuleCombat();final ModuleLaser laser=new ModuleLaser();final ModuleSlash slash=new ModuleSlash();final ModuleGroundStrike strike=new ModuleGroundStrike();final ModuleQuake quake=new ModuleQuake();final ModulePull pull=new ModulePull();final ModuleFreeze freeze=new ModuleFreeze();final ModuleGrab grab=new ModuleGrab();
        final ModuleSphereBlast sphere;
        final SightMemory memory = new SightMemory();
        int moduleRevision;
        UUID target;long targetRevision=Long.MIN_VALUE;Vec3 direction;Frame frame;Visual display;boolean started,finished,mineAttempted;
        State(VirtualModule source,VirtualModule summon,Vec3 point,Vec3 forward,Vec3 localOffset,long spawnAt,UUID audioId){
            attack=VirtualModule.load(source.save());attack.edit("enabled",1,"");attack.edit("trigger",0,"");attack.edit("shotAim",0,"");attack.edit("laserAim",0,"");attack.edit("sweepAngle",0,"");attack.edit("verticalSweepAngle",0,"");attack.edit("target",summon.value("target"),"");
            if (!source.type().equals(VirtualModule.SENSOR_MINE)) attack.edit("releasePosition", 0, "");
            attack.edit("quakeOrigin",0,"");lifecycle=VirtualModule.load(summon.save());
            if (source.type().equals("energy_orb")) attack.anchors(summon.anchors());
            sphere = source.type().equals("sphere_blast") ? new ModuleSphereBlast() : null;
            fixedPoint=point;fixedDirection=forward;direction=forward;this.localOffset=localOffset;this.spawnAt=spawnAt;end=spawnAt+(long)summon.value("summonDuration");attackAt=spawnAt+(long)summon.value("summonWindup");this.audioId=audioId;
        }
    }
    private static final class Group {
        final UUID source;final VirtualModule config;final List<State> members;
        final ModuleTargets.AttackAim preferred;
        final SummonTargetCache targets=new SummonTargetCache();final List<State> ready=new ArrayList<>();final List<Vec3> points=new ArrayList<>();
        Group(HeartBlockEntity heart,VirtualModule source,VirtualModule summon,long now){
            this.source=source.id();this.config=VirtualModule.load(summon.save());
            this.preferred = summon.value("summonAim") == 1 ? ModuleTargets.attackAim(heart, summon) : null;
            var center=position(heart,summon);var forward=ModuleCombat.direction(heart,summon);var points=formation(heart,summon);
            var inverse=new Quaterniond(summon.anchors().getFirst().body(heart).logicalPose().orientation()).invert();var list=new ArrayList<State>();
            for(int i=0;i<points.size();i++)list.add(new State(source,summon,points.get(i),forward,dev.sablelife.attack.ContactBox.rotate(inverse,points.get(i).subtract(center)),now+i*(long)summon.value("summonDeployGap"),UUID.randomUUID()));
            members=List.copyOf(list);
        }
    }
    private final Map<UUID,List<Group>> states=new HashMap<>();private final Map<UUID,Long> held=new HashMap<>();private ServerLevel level;private long lastTick=Long.MIN_VALUE;
    private final ModuleHoming.Summoned homing = new ModuleHoming.Summoned();
    private final Set<ModuleShot> mortarShells = new HashSet<>();
    private void stop(State s) {
        if (s.finished) return;
        if (s.display != null) { s.display.discard(); s.display = null; }
        s.combat.clear();s.laser.clear();s.slash.clear();s.strike.clear();s.quake.clear();s.pull.clear();s.freeze.clear();s.grab.clear();
        if (s.sphere != null) s.sphere.clear();
        else if (s.attack.type().equals("homing")) homing.stop(s.audioId);
        else if (s.started && level != null) ModuleAudio.stop(level, s.audioId);
        if (s.started && s.frame != null && level != null) lifecycle(level, s.lifecycle, s.frame.item(), false);
        if (s.attack.type().equals("energy_orb")) s.attack.emitter(null);
        s.target = null;
        s.finished = true;
    }
    private void stop(Group group){group.members.forEach(this::stop);group.targets.suspend();group.ready.clear();group.points.clear();}
    public void mineOutputChannelDeleted(int index) {
        for (var groups : states.values()) for (var group : groups) for (var member : group.members) {
            if (!member.finished && member.attack.type().equals(VirtualModule.SENSOR_MINE)) {
                member.attack.wirelessChannelDeleted(index);
            }
        }
    }
    public void clear(){states.values().forEach(groups->groups.forEach(this::stop));homing.clear();mortarShells.forEach(ModuleShot::discard);mortarShells.clear();states.clear();held.clear();level=null;lastTick=Long.MIN_VALUE;}
    private static void lifecycle(ServerLevel level,VirtualModule config,Vec3 point,boolean spawn){
        var child=config.movementParticles(spawn?"Spawn":"End");if(child!=null)for(var entry:child.particleEntries())ModuleParticles.send(level,entry,point.x,point.y,point.z,1,0,0,0,0);
        // Separate one-shot owner: removing the weapon must not immediately cancel its final cue.
        ModuleAudio.play(level,UUID.randomUUID(),config.soundTimeline(spawn?"summonSpawnSound":"summonEndSound"),point);
    }
    public static List<Vec3> formation(HeartBlockEntity heart,VirtualModule m){return DeploymentFormation.points(position(heart,m),ModuleCombat.direction(heart,m),new Quaterniond(m.anchors().getFirst().body(heart).logicalPose().orientation()),(int)m.value("summonFormation"),(int)m.value("summonCount"),m.value("summonRadius"),m.value("summonFan"),m.value("summonSpacing"),m.value("summonFormationRoll"),m.value("summonFormationYaw"));}
    public static Vec3 position(HeartBlockEntity heart,VirtualModule m){var anchor=m.anchors().getFirst();var body=anchor.body(heart);return anchor.world(heart,false).add(ModuleCombat.direction(heart,m).scale(m.value("startDistance"))).add(dev.sablelife.attack.ContactBox.rotate(new Quaterniond(body.logicalPose().orientation()),new Vec3(m.value("displayX"),m.value("displayY"),m.value("displayZ"))));}
    public static Quaterniond orientation(Vec3 direction){return new Quaterniond().rotationTo(0,0,1,direction.x,direction.y,direction.z);}
    public static Vec3 turn(Vec3 current,Vec3 desired,double degrees){
        if(desired.lengthSqr()<1e-12)return current;desired=desired.normalize();current=current.normalize();double angle=Math.acos(Math.clamp(current.dot(desired),-1,1));if(angle<1e-9)return desired;
        var q=new Quaterniond().rotationTo(current.x,current.y,current.z,desired.x,desired.y,desired.z);var rotation=new Quaterniond().slerp(q,Math.min(1,Math.toRadians(degrees)/angle));return dev.sablelife.attack.ContactBox.rotate(rotation,current).normalize();
    }
    public static Frame frame(VirtualModule m,Vec3 point,Vec3 direction){
        var aim=orientation(direction).rotateYXZ(Math.toRadians(m.value("summonYaw")),Math.toRadians(m.value("summonPitch")),0);
        var forward=dev.sablelife.attack.ContactBox.rotate(aim,new Vec3(0,0,1));var muzzle=point.add(dev.sablelife.attack.ContactBox.rotate(aim,new Vec3(m.value("summonMuzzleX"),m.value("summonMuzzleY"),m.value("summonMuzzleZ"))));
        var visual=new Quaterniond(aim).rotateXYZ(Math.toRadians(m.value("displayRotX")),Math.toRadians(m.value("displayRotY")),Math.toRadians(m.value("displayRotZ")));
        return new Frame(point,muzzle,forward,aim,visual);
    }
    private void display(HeartBlockEntity heart,VirtualModule m,State s){
        if(!level.hasChunkAt(net.minecraft.core.BlockPos.containing(s.frame.item)))return;
        if(s.display==null||s.display.isRemoved()){
            s.display=new Visual(level);var tag=new CompoundTag();tag.put("item",m.projectileItem(level.registryAccess()).save(level.registryAccess()));tag.putString("item_display","fixed");tag.putInt("interpolation_duration",1);tag.putInt("teleport_duration",1);tag.putFloat("width",(float)m.value("displaySize")*2);tag.putFloat("height",(float)m.value("displaySize")*2);var brightness=new CompoundTag();brightness.putInt("sky",15);brightness.putInt("block",15);tag.put("brightness",brightness);s.display.load(tag);s.display.setPos(s.frame.item);applyPose(m,s);level.addFreshEntity(s.display);
        }else{s.display.setPos(s.frame.item);applyPose(m,s);}
    }
    private static void applyPose(VirtualModule m,State s){var access=(dev.sablelife.mixin.RespawnDisplayAccess)(Object)s.display;access.sablelife$transform(new com.mojang.math.Transformation(new Vector3f(),new Quaternionf(s.frame.visual),new Vector3f((float)m.value("displaySize")),new Quaternionf()));access.sablelife$interpolation(0);}
    public void tick(HeartBlockEntity heart){
        if(!(heart.getLevel() instanceof ServerLevel server))return;level=server;long now=level.getGameTime();if(now==lastTick)return;lastTick=now;
        if(!heart.operational()){clear();return;}
        if (!mortarShells.isEmpty()) mortarShells.removeIf(ModuleShot::isRemoved);
        var powered=new HashSet<UUID>();
        for(var m:heart.modules().all()){
            if(!m.type().equals("summoned_weapon")||!HeartModules.triggered(m,heart))continue;
            powered.add(m.id());long token=heart.modules().moveActivation(m.id());var previous=held.put(m.id(),token);
            if(previous!=null&&previous==token)continue;
            var source=heart.modules().find(m.summonAttackId());if(source==null||!ModuleAvailability.enabled(heart,source)||!ATTACKS.contains(source.type())||m.projectileItem(level.registryAccess()).isEmpty())continue;
            // Bound concurrent independent attacks, including pending staggered members.
            long live=states.values().stream().flatMap(List::stream).flatMap(g->g.members.stream()).filter(x->!x.finished).count();
            if(live+(int)m.value("summonCount")>256||!dev.sablelife.heart.SurvivalTokens.chargeCast(heart,m,1))continue;
            var groups=states.computeIfAbsent(m.id(),id->new ArrayList<>());groups.removeIf(g->g.members.stream().allMatch(x->x.finished));groups.add(new Group(heart,source,m,now));
        }
        held.keySet().retainAll(powered);
        for(var entry:states.entrySet())for(var group:entry.getValue()){
            var current=heart.modules().find(entry.getKey());var m=current==null?group.config:current;
            boolean marked=!m.anchors().isEmpty()&&m.anchors().getFirst().status(heart).equals("valid");
            var center=marked?position(heart,m):null;var rotation=marked?new Quaterniond(m.anchors().getFirst().body(heart).logicalPose().orientation()):null;
            group.ready.clear();group.points.clear();
            for(var member:group.members){
                if(member.finished||now<member.spawnAt)continue;
                if(now>=member.end){stop(member);continue;}
                var point=m.value("summonPosition")==0&&center!=null?center.add(dev.sablelife.attack.ContactBox.rotate(rotation,member.localOffset)):member.frame==null?member.fixedPoint:member.frame.item;
                if(m.value("summonPosition")==1)point=member.fixedPoint;
                if(!level.hasChunkAt(net.minecraft.core.BlockPos.containing(point)))continue;
                group.ready.add(member);group.points.add(point);
            }
            boolean targeting = m.value("summonAim") == 1;
            boolean inheriting = targeting && group.preferred != null;
            double targetRange = m.value("targetRange");
            HeartBlockEntity sightSource = m.value("lineOfSight") == 1 ? heart : null;
            if(targeting && !inheriting)group.targets.prepare(level,heart.creatureId(),(int)m.value("target"),group.points,targetRange,now);else group.targets.suspend();
            var moveTarget = inheriting && !group.ready.isEmpty() && group.preferred.available(heart, m)
                    ? SummonTargetCache.resolveInherited(level, heart, m, group.preferred.id()) : null;
            var observation = moveTarget == null ? null : group.preferred.observation(heart, m);
            var forward=m.value("summonPosition")==0&&marked?ModuleCombat.direction(heart,m):null;
            for(int i=0;i<group.ready.size();i++){
                var member=group.ready.get(i);var point=group.points.get(i);
                boolean canAttack = true;
                if (inheriting) {
                    var target = moveTarget == null ? null : ModuleTargets.attackPoint(level, heart, m, moveTarget, group.preferred);
                    canAttack = target != null;
                    if (target != null && sightSource != null && observation != null && !observation.visible()) {
                        var liveDirection = turn(member.direction, target.subtract(point), m.value("summonTurnSpeed"));
                        var liveMuzzle = frame(m, point, liveDirection).muzzle();
                        if (!ModuleTargets.visible(level, heart.creatureId(), liveMuzzle, moveTarget)) {
                            target = observation.point();
                            canAttack = false;
                        }
                    }
                    if (target != null && target.distanceToSqr(point) <= targetRange * targetRange)
                        member.direction = turn(member.direction, target.subtract(point), m.value("summonTurnSpeed"));
                    else canAttack = false;
                } else if (targeting) {
                    long revision = group.targets.revision();
                    int memoryTicks = SightMemory.ticks(m);
                    if (memoryTicks == 0 || member.moduleRevision != heart.modules().revision()) member.memory.clear();
                    member.moduleRevision = heart.modules().revision();
                    var last = observeTarget(heart, m, point, targetRange, now, member.memory, memoryTicks);
                    if (last == null) {
                        member.memory.clear();
                        member.target = group.targets.select(member.target, point, targetRange, member.targetRevision != revision, sightSource, m);
                        var selected = group.targets.point(member.target);
                        if (selected != null && memoryTicks > 0) last = member.memory.see(member.target, selected);
                    } else member.target = last.id();
                    member.targetRevision = revision;
                    var target = last == null ? group.targets.point(member.target) : last.point();
                    if (target != null) member.direction = turn(member.direction, target.subtract(point), m.value("summonTurnSpeed"));
                    if (sightSource != null) canAttack = target != null && (last == null || last.visible());
                }
                else{member.memory.clear();member.target=null;member.direction=forward==null?member.fixedDirection:forward;}
                member.frame=frame(m,point,member.direction);display(heart,m,member);if(!member.started){member.started=true;lifecycle(level,member.lifecycle,point,true);}
                // A copied attack still uses its own impact and area rules once the formation can fire.
                member.attack.emitter(new VirtualModule.Emitter(member.frame.muzzle,member.frame.direction,member.frame.aim,member.audioId));
                if (canAttack && targeting && sightSource != null) {
                    var aimedAt = inheriting ? moveTarget : SummonTargetCache.resolveInherited(level, heart, m, member.target);
                    canAttack = aimedAt != null && ModuleTargets.visible(level, heart.creatureId(), member.frame.muzzle, aimedAt);
                }
                if (now < member.attackAt) continue;
                if (member.sphere != null) {
                    member.sphere.tickEmitter(heart, member.attack, canAttack);
                    continue;
                }
                if (!canAttack) continue;
                UUID selectedTarget = targeting ? (inheriting ? group.preferred.id() : member.target) : null;
                switch (member.attack.type()) {
                    case "laser"->member.laser.tickEmitter(heart,member.attack);
                    case "slash"->member.slash.tickEmitter(heart,member.attack);
                    case "ground_strike"->member.strike.tickEmitter(heart,member.attack);
                    case "quake"->member.quake.tickEmitter(heart,member.attack);
                    case "pull"->member.pull.tickEmitter(heart,member.attack);
                    case "freeze"->member.freeze.tickEmitter(heart,member.attack);
                    case "grab"->member.grab.tickEmitter(heart,member.attack);
                    case "mortar" -> {
                        if (mortarShells.size() < MAX_MORTAR_SHELLS) {
                            var shell = member.combat.tickMortarEmitter(heart, member.attack, selectedTarget, targeting);
                            if (shell != null) mortarShells.add(shell);
                        }
                    }
                    case "energy_orb" -> heart.modules().orbs.summon(heart,member.attack,m,selectedTarget,targeting);
                    case "homing" -> homing.tick(heart, member.attack, selectedTarget, targeting);
                    case VirtualModule.SENSOR_MINE -> {
                        if (!member.mineAttempted && (!targeting || selectedTarget != null || !MineSpread.targetsFeet(member.attack))) {
                            member.mineAttempted = true;
                            heart.modules().sensorMine().deploySummoned(heart, member.attack, selectedTarget, targeting);
                        }
                    }
                    default->member.combat.tickEmitter(heart,member.attack);
                }
            }
        }
        // Keep one completed group for dashboard feedback, not an unbounded history.
        for(var groups:states.values())if(groups.size()>1){var last=groups.getLast();groups.removeIf(g->g!=last&&g.members.stream().allMatch(x->x.finished));}
    }
    private SightMemory.Target observeTarget(HeartBlockEntity heart, VirtualModule module, Vec3 point, double range,
                                             long now, SightMemory memory, int ticks) {
        var last = memory.lastSeen();
        if (last == null || ticks == 0) return null;
        var target = SummonTargetCache.resolveInherited(level, heart, module, last.id());
        if (target == null) return null;
        var live = ModuleTargets.attackPoint(level, heart, module, target, null);
        boolean liveInRange = live.distanceToSqr(point) <= range * range;
        boolean lastInRange = last.point().distanceToSqr(point) <= range * range;
        if (!liveInRange && !lastInRange) return null;
        if (SightMemory.canRecheck(point, live) && ModuleTargets.visible(level, heart.creatureId(), point, target))
            return liveInRange ? memory.see(target.getUUID(), live) : null;
        return lastInRange ? memory.remember(now, ticks) : null;
    }

    public CompoundTag snapshot(UUID id,HeartBlockEntity heart){
        var tag=new CompoundTag();var groups=states.get(id);if(groups==null)return tag;int active=0,pending=0,spawned=0;long remaining=0;
        int total=0;for(var group:groups){total+=group.members.size();for(var s:group.members){if(s.started)spawned++;if(!s.finished){if(s.started)active++;else pending++;remaining=Math.max(remaining,s.end-heart.getLevel().getGameTime());}}}
        tag.putBoolean("Active",active>0);tag.putBoolean("Pending",pending>0);tag.putBoolean("Finished",active==0&&pending==0);tag.putInt("ActiveCount",active);tag.putInt("PendingCount",pending);tag.putInt("Spawned",spawned);tag.putInt("Total",total);tag.putInt("Remaining",(int)Math.max(0,remaining));
        var frame=frame(id);if(frame!=null){tag.putDouble("X",frame.item.x);tag.putDouble("Y",frame.item.y);tag.putDouble("Z",frame.item.z);}return tag;
    }
    public long targetQueries(UUID id){var groups=states.get(id);return groups==null?0:groups.stream().mapToLong(g->g.targets.queries()).sum();}
    public boolean using(UUID source){return states.values().stream().flatMap(List::stream).anyMatch(g->g.source.equals(source)&&g.members.stream().anyMatch(s->s.started&&!s.finished));}
    public Frame frame(UUID id){return frames(id).stream().findFirst().orElse(null);}
    public List<Frame> frames(UUID id){var groups=states.get(id);return groups==null?List.of():groups.stream().flatMap(g->g.members.stream()).filter(s->s.started&&!s.finished&&s.frame!=null).map(s->s.frame).toList();}
    public static void preview(net.minecraft.server.level.ServerPlayer player,HeartBlockEntity heart,VirtualModule m){
        var points=formation(heart,m);var direction=ModuleCombat.direction(heart,m);var targets=new SummonTargetCache();
        boolean targeting = m.value("summonAim") == 1;
        double targetRange = m.value("targetRange");
        HeartBlockEntity sightSource = m.value("lineOfSight") == 1 ? heart : null;
        if(targeting)targets.prepare((ServerLevel)heart.getLevel(),heart.creatureId(),(int)m.value("target"),points,targetRange,heart.getLevel().getGameTime());
        var dust=new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(.25F,1,.5F),1);var aimDust=new net.minecraft.core.particles.DustParticleOptions(new org.joml.Vector3f(.3F,.65F,1),1);var frames=new ArrayList<Frame>(points.size());double half=m.value("displaySize")/2;int detail=points.size()>8?2:8,rays=points.size()>8?4:12;
        for(var point:points){var aim=direction;var target=targeting?targets.point(targets.select(null,point,targetRange,true,sightSource,m)):null;if(target!=null&&target.distanceToSqr(point)>1e-9)aim=turn(direction,target.subtract(point),m.value("summonTurnSpeed"));var frame=frame(m,point,aim);
            frames.add(frame);
            for(int axis=0;axis<3;axis++)for(int i=0;i<=detail;i++){var v=new org.joml.Vector3d();v.setComponent(axis,-half+2*half*i/detail);frame.visual.transform(v);var p=point.add(v.x,v.y,v.z);((ServerLevel)player.level()).sendParticles(player,dust,true,p.x,p.y,p.z,1,0,0,0,0);}
            for(int i=0;i<=rays;i++){var p=frame.muzzle.add(frame.direction.scale(3.*i/rays));((ServerLevel)player.level()).sendParticles(player,aimDust,true,p.x,p.y,p.z,1,0,0,0,0);}
        }
        var registries = player.registryAccess();
        var model = m.displayModel(registries);
        int modelBytes = model.bytes();
        if (modelBytes >= 0 && !model.valid(registries)) modelBytes = -1;
        var tag = previewModels(model.item, modelBytes, frames, (float) m.value("displaySize"));
        net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player, new ItemDisplayPacket(heart.getBlockPos(), m.id(), tag));
    }

    static CompoundTag previewModels(CompoundTag model, int modelBytes, List<Frame> frames, float size) {
        var rows = new ListTag();
        var tag = new CompoundTag();
        tag.put("SummonPreview", rows);
        if (modelBytes < 0) return tag;

        // The legacy payload repeats the model per row. Account for every copy and reserve space for the envelope.
        int rowBytes = modelBytes + ItemDisplaySync.ROW_OVERHEAD;
        int rowLimit = Math.min(frames.size(), (ItemDisplaySync.MAX_PART_BYTES - ItemDisplaySync.ROW_OVERHEAD) / rowBytes);
        for (int i = 0; i < rowLimit; i++) {
            var frame = frames.get(i);
            var row = new CompoundTag();
            row.put("Item", model);
            row.putDouble("X", frame.item.x);
            row.putDouble("Y", frame.item.y);
            row.putDouble("Z", frame.item.z);
            row.putFloat("Size", size);
            row.putDouble("QX", frame.visual.x);
            row.putDouble("QY", frame.visual.y);
            row.putDouble("QZ", frame.visual.z);
            row.putDouble("QW", frame.visual.w);
            row.putDouble("MuzzleX", frame.muzzle.x);
            row.putDouble("MuzzleY", frame.muzzle.y);
            row.putDouble("MuzzleZ", frame.muzzle.z);
            rows.add(row);
        }
        return tag;
    }
}
