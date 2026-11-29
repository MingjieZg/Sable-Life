package dev.sablelife.module;

import dev.sablelife.attack.ContactBox;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public final class ModuleDistortionTrail {
    private static final class Track {
        final TrailMotion motion = new TrailMotion();
        ModuleAnchor anchor;
        Vec3 half;
        Vec3 previousTip;
        boolean wingtip;
        Vec3 offset;
        long tick = Long.MIN_VALUE;
    }

    private final Map<UUID, Track> tracks = new HashMap<>();

    public void clear() { tracks.clear(); }

    public static boolean wingtip(VirtualModule module) { return module.value("trailStyle") == 1; }

    public static boolean visible(VirtualModule module, String key) {
        return switch (key) {
            case "trailLineWidth", "trailOpacity", "trailOffsetX", "trailOffsetY", "trailOffsetZ" -> wingtip(module);
            case "trailLength", "trailWidth", "trailHeight", "trailDistortion", "trailSpacing", "trailOffset" -> !wingtip(module);
            default -> true;
        };
    }

    public static Vec3 half(VirtualModule module) {
        if (wingtip(module)) {
            double radius = Math.max(.08, module.value("trailLineWidth") / 2);
            return new Vec3(radius, radius, radius);
        }
        return new Vec3(module.value("trailWidth") / 2, module.value("trailHeight") / 2, module.value("trailLength") / 2);
    }

    public static TrailMotion.Pose pose(HeartBlockEntity heart, VirtualModule module) {
        var anchor = module.anchors().getFirst();
        var body = anchor.body(heart);
        var face = Vec3.atLowerCornerOf(anchor.face().getNormal());
        var rotation = new Quaterniond(body.logicalPose().orientation())
                .mul(new Quaterniond().rotationTo(0, 0, 1, face.x, face.y, face.z)).normalize();
        var center = wingtip(module) ? wingtipPoint(heart, anchor, wingtipOffset(module))
                : anchor.world(heart, false).add(ContactBox.rotate(rotation,
                        new Vec3(0, 0, module.value("trailOffset") + module.value("trailLength") / 2)));
        return new TrailMotion.Pose(center, rotation);
    }

    private static Vec3 wingtipOffset(VirtualModule module) {
        return new Vec3(module.value("trailOffsetX"), module.value("trailOffsetY"), module.value("trailOffsetZ"));
    }

    private static Vec3 wingtipPoint(HeartBlockEntity heart, ModuleAnchor anchor, Vec3 offset) {
        var body = anchor.body(heart);
        var face = Vec3.atLowerCornerOf(anchor.face().getNormal());
        var local = anchor.position(body).getCenter().add(face.scale(.55)).add(offset);
        return body.logicalPose().transformPosition(local);
    }

    public static DistortionTrailPacket packet(HeartBlockEntity heart, VirtualModule module, List<TrailMotion.Pose> poses) {
        return new DistortionTrailPacket(heart.getLevel().dimension().location(), module.id(),
                poses.stream().map(TrailMotion.Pose::sample).toList(), (float) module.value("trailWidth"),
                (float) module.value("trailHeight"), (float) module.value("trailLength"), (int) module.value("trailLife"),
                (float) module.value("trailDistortion"), (float) module.value("trailRange"));
    }

    public static void preview(net.minecraft.server.level.ServerPlayer player, HeartBlockEntity heart, VirtualModule module) {
        if (!List.of("valid", "disabled").contains(HeartModules.status(module, heart))) return;
        var pose = pose(heart, module);
        var half = half(module);
        MarkOutline.send(player, MarkOutline.Kind.DETAIL, 0x4DE6FF, MarkOutline.box(half.scale(-1), half,
                point -> pose.center().add(ContactBox.rotate(pose.rotation(), point))));
    }

    public void tick(HeartBlockEntity heart) {
        if (!(heart.getLevel() instanceof ServerLevel level) || !heart.operational() || !heart.wireless().master()) {
            clear();
            return;
        }
        long now = level.getGameTime();
        var keep = new HashSet<UUID>();
        for (var module : heart.modules().all()) {
            if (!module.type().equals("distortion_trail") || !HeartModules.triggered(module, heart)) continue;
            keep.add(module.id());
            var track = tracks.computeIfAbsent(module.id(), ignored -> new Track());
            if (track.tick == now) continue;
            track.tick = now;

            var anchor = module.anchors().getFirst();
            boolean wingtip = wingtip(module);
            var half = wingtip ? Vec3.ZERO : half(module);
            var offset = wingtip ? wingtipOffset(module) : new Vec3(0, 0, module.value("trailOffset"));
            if (!anchor.equals(track.anchor) || !half.equals(track.half) || !offset.equals(track.offset) || track.wingtip != wingtip) {
                track.motion.clear();
                track.previousTip = null;
                track.anchor = anchor;
                track.half = half;
                track.offset = offset;
                track.wingtip = wingtip;
            }
            if (wingtip) emitWingtip(level, heart, module, track);
            else emitRefraction(level, heart, module, track, half);
        }
        tracks.keySet().retainAll(keep);
    }

    private static void emitWingtip(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Track track) {
        var start = track.previousTip;
        var end = wingtipPoint(heart, track.anchor, track.offset);
        track.previousTip = end;
        var opacity = (float) module.value("trailOpacity");
        if (start == null || opacity <= 0 || !WingtipTrailPacket.validStep(start, end)
                || start.distanceTo(end) * 20 < module.value("trailThreshold")) return;
        var packet = new WingtipTrailPacket(level.dimension().location(), module.id(), start, end,
                (float) module.value("trailLineWidth"), (int) module.value("trailLife"), opacity, (float) module.value("trailRange"));
        if (!packet.valid()) return;
        double rangeSquared = packet.range() * packet.range();
        for (var player : level.players()) {
            if (player.connection != null && packet.distanceToSqr(player.position()) <= rangeSquared
                    && NetworkRegistry.hasChannel(player.connection, WingtipTrailPacket.TYPE.id()) && VisualBudget.allow(player, 8)) {
                PacketDistributor.sendToPlayer(player, packet);
            }
        }
    }

    private static void emitRefraction(ServerLevel level, HeartBlockEntity heart, VirtualModule module, Track track, Vec3 half) {
        var points = track.motion.advance(pose(heart, module), half, module.value("trailThreshold"), module.value("trailSpacing"));
        if (points.isEmpty()) return;
        var packet = packet(heart, module, points);
        if (!packet.valid()) return;
        double rangeSquared = packet.range() * packet.range();
        for (var player : level.players()) {
            if (points.stream().anyMatch(point -> point.center().distanceToSqr(player.position()) <= rangeSquared)
                    && VisualBudget.allow(player, packet.samples().size() * 4)) PacketDistributor.sendToPlayer(player, packet);
        }
    }
}
