package dev.sablelife.module;

import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.combat.ImpactKind;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** One reaction per creature, driven by actual server impacts. No projectile polling. */
final class EnderDodge {
    private static final String TYPE = "ender_dodge";
    private long ready, attempted = Long.MIN_VALUE;
    // A shotgun can settle several pellets before physics publishes the new pose.
    private UUID dodgedShooter;
    private long pulseEnd;
    private UUID pulsing;
    private HeartBlockEntity pulseOwner;
    private List<VirtualModule> candidates;

    void invalidate() { candidates = null; }

    void stopPulse() {
        if (pulseOwner != null) pulseOwner.wireless().programOutputs(TYPE, Map.of());
        pulseOwner = null;
        pulsing = null;
    }

    void reset() {
        stopPulse();
        invalidate();
        ready = 0;
        attempted = Long.MIN_VALUE;
        dodgedShooter = null;
    }

    void tick(HeartBlockEntity heart) {
        if (pulsing == null) return;
        var module = heart.modules().find(pulsing);
        if (heart.getLevel().getGameTime() >= pulseEnd || module == null || !module.enabled()
                || !ModuleAvailability.enabled(heart, module) || !heart.wireless().master()) {
            stopPulse();
        }
    }

    boolean react(HeartBlockEntity heart, Projectile shot, boolean body, ModuleLinearMovement movement) {
        if(shot.level()!=heart.getLevel() || shot.isRemoved() || body && EntityHitboxes.blocksStructure(heart))return false;
        if(shot.getDeltaMovement().lengthSqr()<1e-10)return false;
        return react(heart,ImpactKind.PROJECTILE,shot,null,null,movement);
    }

    // Some weapons deliver damage only, after their projectile has already been discarded.
    boolean react(HeartBlockEntity heart, ImpactKind kind, Entity attacker, DamageSource source, UUID creature,
                  ModuleLinearMovement movement) {
        if (candidates != null && candidates.isEmpty()) return false;
        if (!(heart.getLevel() instanceof ServerLevel level) || heart.isControlCore()
                || !heart.operational() || !heart.wireless().master()) return false;
        long now = level.getGameTime();
        if (candidates == null) candidates = heart.modules().all().stream().filter(m -> TYPE.equals(m.type())).toList();
        if (candidates.isEmpty())return false;
        var direct=source!=null && source.getDirectEntity()!=null?source.getDirectEntity():attacker;
        if(kind==ImpactKind.PROJECTILE && direct instanceof Projectile shot){
            if(dev.sablelife.attack.ModuleBlast.armed(shot))return false;
            var data=shot.getPersistentData();
            if(data.hasUUID("SableLifeAttackOwner") && !heart.acceptsLifeAttack(data.getUUID("SableLifeAttackOwner")))return false;
        }
        if (kind == ImpactKind.PROJECTILE && now == attempted && dodgedShooter != null
                && dodgedShooter.equals(dev.sablelife.combat.RecentIncomingDamage.attacker(creature, source, attacker)))
            return true;
        if (now < ready || now == attempted || !movement.canDodge(now)) return false;
        var origin=ModuleArena.corePosition(heart);
        Vec3 velocity=kind==ImpactKind.PROJECTILE && direct!=null && !(direct instanceof LivingEntity)
                ?direct.getDeltaMovement():Vec3.ZERO;
        if(velocity.horizontalDistanceSqr()<1e-10){
            Vec3 from=source==null?null:source.getSourcePosition();
            if(from==null && attacker!=null)from=attacker.position();
            if(from==null && creature!=null){
                var owner=dev.sablelife.ownership.LoadedCoreIndex.find(level,creature);
                if(owner!=null)from=ModuleArena.corePosition(owner);
            }
            if(from!=null)velocity=origin.subtract(from);
        }
        if(!Double.isFinite(velocity.lengthSqr()))return false;
        for (var module : candidates) {
            if (module.value(kind.dodge)!=1 || !HeartModules.triggered(module, heart)) continue;
            var incoming=velocity;
            if(module.value("dodgeMarked")==1){
                if(module.anchors().size()!=1)continue;
                var mark=module.anchors().getFirst();
                if(!"valid".equals(mark.status(heart)))continue;
                var center=mark.world(heart,false);
                var front=mark.world(heart,true);
                if(center==null || front==null)continue;
                incoming=center.subtract(front);
                if(!Double.isFinite(incoming.lengthSqr()) || incoming.horizontalDistanceSqr()<1e-8)continue;
            }
            int mask = DodgeDirections.active(module);
            LivingEntity target = (mask & DodgeDirections.TARGET)==0 ? null :
                    target(level,heart,module,creature,source,attacker);
            if (target==null) mask &= ~DodgeDirections.TARGET;
            var choices = new ArrayList<Integer>(14);
            for (int i=0;i<14;i++) if ((mask & (1<<i))!=0) choices.add(i);
            if (choices.isEmpty()) continue;
            // Bound collision work in volleys. A failed attempt still lets the hit resolve normally.
            attempted = now;
            dodgedShooter = null;
            if (level.random.nextDouble() * 100 >= module.value("dodgeChance")) return false;
            var bodies = LinearMovementGeometry.capture(heart);
            if (bodies.isEmpty()) return false;
            var forward = new Vec3(-incoming.x,0,-incoming.z).normalize();
            if (forward.lengthSqr()<.5) forward = new Vec3(0,0,-1);
            boolean ground = module.value("dodgeGround")==1;
            double clearance = origin.y - bodies.stream().mapToDouble(b -> b.box().minY).min().orElseThrow() + .05;
            // Allow sub-milliblock pose jitter when resting on a solid floor.
            double limit = module.value("dodgeMax") + .001;
            while (!choices.isEmpty()) {
                int index = choices.remove(level.random.nextInt(choices.size()));
                boolean relative = index >= 10;
                Vec3 delta;
                Vec3 aim = null;
                if (relative) {
                    var targetFront = target instanceof ModuleTargets.LifeTarget life ? coreFront(life.core())
                            : Vec3.directionFromRotation(0,target.getYRot());
                    if (targetFront.lengthSqr()<.5) continue;
                    aim = dev.sablelife.compat.sable.SableBodyProbe.toWorld(level,target.position());
                    delta = aim.add(0,clearance,0).add(DodgeDirections.vector(index,targetFront)
                            .scale(module.value("dodgeOffset"))).subtract(origin);
                } else delta = DodgeDirections.vector(index, forward).scale(module.value("dodgeDistance"));
                double distance = delta.lengthSqr();
                if (!Double.isFinite(distance) || distance<1e-8 || distance>limit*limit
                        || heart.modules().hoverAnchor().blocksTranslation(delta)) continue;
                var landing = bodies;
                org.joml.Quaterniond turn = null;
                if (relative && module.value("dodgeFace")==1) {
                    var front = module.value("dodgeMarked")==1 ? forward : coreFront(heart);
                    if (front.lengthSqr()<.5 || heart.modules().hoverAnchor().locks().yaw()) continue;
                    turn = AutoFacingGeometry.turn(front,aim.subtract(origin.add(delta)),false,180);
                    landing = AutoFacingGeometry.rotated(bodies,origin,turn);
                }
                if (!LinearMovementGeometry.clear(level, landing, Vec3.ZERO, delta, false)
                        || !safeLanding(level, landing, delta, ground)) continue;
                if (!movement.dodge(level, heart, landing, delta)) return false;
                if (turn!=null) movement.turned(heart,origin,turn);
                if (kind == ImpactKind.PROJECTILE)
                    dodgedShooter = dev.sablelife.combat.RecentIncomingDamage.attacker(creature, source, attacker);
                ready = now + Math.max(1, (long) module.value("dodgeCooldown"));
                if (ModuleHurt.once(module)) heart.modules().hurtTriggers.finish(module.id());
                int channel = (int) module.value("dodgeChannel") - 1;
                if (channel >= 0) {
                    heart.wireless().programOutputs(TYPE, Map.of(channel, 15));
                    pulseOwner = heart;
                    pulsing = module.id();
                    pulseEnd = now + 4;
                }
                effects(level, module, origin);
                effects(level, module, origin.add(delta));
                return true;
            }
            return false;
        }
        return false;
    }

    private static Vec3 coreFront(HeartBlockEntity core) {
        var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(core.getLevel(),core.getBlockPos());
        if (body==null) return Vec3.ZERO;
        var front = dev.sablelife.attack.ContactBox.rotate(new org.joml.Quaterniond(body.logicalPose().orientation()),new Vec3(0,0,-1));
        return new Vec3(front.x,0,front.z).normalize();
    }

    private static LivingEntity target(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                       UUID creature, DamageSource source, Entity attacker) {
        UUID id;
        if (module.value("dodgeSource")==0) {
            id = dev.sablelife.combat.RecentIncomingDamage.attacker(creature,source,attacker);
        } else {
            id = heart.modules().moveTarget(module.id());
            if (id==null) {
                var order=heart.modules().commandTarget().current(level);
                if (order!=null) id=order.entity()==null ? order.lifeId() : order.entity().getUUID();
            }
            if (id==null) {
                for (var weapon : heart.modules().all()) {
                    id = heart.modules().weaponSight().target(heart,weapon);
                    if (id!=null) break;
                }
            }
        }
        var target = ModuleTargets.resolve(level,id,heart.creatureId());
        return target!=null && target.isAlive() && !target.isRemoved() && !target.isSpectator() ? target : null;
    }

    private static boolean safeLanding(ServerLevel level, List<LinearMovementGeometry.Body> bodies,
                                       Vec3 delta, boolean groundOnly) {
        double bottom = bodies.stream().mapToDouble(b -> b.box().minY).min().orElseThrow();
        boolean supported = !groundOnly;
        for (var body : bodies) {
            var box = body.box().move(delta);
            if (!level.getEntitiesOfClass(LivingEntity.class, box, e -> e.isAlive() && !e.isSpectator()
                    && !(e instanceof dev.sablelife.combat.EntityHitbox)).isEmpty()) return false;
            if (!supported && box.minY <= bottom + .25) {
                var feet = new AABB(box.minX, box.minY - .4, box.minZ, box.maxX, box.minY, box.maxZ);
                supported = level.getBlockCollisions(null, feet).iterator().hasNext();
            }
        }
        return supported;
    }

    private static void effects(ServerLevel level, VirtualModule module, Vec3 p) {
        var entries = module.particleEntries();
        // Share the original burst across selected particles, including any remainder.
        for (int i = 0; i < entries.size(); i++) {
            int count = 24 / entries.size() + (i < 24 % entries.size() ? 1 : 0);
            ModuleParticles.send(level, entries.get(i), p.x, p.y, p.z, count, .5, .5, .5, .1);
        }
        ModuleAudio.play(level, module, "dodgeAudio", p);
    }
}
