package dev.sablelife.combat;

import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import java.lang.reflect.Method;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.*;

/** Redirect only the current glyph. Never replace the hit for later glyphs in a chain. */
public final class ArsHarmBridge {
    private static final String PREFIX = "com.hollingsworth.arsnouveau.common.spell.effect.Effect";
    private static final Set<String> DIRECT = Set.of(PREFIX+"Harm",PREFIX+"Cut");
    private static final Set<String> CONDITIONAL = Set.of(PREFIX+"Crush",PREFIX+"Windshear",PREFIX+"Flare",PREFIX+"ColdSnap",
            PREFIX+"Wither",PREFIX+"Freeze",PREFIX+"Ignite");
    private static final Map<Class<?>,Method> METHODS = new HashMap<>();
    private static final Set<Class<?>> DISABLED = new HashSet<>();

    private ArsHarmBridge() {}

    public static boolean resolve(Object effect, HitResult hit, Level level, LivingEntity caster,
                                  Object stats, Object context, Object resolver) {
        if (!(level instanceof ServerLevel server) || hit == null) return false;
        Class<?> type = effect.getClass();
        String name = type.getName();
        boolean conditional = CONDITIONAL.contains(name);
        if ((!conditional && !DIRECT.contains(name)) || DISABLED.contains(type)) return false;
        try {
            BlockHitResult block = hit instanceof BlockHitResult b ? b : null;
            EntityHitbox box = hit instanceof EntityHitResult e && e.getEntity() instanceof EntityHitbox b ? b : null;
            if (block == null && (!conditional || box == null || box.isRemoved() || box.moduleId() == null)) return false;
            var core = block != null ? owner(server,block) : box.core();
            if (core == null || core.getLevel() != server || core.isRemoved() || core.health().state()!=HeartState.ALIVE)
                return false;
            var method = METHODS.get(type);
            if (method == null) {
                var loader = type.getClassLoader();
                String api = "com.hollingsworth.arsnouveau.api.spell.";
                method = type.getDeclaredMethod("onResolveEntity", EntityHitResult.class, Level.class,
                        LivingEntity.class, loader.loadClass(api + "SpellStats"), loader.loadClass(api + "SpellContext"),
                        loader.loadClass(api + "SpellResolver"));
                METHODS.put(type,method);
            }
            var target = contact(server,core,block,box);
            if (target == null) return false;
            try {
                if (conditional && !name.endsWith("Crush") && !name.endsWith("Windshear")) {
                    target.conditions = core.modules().damageBoxes.spellConditions();
                    target.conditions.prepare(target);
                }
                var point = SableBodyProbe.toWorld(server,hit.getLocation());
                method.invoke(effect,new EntityHitResult(target,point),server,caster,stats,context,resolver);
                return true;
            } finally {
                target.discard();
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            DISABLED.add(type);
            com.mojang.logging.LogUtils.getLogger().warn("Disabled Ars Nouveau contact handling for {}",name,failure);
            // The effect might already have dealt damage. Never retry its entity handler.
            return failure instanceof java.lang.reflect.InvocationTargetException;
        }
    }

    static HeartBlockEntity owner(ServerLevel server, BlockHitResult hit) {
        var pos = hit.getBlockPos();
        if (hit.getType()!=HitResult.Type.BLOCK || !server.hasChunkAt(pos) || server.getBlockState(pos).isAir()) return null;
        var core = BodyCombat.findDamageHeart(server,pos);
        return core == null || core.isControlCore() || !BodyCombat.ownsDamageBlock(server,core,pos)
                || EntityHitboxes.blocksStructure(core) ? null : core;
    }

    static EntityHitbox contact(ServerLevel level, HeartBlockEntity core, BlockHitResult hit, EntityHitbox box) {
        var target = SableLife.ENTITY_HITBOX.get().create(level);
        if (target == null) return null;
        target.bindContact(core,hit);
        target.delegate = box;
        Vec3 point = box == null ? SableBodyProbe.toWorld(level,hit.getBlockPos().getCenter()) : box.position();
        target.setPos(point);
        sample(level,target);
        return target;
    }

    static void sample(ServerLevel level, EntityHitbox target) {
        var pos = target.blockPosition();
        target.wet = level.getFluidState(pos).is(FluidTags.WATER);
        if (target.delegate != null) target.setTicksFrozen(target.delegate.getTicksFrozen());
        target.submerged = level.getFluidState(BlockPos.containing(target.getEyePosition())).is(FluidTags.WATER);
        var floor = pos.below();
        target.setOnGround(level.getBlockState(floor).isFaceSturdy(level,floor,net.minecraft.core.Direction.UP));
    }
}
