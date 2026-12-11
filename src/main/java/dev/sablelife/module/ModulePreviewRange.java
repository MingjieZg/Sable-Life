package dev.sablelife.module;

import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.BlueprintSpawnPlacement;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

/** Viewer reach for read-only module previews. Marking and module effects use their own ranges. */
final class ModulePreviewRange {
    private static final double RANGE_SQUARED = MarkingSessions.PREVIEW_RANGE * MarkingSessions.PREVIEW_RANGE;

    private ModulePreviewRange() {}

    static boolean available(ServerPlayer player, HeartBlockEntity heart) {
        return player.isAlive() && player.level() == heart.getLevel()
                && LoadedCoreIndex.isLoadedCore(player.serverLevel(), heart) && heart.canAccessEditor(player);
    }

    static boolean nearMark(ServerPlayer player, HeartBlockEntity heart, ModuleAnchor mark) {
        return nearMark(heart, eye(player), mark);
    }

    static boolean nearModule(ServerPlayer player, HeartBlockEntity heart, VirtualModule module) {
        var eye = eye(player);
        if (module.type().equals("blueprint_spawn")) {
            var destination = BlueprintSpawnPlacement.resolve(heart, module);
            if (destination != null && nearPoint(eye, destination.position())) return true;
        }
        var fixed = module.arenaCenter();
        boolean fixedHere = fixed != null && (module.type().equals("arena") || TargetNavigation.worldPoint(module)
                || ModuleLinearMovement.worldDestination(module))
                && player.level().dimension().location().toString().equals(module.arenaDimension());
        if (fixedHere && nearPoint(eye, fixed)) return true;
        var watched = module.listensToPart() ? module.watchedPart() : null;
        if (watched != null && nearPart(heart, eye, watched)) return true;
        var anchors = module.anchors();
        for (var mark : anchors) {
            if (nearMark(heart, eye, mark)) return true;
            if ((module.type().equals("armor") && !ArmorWeakPoint.selected(module) || module.type().equals("loot"))
                    && nearPart(heart, eye, mark)) return true;
        }
        boolean usesCore = module.type().equals("arena") || module.type().equals("bgm") || TargetCastOrigin.targeted(module)
                || ModuleLinearMovement.worldDestination(module) || anchors.isEmpty() && watched == null && fixed == null;
        return usesCore && nearPoint(eye, SableBodyProbe.toWorld(heart.getLevel(), heart.getBlockPos().getCenter()));
    }

    private static Vec3 eye(ServerPlayer player) {
        return SableBodyProbe.toWorld(player.level(), player.getEyePosition());
    }

    private static boolean nearMark(HeartBlockEntity heart, Vec3 eye, ModuleAnchor mark) {
        return mark.status(heart).equals("valid") && nearPoint(eye, mark.world(heart, false));
    }

    private static boolean nearPart(HeartBlockEntity heart, Vec3 eye, ModuleAnchor mark) {
        if (!mark.status(heart).equals("valid")) return false;
        var body = mark.body(heart);
        var box = body.getPlot().getBoundingBox();
        if (box == null || box.volume() <= 0) return false;
        var local = body.logicalPose().transformPositionInverse(eye);
        double x = local.x - Math.clamp(local.x, box.minX(), box.maxX() + 1.0);
        double y = local.y - Math.clamp(local.y, box.minY(), box.maxY() + 1.0);
        double z = local.z - Math.clamp(local.z, box.minZ(), box.maxZ() + 1.0);
        return x * x + y * y + z * z <= RANGE_SQUARED;
    }

    private static boolean nearPoint(Vec3 eye, Vec3 point) {
        return point != null && eye.distanceToSqr(point) <= RANGE_SQUARED;
    }
}
