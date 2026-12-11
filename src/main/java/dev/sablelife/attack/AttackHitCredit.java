package dev.sablelife.attack;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.MoveOutcome;
import dev.sablelife.module.VirtualModule;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
/** Constant-time projectile ownership lookup; never scan the world for an attacker. */
public final class AttackHitCredit {
 public static final String MODULE="SableLifeAttackModule";
 static final String SURVIVAL_CORE = "SableLifeSurvivalAttackCore";
 interface MoveProjectile {
  MoveOutcome.Attempt moveAttempt();
  void moveAttempt(MoveOutcome.Attempt attempt);
 }
 public static void attach(Entity projectile,HeartBlockEntity heart,VirtualModule module) {
  var data = projectile.getPersistentData();
  data.putUUID("SableLifeAttackOwner", heart.creatureId());
  data.putUUID(MODULE, module.id());
  data.putBoolean(SURVIVAL_CORE, heart.isSurvivalCore());
  if (projectile instanceof MoveProjectile shot && module.emitter() == null && module.value("trigger") == 4) {
   var run = heart.modules().moveOutcome(module.id());
   if (run != null) shot.moveAttempt(run.attempt());
  }
 }
 public static void record(Entity projectile,double loss){
  if(projectile==null||loss<=0||!(projectile.level() instanceof ServerLevel level))return;
  if (projectile instanceof MoveProjectile shot && shot.moveAttempt() != null) shot.moveAttempt().recordHit();
  var tag=projectile.getPersistentData();
  if(!tag.hasUUID("SableLifeAttackOwner")||!tag.hasUUID(MODULE))return;var core=dev.sablelife.ownership.LoadedCoreIndex.find(level,tag.getUUID("SableLifeAttackOwner"));
  if(core!=null)core.modules().hitCounter.record(core,tag.getUUID(MODULE),loss);
 }
 static void resolveShot(Entity source) {
  if (source instanceof MoveProjectile shot && shot.moveAttempt() != null) shot.moveAttempt().resolve();
 }
 private AttackHitCredit(){}
}
