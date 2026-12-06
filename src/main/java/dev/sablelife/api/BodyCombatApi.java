package dev.sablelife.api;
import dev.sablelife.attack.AttackVolume;
import dev.sablelife.combat.*;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.*;
import java.util.List;
import java.util.function.DoubleUnaryOperator;
import java.util.function.Supplier;
import org.joml.Quaterniond;
/** Experimental server API. Targets are real owned body voxels; no proxy Entity is constructed. */
public final class BodyCombatApi {
 public static boolean projectile(Projectile source,BlockHitResult hit,float damage){
  return source!=null&&hit!=null&&hit.getType()==HitResult.Type.BLOCK&&Double.isFinite(hit.getLocation().lengthSqr())&&BodyDamageBridge.hit(source,hit,damage);
 }
 /** One validated continuous attack window; caller owns cadence. Returns actual health removed. */
 public static float contact(Entity source,BlockHitResult hit,float damage){return BodyDamageBridge.contact(source,hit,damage);}
 /** One invocation is one attack window. Persistent callers must retain their own original cadence. */
 public static int sphere(Entity source,Vec3 center,Vec3 visibilityOrigin,double radius,DoubleUnaryOperator damageAtDistance){
  return sphere(source,center,visibilityOrigin,radius,damageAtDistance,java.util.Set.of());
 }
 public static int sphere(Entity source,Vec3 center,Vec3 visibilityOrigin,double radius,DoubleUnaryOperator damageAtDistance,java.util.Set<java.util.UUID> excluded){
  if(source==null||center==null||visibilityOrigin==null||source.isRemoved()||!(source.level() instanceof ServerLevel level)||damageAtDistance==null)return 0;
  center=SableBodyProbe.toWorld(level,center);visibilityOrigin=SableBodyProbe.toWorld(level,visibilityOrigin);int hits=0;
  for(var hit:BodySphereQuery.query(level,center,visibilityOrigin,radius)){
   if(excluded!=null&&excluded.contains(hit.core().creatureId()))continue;
   double damage=damageAtDistance.applyAsDouble(hit.distance());if(!Double.isFinite(damage)||damage<=0)continue;
   var core=hit.core();if(core.getLevel()!=level||core.isRemoved()||core.isControlCore()||!BodyCombat.ownsDamageBlock(level,core,hit.block()))continue;
   var data=source.getPersistentData();if(data.hasUUID("SableLifeAttackOwner")&&!core.acceptsLifeAttack(data.getUUID("SableLifeAttackOwner")))continue;
   if(core.modules().damageBoxes.bodyDamage(core,source,hit.block(),(float)Math.min(damage,HeartHealth.MAX_CONFIGURED_HEALTH),false,true))hits++;
  }return hits;
 }

 /** Create one server-side stage of a native melee attack. Keep it across that stage's collision frames. */
 public static MeleePhase beginMeleePhase(LivingEntity attacker) {
  return new MeleePhase(attacker);
 }

 /** Shares one contact claim per Heart Core across structure blocks and entity receivers. */
 public static final class MeleePhase implements AutoCloseable {
  private final NativeMeleeStrike.Phase phase;

  private MeleePhase(LivingEntity attacker) {
   phase = new NativeMeleeStrike.Phase(attacker);
  }

  /** Resolve one validated plot-space block contact. Returns actual Heart Core health removed. */
  public float hitBody(DamageSource source, BlockHitResult hit, float amount) {
   var actor = phase.attacker();
   if (actor == null || source == null || source.getEntity() != actor || hit == null || hit.getType() != HitResult.Type.BLOCK
       || !Double.isFinite(hit.getLocation().lengthSqr()) || !Float.isFinite(amount) || amount <= 0 || phase.full()) return 0;
   var level = (ServerLevel) actor.level();
   if (!level.hasChunkAt(hit.getBlockPos())) return 0;
   var core = BodyCombat.findDamageHeart(level, hit.getBlockPos());
   if (core == null) return 0;
   float before = core.health().current();
   var point = SableBodyProbe.toWorld(level, hit.getLocation());
   return phase.hitBody(core, hit.getBlockPos(), point, source, amount) ? Math.max(0, before - core.health().current()) : 0;
  }

  /** Resolve a world-space axis-aligned collision volume. Returns the number of body damage applications. */
  public int hitBodies(DamageSource source, AABB worldBounds, float amount) {
   var actor = phase.attacker();
   if (actor == null || source == null || source.getEntity() != actor || worldBounds == null
       || !Float.isFinite(amount) || amount <= 0 || phase.full()) return 0;
   var level = (ServerLevel)actor.level();
   var eye = SableBodyProbe.toWorld(level, actor.getEyePosition());
   var halfSize = new Vec3(worldBounds.getXsize(), worldBounds.getYsize(), worldBounds.getZsize()).scale(.5);
   var volume = AttackVolume.box(worldBounds.getCenter(), halfSize, new Quaterniond());
   if (!volume.valid() || !(eye.distanceToSqr(volume.center()) <= 256 * 256)) return 0;
   int hits = 0;
   for (var hit : BodyAttackVolumes.query(level, eye, List.of(volume))) {
    if (phase.hitBody(hit.heart(), hit.block(), hit.point(), source, amount)) hits++;
    if (phase.full()) break;
   }
   return hits;
  }

  /** Run the native callback unless this phase has claimed its Heart Core or rejects the contact. */
  public <T> T hitEntity(Entity target, DamageSource source, Supplier<T> nativeAttack, T skippedResult) {
   return phase.hitReceiver(target, source, null, nativeAttack, skippedResult);
  }

  @Override public void close() {
   phase.close();
  }
 }

 private BodyCombatApi(){}
}
