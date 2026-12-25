package dev.sablelife.module;

import com.mojang.logging.LogUtils;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.Event;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.LogicalSide;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.VanillaGameEvent;

import java.util.*;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.event.PlayLevelSoundEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingEvent;
import static dev.sablelife.module.SoundCategories.*;

/** Only server-authored actions. No client sound packets or world scans. */
public final class SoundEventsBridge {
    private static final Map<ServerLevel,Set<SoundSensor>> listeners = new WeakHashMap<>();

    private static final Map<ServerLevel,Set<SoundSensor>> rawListeners = new WeakHashMap<>();

    static void listen(SoundSensor sensor, ServerLevel level,boolean raw) {
        if(raw)rawListeners.computeIfAbsent(level, ignored -> Collections.newSetFromMap(new WeakHashMap<>())).add(sensor);
        listeners.computeIfAbsent(level, ignored -> Collections.newSetFromMap(new WeakHashMap<>())).add(sensor);
    }

    static void remove(SoundSensor sensor, HeartBlockEntity heart) {
        if (heart.getLevel() instanceof ServerLevel level) {
            var group = listeners.get(level);
            if (group != null) group.remove(sensor);
            var raw=rawListeners.get(level);
            if(raw!=null)raw.remove(sensor);
        }
    }

    private static void vanilla(VanillaGameEvent event) {
        if (!(event.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
        var type = event.getVanillaEvent();
        var group = listeners.get(level);
        if (group == null || group.isEmpty()) return;
        int bit;
        if(type.is(GameEvent.STEP)){
            if(event.getCause() instanceof Player player && player.isShiftKeyDown())return;
            bit=STEPS;
        }
        else if(type.is(GameEvent.HIT_GROUND))bit=MOTION;
        else if(type.is(GameEvent.SWIM)||type.is(GameEvent.SPLASH))bit=SWIM;
        else if(type.is(GameEvent.BLOCK_PLACE))bit=PLACE;
        else if(type.is(GameEvent.BLOCK_DESTROY))bit=BREAK;
        else if(type.is(GameEvent.BLOCK_ACTIVATE)||type.is(GameEvent.BLOCK_DEACTIVATE)
                ||type.is(GameEvent.BLOCK_OPEN)||type.is(GameEvent.BLOCK_CLOSE)||type.is(GameEvent.BLOCK_CHANGE))bit=USE;
        else if(type.is(GameEvent.CONTAINER_OPEN)||type.is(GameEvent.CONTAINER_CLOSE))bit=CONTAINER;
        else if(type.is(GameEvent.PROJECTILE_SHOOT))bit=ATTACK;
        else if(type.is(GameEvent.PROJECTILE_LAND))bit=IMPACT;
        else if(type.is(GameEvent.EXPLODE))bit=EXPLOSION;
        else if(type.is(GameEvent.ENTITY_DAMAGE))bit=DAMAGE;
        else if(type.is(GameEvent.INSTRUMENT_PLAY))bit=INSTRUMENT;
        else if(type.is(GameEvent.ITEM_INTERACT_START) && event.getCause() instanceof LivingEntity source) {
            try {
                var animation=source.getUseItem().getUseAnimation();
                if(animation!=UseAnim.EAT && animation!=UseAnim.DRINK)return;
                bit=animation==UseAnim.EAT?EAT:DRINK;
            } catch (RuntimeException | LinkageError failure) {
                if (!warnedItem) {
                    warnedItem = true;
                    LogUtils.getLogger().warn("Sound Sensor could not identify the use animation for {}",
                            source.getUseItem().getItem().getClass().getName(), failure);
                }
                return;
            }
        } else return;
        if ((bit==STEPS || bit==INSTRUMENT) && !(event.getCause() instanceof LivingEntity))return;
        emit(level,event.getCause(),event.getEventPosition(),bit,null);
    }

    private static void jump(LivingEvent.LivingJumpEvent event) {
        var entity=event.getEntity();
        if(entity.level() instanceof ServerLevel level)emit(level,entity,entity.position(),MOTION,null);
    }

    private static void melee(LivingDamageEvent.Post event) {
        var source=event.getSource();
        if(event.getNewDamage()>0 && source.getDirectEntity() instanceof LivingEntity attacker
                && source.getEntity()==attacker && attacker.level() instanceof ServerLevel level
                && (source.is(net.minecraft.world.damagesource.DamageTypes.PLAYER_ATTACK)
                ||source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK)
                ||source.is(net.minecraft.world.damagesource.DamageTypes.MOB_ATTACK_NO_AGGRO)))
            emit(level,attacker,attacker.position(),ATTACK,null);
    }

    private static void sound(PlayLevelSoundEvent event) {
        if(!(event.getLevel() instanceof ServerLevel level) || !level.getServer().isSameThread()
                || event.getSound()==null || !(event.getNewVolume()>0))return;
        var raw=rawListeners.get(level);
        if(raw==null || raw.isEmpty())return;
        int category=sourceBit(event.getSource());
        String id=event.getSound().value().getLocation().toString();
        if(event instanceof PlayLevelSoundEvent.AtPosition at)emit(level,null,at.getPosition(),category,id);
        else if(event instanceof PlayLevelSoundEvent.AtEntity at){
            if(at.getEntity() instanceof Player player){
                if(player.isShiftKeyDown() && event.getSound().value().getLocation().getPath().endsWith(".step"))return;
                // A mod can attach a HOSTILE sound directly to a player. Keep the
                // original ID for explicit filters, but don't report a hostile mob.
                if(event.getSource()==SoundSource.HOSTILE)category=sourceBit(SoundSource.PLAYERS);
            }
            emit(level,at.getEntity(),at.getEntity().position(),category,id);
        }
    }

    private static void emit(ServerLevel level, Entity cause, Vec3 position, int bit, String id) {
        if(!level.getServer().isSameThread())return;
        var group = (id==null?listeners:rawListeners).get(level);
        if(group==null || group.isEmpty())return;
        Entity actor=cause instanceof Projectile projectile?projectile.getOwner():cause;
        LivingEntity source=actor instanceof LivingEntity living?living:null;
        if(source!=null && (source.isSpectator() || source.isRemoved()))return;
        var world = SableBodyProbe.toWorld(level,position);
        for (var listener : group) {
            try {
                listener.hear(level,source,world,bit,id);
            } catch (RuntimeException | LinkageError failure) {
                listener.warn(failure);
            }
        }
    }

    public static void register() {
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,SoundEventsBridge::vanilla);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,SoundEventsBridge::jump);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,SoundEventsBridge::melee);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,SoundEventsBridge::sound);
        if (!ModList.get().isLoaded("tacz")) return;
        try {
            var type = Class.forName("com.tacz.guns.api.event.common.GunFireEvent",false,
                    SoundEventsBridge.class.getClassLoader()).asSubclass(Event.class);
            var side = type.getMethod("getLogicalSide");
            var shooter = type.getMethod("getShooter");
            if (side.getReturnType() != LogicalSide.class || !LivingEntity.class.isAssignableFrom(shooter.getReturnType()))
                throw new NoSuchMethodException("Incompatible TaCZ GunFireEvent");
            NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST,false,type, event -> {
                if (disabled) return;
                try {
                    if (side.invoke(event) != LogicalSide.SERVER || !(shooter.invoke(event) instanceof LivingEntity entity)
                            || !(entity.level() instanceof ServerLevel level) || !level.getServer().isSameThread()) return;
                    emit(level,entity,entity.position(),SHOT,null);
                } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
                    disable(error);
                }
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException error) {
            disable(error);
        }
    }

    private static boolean warnedItem;
    private static volatile boolean disabled;
    private static void disable(Throwable error) {
        disabled = true;
        LogUtils.getLogger().warn("Sound Sensor cannot listen to TaCZ gunfire. Other sounds remain active.", error);
    }
}
