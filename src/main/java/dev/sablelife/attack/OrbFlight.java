package dev.sablelife.attack;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import dev.sablelife.heart.HeartState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import java.util.*;
import java.util.function.IntConsumer;

/** All mutations run on the server thread. Only a small style tag and quantized progress cross the wire. */
public final class OrbFlight {
    private final HeartBlockEntity core;
    private final VirtualModule module;
    private final ProjectilePiercing.Flight piercing;
    private final LivingEntity target;
    private final ModuleTargets.AttackAim aim;
    private final IntConsumer pulse;
    private final int duration;
    final int flightTicks;
    private final Set<UUID> attackers = new HashSet<>();
    private long hitTick = Long.MIN_VALUE;
    private int elapsed;
    private double progress;
    private boolean launched, reflected, coasting;
    private final UUID summonId;
    private VirtualModule weapon;
    private Player defender;
    private boolean overlappingDefender;
    private LauncherFilter launcher = LauncherFilter.NONE;

    OrbFlight(HeartBlockEntity core, VirtualModule m, LivingEntity target, ModuleTargets.AttackAim aim, UUID summonId, IntConsumer pulse) {
        this.core = core;
        this.summonId = summonId;
        weapon = summonId == null ? null : m;
        this.module = VirtualModule.load(m.save());
        piercing=new ProjectilePiercing.Flight(ProjectilePiercing.from(module));
        this.target = ModuleFields.selfTargeting(module) ? target : null;
        this.aim = aim;
        this.pulse = pulse;
        flightTicks = (int) module.value("orbLife");
        duration = m.value("orbCharge")==1 ? (int)m.value("chargeTime") : 0;
    }

    public static CompoundTag style(VirtualModule m) {
        var tag = new CompoundTag();
        for (String k : List.of("orbColor","orbShellColor","orbReturnColor"))
            tag.putInt(k,ModuleColors.packed(m,k));
        for (String k : List.of("orbCore","orbShell","orbGlow","orbSpin","orbMargin"))
            tag.putFloat(k,(float)m.value(k));
        if (m.value("orbCore")==0 && m.value("orbRender")==1) tag.putBoolean("orb2D",true);
        String shell=switch((int)m.value("orbShell")) {
            case 0 -> "orbRing";
            case 3 -> "orbArc";
            case 4 -> "orbVortex";
            case 5 -> "orbBurst";
            default -> null;
        };
        if(shell!=null) {
            tag.putInt("shellCount",(int)m.value(shell+"Count"));
            tag.putFloat("shellWidth",(float)m.value(shell+"Width"));
            if(shell.equals("orbBurst")) tag.putFloat("burstLength",(float)m.value("orbBurstLength"));
            if(shell.equals("orbRing")) tag.putFloat("ringRadius",(float)m.value("orbRingRadius"));
        }
        tag.putBoolean("orbRays",m.value("orbCore")==0 && m.value("orbRays")==1);
        return tag;
    }

    float diameter() {
        double size = module.value("orbSize");
        return (float)(duration == 0 ? size : size+(Math.min(size,module.value("orbInitial"))-size)*(1-elapsed/(double)duration));
    }

    boolean interactive() {
        return !reflected && (launched ? module.value("orbDeflect")==1 : duration>0 && module.value("orbInterrupt")==1);
    }

    private void signal(String key) {
        int channel = (int)module.value(key);
        if (channel>0 && !coastAfterDeath()) pulse.accept(channel);
    }

    boolean attack(ModuleShot shot, DamageSource source, float amount) {
        if (!interactive() || shot.isRemoved() || !(shot.level() instanceof ServerLevel level)
                || !(source.getEntity() instanceof Player player) || player.isSpectator() || !player.isAlive()
                || player.level()!=level || !Float.isFinite(amount) || amount<=0) return false;
        long now = level.getGameTime();
        if (hitTick!=now) {
            attackers.clear();
            hitTick=now;
        }
        if (!attackers.add(player.getUUID())) return false;
        boolean count = module.value("orbMeasure")==0;
        progress += count ? 1 : amount;
        double threshold = module.value(count ? "orbHits" : "orbDamage");
        shot.progress((int)Math.min(99,100*progress/threshold));
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,shot.getX(),shot.getY(),shot.getZ(),8,.3,.3,.3,.12);
        if (progress < threshold) return true;
        reflected = true;
        shot.progress(100);
        shot.interactive(false);
        if (!launched && duration>0) {
            signal("orbBreakChannel");
            shot.discard();
            return true;
        }
        signal("orbDeflectChannel");
        if (module.value("orbResponse")==2) { shot.discard(); return true; }
        defender = player;
        overlappingDefender = true;
        checkSeparation(shot);
        shot.detachCombatOwner();
        var direction = returning() ? origin().subtract(shot.position()).normalize() : player.getLookAngle();
        shot.redirect(direction.scale(Math.min(4,module.value("orbMultiplier")*Math.max(module.value("speed"),shot.getDeltaMovement().length()))));
        return true;
    }

    private Vec3 origin() { return ModuleCombat.baseOrigin(core,module); }
    boolean coastAfterDeath() {
        if (!coasting && launched && !core.isControlCore()) {
            var state = core.health().state();
            coasting = state == HeartState.DYING || state == HeartState.DEAD;
        }
        return coasting;
    }
    String phase() {
        if(reflected) return "reflected";
        return !launched && duration>0 ? "charging" : "flying";
    }

    private boolean returning() { return reflected && !coastAfterDeath() && module.value("orbResponse")==0; }
    // A freshly assembled or moving plot can be absent from the world clip for a tick.
    // Bound the fallback by the first world obstruction and the live marked block.
    net.minecraft.world.phys.BlockHitResult returnHit(Vec3 start, Vec3 end) {
        if (!returning()) return null;
        var anchor = module.anchors().getFirst();
        var body = anchor.body(core);
        if (body == null) return null;
        var pos = anchor.position(body);
        Vec3 from = body.logicalPose().transformPositionInverse(start);
        Vec3 to = body.logicalPose().transformPositionInverse(end);
        var box = new net.minecraft.world.phys.AABB(pos);
        var hit = box.contains(from) ? from : box.clip(from,to).orElse(null);
        if (hit == null) return null;
        var delta = hit.subtract(pos.getCenter());
        return new net.minecraft.world.phys.BlockHitResult(hit,
                net.minecraft.core.Direction.getNearest(delta.x,delta.y,delta.z),pos,box.contains(from));
    }

    void filterLauncher(net.minecraft.world.level.ClipContext ray) {
        if (!reflected) launcher.filter(ray);
    }


    boolean pass(LivingEntity victim) {
        return !(victim instanceof dev.sablelife.combat.EntityHitbox)
                && piercing.pass(victim.getUUID());
    }

    float retainedDamage(float damage) {
        return (float)(damage*piercing.rule.retention());
    }

    // Once clear, even a player who steps back into the same orb can be hit.
    void checkSeparation(ModuleShot shot) {
        if (overlappingDefender && (defender.level()!=shot.level() || defender.isRemoved()
                || !defender.getBoundingBox().inflate(shot.projectileDiameter() / 2.0 + 1e-6).contains(shot.position())))
            overlappingDefender = false;
    }

    boolean protects(LivingEntity victim) {
        return overlappingDefender && victim == defender;
    }

    boolean ignores(LivingEntity victim) {
        return piercing.passed(victim.getUUID()) || protects(victim) || !reflected && victim instanceof dev.sablelife.combat.EntityHitbox box && box.core()==core;
    }
    boolean hitSource(HeartBlockEntity heart) {
        if (!reflected || heart!=core || coastAfterDeath()) return false;
        signal("orbReturnChannel");
        return true;
    }
    Player defender() { return defender; }
    void burst(ServerLevel level, Vec3 point) {
        if (module.value("blastStyle")!=0 && !OrbParticleBurst.selected(module)) OrbBurst.of(module,point,reflected).send(level);
    }

    void impact(ServerLevel level, Vec3 pos) { ModuleAudio.play(level,module,"impactSound",pos); }

    void removed(ModuleShot shot,ServerLevel level) {
        if (!launched && duration>0) ModuleAudio.stop(level,shot.getUUID());
    }

    private boolean validTarget(ServerLevel level) {
        return target != null && target.level()==level && target.isAlive() && !target.isSpectator()
                && !(target instanceof Player player && player.isCreative());
    }

    private Vec3 aimPoint(ServerLevel level) {
        // LifeTarget is a snapshot, unlike an entity updated by the level.
        ModuleTargets.refresh(target);
        return ModuleTargets.attackPoint(level,core,module,target,aim);
    }

    boolean advance(ModuleShot shot, ServerLevel level) {
        checkSeparation(shot);
        if (coastAfterDeath()) return true;
        var current = core.modules().find(summonId == null ? module.id() : summonId);
        if (core.isRemoved() || !core.operational() || !core.wireless().master() || current==null
                || (weapon!=null && weapon.emitter()==null)
                || (summonId!=null && !ModuleAvailability.enabled(core,core.modules().find(module.id())))
                || !HeartModules.status(current,core).equals("valid") || !current.anchors().equals(module.anchors())) {
            shot.discard();
            return false;
        }
        if (!launched && elapsed<duration) {
            if (weapon==null && !HeartModules.triggered(current,core)) {
                shot.discard();
                return false;
            }
            if (module.value("orbFollow")==1) shot.setPos(weapon==null ? ModuleCombat.origin(core,module,true) : weapon.emitter().position());
            elapsed++;
            shot.diameter(diameter());
            return false;
        }
        if (!launched) {
            boolean straight = !ModuleFields.selfTargeting(module);
            if (!straight && (target==null ? weapon==null : !validTarget(level))) { shot.discard(); return false; }
            if (duration>0) ModuleAudio.stop(level,shot.getUUID());
            // Capture only the launch assembly. Reflections must collide with it again.
            launcher = LauncherFilter.of(core);
            launched = true;
            progress = 0;
            shot.progress(0);
            shot.interactive(interactive());
            // Sample the current face once, after any rotation during charging.
            Vec3 launch;
            if (weapon!=null) launch = weapon.emitter().direction();
            else if (straight) launch = ModuleCombat.baseDirection(core,module);
            else launch = aimPoint(level).subtract(shot.position()).normalize();
            weapon = null;
            shot.redirect(launch.scale(module.value("speed")));
            ModuleAudio.play(level,module,"fireSound",shot.position());
        }
        var velocity = shot.getDeltaMovement();
        var direction = velocity.normalize();
        if (returning()) direction = origin().subtract(shot.position()).normalize();
        else if (!reflected && module.value("orbTracking")>0 && validTarget(level) && !piercing.passed(target.getUUID())) {
            var point = aimPoint(level);
            direction = direction.lerp(point.subtract(shot.position()).normalize(),module.value("orbTracking")).normalize();
        }
        if (direction.lengthSqr()<.001) { shot.discard(); return false; }
        shot.setDeltaMovement(direction.scale(Math.min(4,velocity.length()+module.value("orbAccel"))));
        return true;
    }
}
