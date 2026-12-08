package dev.sablelife.module;

import com.mojang.math.Transformation;
import dev.sablelife.attack.ModuleDamage;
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
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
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
    private static final Vec3 UP = new Vec3(0, 1, 0);
    private static final Vec3 DOWN = new Vec3(0, -1, 0);

    private static final class Visual extends Display.ItemDisplay {
        Visual(ServerLevel level) { super(EntityType.ITEM_DISPLAY, level); }
        @Override public boolean shouldBeSaved() { return false; }
    }

    private static final class Mine {
        final Vec3 point;
        final BlockPos position;
        final Visual display;
        long nextScan;

        Mine(Vec3 point, Visual display, long nextScan) {
            this.point = point;
            position = BlockPos.containing(point);
            this.display = display;
            this.nextScan = nextScan;
        }
    }

    private record MineSettings(int target, double detectionRadius, double blastRadius, float damage,
                                boolean breaksBlocks) {
        static MineSettings capture(VirtualModule module) {
            return new MineSettings((int) module.value("target"), module.value("mineDetectRadius"),
                    module.value("blastRadius"), (float) module.value("blastDamage"), module.value("blastBlocks") == 1);
        }
    }

    private static final class Batch {
        final long armsAt;
        final long expiresAt;
        final MineSettings settings;
        final List<Mine> mines;
        boolean armed;

        Batch(long armsAt, long expiresAt, MineSettings settings, List<Mine> mines) {
            this.armsAt = armsAt;
            this.expiresAt = expiresAt;
            this.settings = settings;
            this.mines = mines;
        }
    }

    private static final class State {
        final VirtualModule source;
        final List<Batch> batches = new ArrayList<>();
        boolean held;
        long activation;
        ModuleMoveSet.ActionIdentity moveAction;
        long pulseUntil;

        State(VirtualModule source) { this.source = source; }
    }

    private final Map<UUID, State> states = new LinkedHashMap<>();
    private List<VirtualModule> configured = List.of();
    private HeartBlockEntity owner;
    private long lastTick = Long.MIN_VALUE;
    private int active;
    private int scanPhase;
    private boolean outputPublished;

    public int count() { return active; }

    public List<Vec3> positions(UUID module) {
        var state = states.get(module);
        if (state == null) return List.of();
        return state.batches.stream().flatMap(batch -> batch.mines.stream()).map(mine -> mine.point).toList();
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
                if (configured.contains(state.source)) return false;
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
                state = new State(module);
                states.put(module.id(), state);
            }
            long activation = heart.modules().moveActivation(module.id());
            var action = heart.modules().moveAction(module.id());
            if (state.held && state.activation == activation && Objects.equals(state.moveAction, action))
                continue;
            state.held = true;
            state.activation = activation;
            state.moveAction = action;
            deploy(level, heart, state, now);
        }
        publish(heart, now);
    }

    private static boolean active(HeartBlockEntity heart) {
        return heart.operational() && heart.wireless().master();
    }

    private void deploy(ServerLevel level, HeartBlockEntity heart, State state, long now) {
        int limit = Math.min(MineSpread.MAX_BATCH, MAX_ACTIVE - active);
        if (limit <= 0) return;
        var module = state.source;
        long seed = module.id().getLeastSignificantBits() ^ now;
        var points = MineSpread.positions(level, heart, module, seed, limit);
        if (points.isEmpty() || !heart.modules().hurtTriggers.start(module)) return;
        if (!SurvivalTokens.chargeCast(heart, module, points.size())) return;

        var settings = MineSettings.capture(module);
        long armsAt = now + (long) module.value("mineArmDelay");
        long expiresAt = now + (long) module.value("mineLifetime");
        var mines = new ArrayList<Mine>(points.size());
        var model = displayTag(level, module, points.size());
        var offset = new Vec3(module.value("displayX"), .08 + module.value("displayY"), module.value("displayZ"));
        var rotation = new Quaternionf().rotationXYZ((float) Math.toRadians(module.value("displayRotX")),
                (float) Math.toRadians(module.value("displayRotY")), (float) Math.toRadians(module.value("displayRotZ")));
        float size = (float) module.value("displaySize");
        var transform = new Transformation(new Vector3f(), rotation, new Vector3f(size), new Quaternionf());
        for (var point : points) {
            var visualPoint = point.add(offset);
            var visualCell = BlockPos.containing(visualPoint);
            if (!level.hasChunkAt(visualCell) || !level.getWorldBorder().isWithinBounds(visualCell))
                visualPoint = point.add(0, .08, 0);
            var visual = display(level, visualPoint, model, transform);
            mines.add(new Mine(point, visual, armsAt + scanPhase));
            scanPhase = (scanPhase + 1) % SCAN_INTERVAL;
        }
        active += mines.size();
        state.batches.add(new Batch(armsAt, expiresAt, settings, mines));
        heart.modules().hurtTriggers.completed(module);
    }

    private static CompoundTag displayTag(ServerLevel level, VirtualModule module, int count) {
        var registries = level.registryAccess();
        var model = module.displayModel(registries);
        int bytes = model.bytes();
        int limit = Math.min(MAX_MODEL_BYTES, MAX_BATCH_MODEL_BYTES / count);
        var tag = new CompoundTag();
        tag.put("item", bytes >= 0 && bytes <= limit && model.valid(registries)
                ? model.item : new ItemStack(Items.HEAVY_WEIGHTED_PRESSURE_PLATE).save(registries));
        tag.putString("item_display", "fixed");
        float view = (float) module.value("displaySize") * 2;
        tag.putFloat("width", view);
        tag.putFloat("height", view);
        return tag;
    }

    private static Visual display(ServerLevel level, Vec3 point, CompoundTag model, Transformation transform) {
        if (!level.hasChunkAt(BlockPos.containing(point))) return null;
        var visual = new Visual(level);
        visual.load(model);
        visual.setPos(point);
        ((RespawnDisplayAccess) (Object) visual).sablelife$transform(transform);
        return level.addFreshEntity(visual) ? visual : null;
    }

    /** Discard unloaded mines and defer excess scans, without requesting chunk tickets. */
    private int update(ServerLevel level, HeartBlockEntity heart, State state, long now, int scans) {
        for (var batches = state.batches.iterator(); batches.hasNext();) {
            var batch = batches.next();
            boolean expired = now >= batch.expiresAt;
            for (var mines = batch.mines.iterator(); mines.hasNext();) {
                var mine = mines.next();
                if (expired || !level.hasChunkAt(mine.position)) {
                    discard(mine);
                    mines.remove();
                    continue;
                }
                if (now < batch.armsAt) continue;
                if (!batch.armed) {
                    batch.armed = true;
                    ModuleAudio.play(level, state.source, "mineArmSound", mine.point);
                }
                if (scans == 0 || now < mine.nextScan) continue;
                mine.nextScan = now + SCAN_INTERVAL;
                scans--;
                if (targets(level, heart, mine.point, batch.settings.detectionRadius(), batch.settings.target()).isEmpty())
                    continue;

                discard(mine);
                mines.remove();
                detonate(level, heart, state.source, mine.point, batch.settings);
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

    private static void detonate(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Vec3 point,
                                 MineSettings settings) {
        double radius = settings.blastRadius();
        float damage = settings.damage();
        if (damage > 0) {
            var source = ModuleDamage.blast(level, null);
            for (var target : targets(level, heart, point, radius, settings.target()))
                ModuleDamage.hurt(target, source, damage, heart, module);
        }
        // Reserve a loaded margin for the native terrain blast and neighboring block updates.
        if (settings.breaksBlocks() && SurvivalLifeCorePolicy.allowsTerrainBreaking(heart)) {
            double reach = radius + 2;
            if (level.hasChunksAt(BlockPos.containing(point.subtract(reach, 0, reach)),
                    BlockPos.containing(point.add(reach, 0, reach))))
                level.explode(null, null, new ModuleTerrainExplosion(heart.creatureId()), point.x, point.y, point.z,
                        (float) radius / 2, false, Level.ExplosionInteraction.TNT, ParticleTypes.POOF,
                        ParticleTypes.POOF, Holder.direct(SoundEvents.EMPTY));
        }
        level.sendParticles(ParticleTypes.EXPLOSION, point.x, point.y + .15, point.z, 1, 0, 0, 0, 0);
        heart.modules().surfaceFields.impact(heart, module, point, UP, DOWN);
    }

    private void publish(HeartBlockEntity heart, long now) {
        Map<Integer, Integer> powers = null;
        Map<UUID, Map<Integer, Integer>> details = null;
        for (var state : states.values()) {
            if (now >= state.pulseUntil) continue;
            int channel = (int) state.source.value("sensorChannel") - 1;
            int power = (int) state.source.value("sensorPower");
            if (channel < 0 || power <= 0) continue;
            if (powers == null) {
                powers = new HashMap<>();
                details = new HashMap<>();
            }
            powers.merge(channel, power, Math::max);
            details.put(state.source.id(), Map.of(channel, power));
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
    }

    private void discard(Mine mine) {
        if (mine.display != null) mine.display.discard();
        active--;
    }
}
