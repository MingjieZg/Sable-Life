package dev.sablelife.module;

import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.attack.ModuleShot;
import dev.sablelife.attack.ProjectileBudget;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.SurvivalTokens;
import net.minecraft.server.level.ServerLevel;
import java.util.*;

/** Each emitter owns its shots and shares one firing interval. Pulses outlive the shot, never the owning core. */
final class EnergyOrbs {
    private static final class Cast {
        final VirtualModule emitter;
        final UUID summonId;
        Cast(VirtualModule emitter,UUID summonId) {
            this.emitter=emitter;
            this.summonId=summonId;
        }
        final List<ModuleShot> shots = new ArrayList<>();
        boolean busy(VirtualModule m) {
            return !shots.isEmpty() && (m.value("orbRepeat")==0 || emitter==null && ModuleHurt.once(m));
        }
        boolean reap() {
            return shots.removeIf(ModuleShot::isRemoved) && shots.isEmpty();
        }
        boolean waitingForAim, fired;
        long due;
        final Map<Integer,Long> pulses = new HashMap<>();
        void stop() { for (var shot : shots) if (!shot.isRemoved()) shot.discard(); }
    }
    private final Map<UUID,Cast> casts = new HashMap<>();
    private HeartBlockEntity owner;
    private boolean transmitting;

    void describeShot(UUID id,long now,net.minecraft.nbt.CompoundTag row) {
        var cast=casts.get(id);
        if(cast==null) return;
        for (var shot : cast.shots.reversed()) {
            if (!shot.isRemoved()) { row.putString("OrbPhase",shot.orbPhase()); return; }
        }
        if(cast.waitingForAim) row.putBoolean("WaitingForAim",true);
        else if(cast.due>now && cast.fired) row.putInt("ShotInterval",(int)(cast.due-now));
    }

    void tick(HeartBlockEntity heart,List<VirtualModule> modules) {
        if (modules.isEmpty() && owner==null) return;
        if (!(heart.getLevel() instanceof ServerLevel world)) return;
        if (!heart.operational() || !heart.wireless().master()) { clear(); return; }
        long now = world.getGameTime();
        for (var m : modules) {
            if (!HeartModules.status(m,heart).equals("valid")) continue;
            owner = heart;
            var cast = casts.computeIfAbsent(m.id(), ignored -> new Cast(null,null));
            if (cast.reap()) heart.modules().hurtTriggers.completed(m);
            if (cast.busy(m)) continue;
            if (now < cast.due || !HeartModules.triggered(m,heart)) continue;
            cast.fired=false;
            cast.waitingForAim=false;
            cast.due = now + 5;
            if (!ProjectileBudget.canSpawn(world,heart.creatureId(),1)) continue;
            var origin = ModuleCombat.origin(heart,m,true);
            if (!ModuleShot.loadedProjectilePath(world,origin,origin,m.value("orbSize")/2)) continue;
            if (!ModuleFields.selfTargeting(m)) {
                spawn(world,heart,m,cast,origin,null,null);
                continue;
            }
            var aim = ModuleTargets.attackAim(heart,m);
            var target = ModuleHoming.launchTargets(world,heart,m,origin,origin,aim,false).findFirst().orElse(null);
            if (target == null) { cast.waitingForAim=true; continue; }
            spawn(world,heart,m,cast,origin,target,aim);
        }
        if (owner == null) return;
        var outputs = new HashMap<Integer,Integer>();
        casts.entrySet().removeIf(entry -> {
            var cast = entry.getValue();
            var m = heart.modules().find(cast.emitter==null ? entry.getKey() : cast.summonId);
            if (m == null || !HeartModules.status(m,heart).equals("valid")) { cast.stop(); return true; }
            if (cast.emitter!=null) cast.reap();
            cast.pulses.values().removeIf(end -> now >= end);
            if (cast.emitter!=null && cast.emitter.emitter()==null && cast.pulses.isEmpty()
                    && cast.shots.isEmpty()) return true;
            for (int channel : cast.pulses.keySet())
                if (ModuleHealthPhase.channelStatus(channel,heart).equals("ready")) outputs.put(channel-1,15);
            return false;
        });
        if (!outputs.isEmpty() || transmitting) heart.wireless().programOutputs("energy_orb",outputs);
        transmitting = !outputs.isEmpty();
        if (casts.isEmpty()) owner = null;
    }

    void summon(HeartBlockEntity heart,VirtualModule attack,VirtualModule summon,UUID chosen,boolean targeting) {
        if (!(heart.getLevel() instanceof ServerLevel world) || !heart.wireless().master()
                || targeting && chosen==null || !ModuleAvailability.enabled(heart,attack)
                || !attack.anchors().equals(summon.anchors()) || !HeartModules.status(summon,heart).equals("valid")) return;
        owner=heart;
        var cast=casts.computeIfAbsent(attack.audioId(),id->new Cast(attack,summon.id()));
        long now=world.getGameTime();
        if (now<cast.due) return;
        cast.reap();
        if (cast.busy(attack)) return;
        cast.due=now+5;
        var origin=attack.emitter().position();
        if (!ProjectileBudget.canSpawn(world,heart.creatureId(),1)
                || !ModuleShot.loadedProjectilePath(world,origin,origin,attack.value("orbSize")/2)) return;
        var target=targeting?SummonTargetCache.resolveInherited(world,heart,summon,chosen):null;
        if (targeting && target==null) return;
        spawn(world,heart,attack,cast,origin,target,ModuleTargets.AttackAim.fixed(chosen));
    }

    private static void spawn(ServerLevel world,HeartBlockEntity heart,VirtualModule m,Cast cast,
                              net.minecraft.world.phys.Vec3 origin,net.minecraft.world.entity.LivingEntity target,
                              ModuleTargets.AttackAim aim) {
        long now=world.getGameTime();
        long cost = heart.isSurvivalCore() ? SurvivalTokens.castCost(m,1,SableLifeServerConfig.castTokenRate(m.type())) : 0;
        if (!heart.spendAttackTokens(cost)) return;
        boolean added = false;
        try {
            if (cast.emitter==null && !heart.modules().hurtTriggers.start(m)) return;
            var shot = new ModuleShot(world,origin,net.minecraft.world.phys.Vec3.ZERO,m,heart);
            shot.prepareOrb(heart,m,target,aim,cast.summonId,channel -> cast.pulses.put(channel,world.getGameTime()+5));
            added = world.addFreshEntity(shot);
            if (!added) return;
            cast.shots.add(shot);
            cast.fired=true;
            cast.due = now + (long)m.value("interval");
            if (m.value("orbCharge")==1) ModuleAudio.play(world,shot.getUUID(),m.soundTimeline("chargeSound"),origin);
        } finally {
            if (!added) heart.refundAttackTokens(cost);
        }
    }

    void clear() {
        for (var cast:casts.values()) {
            for (var shot : cast.shots) if (!shot.isRemoved()) shot.stopOrbSource();
        }
        casts.clear();
        if (owner != null) owner.wireless().programOutputs("energy_orb",Map.of());
        transmitting = false;
        owner = null;
    }
}
