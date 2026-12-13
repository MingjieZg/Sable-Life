package dev.sablelife.module;

import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.attack.ModuleShot;
import dev.sablelife.attack.ProjectileBudget;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.diagnostics.CoreProfiler;
import dev.sablelife.diagnostics.CoreProfiler.Work;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.heart.SurvivalTokens;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.*;
import org.jetbrains.annotations.Nullable;
import java.util.*;
import java.util.stream.Stream;

/** A frozen fan of hover positions, followed by individually homing projectiles. */
public final class ModuleHoming {
    private static final class State { long due; final List<ModuleShot> shots = new ArrayList<>(); }

    /** Shared only by shots from the same deployment attempt. */
    public static final class Salvo {
        private final Set<UUID> claimedTargets = new HashSet<>();
        private boolean launched;

        public boolean recordLaunch(UUID claimedTarget) {
            if (claimedTarget != null) claimedTargets.add(claimedTarget);
            if (launched) return false;
            launched = true;
            return true;
        }
    }

    /** Each summon member has its own salvo and cadence, using the shared projectile budget. */
    public static final class Summoned {
        private final Map<UUID, State> emitters = new HashMap<>();
        private ServerLevel level;

        public void tick(HeartBlockEntity heart, VirtualModule module, @Nullable UUID chosenTarget, boolean tracking) {
            var emitter = module.emitter();
            if (!(heart.getLevel() instanceof ServerLevel server) || emitter == null
                    || !heart.wireless().master() || tracking && chosenTarget == null) return;
            if (level != server) {
                clear();
                level = server;
            }
            long now = server.getGameTime();
            var state = emitters.computeIfAbsent(module.audioId(), id -> new State());
            state.shots.removeIf(ModuleShot::isRemoved);
            if (!state.shots.isEmpty() || now < state.due) return;
            state.due = now + 10;

            // Wait for the whole formation so its geometry and Energy cost agree.
            if (!ProjectileBudget.canSpawn(server, heart.creatureId(), (int) module.value("homingCount"))) return;
            var origin = emitter.position();
            var aim = tracking ? ModuleTargets.AttackAim.fixed(chosenTarget) : null;
            List<Vec3> points;
            long preflight = CoreProfiler.begin(server.getServer());
            try {
                points = formation(heart, module);
                double margin = module.value("projectileHitbox") * .5;
                if (points.stream().anyMatch(point -> !ModuleShot.loadedProjectilePath(server, origin, point, margin))) return;
                boolean hasTarget = aim == null ? hasHoverTarget(server, heart, module, points)
                        : launchTargets(server, heart, module, origin, origin, aim, false).findFirst().isPresent();
                if (!hasTarget) return;
            } finally {
                if (preflight != 0) CoreProfiler.endWork(heart, Work.HOMING_PREFLIGHT, preflight, 1);
            }
            int rate = heart.isSurvivalCore() ? SableLifeServerConfig.castTokenRate(module.type()) : 0;
            long cost = SurvivalTokens.homingCost(module, points.size(), rate);
            if (!heart.spendAttackTokens(cost)) return;

            long deployment = CoreProfiler.begin(server.getServer());
            try {
                deploySalvo(server, heart, module, origin, points, aim, state.shots);
                if (!state.shots.isEmpty()) ModuleAudio.play(server, module, "chargeSound", origin);
                state.due = nextDue(now, module);
            } finally {
                heart.refundAttackTokens(cost - SurvivalTokens.homingCost(module, state.shots.size(), rate));
                if (deployment != 0) CoreProfiler.endWork(heart, Work.HOMING_DEPLOY, deployment, state.shots.isEmpty() ? 0 : 1);
            }
        }

        public void stop(UUID emitter) {
            var state = emitters.remove(emitter);
            if (state == null) return;
            if (level != null) ModuleAudio.stop(level, emitter);
            for (var shot : state.shots) {
                shot.discard();
                if (level != null) ModuleAudio.stop(level, shot.getUUID());
            }
        }

        public void clear() {
            for (var emitter : List.copyOf(emitters.keySet())) stop(emitter);
            level = null;
        }
    }

    private final Map<UUID,State> states = new HashMap<>();
    private ServerLevel currentLevel;
    private void stop(UUID id,State state) {
        state.shots.forEach(ModuleShot::discard);
        if(currentLevel!=null) for(var player:currentLevel.players()) {
            net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,new ModuleNetworking.ModuleSound(id,"",true,Vec3.ZERO,0,1));
            for(var shot:state.shots) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,new ModuleNetworking.ModuleSound(shot.getUUID(),"",true,Vec3.ZERO,0,1));
        }
    }
    public void clear() { states.forEach(this::stop); states.clear(); currentLevel=null; }
    public static List<Vec3> formation(HeartBlockEntity heart, VirtualModule m) {
        var origin=ModuleCombat.origin(heart,m,true); var forward=ModuleCombat.direction(heart,m).normalize();
        var center=origin.add(forward.scale(m.value("homingOffset"))).add(0,m.value("homingHeight"),0);
        var orientation = m.emitter() != null ? m.emitter().rotation()
                : new org.joml.Quaterniond(m.anchors().getFirst().body(heart).logicalPose().orientation());
        return DeploymentFormation.points(center,forward,orientation,(int)m.value("homingPlane"),(int)m.value("homingCount"),m.value("homingOffset"),m.value("homingFan"),Double.NaN,m.value("homingRotation"),m.value("homingVerticalRotation"));
    }
    public static List<LivingEntity> targets(ServerLevel level, HeartBlockEntity heart, VirtualModule m, Vec3 center) {
        return launchTargets(level, heart, m, center, center, null);
    }

    public static List<LivingEntity> targets(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 center, UUID inherited) {
        var current = ModuleTargets.attackAim(heart, module);
        var preferred = current != null && current.id().equals(inherited) ? current : ModuleTargets.AttackAim.fixed(inherited);
        return launchTargets(level, heart, module, center, center, preferred);
    }

    public static List<LivingEntity> launchTargets(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                                    Vec3 center, Vec3 shooter, ModuleTargets.AttackAim aim) {
        boolean multiple = module.value("targetMultiple") == 1;
        return launchTargets(level, heart, module, center, shooter, aim, multiple).limit(multiple ? 64 : 1).toList();
    }

    public static LivingEntity automaticLaunchTarget(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                                       Vec3 hover, Vec3 shooter, Salvo salvo) {
        var targets = launchTargets(level, heart, module, hover, shooter, null, false).iterator();
        if (!targets.hasNext()) return null;
        var best = targets.next();
        if (salvo == null || !salvo.claimedTargets.contains(best.getUUID())) return best;
        while (targets.hasNext()) {
            var target = targets.next();
            if (!salvo.claimedTargets.contains(target.getUUID())) return target;
        }
        return best;
    }

    private static Stream<LivingEntity> launchTargets(ServerLevel level, HeartBlockEntity heart, VirtualModule module,
                                                       Vec3 center, Vec3 shooter, ModuleTargets.AttackAim aim, boolean multiple) {
        double range = module.value("targetRange");
        var bounds = new AABB(center, center).inflate(range);
        java.util.function.ToDoubleFunction<LivingEntity> distance = target ->
                ModuleTargets.attackPoint(level, heart, module, target, aim).distanceToSqr(center);
        java.util.function.Predicate<LivingEntity> eligible = target -> eligible(target, module) && distance.applyAsDouble(target) <= range * range;
        var order = ModuleTargets.comparator(heart, distance);
        return ModuleTargets.attackResults(level, heart, module, bounds, eligible, order,
                target -> canCheckSight(level, module, shooter, target)
                        && ModuleTargets.attackVisible(level, heart, module, shooter, target, aim) ? target : null,
                aim, multiple, false);
    }

    private static boolean canCheckSight(ServerLevel level, VirtualModule module, Vec3 from, LivingEntity target) {
        return module.emitter() == null || !SightMemory.enabled(module)
                || ModuleShot.loadedProjectilePath(level, from, SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter()), 0);
    }

    private static boolean hasHoverTarget(ServerLevel level, HeartBlockEntity heart, VirtualModule module, List<Vec3> points) {
        double range = module.value("targetRange");
        double squaredRange = range * range;
        boolean requireSight = SightMemory.enabled(module);
        var probes = requireSight && points.size() > 1 ? points.stream().distinct().toList() : points;
        var owner = heart.creatureId();
        var bounds = new AABB(probes.getFirst(), probes.getFirst());
        for (int i = 1; i < probes.size(); i++) {
            var point = probes.get(i);
            bounds = bounds.minmax(new AABB(point, point));
        }
        // Only gate deployment here. Each shot makes its own selection after it has finished charging.
        for (var target : ModuleTargets.query(level, owner, bounds.inflate(range), candidate -> eligible(candidate, module))) {
            var targetPoint = SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter());
            for (var point : probes) {
                if (targetPoint.distanceToSqr(point) <= squaredRange
                        && (!requireSight || canCheckSight(level, module, point, target)
                        && ModuleTargets.visible(level, owner, point, target))) return true;
            }
        }
        return false;
    }

    public static boolean targetInRange(ServerLevel level, VirtualModule module, Vec3 center, LivingEntity target) {
        double range = module.value("targetRange");
        return !target.isRemoved() && eligible(target, module)
                && dev.sablelife.compat.sable.SableBodyProbe.toWorld(level, target.getBoundingBox().getCenter()).distanceToSqr(center) <= range * range;
    }
    public static boolean eligible(LivingEntity e,VirtualModule m) {
        return ModuleTargets.matches(e,m);
    }
    public void tick(HeartBlockEntity heart) {
        if(!(heart.getLevel() instanceof ServerLevel level)) return;
        currentLevel=level;
        var active=new HashSet<UUID>(); long now=level.getGameTime();
        for(var m:heart.modules().all()) {
            if(!m.type().equals("homing") || heart.health().state()!=HeartState.ALIVE || !heart.wireless().master() || !HeartModules.status(m,heart).equals("valid")) continue;
            active.add(m.id()); var s=states.computeIfAbsent(m.id(),ignored -> {
                var restored=new State();
                for(var entity:level.getAllEntities()) if(entity instanceof ModuleShot shot && !shot.summonedHomingProjectile()
                        && m.id().equals(shot.homingModule()) && heart.creatureId().equals(shot.attackOwner())) restored.shots.add(shot);
                if (!restored.shots.isEmpty()) {
                    var salvo = new Salvo();
                    restored.shots.forEach(shot -> shot.joinHomingSalvo(salvo));
                }
                return restored;
            }); s.shots.removeIf(ModuleShot::isRemoved);
            if(s.shots.isEmpty()) heart.modules().hurtTriggers.completed(m);
            if(!s.shots.isEmpty() || now<s.due || !HeartModules.triggered(m,heart)) continue;
            long preflight = CoreProfiler.begin(level.getServer());
            Vec3 center;
            ModuleTargets.AttackAim inherited;
            List<Vec3> points;
            boolean hasTarget;
            try {
                center = ModuleCombat.origin(heart, m, true);
                inherited = ModuleTargets.attackAim(heart, m);
                points = formation(heart, m);
                hasTarget = inherited == null ? hasHoverTarget(level, heart, m, points)
                        : launchTargets(level, heart, m, center, center, inherited, false).findFirst().isPresent();
            } finally {
                if (preflight != 0) CoreProfiler.endWork(heart, Work.HOMING_PREFLIGHT, preflight, 1);
            }
            if(!hasTarget) { s.due=now+10; continue; }
            if (!heart.modules().hurtTriggers.start(m)) continue;
            int rate = heart.isSurvivalCore() ? SableLifeServerConfig.castTokenRate(m.type()) : 0;
            long cost = SurvivalTokens.homingCost(m, points.size(), rate);
            if (!heart.spendAttackTokens(cost)) continue;
            long deployment = CoreProfiler.begin(level.getServer());
            try {
                deploySalvo(level, heart, m, center, points, inherited, s.shots);
                if (!s.shots.isEmpty()) ModuleAudio.playMarked(level, heart, m, "chargeSound", center);
                s.due=nextDue(now,m);
            } finally {
                if (rate != 0 && s.shots.size() != points.size())
                    heart.refundAttackTokens(cost - SurvivalTokens.homingCost(m, s.shots.size(), rate));
                if (deployment != 0) CoreProfiler.endWork(heart, Work.HOMING_DEPLOY, deployment, s.shots.isEmpty() ? 0 : 1);
            }
        }
        for(var id:List.copyOf(states.keySet())) if(!active.contains(id)) stop(id,states.remove(id));
    }

    private static long nextDue(long now, VirtualModule module) {
        return now + (long) module.value("homingDeploy") + (long) module.value("chargeTime") + (long) module.value("interval");
    }

    private static void deploySalvo(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 center,
                                    List<Vec3> points, ModuleTargets.AttackAim aim, List<ModuleShot> spawned) {
        var salvo = new Salvo();
        for (int index = 0; index < points.size(); index++) {
            var shot = ModuleShot.homingWithAim(level, points.get(index), center, module, heart, index, aim);
            shot.joinHomingSalvo(salvo);
            if (level.addFreshEntity(shot)) spawned.add(shot);
        }
    }
    public static void preview(net.minecraft.server.level.ServerPlayer player,HeartBlockEntity heart,VirtualModule m) {
        var level=(ServerLevel)player.level();
        var origin=ModuleCombat.origin(heart,m,true);
        for(var point:formation(heart,m)) {
            int steps=Math.clamp((int)Math.ceil(origin.distanceTo(point)*4),2,128);
            for(int i=0;i<=steps;i++) { var p=origin.lerp(point,i/(double)steps); level.sendParticles(player,net.minecraft.core.particles.ParticleTypes.END_ROD,true,p.x,p.y,p.z,1,0,0,0,0); }
            level.sendParticles(player,net.minecraft.core.particles.ParticleTypes.END_ROD,true,point.x,point.y,point.z,8,.15,.15,.15,0);
        }
        player.displayClientMessage(net.minecraft.network.chat.Component.translatable("dashboard.sablelife.homing_help"),true);
    }
}
