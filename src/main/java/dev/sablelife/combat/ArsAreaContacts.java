package dev.sablelife.combat;

import dev.sablelife.attack.AttackVolume;
import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.FireworkRocketEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;
import org.joml.Quaterniond;
import java.util.*;

/** Expand only Ars' own hit queries. Damage, timing and caster checks remain with the spell. */
public final class ArsAreaContacts {
    private static final Set<Entity> ROCKETS = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Set<Class<?>> FAILED = new HashSet<>();
    private ArsAreaContacts() {}

    public static Vec3 world(Level level, Vec3 point) {
        if (FAILED.contains(Vec3.class)) return point;
        try {
            return SableBodyProbe.toWorld(level,point);
        } catch (RuntimeException | LinkageError failure) {
            if (FAILED.add(Vec3.class)) warn(Vec3.class,failure);
            return point;
        }
    }

    public static Entity track(Entity entity) {
        if (entity instanceof FireworkRocketEntity && entity.level() instanceof ServerLevel && !FAILED.contains(entity.getClass())) {
            try {
                var point = world(entity.level(),entity.position());
                if (!entity.position().equals(point)) entity.setPos(point);
                ROCKETS.add(entity);
            } catch (RuntimeException | LinkageError failure) {
                if (FAILED.add(entity.getClass())) warn(entity.getClass(),failure);
            }
        }
        return entity;
    }

    public static boolean wetReceiver(Entity entity) {
        if (!(entity instanceof EntityHitbox) || !(entity.level() instanceof ServerLevel level)) return false;
        return level.getFluidState(entity.blockPosition()).is(net.minecraft.tags.FluidTags.WATER);
    }

    public static boolean rocket(Entity entity) {
        return entity instanceof FireworkRocketEntity && entity.level() instanceof ServerLevel && ROCKETS.contains(entity);
    }

    public static <T extends Entity> List<T> include(Entity source, AABB bounds, Class<T> type, List<T> original) {
        if (!(source.level() instanceof ServerLevel level) || FAILED.contains(source.getClass())
                || !type.isAssignableFrom(EntityHitbox.class)) return original;
        try {
            var volume = AttackVolume.box(bounds.getCenter(),
                    new Vec3(bounds.getXsize(),bounds.getYsize(),bounds.getZsize()).scale(.5), new Quaterniond());
            var hits = BodySphereQuery.queryUnoccludedVolume(level,volume);
            if (hits.isEmpty()) return original;
            List<T> result = new ArrayList<>(original);
            for (var hit : hits) {
                if (EntityHitboxes.blocksStructure(hit.core())
                        || !(source instanceof FireworkRocketEntity) && original.stream().anyMatch(e -> e instanceof EntityHitbox box && box.core()==hit.core())) continue;
                var block = new BlockHitResult(hit.point(),Direction.UP,hit.block(),false);
                var target = ArsHarmBridge.contact(level,hit.core(),block,null);
                if (target == null) continue;
                // Stop just outside the surface so vanilla rocket visibility rays see the near face.
                var delta = source.position().subtract(hit.point());
                target.setPos(hit.point().add(delta.normalize().scale(.001)));
                ArsHarmBridge.sample(level,target);
                result.add(type.cast(target));
            }
            return result;
        } catch (RuntimeException | LinkageError failure) {
            FAILED.add(source.getClass());
            warn(source.getClass(),failure);
            return original;
        }
    }

    private static void warn(Class<?> type, Throwable failure) {
        com.mojang.logging.LogUtils.getLogger().warn("Ars spell contact failed for {}",type.getName(),failure);
    }
}
