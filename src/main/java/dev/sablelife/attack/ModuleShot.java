package dev.sablelife.attack;

import dev.sablelife.sound.FlightEmitter;
import dev.sablelife.sound.ProjectileAudio;
import dev.sablelife.SableLife;
import dev.sablelife.module.ModuleAvailability;
import dev.sablelife.module.ProjectileTracer;
import dev.sablelife.module.ModuleHoming;
import dev.sablelife.module.ModuleMoveSet;
import dev.sablelife.module.MoveOutcome;
import dev.sablelife.module.ModuleTargets;
import dev.sablelife.module.SightMemory;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.*;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.*;
import net.minecraft.world.item.*;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import java.util.UUID;

/** Server swept collision; bullets have no gravity, shells share preview physics. */
public final class ModuleShot extends Entity implements ItemSupplier, AttackHitCredit.MoveProjectile {
    private OrbFlight orb;

    public void prepareOrb(HeartBlockEntity heart, VirtualModule module, LivingEntity target,
                           ModuleTargets.AttackAim aim, java.util.function.IntConsumer pulse) {
        prepareOrb(heart,module,target,aim,null,pulse);
    }
    public void prepareOrb(HeartBlockEntity heart, VirtualModule module, LivingEntity target,
                           ModuleTargets.AttackAim aim, UUID summonId, java.util.function.IntConsumer pulse) {
        orb = new OrbFlight(heart,module,target,aim,summonId,pulse);
        entityData.set(KIND,4);
        entityData.set(ORB,OrbFlight.style(module));
        diameter(orb.diameter());
        interactive(orb.interactive());
    }
    public void stopOrbSource() {
        if (orb!=null && !orb.coastAfterDeath()) discard();
    }
    void diameter(float size) { entityData.set(HITBOX,size); }
    void interactive(boolean value) { entityData.set(INTERACTIVE,value); }
    void progress(int value) { entityData.set(PROGRESS,value); }
    void redirect(Vec3 velocity) {
        setDeltaMovement(velocity);
        hasImpulse = true;
        traveled = 0;
        age = 0;
    }
    public boolean energyOrb() { return entityData.get(KIND)==4; }
    public CompoundTag orbStyle() { return entityData.get(ORB); }
    public String orbPhase() { return orb==null ? "" : orb.phase(); }
    public int orbProgress() { return entityData.get(PROGRESS); }
    @Override public boolean isPickable() { return energyOrb() || homingProjectile() ? entityData.get(INTERACTIVE) : super.isPickable(); }
    @Override public float getPickRadius() { if (homingProjectile() && isPickable()) return .3F; return isPickable() ? orbStyle().getFloat("orbMargin") : super.getPickRadius(); }
    @Override public boolean hurt(net.minecraft.world.damagesource.DamageSource source,float amount) {
        if (homingProjectile() && isPickable()) {
            if (isRemoved() || !(level() instanceof ServerLevel world)
                    || !(source.getEntity() instanceof net.minecraft.world.entity.player.Player player)
                    || player.level()!=world || player.isSpectator() || !player.isAlive()
                    || !Float.isFinite(amount) || amount<=0
                    || source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION)) return false;
            world.sendParticles(net.minecraft.core.particles.ParticleTypes.CRIT,getX(),getY(),getZ(),8,.15,.15,.15,.08);
            finishFlight();
            return true;
        }
        return orb==null ? super.hurt(source,amount) : orb.attack(this,source,amount);
    }
    private static final EntityDataAccessor<ItemStack> ITEM = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.ITEM_STACK);
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<org.joml.Vector3f> ITEM_ROTATION = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.VECTOR3);
    public org.joml.Vector3f itemRotation(){return new org.joml.Vector3f(entityData.get(ITEM_ROTATION));}
    public boolean customFlightItem(){return !entityData.get(ITEM).isEmpty()&&(entityData.get(KIND)==0||mortar());}
    private static final EntityDataAccessor<Float> HITBOX = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> FALLING_FIXED = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<org.joml.Vector3f> FALLING_ROTATION = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> FALLING_SIZE = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<CompoundTag> ORB = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.COMPOUND_TAG);
    private static final EntityDataAccessor<Integer> PROGRESS = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> INTERACTIVE = SynchedEntityData.defineId(ModuleShot.class, EntityDataSerializers.BOOLEAN);

    public boolean fallingProjectile(){return entityData.get(KIND)==2;}
    public float fallingItemSize(){return entityData.get(FALLING_SIZE);}
    @Override public AABB getBoundingBoxForCulling(){return fallingProjectile()?new AABB(position(),position()).inflate(fallingItemSize()):super.getBoundingBoxForCulling();}
    public boolean fixedFallingItem(){return entityData.get(KIND)==2&&entityData.get(FALLING_FIXED);}
    public org.joml.Vector3f fallingItemAngles(){return new org.joml.Vector3f(entityData.get(FALLING_ROTATION));}
    public org.joml.Quaternionf fallingItemRotation(){var r=fallingItemAngles();return new org.joml.Quaternionf().rotationXYZ((float)Math.toRadians(r.x),(float)Math.toRadians(r.y),(float)Math.toRadians(r.z));}
    private static float visualAngle(float v){return Float.isFinite(v)?Math.clamp(v,-180,180):0;}
    private java.util.List<dev.sablelife.module.ModuleParticles.Entry> trail = java.util.List.of();
    private ProjectileTracer tracer;
    private int mortarWarningColor;
    private CompoundTag blast = new CompoundTag();
    private VirtualModule impactConfig;
    private float damage;
    private ProjectilePiercing.Flight bulletPiercing;
    private double range = 64, traveled;
    private int age;
    private int visualLife;
    private UUID owner;
    private boolean summonedMortar;
    private boolean retiredAfterTrackingEnd;
    private VirtualModule homingConfig;
    private UUID homingTarget;
    private ModuleTargets.AttackAim homingAim;
    private int homingRevision;
    private final SightMemory homingSight = new SightMemory();
    private Vec3 homingCenter=Vec3.ZERO, homingHover=Vec3.ZERO;
    public boolean defaultHomingAppearance() { return homingProjectile() && entityData.get(ITEM).isEmpty(); }
    private int homingIndex, homingFlightAge, homingLegTicks;
    private net.minecraft.core.Direction homingDirection;
    private boolean homingLaunched;
    private boolean homingRangeAtHover;
    private ModuleHoming.Salvo homingSalvo;
    private HeartBlockEntity homingHeart;
    private MoveOutcome.Attempt moveAttempt;

    @Override public MoveOutcome.Attempt moveAttempt() { return moveAttempt; }
    @Override public void moveAttempt(MoveOutcome.Attempt attempt) { moveAttempt = attempt; }
    @Override public void onAddedToLevel() {
        super.onAddedToLevel();
        if (moveAttempt != null) moveAttempt.start();
    }
    @Override public void onRemovedFromLevel() {
        if (orb!=null && level() instanceof ServerLevel world) orb.removed(this,world);
        if (moveAttempt != null) moveAttempt.abandon();
        super.onRemovedFromLevel();
    }
    public boolean homingProjectile() { return entityData.get(KIND)==3; }
    public boolean summonedHomingProjectile() { return homingConfig != null && homingConfig.emitter() != null; }
    boolean transientSummonedProjectile() { return summonedMortar || summonedHomingProjectile(); }
    void retireAfterTrackingEnd() { retiredAfterTrackingEnd = true; }
    @Override public boolean shouldBeSaved() { return !energyOrb() && !transientSummonedProjectile() && super.shouldBeSaved(); }
    public UUID homingModule() { return homingConfig==null ? null : homingConfig.id(); }
    private LauncherFilter launcher = LauncherFilter.NONE;
    public UUID attackOwner() { return owner; }

    // Keep the launcher identity for terrain restrictions and projectile accounting.
    // Damage hooks read these tags instead and must see no faction or protected player.
    void detachCombatOwner() {
        var data = getPersistentData();
        data.remove("SableLifeAttackOwner");
        data.remove(ModuleDamage.ATTACK_PLAYER_OWNER);
        data.remove(ModuleDamage.ATTACK_PLAYER_UUID);
    }

    boolean protectsFromBlast(LivingEntity victim) {
        return orb != null && orb.protects(victim);
    }
    public UUID homingTarget() { return homingTarget; }
    public boolean hovering() { return homingProjectile() && !homingLaunched; }
    public void joinHomingSalvo(ModuleHoming.Salvo salvo) {
        homingSalvo = salvo;
        if (homingLaunched) salvo.recordLaunch(distributesAutomaticTargets() ? homingTarget : null);
    }

    private boolean distributesAutomaticTargets() {
        return homingRangeAtHover && homingConfig.value("targetMultiple") == 1;
    }

    public static ModuleShot homing(ServerLevel level,Vec3 point,Vec3 center,VirtualModule module,HeartBlockEntity heart,int index) {
        return homingWithAim(level, point, center, module, heart, index, null);
    }
    public static ModuleShot homing(ServerLevel level,Vec3 point,Vec3 center,VirtualModule module,HeartBlockEntity heart,int index,UUID moveTarget) {
        return homingWithAim(level, point, center, module, heart, index, ModuleTargets.AttackAim.fixed(moveTarget));
    }
    public static ModuleShot homingWithAim(ServerLevel level, Vec3 point, Vec3 center, VirtualModule module,
                                           HeartBlockEntity heart, int index, ModuleTargets.AttackAim aim) {
        var shot=new ModuleShot(level,module.value("homingDeploy") > 0 ? center : point,Vec3.ZERO,module,heart);
        shot.entityData.set(KIND,3); shot.entityData.set(HITBOX,(float)module.value("projectileHitbox")); shot.refreshDimensions();
        shot.interactive(module.value("homingIntercept")==1);
        shot.homingConfig=VirtualModule.load(module.save()); shot.homingCenter=center; shot.homingHover=point; shot.homingIndex=index; shot.homingHeart=heart;
        shot.homingAim = aim;
        if (module.emitter() != null) {
            shot.homingConfig.emitter(module.emitter());
            if (aim != null) shot.homingConfig.edit("targetMultiple", 0, "");
            shot.blast.putUUID("SoundOwner", module.audioId());
        }
        var direction=point.subtract(center);
        shot.setYRot((float)Math.toDegrees(Math.atan2(direction.x,direction.z)));
        shot.setXRot((float)Math.toDegrees(Math.atan2(direction.y,Math.hypot(direction.x,direction.z))));
        shot.range=Math.min(2048,module.value("homingLife")*module.value("speed")+2); return shot;
    }
    private Vec3 homingRangeOrigin() { return homingRangeAtHover ? homingHover : homingCenter; }

    private void homingSound(ServerLevel world,String key) {
        var timeline = homingConfig.soundTimeline(key);
        dev.sablelife.module.ModuleAudio.play(world, timeline.authored() ? homingConfig.audioId() : getUUID(), timeline, position());
    }

    public static boolean loadedProjectilePath(ServerLevel world, Vec3 from, Vec3 to, double margin) {
        var bounds = new AABB(from, to).inflate(margin);
        return world.hasChunksAt(BlockPos.containing(bounds.minX, bounds.minY, bounds.minZ),
                BlockPos.containing(bounds.maxX, bounds.maxY, bounds.maxZ));
    }

    private boolean steerHoming(ServerLevel world) {
        if(homingConfig==null || owner==null) { discard(); return false; }
        if(homingHeart==null || homingHeart.isRemoved()) homingHeart=dev.sablelife.ownership.BodyOwnership.get(world).loadedHeart(world,owner);
        if(homingHeart==null || homingHeart.health().state()!=dev.sablelife.heart.HeartState.ALIVE || !homingHeart.wireless().master()
                || !owner.equals(homingHeart.creatureId())) { discard(); return false; }
        boolean summoned = summonedHomingProjectile();
        var current = summoned ? homingConfig : homingHeart.modules().find(homingConfig.id());
        if (current == null || !(summoned ? ModuleAvailability.enabled(homingHeart, current)
                : dev.sablelife.module.HeartModules.status(current, homingHeart).equals("valid"))) { discard(); return false; }
        if (homingRevision != homingHeart.modules().revision()) {
            homingSight.clear();
            homingRevision = homingHeart.modules().revision();
        }
        Vec3 releasePoint = null;
        if(!homingLaunched) {
            if (homingAim != null) homingAim = homingAim.bindMoveAction(homingHeart, current);
            setDeltaMovement(Vec3.ZERO);
            int deploy=(int)homingConfig.value("homingDeploy");
            if(age < deploy) {
                var previous = position();
                var next = homingCenter.lerp(homingHover, ++age / (double) deploy);
                if (summoned && !loadedProjectilePath(world, previous, next, projectileDiameter() * .5)) {
                    discard();
                    return false;
                }
                setPos(next);
                if (tracer == null) drawHomingTrail(world,previous,position());
                return false;
            }
            if(age++ < deploy+(int)homingConfig.value("chargeTime")) {
                if(tracer == null && age%4==0) drawHomingTrail(world,position(),position());
                return false;
            }
            homingRangeAtHover = homingAim == null;
            boolean distribute = distributesAutomaticTargets();
            LivingEntity selected;
            if (homingRangeAtHover) {
                selected = ModuleHoming.automaticLaunchTarget(world, homingHeart, homingConfig, homingHover, position(),
                        distribute ? homingSalvo : null);
            } else {
                var targets = ModuleHoming.launchTargets(world, homingHeart, homingConfig, homingCenter, position(), homingAim);
                selected = targets.isEmpty() ? null : targets.get(homingIndex % targets.size());
            }
            if (selected == null) { discard(); return false; }
            homingTarget = selected.getUUID();
            if (homingAim != null && homingTarget.equals(homingAim.id()) && !SightMemory.enabled(current)) {
                var observed = homingAim.observation(homingHeart, current);
                if (observed != null && !observed.visible()) releasePoint = observed.point();
            }
            launcher = LauncherFilter.of(homingHeart);
            homingLaunched = true;
            if (flightAudio != null) flightAudio.launch(this);
            homingAim = null;
            boolean firstLaunch = homingSalvo == null ? homingIndex == 0 : homingSalvo.recordLaunch(distribute ? homingTarget : null);
            if (firstLaunch) {
                for(var player:world.players()) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(player,
                        new dev.sablelife.module.ModuleNetworking.ModuleSound(homingConfig.audioId(),"",true,Vec3.ZERO,0,1));
                homingSound(world,"fireSound");
            }
        }
        if(++homingFlightAge > (int)homingConfig.value("homingLife")) { finishFlight(); return false; }
        if(homingTarget==null) { discard(); return false; }
        var target = ModuleTargets.resolve(world, homingTarget, owner);
        if (target == null || target.isRemoved() || !ModuleHoming.eligible(target, homingConfig)) {
            discard();
            return false;
        }
        var point = releasePoint != null ? releasePoint : SableBodyProbe.toWorld(world, target.getBoundingBox().getCenter());
        double targetRange = homingConfig.value("targetRange");
        double squaredRange = targetRange * targetRange;
        var rangeOrigin = homingRangeOrigin();
        boolean liveInRange = point.distanceToSqr(rangeOrigin) <= squaredRange;
        boolean requireSight = SightMemory.enabled(current);
        int memoryTicks = SightMemory.ticks(current);
        var last = homingSight.lastSeen();
        boolean lastInRange = memoryTicks > 0 && last != null && last.point().distanceToSqr(rangeOrigin) <= squaredRange;
        if (!liveInRange && !lastInRange) {
            discard();
            return false;
        }
        if (requireSight && (!(liveInRange || SightMemory.canRecheck(position(), point))
                || summoned && !loadedProjectilePath(world, position(), point, 0)
                || !ModuleTargets.visible(world, owner, position(), target))) {
            // A missile pauses while its lock is remembered; it cannot steer through terrain.
            if (!lastInRange || homingSight.remember(world.getGameTime(), memoryTicks) == null) {
                discard();
                return false;
            }
            setDeltaMovement(Vec3.ZERO);
            return true;
        }
        if (!liveInRange) {
            discard();
            return false;
        }
        if (memoryTicks > 0) homingSight.see(target.getUUID(), point);
        else homingSight.clear();
        boolean usingRememberedPoint = releasePoint != null;
        var delta=point.subtract(position());
        // Direct pursuit predicts a short lead, then approaches the actual center near impact.
        // Strength controls steering, not a random chance to apply damage.
        if(homingConfig.value("homingMode")==0) {
            double speed=homingConfig.value("speed"), distance=delta.length();
            var lead = target.getDeltaMovement().scale(usingRememberedPoint || distance <= 2 ? 0 : Math.min(6, distance / speed));
            var aim=delta.add(lead);
            var deployment = homingHover.subtract(homingCenter);
            setDeltaMovement(HomingSteering.next(getDeltaMovement(), deployment, aim, distance, speed,
                    homingConfig.value("homingTracking"), homingFlightAge == 1));
            return true;
        }
        Vec3 desired;
        if(delta.lengthSqr()<=4) desired=delta.normalize().scale(homingConfig.value("speed"));
        else {
            if(--homingLegTicks<=0 || homingDirection==null || aligned(delta,homingDirection)
                    || !homingStepClear(world, Vec3.atLowerCornerOf(homingDirection.getNormal()))) {
                var choices=new java.util.ArrayList<net.minecraft.core.Direction>();
                for(var direction:net.minecraft.core.Direction.values()) {
                    var step=Vec3.atLowerCornerOf(direction.getNormal());
                    if(step.dot(delta)<=.1 || homingDirection!=null && direction.getAxis()==homingDirection.getAxis()) continue;
                    if (homingStepClear(world, step)) choices.add(direction);
                }
                homingDirection=choices.isEmpty() ? net.minecraft.core.Direction.getNearest(delta.x,delta.y,delta.z) : choices.get(random.nextInt(choices.size()));
                homingLegTicks=10+random.nextInt(4)*10;
            }
            desired=Vec3.atLowerCornerOf(homingDirection.getNormal()).scale(homingConfig.value("speed"));
        }
        setDeltaMovement(getDeltaMovement().lerp(desired,.2)); return true;
    }

    private boolean homingStepClear(ServerLevel world, Vec3 step) {
        var from = position();
        var to = from.add(step);
        return (!summonedHomingProjectile() && homingConfig.value("targetRange") <= 128 || loadedProjectilePath(world, from, to, 0))
                && clipShot(world, this, from, to).getType() == HitResult.Type.MISS;
    }
    private static boolean aligned(Vec3 delta,net.minecraft.core.Direction direction) {
        return Math.abs(switch(direction.getAxis()) { case X -> delta.x; case Y -> delta.y; case Z -> delta.z; })<.5;
    }
    private void drawHomingTrail(ServerLevel world,Vec3 start,Vec3 end) {
        if(trail.isEmpty()) dev.sablelife.module.ModuleParticles.send(world,ParticleTypes.END_ROD,end.x,end.y,end.z,1,0,0,0,0);
        else dev.sablelife.module.ProjectileTrail.draw(world,start,end,trail);
    }
    private FlightEmitter flightAudio;
    @Override public void startSeenByPlayer(net.minecraft.server.level.ServerPlayer player) {
        super.startSeenByPlayer(player);
        if (flightAudio != null) flightAudio.watch(player,this);
    }
    @Override public void stopSeenByPlayer(net.minecraft.server.level.ServerPlayer player) {
        if (flightAudio != null) flightAudio.leave(player,this);
        super.stopSeenByPlayer(player);
    }
    public ModuleShot(EntityType<? extends ModuleShot> type, Level level) { super(type, level); refreshDimensions(); }
    public ModuleShot(ServerLevel level, Vec3 origin, Vec3 velocity, VirtualModule module, HeartBlockEntity heart) {
        this(SableLife.MODULE_SHOT.get(), level);
        flightAudio = FlightEmitter.of(module.projectileAudio(),!module.type().equals("homing"));
        entityData.set(KIND, module.type().equals("mortar") ? 1 : 0);
        summonedMortar = mortar() && module.emitter() != null;
        entityData.set(ITEM, module.projectileItem(level.registryAccess()));
        entityData.set(ITEM_ROTATION,ProjectileItemPose.from(module));
        entityData.set(HITBOX, (float) module.value(mortar() ? "projectileHitbox" : "bulletHitbox")); refreshDimensions();
        if (module.type().equals("gun")) bulletPiercing=ProjectilePiercing.begin(module);
        setPos(origin); setDeltaMovement(velocity); damage = (float) module.value("damage");
        mortarWarningColor = dev.sablelife.module.ModuleColors.packed(module,"mortarWarningColor");
        if (dev.sablelife.module.ModuleSurfaceField.impactAttack(module) && module.impactFieldId() != null) {
            impactConfig = VirtualModule.load(module.save());
            if (summonedMortar) impactConfig.emitter(module.emitter());
        }
        range = mortar() ? 2048 : module.value("range"); blast = ModuleBlast.settings(module,dev.sablelife.module.ModuleEffects.forCore(heart,module));
        if (!module.type().equals("energy_orb")) trail = module.particleEntries();
        owner = heart.creatureId();
        if (!module.type().equals("energy_orb")) launcher = LauncherFilter.of(heart);
        tracer = ProjectileTracer.from(module);
        getPersistentData().putUUID("SableLifeAttackOwner", owner);
        ModuleDamage.nameProjectile(this,heart);AttackHitCredit.attach(this,heart,module);blast.putString(ModuleDamage.ATTACK_NAME,heart.creatureName());
    }
    public boolean mortar() { return entityData.get(KIND) == 1; }
    public static ModuleShot fallingVisual(ServerLevel level, Vec3 origin, double speed, int lifetime, VirtualModule module) {
        var shot = new ModuleShot(SableLife.MODULE_SHOT.get(), level);
        shot.entityData.set(KIND, 2); shot.entityData.set(ITEM, module.projectileItem(level.registryAccess()));
        shot.entityData.set(FALLING_SIZE,(float)module.value("strikeItemSize"));shot.entityData.set(FALLING_FIXED,module.value("strikeItemMode")==1);shot.entityData.set(FALLING_ROTATION,new org.joml.Vector3f((float)module.value("strikeItemX"),(float)module.value("strikeItemY"),(float)module.value("strikeItemZ")));
        shot.entityData.set(HITBOX, (float) module.value("projectileHitbox"));
        shot.visualLife = lifetime; shot.setPos(origin); shot.setDeltaMovement(0, -speed, 0);
        return shot;
    }
    public float projectileDiameter() { return entityData == null ? .2F : entityData.get(HITBOX); }
    @Override protected AABB makeBoundingBox() {
        double radius = projectileDiameter() / 2.;
        return new AABB(position(), position()).inflate(radius);
    }
    @Override public void refreshDimensions() {
        // Vanilla resizes from the feet. A charging orb grows around its center on both sides.
        Vec3 center = entityData != null && energyOrb() ? position() : null;
        super.refreshDimensions();
        if (center != null && !center.equals(position())) setPos(center);
        setBoundingBox(makeBoundingBox());
    }
    @Override public ItemStack getItem() { return entityData.get(ITEM).isEmpty() ? new ItemStack(homingProjectile() ? Items.AIR : entityData.get(KIND) != 0 ? Items.FIRE_CHARGE : Items.IRON_NUGGET) : entityData.get(ITEM).copy(); }
    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) { builder.define(ORB,new CompoundTag()); builder.define(PROGRESS,0); builder.define(INTERACTIVE,false); builder.define(ITEM, ItemStack.EMPTY); builder.define(KIND, 0); builder.define(ITEM_ROTATION,new org.joml.Vector3f()); builder.define(HITBOX, .2F); builder.define(FALLING_SIZE,.5F);builder.define(FALLING_FIXED,false);builder.define(FALLING_ROTATION,new org.joml.Vector3f()); }
    @Override public EntityDimensions getDimensions(Pose pose) { float size = entityData.get(HITBOX); return EntityDimensions.fixed(size, size); }
    @Override public void onSyncedDataUpdated(EntityDataAccessor<?> key) { super.onSyncedDataUpdated(key); if (key.equals(HITBOX)) refreshDimensions(); }
    private BlockHitResult blockHit(ServerLevel world, Vec3 start, Vec3 end) {
        return blockHit(world, this, start, end, entityData.get(HITBOX));
    }
    private static BlockHitResult clipShot(ServerLevel world, Entity projectile, Vec3 from, Vec3 to) {
        var ray = new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, projectile);
        if (projectile instanceof ModuleShot shot) {
            if (shot.orb != null) shot.orb.filterLauncher(ray);
            else shot.launcher.filter(ray);
        } else if (projectile instanceof ModuleArrow arrow) arrow.filterLauncher(ray);
        return world.clip(ray);
    }
    public static BlockHitResult blockHit(ServerLevel world, Entity projectile, Vec3 start, Vec3 end, float diameter) {
        var best = clipShot(world,projectile,start,end);
        var direction = end.subtract(start).normalize();
        var side = direction.cross(Math.abs(direction.y) > .9 ? new Vec3(1, 0, 0) : new Vec3(0, 1, 0)).normalize();
        var up = side.cross(direction).normalize(); double radius = diameter / 2.;
        int steps = Math.max(2, (int) Math.ceil(radius * 2 / .5));
        double distance = best.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY : SableBodyProbe.toWorld(world, best.getLocation()).distanceToSqr(start);
        for (int x = 0; x <= steps; x++) for (int y = 0; y <= steps; y++) {
            var offset = side.scale(-radius + 2 * radius * x / steps).add(up.scale(-radius + 2 * radius * y / steps));
            var hit = clipShot(world,projectile,start.add(offset),end.add(offset));
            if (hit.getType() == HitResult.Type.MISS) continue;
            double d = SableBodyProbe.toWorld(world, hit.getLocation()).subtract(offset).distanceToSqr(start);
            if (d < distance) { best = hit; distance = d; }
        }
        return best;
    }
    private net.minecraft.world.phys.EntityHitResult firstVictim(ServerLevel world,Vec3 start,Vec3 stop) {
        return ProjectileUtil.getEntityHitResult(world, this, start, stop, new AABB(start, stop).inflate(entityData.get(HITBOX) / 2. + .3),
                e -> e instanceof LivingEntity living && (orb == null ? !launcher.ignores(living) : !orb.ignores(living))
                        && !dev.sablelife.combat.OwnerPlayers.protectedFromProjectile(e,this)
                        && (bulletPiercing==null || !bulletPiercing.passed(living.getUUID()))
                        && living.isAlive() && !e.isSpectator() && !(e instanceof Player p && p.isCreative()),
                entityData.get(HITBOX) / 2F);
    }

    @Override public void tick() {
        if (retiredAfterTrackingEnd) { discard(); return; }
        super.tick();
        if (orb!=null && level() instanceof ServerLevel server && !orb.advance(this,server)) return;
        if (homingProjectile()) {
            if(level() instanceof ServerLevel world) { if(!steerHoming(world)) return; }
            else if(getDeltaMovement().lengthSqr()<.000001) return;
        }
        var start = position(); var velocity = getDeltaMovement(); var end = start.add(velocity);
        if (entityData.get(KIND) == 2) {
            if (level() instanceof ServerLevel && ++age >= visualLife) { discard(); return; }
            setPos(end); return;
        }
        if (level() instanceof ServerLevel world) {
            if ((!homingProjectile() && ++age > (orb == null ? 600 : orb.flightTicks)) || traveled >= range || end.y < world.getMinBuildHeight() - 32) { finishFlight(); return; }
            double remaining = range - traveled;
            if (velocity.length() > remaining) end = start.add(velocity.normalize().scale(remaining));
            boolean summoned = transientSummonedProjectile();
            boolean loadedOnly = orb!=null || summoned || mortar() || homingProjectile() && homingConfig.value("targetRange") > 128;
            if (loadedOnly && !loadedProjectilePath(world, start, end, projectileDiameter() * .5)) {
                discard();
                return;
            }
            var block = orb==null ? blockHit(world,start,end)
                    : blockHit(world,this,start,end,Math.min(2,projectileDiameter()));
            var stop = block.getType() == HitResult.Type.MISS ? end : SableBodyProbe.toWorld(world, block.getLocation());
            if (orb!=null) {
                var returned = orb.returnHit(start,stop);
                if (returned!=null) {
                    block=returned;
                    stop=SableBodyProbe.toWorld(world,block.getLocation());
                }
            }
            var entity = firstVictim(world,start,stop);
            while (entity != null) {
                var victim = (LivingEntity) entity.getEntity();
                var contact = victim.getBoundingBox().inflate(entityData.get(HITBOX) / 2.).clip(start, stop).orElse(entity.getLocation());
                boolean pass = orb != null ? orb.pass(victim) : bulletPiercing!=null
                        && !(victim instanceof dev.sablelife.combat.EntityHitbox) && bulletPiercing.pass(victim.getUUID());
                if (damage == 0 || ModuleDamage.hurt(victim, world.damageSources().thrown(this, null), damage)) {
                    dev.sablelife.module.ModuleEffects.apply(victim, dev.sablelife.module.ModuleEffects.load(blast.getList("Effects", 10)), this);
                    if (!pass) blast.putUUID("EffectVictim", victim.getUUID());
                }
                if (!pass) {
                    stop = contact;
                    break;
                }
                damage = orb!=null ? orb.retainedDamage(damage) : (float)(damage*bulletPiercing.rule.retention());
                entity = firstVictim(world,start,stop);
            }
            if (entity == null && block.getType() == HitResult.Type.BLOCK) {
                var heart = dev.sablelife.combat.BodyCombat.findDamageHeart(world, block.getBlockPos());
                UUID attacker = orb != null && orb.defender() != null ? null : owner;
                if (heart != null && orb!=null && orb.hitSource(heart)) {
                    heart.damageAt(block.getBlockPos(),damage,orb.defender(),
                            dev.sablelife.module.ArmorRules.HitType.PROJECTILE,null,null,block);
                } else if (heart != null && heart.acceptsLifeAttack(attacker)) {
                    float before = heart.health().current();
                    if (heart.damageAtFromCreature(block.getBlockPos(), damage, attacker, dev.sablelife.module.ArmorRules.HitType.PROJECTILE, block)) {
                        AttackHitCredit.record(this, Math.max(0, before - heart.health().current()));
                        CombatEventHooks.killed(this, heart);
                    }
                }
                stop = stop.add(net.minecraft.world.phys.Vec3.atLowerCornerOf(block.getDirection().getNormal()).scale(.03));
            }
            if (tracer != null) tracer.send(world, getId(), start, stop);
            if (entity != null || block.getType() == HitResult.Type.BLOCK) {
                if(impactConfig!=null)dev.sablelife.module.SurfaceFieldImpact.projectile(this,impactConfig,entity!=null?entity:block,velocity);
                setPos(stop);
                if (orb!=null) {
                    orb.checkSeparation(this);
                    orb.impact(world,stop);
                }
                if (homingProjectile()) homingSound(world, "impactSound");
                if ((!summoned && orb==null) || !blast.getBoolean("Enabled")
                        || loadedProjectilePath(world, stop, stop, blast.getFloat("Radius") + 2)) {
                    if (orb!=null && blast.getBoolean("Enabled")) orb.burst(world,stop);
                    ModuleBlast.explode(world, this, stop, blast);
                }
                finishFlight(); return;
            }
            traveled += start.distanceTo(end);
            if (tracer == null) {
                if(homingProjectile()) drawHomingTrail(world,start,end); else if (!trail.isEmpty()) dev.sablelife.module.ProjectileTrail.draw(world, start, end, trail);
            }
            if (mortar() && age % 5 == 0 && !world.players().isEmpty()) ShotTrajectory.ring(world, null,
                    ShotTrajectory.trace(world, end, velocity.add(0, -ShotTrajectory.GRAVITY, 0), launcher).landing(), blast.getFloat("Radius"), mortarWarningColor);
        }
        setPos(end);
        if (orb!=null) orb.checkSeparation(this);
        if (mortar()) setDeltaMovement(velocity.add(0, -ShotTrajectory.GRAVITY, 0));
    }
    private void finishFlight() {
        AttackHitCredit.resolveShot(this);
        discard();
    }
    @Override protected void addAdditionalSaveData(CompoundTag tag) {
        if (flightAudio != null) flightAudio.save(tag);
        if (!entityData.get(ITEM).isEmpty()) tag.put("Item", entityData.get(ITEM).save(level().registryAccess()));
        tag.put("ProjectileItemRotation",ProjectileItemPose.save(itemRotation()));
        tag.putFloat("FallingItemSize",fallingItemSize());tag.putBoolean("FallingFixed",entityData.get(FALLING_FIXED));var rotation=fallingItemAngles();tag.putFloat("FallingItemX",rotation.x);tag.putFloat("FallingItemY",rotation.y);tag.putFloat("FallingItemZ",rotation.z);
        if (bulletPiercing!=null) bulletPiercing.save(tag);
        tag.putFloat("Hitbox", entityData.get(HITBOX)); tag.putInt("Kind", entityData.get(KIND)); tag.putFloat("Damage", damage); tag.putDouble("Range", range);
        tag.putDouble("Traveled", traveled); tag.putInt("Age", age); tag.put("Blast", blast.copy());
        tag.putInt("MortarWarningColor", mortarWarningColor);
        if(impactConfig!=null)tag.put("ImpactConfig",impactConfig.save());
        tag.putInt("VisualLife", visualLife); tag.put("Trail", dev.sablelife.module.ModuleParticles.save(trail.stream().map(dev.sablelife.module.ModuleParticles.Entry::id).toList())); tag.put("TrailProperties", dev.sablelife.module.ModuleParticles.saveEntries(trail));
        if (tracer != null) tracer.save(tag);
        if (owner != null) tag.putUUID("Owner", owner);
        if(homingConfig!=null) {
            tag.put("HomingConfig",homingConfig.save()); tag.putInt("HomingIndex",homingIndex); tag.putBoolean("HomingLaunched",homingLaunched);
            if (homingRangeAtHover) tag.putBoolean("HomingRangeAtHover", true);
            tag.putInt("HomingFlightAge",homingFlightAge); tag.putInt("HomingLegTicks",homingLegTicks);
            tag.putDouble("HoverX",homingHover.x); tag.putDouble("HoverY",homingHover.y); tag.putDouble("HoverZ",homingHover.z);
            tag.putDouble("HomingX",homingCenter.x); tag.putDouble("HomingY",homingCenter.y); tag.putDouble("HomingZ",homingCenter.z);
            if(homingTarget!=null) tag.putUUID("HomingTarget",homingTarget);
            if (homingAim != null) {
                tag.putUUID("HomingMoveTarget", homingAim.id());
                if (homingAim.followsMove()) tag.putLong("HomingMoveActivation", homingAim.moveActivation());
                var action = homingAim.moveAction();
                if (action != null) {
                    tag.putUUID("HomingMoveTable", action.table());
                    tag.putUUID("HomingMoveRule", action.move());
                    tag.putInt("HomingMoveAction", action.actionIndex());
                }
            }
            if(homingDirection!=null) tag.putString("HomingDirection",homingDirection.getName());
        }
    }
    @Override protected void readAdditionalSaveData(CompoundTag tag) {
        flightAudio = FlightEmitter.of(ProjectileAudio.load(tag),!tag.contains("HomingConfig") || tag.getBoolean("HomingLaunched"));
        entityData.set(ITEM_ROTATION,ProjectileItemPose.read(tag.getCompound("ProjectileItemRotation")));
        entityData.set(ITEM, ItemStack.parseOptional(level().registryAccess(), tag.getCompound("Item")));
        entityData.set(FALLING_FIXED,tag.getBoolean("FallingFixed"));entityData.set(FALLING_ROTATION,new org.joml.Vector3f(visualAngle(tag.getFloat("FallingItemX")),visualAngle(tag.getFloat("FallingItemY")),visualAngle(tag.getFloat("FallingItemZ"))));
        bulletPiercing=tag.getInt("Kind")==0 ? ProjectilePiercing.Flight.load(tag) : null;
        entityData.set(KIND, Math.clamp(tag.getInt("Kind"), 0, 3)); visualLife = Math.clamp(tag.getInt("VisualLife"), 1, 640); damage = Math.clamp(tag.getFloat("Damage"), 0F, 1000F);
        entityData.set(HITBOX, tag.contains("Hitbox") ? Math.clamp(tag.getFloat("Hitbox"), .05F, 2F) : mortar() ? .15F : .2F); refreshDimensions();
        float savedSize=tag.contains("FallingItemSize")?tag.getFloat("FallingItemSize"):entityData.get(HITBOX);entityData.set(FALLING_SIZE,Float.isFinite(savedSize)?Math.clamp(savedSize,.1F,32F):.5F);
        range = Math.clamp(tag.getDouble("Range"), 1, 2048); int savedColor=tag.getInt("MortarWarningColor");mortarWarningColor=savedColor>=0x1000000&&savedColor<=0x1FFFFFF?savedColor:Math.clamp(savedColor,0,6);
        traveled = Math.max(0, tag.getDouble("Traveled"));
        trail = dev.sablelife.module.ModuleParticles.loadEntries(tag.getList("TrailProperties", 10), dev.sablelife.module.ModuleParticles.load(tag.getList("Trail", 8))); age = Math.clamp(tag.getInt("Age"), 0, 1400); blast = tag.getCompound("Blast").copy();
        tracer = ProjectileTracer.read(tag);
        impactConfig=tag.contains("ImpactConfig")?VirtualModule.load(tag.getCompound("ImpactConfig")):null;
        owner = tag.hasUUID("Owner") ? tag.getUUID("Owner") : null;
        if (level() instanceof ServerLevel world) launcher = LauncherFilter.restore(world, owner);
        if (owner != null) getPersistentData().putUUID("SableLifeAttackOwner", owner);
        homingAim = null;
        homingSalvo = null;
        if(homingProjectile() && tag.contains("HomingConfig")) {
            homingConfig=VirtualModule.load(tag.getCompound("HomingConfig")); homingIndex=Math.clamp(tag.getInt("HomingIndex"),0,31);
            interactive(homingConfig.value("homingIntercept")==1);
            homingLaunched=tag.getBoolean("HomingLaunched"); homingFlightAge=Math.clamp(tag.getInt("HomingFlightAge"),0,1200);
            homingRangeAtHover = tag.getBoolean("HomingRangeAtHover");
            homingLegTicks=Math.clamp(tag.getInt("HomingLegTicks"),0,40); homingDirection=net.minecraft.core.Direction.byName(tag.getString("HomingDirection"));
            homingCenter=new Vec3(tag.getDouble("HomingX"),tag.getDouble("HomingY"),tag.getDouble("HomingZ"));
            homingHover=tag.contains("HoverX") ? new Vec3(tag.getDouble("HoverX"),tag.getDouble("HoverY"),tag.getDouble("HoverZ")) : position();
            homingTarget=tag.hasUUID("HomingTarget") ? tag.getUUID("HomingTarget") : null;
            if (!homingLaunched && tag.hasUUID("HomingMoveTarget")) {
                var preferred = tag.getUUID("HomingMoveTarget");
                if (tag.contains("HomingMoveActivation", net.minecraft.nbt.Tag.TAG_LONG)) {
                    long started = tag.getLong("HomingMoveActivation");
                    var action = tag.hasUUID("HomingMoveTable") && tag.hasUUID("HomingMoveRule")
                            && tag.contains("HomingMoveAction", net.minecraft.nbt.Tag.TAG_INT)
                            ? new ModuleMoveSet.ActionIdentity(tag.getUUID("HomingMoveTable"), tag.getUUID("HomingMoveRule"),
                                    tag.getInt("HomingMoveAction"), started) : null;
                    homingAim = new ModuleTargets.AttackAim(preferred, started, action);
                } else homingAim = ModuleTargets.AttackAim.fixed(preferred);
            }
        }
    }
}
