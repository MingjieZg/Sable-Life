package dev.sablelife.module;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.sablelife.attack.AttackVolume;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.heart.CoreRelations;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.mixin.ArrowGroundAccess;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.SpectralArrow;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** Read-only spatial queries. Never creates entities, loads chunks, or uses the movement work budget. */
public final class ContactSensorQuery {
    public record Result(boolean touching, Set<UUID> projectiles, boolean complete) {}
    private static final int MAX_WORK = 32768, MAX_ENTITIES = 256, MAX_BODIES = 64;
    private static final Map<ServerLevel, Work> WORK = new WeakHashMap<>();
    private static final Map<ServerLevel, Work> OBSTACLE_WORK = new WeakHashMap<>();
    private static final Map<ServerLevel, Work> PREVIEW_WORK = new WeakHashMap<>();
    static final class Work {
        long tick = Long.MIN_VALUE;
        int remaining;
        boolean spend() { return spend(1); }
        boolean spend(int cost) { if (remaining < cost) return false; remaining -= cost; return true; }
    }
    static Work work(ServerLevel level) {
        return work(level, WORK, MAX_WORK);
    }
    static Work obstacleWork(ServerLevel level) {
        // Move Set is evaluated before Contact Sensors. A busy move table must not starve their outputs.
        return work(level, OBSTACLE_WORK, MAX_WORK);
    }
    static Work previewWork(ServerLevel level) {
        return work(level, PREVIEW_WORK, 4096);
    }
    private static Work work(ServerLevel level, Map<ServerLevel, Work> pool, int limit) {
        var work = pool.computeIfAbsent(level, ignored -> new Work());
        if (work.tick != level.getGameTime()) { work.tick = level.getGameTime(); work.remaining = limit; }
        return work;
    }
    public static boolean checkbox(String key) { return key.startsWith("contactDetect") || key.equals("contactTargetsOnly"); }
    public static boolean visible(VirtualModule m, String key) {
        if (m.value("contactMethod") == 1) return switch (key) {
            case "contactDetectPlayers","contactDetectMobs","contactDetectProjectiles","contactSizeX","contactSizeY",
                    "contactSizeZ","contactOutputMode" -> false;
            case "contactTargetsOnly" -> m.value("contactDetectStructures") == 1;
            case "contactPulse","contactCooldown" -> m.value("rayOutput") == 1;
            case "sensorPower" -> m.value("rayOutput") != 2;
            default -> true;
        };
        if (Set.of("contactDetectLiquid","rayOutput","rayRange").contains(key)) return false;
        if (key.equals("contactTargetsOnly")) return m.value("contactDetectStructures") == 1 || m.value("contactDetectPlayers") == 1
                || m.value("contactDetectMobs") == 1 || m.value("contactDetectProjectiles") == 1;
        return !Set.of("contactPulse", "contactCooldown").contains(key) || m.value("contactOutputMode") == 1;
    }

    public static Result query(ServerLevel level, HeartBlockEntity core, VirtualModule module) {
        if (module.value("contactMethod") == 1) {
            var hit = ContactRay.query(level,core,module);
            return new Result(hit.detected(),Set.of(),hit.complete());
        }
        var frame = ContactSensorGeometry.frame(core, module);
        var volume = frame.volume();
        var bounds = volume.bounds();
        var work = work(level);
        boolean touching = false, complete = true;
        var projectiles = new HashSet<UUID>();
        if (module.value("contactDetectTerrain") == 1) {
            int found = blocks(level, volume, null, work);
            touching = found == 1; complete = found >= 0;
        }
        if (module.value("contactDetectStructures") == 1 && !touching) {
            var own = ownBodies(level, core, bounds);
            var container = SubLevelContainer.getContainer(level);
            int count = 0;
            if (container != null) for (var body : container.queryIntersecting(new BoundingBox3d(bounds))) {
                if (++count > MAX_BODIES || !work.spend()) { complete = false; break; }
                if (!include(level,core,module,body,own)) continue;
                int found = blocks(level, volume, body, work);
                complete &= found >= 0;
                if (found == 1) { touching = true; break; }
                if (found < 0) break;
            }
        }
        if (module.value("contactDetectPlayers") == 1 || module.value("contactDetectMobs") == 1
                || module.value("contactDetectProjectiles") == 1) {
            var candidates = new ArrayList<Entity>();
            // A small margin also catches ordinary arrows crossing a thin box between two samples.
            var search = module.value("contactDetectProjectiles") == 1 ? bounds.inflate(4) : bounds;
            if (module.value("contactDetectPlayers") == 1 || module.value("contactDetectMobs") == 1)
                level.getEntities(EntityTypeTest.forClass(LivingEntity.class), bounds,
                        entity -> !(entity instanceof ArmorStand) && (entity instanceof Player
                                ? module.value("contactDetectPlayers") == 1 : module.value("contactDetectMobs") == 1), candidates, MAX_ENTITIES + 1);
            if (module.value("contactDetectProjectiles") == 1 && candidates.size() <= MAX_ENTITIES)
                level.getEntities(EntityTypeTest.forClass(Projectile.class), search, ContactSensorQuery::detectableProjectile, candidates, MAX_ENTITIES + 1);
            if (module.value("contactDetectProjectiles") == 1 && candidates.size() <= MAX_ENTITIES)
                level.getEntities(EntityTypeTest.forClass(dev.sablelife.attack.ModuleShot.class), search, entity -> true, candidates, MAX_ENTITIES + 1);
            if (candidates.size() > MAX_ENTITIES) complete = false;
            int count = 0;
            for (var entity : candidates) {
                if (++count > MAX_ENTITIES || !work.spend()) { complete = false; break; }
                if (entity.isRemoved() || entity.isSpectator() || entity instanceof EntityHitbox || entity instanceof ArmorStand) continue;
                if (projectile(entity)) {
                    if (module.value("contactDetectProjectiles") != 1 || !projectileAllowed(level, core, module, entity)) continue;
                    var box = entity.getBoundingBox();
                    boolean intersects = intersects(volume, box);
                    var previous = new Vec3(entity.xo, entity.yo, entity.zo);
                    if (!intersects && previous.distanceToSqr(entity.position()) <= 16 && previous.distanceToSqr(entity.position()) > 1e-10) {
                        intersects = swept(frame, box, previous.subtract(entity.position()));
                    }
                    if (intersects) projectiles.add(entity.getUUID());
                } else if (entity instanceof LivingEntity living && living.isAlive()) {
                    boolean selected = living instanceof Player player ? module.value("contactDetectPlayers") == 1 && !player.isCreative()
                            : module.value("contactDetectMobs") == 1;
                    if (selected && (module.value("contactTargetsOnly") == 0 || CoreRelations.targetAllowed(level, core.creatureId(), living))
                            && intersects(volume, entity.getBoundingBox())) touching = true;
                }
            }
        }
        return new Result(touching, Set.copyOf(projectiles), complete);
    }

    static Set<UUID> ownBodies(ServerLevel level, HeartBlockEntity core, AABB bounds) {
        var root = Sable.HELPER.getContaining(level, core.getBlockPos());
        var own = new HashSet<UUID>();
        if (root != null) for (var body : SubLevelHelper.getConnectedChain(root)) own.add(body.getUniqueId());
        // Walker attachments are independently simulated, but remain part of this creature.
        for (var body : dev.sablelife.compat.letitwalk.WalkerLegDamage.intersecting(level, bounds).getOrDefault(core, Set.of()))
            own.add(body.getUniqueId());
        return own;
    }

    static boolean include(ServerLevel level, HeartBlockEntity core, VirtualModule module, SubLevel body, Set<UUID> own) {
        if (body.isRemoved() || own.contains(body.getUniqueId())) return false;
        var owner = BodyOwnership.get(level).owner(body.getPlot().getCenterBlock());
        if (core.creatureId().equals(owner)) return false;
        var other = owner == null ? null : LoadedCoreIndex.find(level, owner);
        if (module.value("contactTargetsOnly") == 1 && other != null && CoreRelations.allies(core, other)) return false;
        return true;
    }

    // Filter before the candidate cap. A lodged arrow can move with a Sable body,
    // and a flying arrow can have zero speed at its apex. Neither speed nor a past hit
    // tells us whether it is still embedded. Leave tridents and other shots alone.
    private static boolean detectableProjectile(Projectile projectile) {
        if (!(projectile instanceof Arrow || projectile instanceof SpectralArrow)) return true;
        return !(projectile instanceof ArrowGroundAccess arrow && arrow.sablelife$isInGround());
    }

    private static boolean projectile(Entity entity) {
        return entity instanceof Projectile || entity instanceof dev.sablelife.attack.ModuleShot;
    }
    private static boolean projectileAllowed(ServerLevel level, HeartBlockEntity core, VirtualModule module, Entity projectile) {
        var tag = projectile.getPersistentData();
        UUID owner = tag.hasUUID("SableLifeAttackOwner") ? tag.getUUID("SableLifeAttackOwner") : null;
        if (core.creatureId().equals(owner)) return false;
        var shooter = projectile instanceof Projectile p ? p.getOwner() : null;
        if (shooter instanceof EntityHitbox box && box.core() != null) {
            owner = box.core().creatureId();
            if (core.creatureId().equals(owner)) return false;
        }
        if (module.value("contactTargetsOnly") == 0) return true;
        var source = owner == null ? null : LoadedCoreIndex.find(level, owner);
        if (source != null && CoreRelations.allies(core, source)) return false;
        return !(shooter instanceof LivingEntity living) || CoreRelations.targetAllowed(level, core.creatureId(), living);
    }

    private static boolean intersects(AttackVolume volume, AABB box) {
        return volume.intersects(AttackVolume.box(box.getCenter(), new Vec3(box.getXsize(), box.getYsize(), box.getZsize()).scale(.5), new org.joml.Quaterniond()));
    }
    /** Translating projectile AABB against a fixed rotated box; intersect all separating-axis time intervals. */
    private static boolean swept(ContactSensorGeometry.Frame frame, AABB end, Vec3 previousOffset) {
        var world = List.of(new Vec3(1,0,0),new Vec3(0,1,0),new Vec3(0,0,1));
        var local = world.stream().map(axis -> dev.sablelife.attack.ContactBox.rotate(frame.rotation(),axis)).toList();
        var axes = new ArrayList<Vec3>(15); axes.addAll(world); axes.addAll(local);
        for(var a:world) for(var b:local) axes.add(a.cross(b));
        var start = end.getCenter().add(previousOffset).subtract(frame.center());
        var motion = previousOffset.scale(-1); var half = frame.half();
        double from = 0, to = 1;
        for(var axis:axes) {
            if(axis.lengthSqr()<1e-12)continue;
            double extent = Math.abs(axis.dot(local.get(0)))*half.x + Math.abs(axis.dot(local.get(1)))*half.y + Math.abs(axis.dot(local.get(2)))*half.z
                    + (Math.abs(axis.x)*end.getXsize()+Math.abs(axis.y)*end.getYsize()+Math.abs(axis.z)*end.getZsize())/2 + 1e-7;
            double position = axis.dot(start), speed = axis.dot(motion);
            if(Math.abs(speed)<1e-12) { if(Math.abs(position)>extent)return false; continue; }
            double a=(-extent-position)/speed, b=(extent-position)/speed;
            from=Math.max(from,Math.min(a,b));to=Math.min(to,Math.max(a,b));
            if(from>to)return false;
        }
        return true;
    }
    /** Read only loaded sections. A single non-empty section must not force a full world lookup per cell. */
    static int terrain(ServerLevel level, AttackVolume volume, Work work) {
        var bounds = volume.bounds();
        if (!Double.isFinite(bounds.getSize()) || bounds.getSize() > 64) return -1;
        int x0 = (int) Math.floor(bounds.minX), x1 = (int) Math.floor(bounds.maxX);
        int z0 = (int) Math.floor(bounds.minZ), z1 = (int) Math.floor(bounds.maxZ);
        int y0 = Math.max(level.getMinBuildHeight(), (int) Math.floor(bounds.minY));
        int y1 = Math.min(level.getMaxBuildHeight() - 1, (int) Math.floor(bounds.maxY));
        if (y0 > y1) return 0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
                if (!work.spend()) return -1;
                var chunk = level.getChunkSource().getChunkNow(cx, cz);
                if (chunk == null) return -1;
                int left = Math.max(x0, cx << 4), right = Math.min(x1, (cx << 4) + 15);
                int near = Math.max(z0, cz << 4), far = Math.min(z1, (cz << 4) + 15);
                for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                    if (!work.spend()) return -1;
                    var section = chunk.getSection(level.getSectionIndex(sy << 4));
                    if (section.hasOnlyAir()) continue;
                    int bottom = Math.max(y0, sy << 4), top = Math.min(y1, (sy << 4) + 15);
                    // Eight cheap palette reads per unit. Shape lookups and exact intersections still cost one each.
                    int cells = (right - left + 1) * (top - bottom + 1) * (far - near + 1);
                    if (!work.spend((cells + 7) / 8)) return -1;
                    for (var pos : BlockPos.betweenClosed(left, bottom, near, right, top, far)) {
                        var state = section.getBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15);
                        if (state.isAir()) continue;
                        if (!work.spend()) return -1;
                        for (var shape : state.getCollisionShape(level, pos).toAabbs()) {
                            if (!work.spend()) return -1;
                            if (intersects(volume, shape.move(pos))) return 1;
                        }
                    }
                }
            }
        }
        return 0;
    }

    /** -1 means incomplete, 0 clear, 1 actual collision shape contact. */
    private static int blocks(ServerLevel level, AttackVolume volume, SubLevel body, Work work) {
        var bounds = volume.bounds();
        if (body != null) {
            AABB local = null;
            for (int c = 0; c < 8; c++) {
                var p = body.logicalPose().transformPositionInverse(new Vec3((c & 1) == 0 ? bounds.minX : bounds.maxX,
                        (c & 2) == 0 ? bounds.minY : bounds.maxY, (c & 4) == 0 ? bounds.minZ : bounds.maxZ));
                local = local == null ? new AABB(p, p) : local.minmax(new AABB(p, p));
            }
            bounds = local;
            var plot = body.getPlot().getBoundingBox();
            if (plot == null) return 0;
            if (!bounds.intersects(new AABB(plot.minX(), plot.minY(), plot.minZ(), plot.maxX() + 1., plot.maxY() + 1., plot.maxZ() + 1.))) return 0;
            bounds = bounds.intersect(new AABB(plot.minX(), plot.minY(), plot.minZ(), plot.maxX() + 1., plot.maxY() + 1., plot.maxZ() + 1.));
        }
        if (!Double.isFinite(bounds.getSize()) || bounds.getSize() > 64) return -1;
        int x0 = (int)Math.floor(bounds.minX), y0 = (int)Math.floor(bounds.minY), z0 = (int)Math.floor(bounds.minZ);
        int x1 = (int)Math.floor(bounds.maxX), y1 = (int)Math.floor(bounds.maxY), z1 = (int)Math.floor(bounds.maxZ);
        for (var pos : BlockPos.betweenClosed(x0, y0, z0, x1, y1, z1)) {
            if (!work.spend()) return -1;
            if (!level.hasChunkAt(pos)) return -1;
            if (body == null && (pos.getY() < level.getMinBuildHeight() || pos.getY() >= level.getMaxBuildHeight())) continue;
            var state = level.getBlockState(pos);
            if (state.isAir()) continue;
            for (var shape : state.getCollisionShape(level, pos).toAabbs()) {
                if (!work.spend()) return -1;
                var b = shape.move(pos);
                if (body == null) { if (intersects(volume, b)) return 1; }
                else {
                    var pose = body.logicalPose(); var point = b.getCenter(); var center = pose.transformPosition(point);
                    var voxel = new AttackVolume(center,
                            pose.transformPosition(point.add(b.getXsize()/2, 0, 0)).subtract(center),
                            pose.transformPosition(point.add(0, b.getYsize()/2, 0)).subtract(center),
                            pose.transformPosition(point.add(0, 0, b.getZsize()/2)).subtract(center));
                    if (volume.intersects(voxel)) return 1;
                }
            }
        }
        return 0;
    }
    private ContactSensorQuery() {}
}
