package dev.sablelife.module;

import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.combat.ImpactKind;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
            var choices = directions(module, incoming);
            if (choices.isEmpty()) continue;
            // Bound collision work in volleys. A failed attempt still lets the hit resolve normally.
            attempted = now;
            dodgedShooter = null;
            if (level.random.nextDouble() * 100 >= module.value("dodgeChance")) return false;
            var bodies = LinearMovementGeometry.capture(heart);
            if (bodies.isEmpty()) return false;
            while (!choices.isEmpty()) {
                var delta = choices.remove(level.random.nextInt(choices.size())).scale(module.value("dodgeDistance"));
                if (heart.modules().hoverAnchor().blocksTranslation(delta)
                        || !LinearMovementGeometry.clear(level, bodies, Vec3.ZERO, delta, false)
                        || !safeLanding(level, bodies, delta, module.value("dodgeGround") == 1)) continue;
                if (!movement.dodge(level, heart, bodies, delta)) return false;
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

    private static List<Vec3> directions(VirtualModule module, Vec3 velocity) {
        var toward = new Vec3(-velocity.x, 0, -velocity.z).normalize();
        if (toward.lengthSqr() < .5) toward = new Vec3(0, 0, -1);
        var left = new Vec3(toward.z, 0, -toward.x);
        var options = new ArrayList<Vec3>(4);
        if (module.value("dodgeLeft") == 1) options.add(left);
        if (module.value("dodgeRight") == 1) options.add(left.reverse());
        if (module.value("dodgeForward") == 1) options.add(toward);
        if (module.value("dodgeBack") == 1) options.add(toward.reverse());
        return options;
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
        if (module.value("dodgeParticles") == 1)
            level.sendParticles(ParticleTypes.PORTAL, p.x, p.y, p.z, 24, .5, .5, .5, .1);
        if (module.value("dodgeSound") == 1)
            level.playSound(null, p.x, p.y, p.z, SoundEvents.ENDERMAN_TELEPORT, SoundSource.HOSTILE, 1, 1);
    }
}
