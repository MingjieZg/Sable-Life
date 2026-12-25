package dev.sablelife.module;

import com.mojang.math.Transformation;
import dev.sablelife.attack.ModuleDamage;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.SurvivalLifeCorePolicy;
import dev.sablelife.heart.SurvivalTokens;
import dev.sablelife.mixin.RespawnDisplayAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

/** Temporary, world-fixed proximity mines owned by one active core. */
public final class ModuleSensorMine {
    private static final int MAX_ACTIVE = 64;
    private static final int SCAN_INTERVAL = 4;
    private static final int SCANS_PER_TICK = MAX_ACTIVE / SCAN_INTERVAL;
    private static final int MAX_MODEL_BYTES = 128 * 1024;
    private static final int MAX_BATCH_MODEL_BYTES = 512 * 1024;
    private static final int ARC_FRAME_INTERVAL = 2;
    private static final double BASE_DISPLAY_LIFT = .08;
    private static final float LEGACY_PLATE_SCALE = .35f;
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 DOWN = new Vec3(0, -1, 0);

    private static final class Visual extends Display.ItemDisplay {
        Visual(ServerLevel level) { super(EntityType.ITEM_DISPLAY, level); }
        @Override public boolean shouldBeSaved() { return false; }
    }

    private static final class Mine {
        final Vec3 point;
        final BlockPos position;
        final Vec3 visualPoint;
        final double arcHeight;
        Visual display;
        long nextScan;

        Mine(Vec3 point, Vec3 visualPoint, double arcHeight, Visual display, long nextScan) {
            this.point = point;
            position = BlockPos.containing(point);
            this.visualPoint = visualPoint;
            this.arcHeight = arcHeight;
            this.display = display;
            this.nextScan = nextScan;
        }
    }

    private record MineSettings(int target, double detectionRadius, double blastRadius, float damage,
                                boolean detonateOnExpiry, boolean breaksBlocks, double knockback, double verticalLaunchSpeed,
                                List<ModuleEffects.Entry> effects, MineBlastVisual blastVisual) {
        static MineSettings capture(HeartBlockEntity heart, VirtualModule module) {
            double radius = module.value("blastRadius");
            return new MineSettings((int) module.value("target"), module.value("mineDetectRadius"),
                    radius, (float) module.value("blastDamage"), module.value(ModuleFields.MINE_DETONATE_ON_EXPIRY) == 1,
                    module.value("blastBlocks") == 1,
                    module.value(ModuleFields.MINE_KNOCKBACK),
                    QuakeGeometry.launchSpeed(module.value(ModuleFields.MINE_VERTICAL_LAUNCH)),
                    ModuleEffects.forCore(heart, module), MineBlastVisual.capture(module, radius));
        }
    }

    private enum DeploymentMode {
        DIRECT, ARC, EFFECT;

        static DeploymentMode of(VirtualModule module) {
            return switch ((int) module.value(ModuleFields.MINE_DEPLOY_MODE)) {
                case 1 -> ARC;
                case 2 -> EFFECT;
                default -> DIRECT;
            };
        }
    }

    record Appearance(CompoundTag model, Vec3 offset, double lift, Transformation transform) {
        Vec3 position(ServerLevel level, Vec3 point) {
            var displayPoint = point.add(offset);
            return canDisplay(level, displayPoint) ? displayPoint : point.add(0, lift, 0);
        }
    }

    private record PendingDeployment(long startedAt, long landsAt, @Nullable Vec3 origin, Appearance appearance,
                                     List<ModuleParticles.Entry> arcTrail) {}

    private static final class Batch {
        final long armsAt;
        final long expiresAt;
        final MineSettings settings;
        final List<Mine> mines;
        @Nullable PendingDeployment pending;
        boolean armed;

        Batch(long armsAt, long expiresAt, MineSettings settings, List<Mine> mines, @Nullable PendingDeployment pending) {
            this.armsAt = armsAt;
            this.expiresAt = expiresAt;
            this.settings = settings;
            this.mines = mines;
            this.pending = pending;
        }
    }

    private static final class State {
        final VirtualModule source;
        final @Nullable UUID summonAudio;
        final List<Batch> batches = new ArrayList<>();
        boolean held;
        long activation;
        ModuleMoveSet.ActionIdentity moveAction;
        long pulseUntil;
        private int summonedOutputChannel;

        State(VirtualModule source, @Nullable UUID summonAudio) {
            this.source = source;
            this.summonAudio = summonAudio;
            this.summonedOutputChannel = (int) source.value("sensorChannel") - 1;
        }

        UUID audioId() { return summonAudio == null ? source.audioId() : summonAudio; }
        int outputChannel() { return summonAudio == null ? (int) source.value("sensorChannel") - 1 : summonedOutputChannel; }
    }

    private final Map<UUID, State> states = new LinkedHashMap<>();
    private List<VirtualModule> configured = List.of();
    private HeartBlockEntity owner;
    private long lastTick = Long.MIN_VALUE;
    private int active;
    private int scanPhase;
    private boolean outputPublished;

    /** Pending deployments reserve capacity alongside placed mines. */
    public int count() { return active; }

    public void outputChannelDeleted(int index) {
        for (var state : states.values()) {
            if (state.summonAudio != null && state.summonedOutputChannel >= index) {
                state.summonedOutputChannel = state.summonedOutputChannel == index ? -1 : state.summonedOutputChannel - 1;
            }
        }
    }

    public List<Vec3> positions(UUID module) {
        return states.values().stream().filter(state -> state.source.id().equals(module))
                .flatMap(state -> state.batches.stream()).flatMap(batch -> batch.mines.stream()).map(mine -> mine.point).toList();
    }

    public void clear() {
        states.values().forEach(this::discard);
        states.clear();
        if (outputPublished && owner != null) owner.wireless().programOutputs(VirtualModule.SENSOR_MINE, Map.of());
        configured = List.of();
        owner = null;
        lastTick = Long.MIN_VALUE;
        scanPhase = 0;
        outputPublished = false;
    }

    public void tick(HeartBlockEntity heart) {
        if (!(heart.getLevel() instanceof ServerLevel level)) return;
        var modules = heart.modules().sensorMineModules();
        if (modules.isEmpty() && states.isEmpty() && !outputPublished) return;
        if (!active(heart)) {
            clear();
            return;
        }
        long now = level.getGameTime();
        if (lastTick == now) return;
        lastTick = now;
        owner = heart;

        if (configured != modules) {
            configured = modules;
            states.values().removeIf(state -> {
                if (state.summonAudio != null || configured.contains(state.source)) return false;
                discard(state);
                return true;
            });
        }
        int scans = SCANS_PER_TICK;
        for (var it = states.values().iterator(); it.hasNext();) {
            var state = it.next();
            if (!state.source.enabled() || !ModuleAvailability.enabled(heart, state.source)) {
                discard(state);
                it.remove();
                continue;
            }
            scans = update(level, heart, state, now, scans);
            if (!active(heart)) {
                clear();
                return;
            }
            if (!state.held && state.batches.isEmpty() && now >= state.pulseUntil) it.remove();
        }

        for (var module : modules) {
            var state = states.get(module.id());
            if (!HeartModules.triggered(module, heart)) {
                if (state != null) state.held = false;
                continue;
            }
            if (state == null) {
                state = new State(module, null);
                states.put(module.id(), state);
            }
            long activation = heart.modules().moveActivation(module.id());
            var action = heart.modules().moveAction(module.id());
            if (state.held && state.activation == activation && Objects.equals(state.moveAction, action))
                continue;
            state.held = true;
            state.activation = activation;
            state.moveAction = action;
            deploy(level, heart, state, now, null, false);
        }
        publish(heart, now);
    }

    private static boolean active(HeartBlockEntity heart) {
        return heart.operational() && heart.wireless().master();
    }

    /** The caller owns the one-shot cadence. Pending and planted mines share the core's lifetime and capacity. */
    public void deploySummoned(HeartBlockEntity heart, VirtualModule module, @Nullable UUID chosenTarget, boolean tracking) {
        var emitter = module.emitter();
        if (!(heart.getLevel() instanceof ServerLevel level) || emitter == null
                || !VirtualModule.SENSOR_MINE.equals(module.type()) || !module.enabled()
                || !active(heart) || !ModuleAvailability.enabled(heart, module)
                || heart.isSurvivalCore() && !SurvivalLifeCorePolicy.allowsCast(module)
                || active >= MAX_ACTIVE || states.containsKey(emitter.audioOwner())) return;
        var state = new State(module, UUID.randomUUID());
        owner = heart;
        if (deploy(level, heart, state, level.getGameTime(), chosenTarget, tracking)) states.put(emitter.audioOwner(), state);
    }

    private boolean deploy(ServerLevel level, HeartBlockEntity heart, State state, long now,
                           @Nullable UUID chosenTarget, boolean tracking) {
        int limit = Math.min(MineSpread.MAX_BATCH, MAX_ACTIVE - active);
        if (limit <= 0) return false;
        var module = state.source;
        boolean summoned = state.summonAudio != null;
        long seed = (summoned ? module.emitter().audioOwner() : module.id()).getLeastSignificantBits() ^ now;
        var points = summoned ? MineSpread.summonedPositions(level, heart, module, chosenTarget, tracking, seed, limit)
                : MineSpread.positions(level, heart, module, seed, limit);
        var mode = DeploymentMode.of(module);
        var origin = mode == DeploymentMode.ARC ? MineSpread.launchPoint(heart, module) : null;
        if (points.isEmpty() || mode == DeploymentMode.ARC && origin == null
                || !summoned && !heart.modules().hurtTriggers.start(module)) return false;
        if (!SurvivalTokens.chargeCast(heart, module, points.size())) return false;

        var settings = MineSettings.capture(heart, module);
        long landsAt = mode == DeploymentMode.DIRECT ? now : now + (long) module.value(ModuleFields.MINE_DEPLOY_TIME);
        long armsAt = landsAt + (long) module.value("mineArmDelay");
        long expiresAt = landsAt + (long) module.value("mineLifetime");
        var mines = new ArrayList<Mine>(points.size());
        var appearance = appearance(level, module, points.size(), mode == DeploymentMode.ARC);
        var particles = module.movementParticles(mode == DeploymentMode.ARC ? "MineTrail" : "MineDeploy");
        var entries = mode != DeploymentMode.DIRECT && particles != null ? particles.particleEntries() : List.<ModuleParticles.Entry>of();
        var pending = mode == DeploymentMode.DIRECT ? null : new PendingDeployment(now, landsAt, origin, appearance,
                mode == DeploymentMode.ARC ? entries : List.of());
        if (pending != null) {
            ModuleAudio.play(level, state.audioId(), module.soundTimeline(ModuleFields.MINE_RELEASE_SOUND),
                    origin == null ? points.getFirst() : origin);
        }
        for (var point : points) {
            var visualPoint = appearance.position(level, point);
            double arcHeight = origin == null ? 0 : Math.clamp(origin.distanceTo(visualPoint) / 4, 1, 8);
            Visual visual = switch (mode) {
                case DIRECT -> display(level, visualPoint, appearance);
                case ARC -> display(level, origin, appearance);
                case EFFECT -> null;
            };
            if (mode == DeploymentMode.EFFECT) showDeploymentEffect(level, point, entries);
            mines.add(new Mine(point, visualPoint, arcHeight, visual, armsAt + scanPhase));
            scanPhase = (scanPhase + 1) % SCAN_INTERVAL;
        }
        if (origin != null && canDisplay(level, origin)) showArcTrail(level, origin, entries, 0);
        active += mines.size();
        state.batches.add(new Batch(armsAt, expiresAt, settings, mines, pending));
        if (!summoned) heart.modules().hurtTriggers.completed(module);
        return true;
    }

    static Appearance appearance(ServerLevel level, VirtualModule module, int count, boolean arc) {
        var registries = level.registryAccess();
        var model = module.displayModel(registries);
        int bytes = model.bytes();
        int limit = Math.min(MAX_MODEL_BYTES, MAX_BATCH_MODEL_BYTES / count);
        boolean customItem = bytes >= 0 && bytes <= limit && model.valid(registries);
        var tag = new CompoundTag();
        tag.put("item", customItem ? model.item : new ItemStack(Items.HEAVY_WEIGHTED_PRESSURE_PLATE).save(registries));
        tag.putString("item_display", "fixed");
        if (arc) tag.putInt("teleport_duration", ARC_FRAME_INTERVAL);
        float size = (float) module.value("displaySize");
        float view = size * 2;
        tag.putFloat("width", view);
        tag.putFloat("height", view);
        // In the vanilla fixed model, the plate's bottom is a quarter of its scale below the pivot.
        double lift = BASE_DISPLAY_LIFT + (customItem ? 0 : Math.max(0, size - LEGACY_PLATE_SCALE) * .25);
        var offset = new Vec3(module.value("displayX"), lift + module.value("displayY"), module.value("displayZ"));
        var rotation = new Quaternionf().rotationXYZ((float) Math.toRadians(module.value("displayRotX")),
                (float) Math.toRadians(module.value("displayRotY")), (float) Math.toRadians(module.value("displayRotZ")));
        var transform = new Transformation(new Vector3f(), rotation, new Vector3f(size), new Quaternionf());
        return new Appearance(tag, offset, lift, transform);
    }

    private static boolean canDisplay(ServerLevel level, Vec3 point) {
        var cell = BlockPos.containing(point);
        return level.hasChunkAt(cell) && level.getWorldBorder().isWithinBounds(cell);
    }

    private static @Nullable Visual display(ServerLevel level, Vec3 point, Appearance appearance) {
        if (!canDisplay(level, point)) return null;
        var visual = new Visual(level);
        visual.load(appearance.model());
        visual.setPos(point);
        ((RespawnDisplayAccess) (Object) visual).sablelife$transform(appearance.transform());
        return level.addFreshEntity(visual) ? visual : null;
    }

    private static void showDeploymentEffect(ServerLevel level, Vec3 point, List<ModuleParticles.Entry> particles) {
        if (particles.isEmpty()) {
            ModuleParticles.send(level, ParticleTypes.POOF, point.x, point.y + .15, point.z, 4, .12, .08, .12, .02);
            return;
        }
        for (var entry : particles) {
            ModuleParticles.send(level, entry, point.x, point.y + .15, point.z, 1, 0, 0, 0, 0);
        }
    }

    private static void showArcTrail(ServerLevel level, Vec3 point, List<ModuleParticles.Entry> particles, int index) {
        if (particles.isEmpty()) {
            ModuleParticles.send(level, ParticleTypes.SMOKE, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        } else {
            var entry = particles.get(index % particles.size());
            ModuleParticles.send(level, entry, point.x, point.y, point.z, 1, 0, 0, 0, 0);
        }
    }

    private void updateDeployment(ServerLevel level, Batch batch, PendingDeployment deployment, long now) {
        boolean landing = now >= deployment.landsAt();
        Vec3 origin = deployment.origin();
        long elapsed = now - deployment.startedAt();
        boolean move = origin != null && elapsed % ARC_FRAME_INTERVAL == 0;
        double progress = move && !landing
                ? elapsed / (double) (deployment.landsAt() - deployment.startedAt()) : 1;
        double arcWeight = 4 * progress * (1 - progress);
        int trailIndex = (int) (elapsed / ARC_FRAME_INTERVAL);
        var appearance = deployment.appearance();
        boolean landingSound = landing && origin != null;
        for (var mines = batch.mines.iterator(); mines.hasNext();) {
            var mine = mines.next();
            if (!level.hasChunkAt(mine.position) || landing && !MineSpread.isLandingValid(level, mine.point)) {
                discard(mine);
                mines.remove();
                continue;
            }
            if (landing) {
                var destination = canDisplay(level, mine.visualPoint) ? mine.visualPoint : mine.point.add(0, appearance.lift(), 0);
                if (mine.display == null || mine.display.isRemoved()) mine.display = display(level, destination, appearance);
                else mine.display.setPos(destination);
                if (landingSound) {
                    level.playSound(null, mine.position, SoundEvents.STONE_BUTTON_CLICK_ON, SoundSource.BLOCKS, .35F, 1.2F);
                    landingSound = false;
                }
            } else if (move && mine.display != null && !mine.display.isRemoved()) {
                // An arc is an animation between locked sites. Moving blocks do not intercept it.
                var point = origin.lerp(mine.visualPoint, progress).add(0, mine.arcHeight * arcWeight, 0);
                if (canDisplay(level, point)) {
                    mine.display.setPos(point);
                    showArcTrail(level, point, deployment.arcTrail(), trailIndex++);
                } else {
                    mine.display.discard();
                    mine.display = null;
                }
            }
        }
        if (landing) batch.pending = null;
    }

    /** Discard unloaded mines and defer excess scans, without requesting chunk tickets. */
    private int update(ServerLevel level, HeartBlockEntity heart, State state, long now, int scans) {
        for (var batches = state.batches.iterator(); batches.hasNext();) {
            var batch = batches.next();
            if (batch.pending != null) {
                updateDeployment(level, batch, batch.pending, now);
                if (batch.mines.isEmpty()) {
                    batches.remove();
                    continue;
                }
                if (batch.pending != null) continue;
            }
            boolean expired = now >= batch.expiresAt;
            for (var mines = batch.mines.iterator(); mines.hasNext();) {
                var mine = mines.next();
                if (!level.hasChunkAt(mine.position) || (expired && !batch.settings.detonateOnExpiry())) {
                    discard(mine);
                    mines.remove();
                    continue;
                }
                // Lifetime and arming both start at placement. Arming only gates proximity scans.
                if (!expired) {
                    if (now < batch.armsAt) continue;
                    if (!batch.armed) {
                        batch.armed = true;
                        ModuleAudio.play(level, state.audioId(), state.source.soundTimeline("mineArmSound"), mine.point);
                    }
                    if (scans == 0 || now < mine.nextScan) continue;
                    mine.nextScan = now + SCAN_INTERVAL;
                    scans--;
                    if (targets(level, heart, mine.point, batch.settings.detectionRadius(), batch.settings.target()).isEmpty())
                        continue;
                }

                discard(mine);
                mines.remove();
                detonate(level, heart, state, mine.point, batch.settings);
                state.pulseUntil = Math.max(state.pulseUntil, now + (long) state.source.value("minePulse"));
                if (!active(heart)) return scans;
            }
            if (batch.mines.isEmpty()) batches.remove();
        }
        return scans;
    }

    private static List<LivingEntity> targets(ServerLevel level, HeartBlockEntity heart, Vec3 point,
                                              double radius, int targetMode) {
        return ModuleTargets.query(level, heart.creatureId(), new AABB(point, point).inflate(radius),
                candidate -> ModuleTargets.matches(candidate, targetMode)
                        && candidate.getBoundingBox().distanceToSqr(point) <= radius * radius);
    }

    private static void detonate(ServerLevel level, HeartBlockEntity heart, State state, Vec3 point,
                                 MineSettings settings) {
        var module = state.source;
        double radius = settings.blastRadius();
        float damage = settings.damage();
        double knockback = settings.knockback();
        double launchSpeed = settings.verticalLaunchSpeed();
        var effects = settings.effects();
        if (damage > 0 || knockback > 0 || launchSpeed > 0 || !effects.isEmpty()) {
            var source = ModuleDamage.blast(level, null);
            for (var target : targets(level, heart, point, radius, settings.target())) {
                boolean affected = damage > 0
                        ? ModuleDamage.hurt(target, source, damage, heart, module)
                        : !target.isInvulnerableTo(source) && (!(target instanceof ModuleTargets.LifeTarget life)
                                || CoreRelations.damageAllowed(life.core(), heart.creatureId()));
                if (!affected || !target.isAlive()) continue;
                if (knockback > 0) target.knockback(knockback, point.x - target.getX(), point.z - target.getZ());
                double lift = launchSpeed > 0 ? launchSpeed - target.getDeltaMovement().y : 0;
                if (lift > 0) ModuleTargets.attackPush(target, new Vec3(0, lift, 0));
                if (knockback > 0 || lift > 0) target.hurtMarked = true;
                if (!effects.isEmpty()) ModuleEffects.apply(target, effects, null);
            }
        }
        // Reserve a loaded margin for the native terrain blast and neighboring block updates.
        if (settings.breaksBlocks() && SurvivalLifeCorePolicy.allowsTerrainBreaking(heart)) {
            double reach = radius + 2;
            if (level.hasChunksAt(BlockPos.containing(point.subtract(reach, 0, reach)),
                    BlockPos.containing(point.add(reach, 0, reach)))) {
                var terrain = new ModuleTerrainExplosion(heart.creatureId());
                float size = (float) radius / 2;
                var sound = Holder.direct(SoundEvents.EMPTY);
                if (settings.blastVisual().custom()) {
                    level.explode(null, null, terrain, point.x, point.y, point.z, size, false,
                            Level.ExplosionInteraction.TNT, false, ParticleTypes.POOF, ParticleTypes.POOF, sound);
                } else {
                    level.explode(null, null, terrain, point.x, point.y, point.z, size, false,
                            Level.ExplosionInteraction.TNT, ParticleTypes.POOF, ParticleTypes.POOF, sound);
                }
            }
        }
        settings.blastVisual().emit(level, point);
        ModuleAudio.play(level, state.audioId(), module.soundTimeline(ModuleFields.MINE_TRIGGER_SOUND), point);
        heart.modules().surfaceFields.impact(heart, module, point, UP, DOWN);
    }

    private void publish(HeartBlockEntity heart, long now) {
        Map<Integer, Integer> powers = null;
        Map<UUID, Map<Integer, Integer>> details = null;
        for (var state : states.values()) {
            if (now >= state.pulseUntil) continue;
            int channel = state.outputChannel();
            int power = (int) state.source.value("sensorPower");
            if (channel < 0 || power <= 0) continue;
            if (powers == null) {
                powers = new HashMap<>();
                details = new HashMap<>();
            }
            powers.merge(channel, power, Math::max);
            details.computeIfAbsent(state.source.id(), ignored -> new HashMap<>()).merge(channel, power, Math::max);
        }
        if (powers == null) {
            if (outputPublished) heart.wireless().programOutputs(VirtualModule.SENSOR_MINE, Map.of());
            outputPublished = false;
            return;
        }
        heart.wireless().programOutputs(VirtualModule.SENSOR_MINE, powers, details);
        outputPublished = true;
    }

    private void discard(State state) {
        for (var batch : state.batches) batch.mines.forEach(this::discard);
        state.batches.clear();
        if (state.summonAudio != null && owner != null && owner.getLevel() instanceof ServerLevel level)
            ModuleAudio.stop(level, state.summonAudio);
    }

    private void discard(Mine mine) {
        if (mine.display != null) mine.display.discard();
        active--;
    }
}
