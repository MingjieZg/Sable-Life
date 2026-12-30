package dev.sablelife.module;

import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.LoadedCoreIndex;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import java.util.*;

/** One candidate pool per formation. Target positions stay live between spatial searches. */
public final class SummonTargetCache {
    public static final int REFRESH_TICKS=5;
    private List<AABB> coverage=List.of();
    private List<LivingEntity> candidates=List.of();
    private Map<UUID,LivingEntity> entities=Map.of();
    private Map<UUID, Double> damageScores = Map.of();
    private final Map<UUID,Vec3> centers=new LinkedHashMap<>();
    private long nextSearch=Long.MIN_VALUE,queries,revision;
    private int category=-1;
    private HeartBlockEntity policyOwner;
    public long queries(){return queries;}
    public long revision(){return revision;}
    public Vec3 point(UUID id){if(id==null)return null;var e=entities.get(id);return e!=null&&!e.isRemoved()&&e.isAlive()?centers.get(id):null;}
    public void suspend(){coverage=List.of();candidates=List.of();entities=Map.of();damageScores=Map.of();centers.clear();nextSearch=Long.MIN_VALUE;category=-1;}
    private static boolean contains(AABB outer,Vec3 point,double range){return outer.minX<=point.x-range&&outer.minY<=point.y-range&&outer.minZ<=point.z-range&&outer.maxX>=point.x+range&&outer.maxY>=point.y+range&&outer.maxZ>=point.z+range;}
    /** Separate distant search islands instead of scanning a large empty bounding box. */
    private static List<AABB> clusters(List<Vec3> points,double range){
        double padding=Math.min(2,Math.max(.1,range*.1));var result=new ArrayList<AABB>();
        for(var point:points){var box=new AABB(point,point).inflate(range+padding);
            for(int i=0;i<result.size();)if(box.intersects(result.get(i))){box=box.minmax(result.remove(i));i=0;}else i++;
            result.add(box);
        }
        return List.copyOf(result);
    }
    public void prepare(ServerLevel level,UUID owner,int mode,List<Vec3> positions,double range,long now){
        policyOwner=LoadedCoreIndex.find(level,owner);
        if(positions.isEmpty()){suspend();return;}
        boolean covered=mode==category;
        if(covered)for(var p:positions){boolean found=false;for(var c:coverage)if(contains(c,p,range)){found=true;break;}if(!found){covered=false;break;}}
        if(!covered||now>=nextSearch){
            coverage=clusters(positions,range);category=mode;var unique=new LinkedHashMap<UUID,LivingEntity>();
            for(var box:coverage){queries++;for(var target:ModuleTargets.query(level,owner,box,e->ModuleTargets.matches(e,mode)))unique.putIfAbsent(target.getUUID(),target);}
            candidates=List.copyOf(unique.values());entities=unique;centers.clear();nextSearch=now+REFRESH_TICKS;revision++;
            cacheDamage(now);
        }
        // Between searches, validate/refresh candidates once per group rather than per weapon.
        for(var entity:candidates){
            var id=entity.getUUID();boolean loaded=entity instanceof ModuleTargets.LifeTarget?LoadedCoreIndex.find(level,id)!=null:level.getEntity(id)==entity;
            if(entity.level()==level&&!entity.isRemoved()&&loaded&&dev.sablelife.heart.CoreRelations.targetAllowed(level,owner,entity)&&ModuleTargets.matches(entity,mode))centers.put(id,entity.getBoundingBox().getCenter());else centers.remove(id);
        }
    }
    private void cacheDamage(long now) {
        damageScores = Map.of();
        if (policyOwner == null || !policyOwner.relations().targetDamagePriority() || entities.isEmpty()) return;
        // Sample only the bounded damage ledger once per shared search for every member.
        for (var id : policyOwner.recentAttackers(now)) {
            if (!entities.containsKey(id)) continue;
            double damage = policyOwner.targetDamageScore(id, now);
            if (damage <= 0) continue;
            if (damageScores.isEmpty()) damageScores = new HashMap<>();
            damageScores.put(id, damage);
        }
    }

    public UUID select(UUID current,Vec3 origin,double range,boolean reselect){
        return select(current, origin, range, reselect, null);
    }

    UUID select(UUID current, Vec3 origin, double range, boolean reselect, HeartBlockEntity sightSource) {
        return select(current, origin, range, reselect, sightSource, null);
    }

    UUID select(UUID current, Vec3 origin, double range, boolean reselect, HeartBlockEntity sightSource, VirtualModule module) {
        double rangeSquared = range * range;
        var old = point(current);
        if (!reselect && old != null && old.distanceToSqr(origin) <= rangeSquared) {
            return visible(sightSource, origin, entities.get(current)) ? current : null;
        }
        // A blocked or missing lock waits for the next shared search before testing alternatives.
        if (!reselect && sightSource != null) return null;

        UUID chosen = null;
        var order = ModuleTargets.order(policyOwner, module);
        LivingEntity previous = null;
        double bestDistance = rangeSquared;
        double bestDamage = 0;
        boolean prioritizeDamage = reselect && !damageScores.isEmpty()
                && order.core() != null && policyOwner.relations().targetDamagePriority();
        for (var entry : centers.entrySet()) {
            UUID id = entry.getKey();
            if (point(id) == null) continue;
            double distance = entry.getValue().distanceToSqr(origin);
            if (distance > rangeSquared) continue;
            var candidate = entities.get(id);
            int rank = previous == null ? 0 : order.compare(candidate, previous);
            double damage = prioritizeDamage ? damageScores.getOrDefault(id, 0.0) : 0;
            if (chosen != null && (damage < bestDamage || damage == bestDamage
                    && (rank > 0 || rank == 0 && distance >= bestDistance))) continue;
            if (!visible(sightSource, origin, candidate)) continue;
            bestDistance = distance;
            previous = candidate;
            bestDamage = damage;
            chosen = id;
        }
        return chosen;
    }

    private static boolean visible(HeartBlockEntity source, Vec3 origin, LivingEntity target) {
        return source == null || ModuleTargets.visible((ServerLevel) source.getLevel(), source.creatureId(), origin, target);
    }

    static LivingEntity resolveInherited(ServerLevel level, HeartBlockEntity core, VirtualModule module, UUID id) {
        var target = ModuleTargets.resolve(level, id, core.creatureId());
        return target != null && !target.isRemoved() && ModuleTargets.matches(target, module) ? target : null;
    }

    static Vec3 inheritedPoint(LivingEntity target, Vec3 origin, double range, HeartBlockEntity sightSource) {
        if (target == null) return null;
        var point = target.getBoundingBox().getCenter();
        return point.distanceToSqr(origin) <= range * range && visible(sightSource, origin, target) ? point : null;
    }
}
