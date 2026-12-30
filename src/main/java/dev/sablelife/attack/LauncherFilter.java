package dev.sablelife.attack;

import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.sablelife.combat.EntityHitbox;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.ownership.BodyOwnership;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;

import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/** Filter the firing assembly, never an arbitrary distance or a fixed number of ticks. */
public record LauncherFilter(UUID owner, Set<UUID> bodies) implements Predicate<SubLevel> {
    public static final LauncherFilter NONE = new LauncherFilter(null, Set.of());

    public static LauncherFilter of(HeartBlockEntity core) {
        if (core == null || core.getLevel() == null) return NONE;
        return new LauncherFilter(core.creatureId(), SableBodyProbe.connectedIds(core.getLevel(), core.getBlockPos()));
    }

    static LauncherFilter restore(ServerLevel world, UUID owner) {
        if (owner == null) return NONE;
        var core = BodyOwnership.get(world).loadedHeart(world, owner);
        return core == null ? new LauncherFilter(owner, Set.of()) : of(core);
    }

    @Override public boolean test(SubLevel body) {
        return bodies.contains(body.getUniqueId());
    }

    boolean ignores(Entity entity) {
        return owner != null && entity instanceof EntityHitbox box && box.core() != null
                && owner.equals(box.core().creatureId());
    }

    public ClipContext filter(ClipContext ray) {
        if (!bodies.isEmpty() && ray instanceof ClipContextExtension clip) clip.sable$setSubLevelIgnoring(this);
        return ray;
    }
}
