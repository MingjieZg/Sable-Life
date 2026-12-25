package dev.sablelife.module;

import java.util.WeakHashMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;

/** Server thread only. No persistent entity data or global history for unrelated mobs. */
public final class TargetStateEvents {
    private static final WeakHashMap<LivingEntity,TargetStateEvents> OBSERVED = new WeakHashMap<>();
    long attack = -1, hurt = -1, jump = -1;
    static TargetStateEvents observe(LivingEntity entity) {
        return OBSERVED.computeIfAbsent(entity, ignored -> new TargetStateEvents());
    }
    public static void damaged(LivingDamageEvent.Post event) {
        if (!(event.getEntity().level() instanceof ServerLevel level) || !(event.getNewDamage()>0)) return;
        var victim = OBSERVED.get(event.getEntity());
        if (victim != null) victim.hurt = level.getGameTime();
        if (event.getSource().getEntity() instanceof LivingEntity attacker && attacker != event.getEntity()) {
            var owner = OBSERVED.get(attacker);
            if (owner != null) owner.attack = level.getGameTime();
        }
    }
    public static void jumped(LivingEvent.LivingJumpEvent event) {
        if (!(event.getEntity().level() instanceof ServerLevel level)) return;
        var target = OBSERVED.get(event.getEntity());
        if (target != null) target.jump = level.getGameTime();
    }
    private TargetStateEvents() {}
}
