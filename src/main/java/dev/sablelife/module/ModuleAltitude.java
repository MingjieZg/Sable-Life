package dev.sablelife.module;

import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Only the winning controller may apply a vertical impulse to this connected machine. */
public final class ModuleAltitude {
    private static final double DT = PhysicsModuleSupport.DT;
    private static final double TRAVEL_TOLERANCE = 1e-3; // blocks over a physics step
    private static final double AIR_CLEARANCE = .5;

    private record SurfaceRecovery(VirtualModule controller, PhysicsModuleSupport.Body body, Vec3 position, Vec3 velocity, double surface) {}
    private final ModuleAutoFacing targets = new ModuleAutoFacing();
    private final Map<UUID,String> states = new HashMap<>();
    private final HashSet<UUID> failed = new HashSet<>();
    private VirtualModule active;
    private ModuleAnchor anchor;
    private int mode, revision;
    private long activation, lastTick = Long.MIN_VALUE;
    private double base, fallback = Double.NaN, compensation, predicted = Double.NaN;
    private CompoundTag saved = new CompoundTag();
    private BlockPos sampled;
    private double ground, lastY;
    private AltitudeEnvironment.Water water;

    public static boolean visible(VirtualModule m, String key) {
        int mode = (int)m.value("altMode");
        return switch (key) {
            case "facingSource", "facingCreative", "lineOfSight" -> mode == 1;
            case "facingSensor" -> mode == 1 && m.value("facingSource") == 1;
            case "target", "facingRange" -> mode == 1 && m.value("facingSource") != 1;
            case SightMemory.FIELD -> mode == 1 && m.value("facingSource") == 0 && SightMemory.configurable(m);
            case "altOffset" -> mode <= 1;
            case "altClearance", "altAhead" -> mode == 2;
            case "altAheadRange" -> mode == 2 && m.value("altAhead") == 1;
            case "altDepth" -> mode == 3;
            case "altAmplitude", "altPeriod" -> m.value("altBob") == 1;
            default -> true;
        };
    }

    String status(UUID id) { return states.getOrDefault(id,"idle"); }
    CompoundTag save() { return saved.copy(); }
    void load(CompoundTag tag) {
        clear();
        forgetHold();
        if (tag.hasUUID("Module") && tag.hasUUID("Body") && tag.contains("Y",99) && Double.isFinite(tag.getDouble("Y"))) {
            saved.putUUID("Module",tag.getUUID("Module"));
            saved.putUUID("Body",tag.getUUID("Body"));
            saved.putLong("Offset",tag.getLong("Offset"));
            saved.putDouble("Y",tag.getDouble("Y"));
        }
    }
    void clear() {
        active = null;
        states.clear();
        targets.clear();
        lastTick = Long.MIN_VALUE;
        failed.clear();
    }

    // Only carry velocity from a controller that actually owned the preceding tick.
    boolean controlling(HeartBlockEntity heart) {
        return active != null && lastTick == heart.getLevel().getGameTime() - 1
                && heart.modules().find(active.id()) == active && HeartModules.triggered(active, heart);
    }

    void forgetHold() {
        saved = new CompoundTag();
    }

    void tick(HeartBlockEntity heart, List<VirtualModule> modules, boolean blocked) {
        if (modules.isEmpty() && active == null && saved.isEmpty()) return;
        if (!(heart.getLevel() instanceof ServerLevel level) || lastTick == level.getGameTime()) return;
        lastTick = level.getGameTime();
        states.clear();
        if (revision != heart.modules().revision()) {
            revision = heart.modules().revision();
            failed.clear();
            sampled = null;
            targets.clear();
        }
        VirtualModule winner = null;
        SurfaceRecovery recovery = null;
        PhysicsModuleSupport.Body selected = null;
        Vec3 position = null, velocity = null;
        boolean unavailable = false;
        for (var m : modules) {
            if (failed.contains(m.id())) {
                states.put(m.id(),"unavailable");
                continue;
            }
            try {
                if (!HeartModules.triggered(m,heart)) continue;
                if (blocked) {
                    states.put(m.id(),"paused");
                    continue;
                }
                // Only a Move Set action can supersede an eligible earlier controller.
                if (winner != null && (winner.value("trigger") == 4 || m.value("trigger") != 4)) {
                    states.put(m.id(),"waiting");
                    continue;
                }
                var body = PhysicsModuleSupport.body(heart,m);
                var point = m.anchors().getFirst().world(heart,false);
                var speed = body == null ? null : body.velocity();
                if (body == null || !PhysicsModuleSupport.finite(point) || !PhysicsModuleSupport.finite(speed)
                        || !level.hasChunkAt(BlockPos.containing(point))) {
                    states.put(m.id(),"unavailable");
                    unavailable = true;
                    continue;
                }
                int medium = (int)m.value("altMedium");
                var cell = BlockPos.containing(point);
                var fluid = medium == 0 ? net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState()
                        : AltitudeEnvironment.fluidAt(level, cell, point.y);
                boolean submerged = fluid.is(net.minecraft.tags.FluidTags.WATER);
                if (medium == 2 && !submerged || medium == 1 && !fluid.isEmpty()) {
                    states.put(m.id(),"medium");
                    if (medium == 1 && m.value("altMode") == 1 && recovery == null && submerged) {
                        // A normal controller for the current medium always gets first choice.
                        // Only use an open water column from the mark, never climb through a flooded roof.
                        double surface = AltitudeEnvironment.openWaterSurface(level,cell.getX(),cell.getZ());
                        if (Double.isFinite(surface) && AltitudeEnvironment.waterTop(level,point) == surface)
                            recovery = new SurfaceRecovery(m,body,point,speed,surface);
                    }
                    continue;
                }
                if (winner != null) states.put(winner.id(),"waiting");
                winner = m;
                selected = body;
                position = point;
                velocity = speed;
            } catch (RuntimeException | LinkageError failure) {
                suspend(m, failure);
            }
        }
        if (winner == null && recovery == null) {
            if (!blocked && !unavailable && !saved.isEmpty()) {
                heart.setChanged();
                forgetHold();
            }
            if (active != null) targets.clear();
            active = null;
            return;
        }
        double recoverySurface = Double.NaN;
        if (winner == null) {
            winner = recovery.controller();
            selected = recovery.body();
            position = recovery.position();
            velocity = recovery.velocity();
            recoverySurface = recovery.surface();
        }
        try {
            control(level,heart,winner,selected,position,velocity,recoverySurface);
        } catch (RuntimeException | LinkageError failure) {
            // Do not apply a second impulse this tick if part of the connected chain already moved.
            suspend(winner, failure);
            active = null;
            targets.clear();
        }
    }

    private void suspend(VirtualModule module, Throwable failure) {
        states.put(module.id(),"unavailable");
        if (failed.add(module.id())) com.mojang.logging.LogUtils.getLogger().warn(
                "Suspended altitude controller {} until the next edit or reload", module.id(), failure);
    }

    private void control(ServerLevel level, HeartBlockEntity heart, VirtualModule m,
                         PhysicsModuleSupport.Body body, Vec3 point, Vec3 v, double recoverySurface) {
        var mark = m.anchors().getFirst();
        int medium = (int)m.value("altMedium");
        long move = m.value("trigger") == 4 ? heart.modules().moveActivation(m.id()) : 0;
        if (active != m || !mark.equals(anchor) || mode != m.value("altMode") || activation != move) {
            active = m;
            anchor = mark;
            mode = (int)m.value("altMode");
            activation = move;
            targets.clear();
            fallback = predicted = Double.NaN;
            compensation = 0;
            sampled = null;
            boolean restore = mode == 0 && m.value("trigger") != 4 && saved.hasUUID("Module") && m.id().equals(saved.getUUID("Module"))
                    && mark.bodyId().equals(saved.getUUID("Body")) && mark.offset().asLong() == saved.getLong("Offset");
            base = restore ? saved.getDouble("Y") : point.y;
            if (!restore) {
                boolean dirty = !saved.isEmpty();
                saved = new CompoundTag();
                if (mode == 0 && m.value("trigger") != 4) {
                    saved.putUUID("Module",m.id());
                    saved.putUUID("Body",mark.bodyId());
                    saved.putLong("Offset",mark.offset().asLong());
                    saved.putDouble("Y",base);
                    dirty = true;
                }
                if (dirty) heart.setChanged();
            }
        }
        var cell = BlockPos.containing(point);
        if (!cell.equals(sampled) || Math.floorMod(lastTick+m.id().hashCode(),4) == 0) {
            sampled = cell;
            ground = mode == 2 ? AltitudeEnvironment.ground(level,point,v,m)
                    : m.value("altBob") == 1 ? AltitudeEnvironment.floor(level,point) : Double.NaN;
            water = mode == 3 || medium == 2 ? AltitudeEnvironment.water(level,point) : null;
        }
        boolean recovering = Double.isFinite(recoverySurface);
        double goal = recovering ? Double.NaN : switch (mode) {
            case 0 -> base + m.value("altOffset");
            case 1 -> {
                var aim = targets.facingPoint(level,heart,m,point);
                yield aim == null ? Double.NaN : aim.y + m.value("altOffset");
            }
            case 2 -> ground + m.value("altClearance");
            default -> water == null ? Double.NaN : water.top() - m.value("altDepth");
        };
        if (!Double.isFinite(goal)) {
            states.put(m.id(),"missing");
            if (!Double.isFinite(fallback)) fallback = point.y;
            goal = fallback;
        } else {
            states.put(m.id(),"active");
            fallback = Double.NaN;
            var box = body.frame().body().boundingBox();
            boolean landed = Double.isFinite(ground) && box.minY() <= ground+.12;
            if (m.value("altBob") == 1 && !landed) {
                double phase = Math.floorMod(lastTick+(long)m.id().hashCode(),(long)m.value("altPeriod"));
                goal += m.value("altAmplitude") * Math.sin(2*Math.PI*phase/m.value("altPeriod"));
                if (Double.isFinite(ground)) goal = Math.max(goal,ground+point.y-box.minY()+.1);
            }
            if (water != null) {
                double min = water.bottom()+Math.max(.15,point.y-box.minY()+.1);
                double max = water.top()-Math.max(.15,box.maxY()-point.y+.1);
                goal = min <= max ? Math.clamp(goal,min,max) : (water.top()+water.bottom())*.5;
            }
        }
        if (mode == 1 && medium == 1) {
            double surface = recovering ? recoverySurface : AltitudeEnvironment.openWaterSurface(level,cell.getX(),cell.getZ());
            if (Double.isFinite(surface) && (recovering || point.y >= surface)) {
                double bottom = partBottom(body.frame().body(),point.y);
                double minGoal = surface + Math.max(AIR_CLEARANCE,point.y - bottom + AIR_CLEARANCE);
                if (recovering || goal < minGoal) {
                    states.put(m.id(),recovering?"surfacing":"waterline");
                    goal = minGoal;
                }
            }
        }
        apply(level,body.frame().body(),m,goal-point.y,v.y);
    }

    private static double partBottom(ServerSubLevel body, double markY) {
        var box = body.getPlot().getBoundingBox();
        if (box == null) return markY;
        var pose = body.logicalPose();
        double bottom = markY;
        // The physics broad-phase box may still cover the last position after a teleport.
        for (int i = 0; i < 8; i++) {
            var corner = new Vec3((i&1)==0?box.minX():box.maxX()+1.,
                    (i&2)==0?box.minY():box.maxY()+1., (i&4)==0?box.minZ():box.maxZ()+1.);
            bottom = Math.min(bottom,pose.transformPosition(corner).y);
        }
        return bottom;
    }

    private void apply(ServerLevel level, ServerSubLevel root, VirtualModule m, double error, double speed) {
        // Under gravity or buoyancy the mean velocity predicts the travel over this step.
        // Contact impulses break that relationship, even when the solver bounces at rest.
        double y = root.logicalPose().position().y();
        if (Double.isFinite(predicted)) {
            double residual = Math.clamp(predicted - speed,-3.,3.);
            double expected = (predicted + speed) * .5 * DT;
            double travel = y - lastY;
            if (Math.abs(expected - travel) <= TRAVEL_TOLERANCE) compensation += .25*(residual-compensation);
            else if (compensation * error > 0) compensation *= .95;
        }
        lastY = y;
        double accel = m.value("altAccel");
        double gain = .6 + .022*m.value("altStability");
        double distance = Math.abs(error);
        double tolerance = m.value("altTolerance");
        double desired = Math.min(Math.sqrt(2*accel*distance),gain*distance);
        if (distance < tolerance) desired *= .25 + .75*distance/tolerance;
        desired = Math.clamp(Math.copySign(desired,error),-m.value("altFall"),m.value("altRise"));
        double change = compensation + Math.clamp(desired-speed,-accel*DT,accel*DT);
        predicted = speed + change;
        var pipeline = SubLevelPhysicsSystem.get(level).getPipeline();
        // Equal delta-v at each center of mass gives mass-proportional impulse without pitching the joints.
        for (var sub : SubLevelHelper.getConnectedChain(root)) {
            if (sub instanceof ServerSubLevel part && !part.isRemoved())
                pipeline.addLinearAndAngularVelocity(part,new Vector3d(0,change,0),new Vector3d());
        }
    }
}
