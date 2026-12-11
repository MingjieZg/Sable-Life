package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;

/** Immutable mine detonation visuals captured when the batch deploys. */
public final class MineBlastVisual {
    private enum Pattern { CENTER, DISK, RING, DOME }

    private static final double GOLDEN_ANGLE = Math.PI * (3 - Math.sqrt(5));
    private static final double VISUAL_RANGE_SQUARED = 512 * 512;
    private static final int MAX_TRAVEL_LIFE = 60;

    private final ImpactVisual visual;
    private final Pattern pattern;

    private MineBlastVisual(ImpactVisual visual, Pattern pattern) {
        this.visual = visual;
        this.pattern = pattern;
    }

    public static MineBlastVisual capture(VirtualModule module, double damageRadius) {
        var pattern = switch ((int) module.value(ModuleFields.MINE_BLAST_PATTERN)) {
            case 1 -> Pattern.DISK;
            case 2 -> Pattern.RING;
            case 3 -> Pattern.DOME;
            default -> Pattern.CENTER;
        };
        return new MineBlastVisual(ImpactVisual.of(module, damageRadius), pattern);
    }

    public boolean custom() {
        return visual.custom();
    }

    public void emit(ServerLevel level, Vec3 point) {
        var origin = origin(point);
        if (!custom()) {
            level.sendParticles(ParticleTypes.EXPLOSION, origin.x, origin.y, origin.z, 1, 0, 0, 0, 0);
            return;
        }
        if (visual.particles().isEmpty()) return;

        var viewers = level.players().stream()
                .filter(player -> SableBodyProbe.toWorld(level, player.position()).distanceToSqr(origin) <= VISUAL_RANGE_SQUARED)
                .toList();
        if (viewers.isEmpty()) return;
        if (pattern == Pattern.CENTER) {
            emitCenter(viewers, origin);
            return;
        }

        var packets = travelParticles(point);
        for (var viewer : viewers) {
            for (var packet : packets) {
                if (!VisualBudget.allow(viewer, 1)) break;
                PacketDistributor.sendToPlayer(viewer, packet);
            }
        }
    }

    private void emitCenter(List<ServerPlayer> viewers, Vec3 origin) {
        for (var entry : visual.particles()) {
            var packet = new ModuleNetworking.ParticleVisual(entry.id(), origin, 1, Vec3.ZERO,
                    0, entry.ticks(), entry.size(), entry.color());
            for (var viewer : viewers) {
                if (VisualBudget.allow(viewer, 1)) PacketDistributor.sendToPlayer(viewer, packet);
            }
        }
    }

    public List<ParticleTravelPacket> travelParticles(Vec3 point) {
        if (!custom() || pattern == Pattern.CENTER || visual.particles().isEmpty()) return List.of();
        var origin = origin(point);
        int count = visual.count();
        double radius = visual.radius();
        int travelTicks = Math.clamp((int) Math.ceil(radius * 1.25), 4, 16);
        var packets = new ArrayList<ParticleTravelPacket>(count);
        for (int index = 0; index < count; index++) {
            var entry = visual.particles().get(index % visual.particles().size());
            var endpoint = origin.add(offset(radius, index, count));
            int life = Math.clamp(entry.ticks(), travelTicks + 2, MAX_TRAVEL_LIFE);
            packets.add(new ParticleTravelPacket(entry.id(), origin, endpoint, travelTicks, life, entry.size(), entry.color()));
        }
        return packets;
    }

    private Vec3 offset(double radius, int index, int count) {
        double fraction = (index + .5) / count;
        double angle = index * GOLDEN_ANGLE;
        return switch (pattern) {
            case CENTER -> Vec3.ZERO;
            case DISK -> flat(radius * Math.sqrt(fraction), angle);
            case RING -> flat(radius, 2 * Math.PI * index / count);
            case DOME -> flat(radius * Math.sqrt(1 - fraction * fraction), angle).add(0, radius * fraction, 0);
        };
    }

    private static Vec3 flat(double distance, double angle) {
        return new Vec3(distance * Math.cos(angle), 0, distance * Math.sin(angle));
    }

    private static Vec3 origin(Vec3 point) {
        return point.add(0, .15, 0);
    }
}
