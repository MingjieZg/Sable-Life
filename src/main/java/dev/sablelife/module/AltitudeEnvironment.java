package dev.sablelife.module;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** World columns only. A missing sample is never replaced by sea level or by a chunk load. */
public final class AltitudeEnvironment {
    private static final int LIMIT = 320;
    public record Water(double top, double bottom) {}

    static boolean inWater(ServerLevel level, Vec3 p) {
        var pos = BlockPos.containing(p);
        if (!level.hasChunkAt(pos)) return false;
        return fluidAt(level, pos, p.y).is(FluidTags.WATER);
    }

    /** The air above a partial fluid surface belongs to the air controller, even in the same cell. */
    static net.minecraft.world.level.material.FluidState fluidAt(ServerLevel level, BlockPos pos, double y) {
        var fluid = level.getFluidState(pos);
        return !fluid.isEmpty() && y >= pos.getY() + fluid.getHeight(level, pos)
                ? net.minecraft.world.level.material.Fluids.EMPTY.defaultFluidState() : fluid;
    }

    /** An exposed water column in an already loaded chunk, including partial fluid height. */
    public static double openWaterSurface(ServerLevel level, int x, int z) {
        if (!level.hasChunk(x >> 4, z >> 4)) return Double.NaN;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z) - 1;
        if (y < level.getMinBuildHeight()) return Double.NaN;
        var pos = new BlockPos(x, y, z);
        var state = level.getBlockState(pos);
        var fluid = state.getFluidState();
        return fluid.is(FluidTags.WATER) && state.getCollisionShape(level,pos).isEmpty()
                ? y + (double) fluid.getHeight(level,pos) : Double.NaN;
    }

    static double waterTop(ServerLevel level, Vec3 p) {
        var pos = BlockPos.containing(p).mutable();
        if (!inWater(level,p)) return Double.NaN;
        for (int i = 0; i < LIMIT && pos.getY() < level.getMaxBuildHeight(); i++,pos.move(0,1,0)) {
            var fluid = level.getFluidState(pos);
            if (!fluid.is(FluidTags.WATER)) {
                if (!level.getBlockState(pos).getCollisionShape(level,pos).isEmpty()) return Double.NaN;
                var below = pos.below();
                return below.getY() + (double) level.getFluidState(below).getHeight(level,below);
            }
            if (!level.getBlockState(pos).getCollisionShape(level,pos).isEmpty()) return Double.NaN;
        }
        return Double.NaN;
    }

    public static Water water(ServerLevel level, Vec3 p) {
        double top = waterTop(level,p);
        if (!Double.isFinite(top)) return null;
        var pos = BlockPos.containing(p).mutable();
        for (int i = 0; i < LIMIT && pos.getY() >= level.getMinBuildHeight(); i++,pos.move(0,-1,0)) {
            if (!level.getFluidState(pos).is(FluidTags.WATER)
                    || !level.getBlockState(pos).getCollisionShape(level,pos).isEmpty())
                return new Water(top,pos.getY()+1.);
        }
        return new Water(top, pos.getY()+1.);
    }

    static double floor(ServerLevel level, Vec3 p) {
        var pos = BlockPos.containing(p).mutable();
        if (!level.hasChunkAt(pos)) return Double.NaN;
        for (int i = 0; i < LIMIT && pos.getY() >= level.getMinBuildHeight(); i++,pos.move(0,-1,0)) {
            double y = surface(level, pos, p, p.y);
            if (Double.isFinite(y)) return y;
        }
        return Double.NaN;
    }

    private static double surface(ServerLevel level, BlockPos pos, Vec3 p, double ceiling) {
        var state = level.getBlockState(pos);
        if (state.isAir()) return Double.NaN;
        double x = p.x - pos.getX(), z = p.z - pos.getZ();
        double highest = Double.NaN;
        for (var box : state.getCollisionShape(level,pos).toAabbs()) {
            double top = pos.getY() + box.maxY;
            if (x >= box.minX && x < box.maxX && z >= box.minZ && z < box.maxZ
                    && pos.getY() + box.minY <= ceiling && (Double.isNaN(highest) || top > highest)) highest = top;
        }
        return highest;
    }

    // Start at travel height. Only climb through touching collision shapes, never across open air.
    private static double aheadSurface(ServerLevel level, Vec3 p, double rise) {
        double y = floor(level,p);
        if (!(y >= p.y)) return y;
        var pos = BlockPos.containing(p).mutable();
        while (pos.getY() < p.y + rise && pos.getY() < level.getMaxBuildHeight()) {
            double top = surface(level, pos, p, y);
            if (!Double.isFinite(top)) break;
            y = Math.max(y, top);
            pos.move(0,1,0);
        }
        return y;
    }

    public static double ground(ServerLevel level, Vec3 p, Vec3 velocity, VirtualModule module) {
        double y = floor(level,p);
        if (!Double.isFinite(y) || module.value("altAhead") == 0 || velocity.horizontalDistanceSqr() < .04) return y;
        var step = velocity.multiply(1,0,1).normalize().scale(module.value("altAheadRange")/4);
        // Sample four columns, independent of the size of the body and the configured reach.
        for (int i = 1; i <= 4; i++) {
            double next = aheadSurface(level, p.add(step.scale(i)), Math.min(32,module.value("altClearance")+2));
            if (Double.isFinite(next)) y = Math.max(y,next);
        }
        return y;
    }
    private AltitudeEnvironment() {}
}
