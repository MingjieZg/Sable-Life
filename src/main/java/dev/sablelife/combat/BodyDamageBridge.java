package dev.sablelife.combat;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.*;
import dev.sablelife.module.ArmorRules.HitType;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.*;
import net.minecraft.world.level.Explosion;
import org.jetbrains.annotations.Nullable;
import java.lang.reflect.*;
import java.util.*;
/** Explicit hit-to-core transfer: no living entities or proxy hitboxes are spawned. */
public final class BodyDamageBridge {
 private static final String HITS="SableLifeHitCreatures";
 public interface BlastProfile {
  double sablelife$blastRange();
  float sablelife$blastDamage(double distance);
  default DamageSource sablelife$blastSource(DamageSource fallback) { return fallback; }
 }
 public interface ProjectileProfile {
  /** NaN delegates to the standard projectile calculation. */
  float sablelife$projectileDamage();
 }
 public static boolean hit(Entity source,BlockHitResult hit,float amount){
  return hit(source, hit, amount, null);
 }
 private static boolean hit(Entity source, BlockHitResult hit, float amount, @Nullable BlockHitResult preciseHit) {
  if(!(source.level() instanceof ServerLevel level)||source.isRemoved()||!Float.isFinite(amount)||amount<=0)return false;
  var core=BodyCombat.findDamageHeart(level,hit.getBlockPos());
  return core!=null&&hit(level,core,source,hit,amount,preciseHit);
 }
 static boolean hit(ServerLevel level,HeartBlockEntity core,Entity source,BlockHitResult hit,float amount){
  return hit(level, core, source, hit, amount, null);
 }
 private static boolean hit(ServerLevel level, HeartBlockEntity core, Entity source, BlockHitResult hit, float amount,
                            @Nullable BlockHitResult preciseHit) {
  if(core.isRemoved()||core.isControlCore()||core.health().state()!=HeartState.ALIVE)return false;
  var data=source.getPersistentData();if(data.hasUUID("SableLifeAttackOwner")&&!core.acceptsLifeAttack(data.getUUID("SableLifeAttackOwner")))return false;
  var hits=data.getCompound(HITS);var key=core.creatureId().toString();if(hits.getBoolean(key)||hits.getAllKeys().size()>=64)return false;
  float before=core.health().current();
  if (!core.modules().damageBoxes.bodyDamage(core, source, hit.getBlockPos(),
      Math.min(amount, HeartHealth.MAX_CONFIGURED_HEALTH), true, false, HitType.PROJECTILE, preciseHit)) return false;
  dev.sablelife.attack.AttackHitCredit.record(source,Math.max(0,before-core.health().current()));dev.sablelife.attack.CombatEventHooks.killed(source,core);
  hits.putBoolean(key,true);data.put(HITS,hits);BodyCombat.feedback(level,hit,core,before-core.health().current(),source instanceof Projectile p&&p.getOwner() instanceof net.minecraft.world.entity.player.Player player?player:null,false);return true;
 }
 public static void externalProjectile(ExternalProjectileDamageSource source,BlockHitResult hit,float amount){
  var projectile=source.getDirectEntity();
  if(!(projectile.level() instanceof ServerLevel level)||projectile.isRemoved()||!Float.isFinite(amount)||amount<=0)return;
  var core=BodyCombat.findDamageHeart(level,hit.getBlockPos());
  if(core==null||core.isControlCore()||core.health().state()!=HeartState.ALIVE||EntityHitboxes.blocksStructure(core))return;
  core.modules().damageBoxes.externalProjectileBody(core,source,hit,Math.min(amount,HeartHealth.MAX_CONFIGURED_HEALTH));
 }

 /** Retain the native firing interval and attribute a ranged hit to its shooter, without projectile lifetime stamps. */
 public static DamageSource continuousRangedSource(DamageSource source) {
  return source instanceof ContinuousRangedDamageSource ? source : new ContinuousRangedDamageSource(source);
 }

 /** The caller supplies the native weapon's accepted block contact after its firing interval has elapsed. */
 public static void continuousRangedBody(DamageSource source, BlockHitResult hit, float amount) {
  var attacker = source.getEntity() != null ? source.getEntity() : source.getDirectEntity();
  if (attacker == null || !(attacker.level() instanceof ServerLevel level) || attacker instanceof LivingEntity && attacker.isRemoved()
      || hit.getType() != HitResult.Type.BLOCK || !Double.isFinite(hit.getLocation().lengthSqr())
      || !Float.isFinite(amount) || amount <= 0) return;
  var core = BodyCombat.findDamageHeart(level, hit.getBlockPos());
  if (core == null || core.isRemoved() || core.isControlCore() || core.health().state() != HeartState.ALIVE
      || EntityHitboxes.blocksStructure(core)) return;
  core.modules().damageBoxes.continuousRangedBody(core, continuousRangedSource(source), hit,
      Math.min(amount, HeartHealth.MAX_CONFIGURED_HEALTH));
 }
 public static float contact(Entity source,BlockHitResult hit,float damage){
  if(source==null||source.isRemoved()||source instanceof LivingEntity living&&!living.isAlive()||!(source.level() instanceof ServerLevel level)||hit==null||hit.getType()!=HitResult.Type.BLOCK||!Double.isFinite(hit.getLocation().lengthSqr())||!Float.isFinite(damage)||damage<=0)return 0;
  var core=BodyCombat.findDamageHeart(level,hit.getBlockPos());
  if(core==null||core.isRemoved()||core.isControlCore()||core.health().state()!=HeartState.ALIVE)return 0;
  var data=source.getPersistentData();if(data.hasUUID("SableLifeAttackOwner")&&!core.acceptsLifeAttack(data.getUUID("SableLifeAttackOwner")))return 0;
  float before=core.health().current();if(!core.modules().damageBoxes.bodyDamage(core,source,hit.getBlockPos(),Math.min(damage,HeartHealth.MAX_CONFIGURED_HEALTH),false,true))return 0;
  float actual=Math.max(0,before-core.health().current());dev.sablelife.attack.AttackHitCredit.record(source,actual);dev.sablelife.attack.CombatEventHooks.killed(source,core);
  BodyCombat.feedback(level,hit,core,actual,source instanceof net.minecraft.server.level.ServerPlayer player?player:source instanceof Projectile p&&p.getOwner() instanceof net.minecraft.world.entity.player.Player player?player:null,false);
  return actual;
 }
 public static boolean melee(net.minecraft.server.level.ServerPlayer player,HeartBlockEntity core,net.minecraft.core.BlockPos block,Vec3 point,float amount) {
  return melee(player,core,block,point,amount,dev.sablelife.module.ArmorRules.HitType.MELEE,false,null);
 }
 /** A native compatibility hook already resolved the hit's phase, targets and receiver aliases. */
 public static boolean scopedMelee(net.minecraft.server.level.ServerPlayer player,HeartBlockEntity core,net.minecraft.core.BlockPos block,Vec3 point,float amount) {
  return scopedMelee(player,core,block,point,amount,dev.sablelife.module.ArmorRules.HitType.MELEE);
 }
 public static boolean scopedMelee(net.minecraft.server.level.ServerPlayer player,HeartBlockEntity core,net.minecraft.core.BlockPos block,Vec3 point,float amount,dev.sablelife.module.ArmorRules.HitType type) {
  return melee(player,core,block,point,amount,type,true,null);
 }
 static boolean scopedMelee(LivingEntity attacker,HeartBlockEntity core,net.minecraft.core.BlockPos block,Vec3 point,DamageSource source,float amount) {
  return melee(attacker,core,block,point,amount,EntityHitboxes.hitType(source,attacker.level().getGameTime()),true,source);
 }
 private static boolean melee(LivingEntity attacker,HeartBlockEntity core,net.minecraft.core.BlockPos block,Vec3 point,float amount,dev.sablelife.module.ArmorRules.HitType type,boolean scoped,DamageSource source) {
  if(!(attacker.level() instanceof ServerLevel level)||attacker.isSpectator()||core.getLevel()!=level||core.isRemoved()||core.isControlCore()||!Float.isFinite(amount)||amount<=0
      ||!BodyCombat.ownsDamageBlock(level,core,block))return false;
  float before=core.health().current();
  float bounded=Math.min(amount,HeartHealth.MAX_CONFIGURED_HEALTH);
  boolean applied=scoped?core.damageAt(block,bounded,attacker,type,source,null):core.modules().damageBoxes.bodyDamage(core,attacker,block,bounded,false,false,type);
  if(!applied)return false;
  var player=attacker instanceof net.minecraft.server.level.ServerPlayer serverPlayer?serverPlayer:null;
  BodyCombat.feedback(level,new BlockHitResult(point,net.minecraft.core.Direction.UP,block,false),core,before-core.health().current(),player,false);return true;
 }
 // Iron's Arms 'n Artifice resolves per-pellet damage from current velocity through resolveDamage().
 // Keep existing accessors first; cache the method, never its dynamic damage result.
 private static final ClassValue<Optional<Method>> DAMAGE=new ClassValue<>(){protected Optional<Method> computeValue(Class<?> type){for(String key:List.of("getDamage","getBaseDamage","resolveDamage"))for(Class<?>[] args:List.of(new Class<?>[]{Vec3.class},new Class<?>[]{}))try{var method=type.getMethod(key,args);if(Number.class.isAssignableFrom(box(method.getReturnType())))return Optional.of(method);}catch(NoSuchMethodException ignored){}return Optional.empty();}};
 private static Class<?> box(Class<?> type){return type==float.class?Float.class:type==double.class?Double.class:type==int.class?Integer.class:type;}
 public static float projectileDamage(Entity source,Vec3 point){try{var method=DAMAGE.get(source.getClass()).orElse(null);if(method==null)return 0;return ((Number)(method.getParameterCount()==0?method.invoke(source):method.invoke(source,point))).floatValue();}catch(ReflectiveOperationException e){return 0;}}
 public static void projectile(Entity source, BlockHitResult hit) {
  projectile(source, hit, null);
 }

 static void nativeProjectileImpact(Projectile source, BlockHitResult hit) {
  projectile(source, hit, hit);
 }

 private static void projectile(Entity source, BlockHitResult hit, @Nullable BlockHitResult preciseHit) {
  float damage = projectileDamage(source, SableBodyProbe.toWorld(source.level(), hit.getLocation()));
  hit(source, hit, damage, preciseHit);
 }
 private static final ClassValue<Optional<Field>> CANNON_DAMAGE=new ClassValue<>(){protected Optional<Field> computeValue(Class<?> type){for(var c=type;c!=null;c=c.getSuperclass())try{var f=c.getDeclaredField("damage");f.setAccessible(true);return Optional.of(f);}catch(NoSuchFieldException ignored){}return Optional.empty();}};
 public static void cannon(Entity source,BlockHitResult hit){try{var field=CANNON_DAMAGE.get(source.getClass()).orElse(null);if(field!=null)hit(source,hit,((Number)field.get(source)).floatValue());}catch(IllegalAccessException ignored){}}
 public static double explosionRange(Explosion e){if(e instanceof BlastProfile profile)return profile.sablelife$blastRange();try{return ((Number)e.getClass().getMethod("getEntityRadius").invoke(e)).doubleValue()*2;}catch(ReflectiveOperationException ignored){return e.radius()*2;}}
 public static float explosionDamage(Explosion e,double distance,double range){if(e instanceof BlastProfile profile)return profile.sablelife$blastDamage(distance);double impact=Math.max(0,1-distance/range);return (float)((impact*impact+impact)*.5*7*range+1);}
 private BodyDamageBridge(){}
}

