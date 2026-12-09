package dev.sablelife.module;

import com.mojang.datafixers.util.Either;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.attack.ContactBox;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;

import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.IntStream;

public final class ModuleDistortionTrail {
    private static final int LEGACY_WINGTIP_LIFETIME = 60;
    private static final int[] WINGTIP_PRESET_RGB = IntStream.rangeClosed(0, 6)
            .map(ModuleDistortionTrail::wingtipPresetRgb).toArray();
    private static boolean wingtipSynchronizationAvailable = true;

    private static final class Track {
        final TrailMotion motion = new TrailMotion();
        ModuleAnchor anchor;
        Vec3 half;
        Vec3 previousTip;
        Vec3 previousNetworkedTip;
        int previousNetworkedFrame = -1;
        boolean wingtip;
        Vec3 offset;
        long tick = Long.MIN_VALUE;
    }

    private final Map<UUID, Track> tracks = new HashMap<>();

    public void clear() { tracks.clear(); }

    public static boolean wingtip(VirtualModule module) { return module.value("trailStyle") == 1; }

    static int lifetimeTicks(VirtualModule module) {
        return (int) module.value(wingtip(module) ? ModuleFields.WINGTIP_TRAIL_LIFE : "trailLife");
    }

    public static boolean visible(VirtualModule module, String key) {
        return switch (key) {
            case "trailLineWidth", "trailOpacity", "trailOffsetX", "trailOffsetY", "trailOffsetZ",
                    ModuleFields.WINGTIP_TRAIL_LIFE, ModuleFields.WINGTIP_TRAIL_COLOR -> wingtip(module);
            case "trailLength", "trailWidth", "trailHeight", "trailDistortion", "trailSpacing", "trailOffset", "trailLife" -> !wingtip(module);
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
        return body.logicalPose().transformPosition(wingtipLocalPoint(anchor, body, offset));
    }

    private static Vec3 wingtipLocalPoint(ModuleAnchor anchor, SubLevel body, Vec3 offset) {
        var face = Vec3.atLowerCornerOf(anchor.face().getNormal());
        return anchor.position(body).getCenter().add(face.scale(.55)).add(offset);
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
                track.previousNetworkedTip = null;
                track.previousNetworkedFrame = -1;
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
        if (!(track.anchor.body(heart) instanceof ServerSubLevel body)) return;
        var local = wingtipLocalPoint(track.anchor, body, track.offset);
        var start = track.previousTip;
        var end = body.logicalPose().transformPosition(local);
        track.previousTip = end;
        var plain = wingtipSegment(level, module, start, end);
        var networked = networkedTip(level, body, local);
        WingtipTrailSyncPacket synchronizedSegment = null;
        if (networked != null) {
            if ((long) networked.frame() - track.previousNetworkedFrame == 1 && track.previousNetworkedFrame >= 0) {
                var segment = wingtipSegment(level, module, track.previousNetworkedTip, networked.tip());
                if (segment != null) {
                    var stamped = new WingtipTrailSyncPacket(segment, track.anchor.bodyId(), local,
                            track.previousNetworkedFrame, networked.frame());
                    if (stamped.valid()) synchronizedSegment = stamped;
                }
            }
            track.previousNetworkedTip = networked.tip();
            track.previousNetworkedFrame = networked.frame();
        } else {
            track.previousNetworkedTip = null;
            track.previousNetworkedFrame = -1;
        }
        if (plain == null && synchronizedSegment == null) return;

        int rgb = wingtipRgb(module);
        WingtipTrailTintPacket tintedPlain = null;
        WingtipTrailTintPacket tintedSync = null;
        var legacy = plain == null || plain.life() <= LEGACY_WINGTIP_LIFETIME ? plain
                : new WingtipTrailPacket(plain.dimension(), plain.module(), plain.start(), plain.end(),
                        plain.width(), LEGACY_WINGTIP_LIFETIME, plain.opacity(), plain.range());
        for (var player : level.players()) {
            if (player.connection == null) continue;
            boolean acceptsSync = NetworkRegistry.hasChannel(player.connection, WingtipTrailSyncPacket.TYPE.id());
            WingtipTrailPacket geometry;
            CustomPacketPayload payload;
            if (networked != null && acceptsSync && networked.viewers().contains(player.getUUID())) {
                if (synchronizedSegment == null) continue;
                geometry = synchronizedSegment.segment();
                payload = synchronizedSegment;
            } else {
                if (plain == null || !NetworkRegistry.hasChannel(player.connection, WingtipTrailPacket.TYPE.id())) continue;
                geometry = acceptsSync ? plain : legacy;
                payload = geometry;
            }
            boolean inRange = geometry.distanceToSqr(player.position()) <= geometry.range() * geometry.range();
            if (!inRange || !VisualBudget.allow(player, 8)) continue;
            if (rgb != WingtipTrailPacket.DEFAULT_RGB
                    && NetworkRegistry.hasChannel(player.connection, WingtipTrailTintPacket.TYPE.id())) {
                if (payload instanceof WingtipTrailSyncPacket sync) {
                    if (tintedSync == null) tintedSync = new WingtipTrailTintPacket(Either.right(sync.withRgb(rgb)));
                    payload = tintedSync;
                } else {
                    if (tintedPlain == null) tintedPlain = new WingtipTrailTintPacket(Either.left(plain.withRgb(rgb)));
                    payload = tintedPlain;
                }
            }
            PacketDistributor.sendToPlayer(player, payload);
        }
    }

    private static int wingtipRgb(VirtualModule module) {
        int packed = ModuleColors.packed(module, ModuleFields.WINGTIP_TRAIL_COLOR);
        // ModuleColors.packed sets an extra bit for a custom RGB value.
        return packed > WingtipTrailPacket.DEFAULT_RGB ? packed & WingtipTrailPacket.DEFAULT_RGB
                : WINGTIP_PRESET_RGB[Math.clamp(packed, 0, WINGTIP_PRESET_RGB.length - 1)];
    }

    private static int wingtipPresetRgb(int preset) {
        var color = ModuleColors.preset("distortion_trail", preset);
        int red = Math.round(color.x * 255);
        int green = Math.round(color.y * 255);
        int blue = Math.round(color.z * 255);
        return (red << 16) | (green << 8) | blue;
    }

    private record NetworkedTip(Vec3 tip, int frame, Collection<UUID> viewers) {}

    private static NetworkedTip networkedTip(ServerLevel level, ServerSubLevel body, Vec3 local) {
        if (!wingtipSynchronizationAvailable) return null;
        try {
            var viewers = body.getTrackingPlayers();
            if (viewers.isEmpty()) return null;
            var container = SubLevelContainer.getContainer(level);
            if (container == null) return null;
            // Sable publishes at ServerLevel.tick HEAD, before Heart block entities tick.
            int frame = container.trackingSystem().getInterpolationTick() - 1;
            if (frame < 0) return null;
            return new NetworkedTip(body.lastNetworkedPose().transformPosition(local), frame, viewers);
        } catch (LinkageError incompatibleTrackingApi) {
            wingtipSynchronizationAvailable = false;
            return null;
        }
    }

    private static WingtipTrailPacket wingtipSegment(ServerLevel level, VirtualModule module, Vec3 start, Vec3 end) {
        var opacity = (float) module.value("trailOpacity");
        if (start == null || opacity <= 0 || !WingtipTrailPacket.validStep(start, end)
                || start.distanceTo(end) * 20 < module.value("trailThreshold")) return null;
        var packet = new WingtipTrailPacket(level.dimension().location(), module.id(), start, end,
                (float) module.value("trailLineWidth"), lifetimeTicks(module), opacity, (float) module.value("trailRange"));
        return packet.valid() ? packet : null;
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
