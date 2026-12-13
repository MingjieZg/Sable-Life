package dev.sablelife.heart;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.attack.AttackVolume;
import dev.sablelife.compat.letitwalk.WalkerLegDamage;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.module.MarkOutline;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.ModuleAnchor;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** Optional body-local protection for feet whose authored collision shapes stay embedded. */
public final class ManualFootProtection {
    public static final String AREAS_TAG = "FootAreas";
    public static final String MARK = "footMark", PREVIEW = "footPreview", REMOVE = "footRemove", SAVE = "footSave";
    public static final String SAVE_MODE = "footSaveMode";
    public static final int LIMIT = 32;
    public static final double MIN_SIDE = .25, MAX_SIDE = 16;
    public static final int NAME_LIMIT = 40;
    private static final int NUMBER_LIMIT = 24;
    public static final int SAVE_TEXT_LIMIT = 36 + 4 + 3 * NUMBER_LIMIT + NAME_LIMIT;
    private static final double SOLE_REACH = .5;

    public record Frame(UUID body, AttackVolume volume) {}

    public record Coverage(List<Frame> frames, Map<UUID, ServerSubLevel> wholeParts, Set<UUID> fullyProtectedParts) {
        public static final Coverage EMPTY = new Coverage(List.of(), Map.of());

        public Coverage(List<Frame> frames, Map<UUID, ServerSubLevel> wholeParts) {
            this(frames, wholeParts, Set.of());
        }

        public Coverage {
            frames = List.copyOf(frames);
            wholeParts = Map.copyOf(wholeParts);
            fullyProtectedParts = Set.copyOf(fullyProtectedParts);
        }
    }

    public record Area(UUID id, ModuleAnchor first, ModuleAnchor second, String name,
                       double sizeX, double sizeY, double sizeZ, boolean wholePart, boolean fullProtection) {
        public Area {
            fullProtection = wholePart && fullProtection;
        }

        public Area(UUID id, ModuleAnchor first, ModuleAnchor second, String name, double sizeX, double sizeY, double sizeZ, boolean wholePart) {
            this(id, first, second, name, sizeX, sizeY, sizeZ, wholePart, false);
        }

        public Area(UUID id, ModuleAnchor first, ModuleAnchor second, String name, double sizeX, double sizeY, double sizeZ) {
            this(id, first, second, name, sizeX, sizeY, sizeZ, false);
        }

        public Area(UUID id, ModuleAnchor first, ModuleAnchor second) {
            this(id, first, second, "",
                    span(first.offset().getX(), second.offset().getX()),
                    span(first.offset().getY(), second.offset().getY()),
                    span(first.offset().getZ(), second.offset().getZ()));
        }

        Area(UUID id, ModuleAnchor point) {
            this(id, point, point, "", 1, 1, 1);
        }

        public CompoundTag save() {
            var tag = new CompoundTag();
            tag.putUUID("Id", id);
            tag.put("First", first.save());
            tag.put("Second", second.save());
            tag.putString("Name", name);
            tag.putDouble("SizeX", sizeX);
            tag.putDouble("SizeY", sizeY);
            tag.putDouble("SizeZ", sizeZ);
            tag.putBoolean("WholePart", wholePart);
            if (fullProtection) tag.putBoolean("FullProtection", true);
            return tag;
        }

        static Area load(CompoundTag tag) {
            var first = ModuleAnchor.load(tag.getCompound("First"));
            var second = ModuleAnchor.load(tag.getCompound("Second"));
            if (!tag.hasUUID("Id") || !valid(first, second)) return null;
            var a = first.offset();
            var b = second.offset();
            var name = tag.getString("Name");
            return new Area(tag.getUUID("Id"), first, second, validName(name) ? name.strip() : "",
                    loadedSize(tag, "SizeX", a.getX(), b.getX()), loadedSize(tag, "SizeY", a.getY(), b.getY()),
                    loadedSize(tag, "SizeZ", a.getZ(), b.getZ()), tag.getBoolean("WholePart"), tag.getBoolean("FullProtection"));
        }

        private static double loadedSize(CompoundTag tag, String key, int a, int b) {
            double dimension = tag.getDouble(key);
            return validSize(dimension) ? dimension : span(a, b);
        }

        Area moved(ModuleAnchor point) { return new Area(id, point, point, name, sizeX, sizeY, sizeZ, wholePart, fullProtection); }

        private static double span(int a, int b) { return Math.abs((long) a - b) + 1; }

        private static boolean valid(ModuleAnchor first, ModuleAnchor second) {
            if (first == null || second == null || !first.bodyId().equals(second.bodyId())) return false;
            var min = first.offset();
            var max = second.offset();
            return Math.abs((long) min.getX() - max.getX()) < MAX_SIDE
                    && Math.abs((long) min.getY() - max.getY()) < MAX_SIDE
                    && Math.abs((long) min.getZ() - max.getZ()) < MAX_SIDE;
        }

        private AABB relativeBounds() {
            var a = first.offset();
            var b = second.offset();
            double x = (a.getX() + (double) b.getX() + 1) / 2;
            double y = (a.getY() + (double) b.getY() + 1) / 2;
            double z = (a.getZ() + (double) b.getZ() + 1) / 2;
            return new AABB(x - sizeX / 2, y - sizeY / 2 - SOLE_REACH, z - sizeZ / 2,
                    x + sizeX / 2, y + sizeY / 2, z + sizeZ / 2);
        }
    }

    private ManualFootProtection() {}

    static boolean sameArea(Area a, Area b) {
        return a.first.bodyId().equals(b.first.bodyId()) && a.wholePart == b.wholePart
                && (a.wholePart || a.relativeBounds().equals(b.relativeBounds()));
    }

    static boolean editable(HeartBlockEntity heart, Player player) {
        return !heart.isControlCore() && !heart.isSurvivalCore() && heart.canToggleBreaking(player)
                && heart.canAccessEditor(player);
    }

    static boolean action(HeartBlockEntity heart, Player player, String key, double value, String text) {
        if (heart.isSurvivalCore() || heart.isControlCore()) return false;
        try {
            if (key.equals(SAVE_MODE))
                return (value == 0 || value == 1 || value == 2) && editable(heart, player) && save(heart, text, (int) value);
            if (key.equals(PREVIEW))
                return (value == 0 || value == 1) && player instanceof ServerPlayer server
                        && preview(server, heart, areaId(text), value == 1);
            if (value != 0) return false;
            if (key.equals(MARK)) {
                var current = text.isEmpty() ? null : heart.terrainSettings().footArea(areaId(text));
                return (text.isEmpty() || current != null) && mark(heart, player, current);
            }
            if (key.equals(SAVE)) return editable(heart, player) && save(heart, text, null);
            var id = areaId(text);
            if (!key.equals(REMOVE) || !editable(heart, player) || !heart.terrainSettings().removeFootArea(id)) return false;
            changed(heart);
            return true;
        } catch (IllegalArgumentException ignored) {
            return false;
        }
    }

    private static boolean mark(HeartBlockEntity heart, Player player, Area current) {
        var settings = heart.terrainSettings();
        var id = current == null ? UUID.randomUUID() : current.id();
        return MarkingSessions.startGeometry(player, heart, 1, "core.sablelife.footZones_mark",
                editor -> editable(heart, editor) && (current == null ? settings.footAreas().size() < LIMIT
                        : current.equals(settings.footArea(id))),
                (editor, points) -> {
                    var point = points.getFirst();
                    boolean saved = current == null ? settings.addFootArea(new Area(id, point))
                            : settings.replaceFootArea(current, current.moved(point));
                    if (!saved) return false;
                    changed(heart);
                    return true;
                }, editor -> heart.openFootAreaSettings(editor, settings.footArea(id) == null ? null : id),
                (pos, face) -> anchor(heart, pos, face));
    }

    private static UUID areaId(String text) {
        if (text.length() != 36) throw new IllegalArgumentException("Invalid foot protection area ID");
        var id = UUID.fromString(text);
        if (!id.toString().equalsIgnoreCase(text)) throw new IllegalArgumentException("Invalid foot protection area ID");
        return id;
    }

    private static boolean save(HeartBlockEntity heart, String text, Integer mode) {
        if (text.length() > SAVE_TEXT_LIMIT) return false;
        var parts = text.split("\\|", 5);
        if (parts.length != 5 || !validName(parts[4])) return false;
        var settings = heart.terrainSettings();
        var area = settings.footArea(areaId(parts[0]));
        if (area == null || parts[1].length() > NUMBER_LIMIT || parts[2].length() > NUMBER_LIMIT
                || parts[3].length() > NUMBER_LIMIT) return false;
        double x = Double.parseDouble(parts[1]), y = Double.parseDouble(parts[2]), z = Double.parseDouble(parts[3]);
        if (!validSize(x) || !validSize(y) || !validSize(z)) return false;
        var replacement = new Area(area.id(), area.first(), area.second(), parts[4].strip(), x, y, z,
                mode == null ? area.wholePart : mode != 0, mode == null ? area.fullProtection : mode == 2);
        if (!settings.replaceFootArea(area, replacement)) return false;
        if (!sameArea(area, replacement) || area.fullProtection != replacement.fullProtection) heart.terrainBreaker().clear();
        if (!area.equals(replacement)) heart.setChanged();
        return true;
    }

    private static boolean validName(String name) {
        return name.length() <= NAME_LIMIT && name.codePoints().noneMatch(Character::isISOControl);
    }

    private static boolean validSize(double dimension) {
        return dimension >= MIN_SIDE && dimension <= MAX_SIDE;
    }

    private static void changed(HeartBlockEntity heart) {
        heart.terrainBreaker().clear();
        heart.setChanged();
    }

    private static ModuleAnchor anchor(HeartBlockEntity heart, BlockPos pos, Direction face) {
        var ordinary = ModuleAnchor.create(heart, pos, face);
        if (ordinary != null) return ordinary;
        if (!(heart.getLevel() instanceof ServerLevel level) || WalkerLegDamage.owner(level, pos) != heart) return null;
        var body = Sable.HELPER.getContaining(level, pos);
        return body == null || body.isRemoved() ? null
                : new ModuleAnchor(body.getUniqueId(), pos.subtract(body.getPlot().getCenterBlock()), face);
    }

    public static Coverage captureCoverage(HeartBlockEntity heart) {
        var areas = heart.terrainSettings().footAreas();
        if (areas.isEmpty() || heart.getLevel() == null) return Coverage.EMPTY;
        boolean floor = heart.terrainSettings().floor();
        if (!floor && areas.stream().noneMatch(Area::fullProtection)) return Coverage.EMPTY;
        var active = attached(heart, areas);
        var frames = new ArrayList<Frame>(areas.size());
        var wholeParts = new HashMap<UUID, ServerSubLevel>();
        var fullyProtectedParts = new HashSet<UUID>();
        for (var area : areas) {
            if (!floor && !area.fullProtection) continue;
            var body = area.first.body(heart);
            if (!(body instanceof ServerSubLevel server) || body.isRemoved() || !active.contains(area.first.bodyId())) continue;
            if (area.wholePart) {
                wholeParts.put(body.getUniqueId(), server);
                if (area.fullProtection) fullyProtectedParts.add(body.getUniqueId());
                continue;
            }
            var volume = volume(body, bounds(area, body));
            if (volume.valid()) frames.add(new Frame(body.getUniqueId(), volume));
        }
        return new Coverage(frames, wholeParts, fullyProtectedParts);
    }

    public static List<Frame> capture(HeartBlockEntity heart) { return captureCoverage(heart).frames(); }

    private static Set<UUID> attached(HeartBlockEntity heart, List<Area> areas) {
        var active = new HashSet<>(SableBodyProbe.inspect(heart.getLevel(), heart.getBlockPos()).connectedBodies());
        var unresolved = new HashSet<UUID>();
        for (var area : areas) if (!active.contains(area.first.bodyId())) unresolved.add(area.first.bodyId());
        if (!unresolved.isEmpty()) active.addAll(WalkerLegDamage.attachedLegs(heart, unresolved));
        return active;
    }

    private static AABB bounds(Area area, SubLevel body) {
        return area.relativeBounds().move(body.getPlot().getCenterBlock());
    }

    private static AABB previewBounds(Area area, SubLevel body) {
        if (!area.wholePart) return bounds(area, body);
        var box = body.getPlot().getBoundingBox();
        return box == null ? null : new AABB(box.minX(), box.minY(), box.minZ(), box.maxX() + 1., box.maxY() + 1., box.maxZ() + 1.);
    }

    private static AttackVolume volume(SubLevel body, AABB local) {
        var pose = body.logicalPose();
        var center = local.getCenter();
        var world = pose.transformPosition(center);
        return new AttackVolume(world,
                pose.transformPosition(center.add(local.getXsize() / 2, 0, 0)).subtract(world),
                pose.transformPosition(center.add(0, local.getYsize() / 2, 0)).subtract(world),
                pose.transformPosition(center.add(0, 0, local.getZsize() / 2)).subtract(world));
    }

    public static boolean protects(List<Frame> areas, UUID movingBody, Vec3 step, BlockPos pos, List<AABB> shapes) {
        if (areas.isEmpty()) return false;
        var cell = new AABB(pos);
        for (var frame : areas) {
            var area = frame.volume;
            var movement = frame.body.equals(movingBody) ? step : Vec3.ZERO;
            var bounds = area.bounds().expandTowards(movement);
            if (!bounds.intersects(cell)) continue;
            for (var shape : shapes) {
                var box = shape.move(pos);
                if (!bounds.intersects(box)) continue;
                var block = new AttackVolume(box.getCenter(), new Vec3(box.getXsize() / 2, 0, 0),
                        new Vec3(0, box.getYsize() / 2, 0), new Vec3(0, 0, box.getZsize() / 2));
                if (area.intersectsWhileMoving(block, movement)) return true;
            }
        }
        return false;
    }

    private static boolean preview(ServerPlayer player, HeartBlockEntity heart, UUID id, boolean returnToEditor) {
        var area = heart.terrainSettings().footArea(id);
        if (area == null) return false;
        boolean shown = MarkingSessions.showGeometryPreview(player, heart, viewer -> {
            if (heart.terrainSettings().footArea(id) != area || !attached(heart, List.of(area)).contains(area.first.bodyId()))
                return false;
            var body = area.first.body(heart);
            if (body == null || body.isRemoved()) return false;
            return drawBounds(viewer, body, previewBounds(area, body));
        });
        if (shown) dev.sablelife.module.CoreEditorPosition.rememberPreview(heart, player.getUUID(),
                new dev.sablelife.module.CoreEditorPosition.PreviewReturn(null, id, returnToEditor));
        return shown;
    }

    public static boolean previewPart(ServerPlayer viewer, SubLevel body) {
        var box = body.getPlot().getBoundingBox();
        return box != null && drawBounds(viewer, body,
                new AABB(box.minX(), box.minY(), box.minZ(), box.maxX()+1., box.maxY()+1., box.maxZ()+1.));
    }

    private static boolean drawBounds(ServerPlayer viewer, SubLevel body, AABB box) {
        if (box == null) return false;
        var eye = SableBodyProbe.toWorld(viewer.level(), viewer.getEyePosition());
        var pose = body.logicalPose();
        var localEye = pose.transformPositionInverse(eye);
        var nearest = new Vec3(Math.clamp(localEye.x, box.minX, box.maxX), Math.clamp(localEye.y, box.minY, box.maxY),
                Math.clamp(localEye.z, box.minZ, box.maxZ));
        if (eye.distanceToSqr(pose.transformPosition(nearest)) > MarkingSessions.PREVIEW_RANGE * MarkingSessions.PREVIEW_RANGE)
            return false;
        MarkOutline.send(viewer, MarkOutline.Kind.VOLUME, 0x6BEEC0, MarkOutline.box(
                new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.maxY, box.maxZ),
                pose::transformPosition));
        return true;
    }
}
