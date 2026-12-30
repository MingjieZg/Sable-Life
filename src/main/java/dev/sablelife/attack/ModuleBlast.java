package dev.sablelife.attack;

import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.ownership.LoadedCoreIndex;
import dev.sablelife.compat.sable.SableBodyProbe;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.phys.*;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;

import java.util.UUID;

/** Snapshot shot settings so edits cannot change projectiles already in flight. */
public final class ModuleBlast {
    private static final String KEY = "SableLifeBlast";

    public static boolean armed(Entity projectile) {
        var data = projectile.getPersistentData();
        return data.contains(KEY) && data.getCompound(KEY).getBoolean("Enabled");
    }
    private record Wave(ServerLevel world, Vec3 origin, float radius, long start) {}
    private static final java.util.List<Wave> waves = new java.util.ArrayList<>();
    public static void stopped(net.neoforged.neoforge.event.server.ServerStoppedEvent event) { waves.removeIf(w->w.world.getServer()==event.getServer()); }
    public static CompoundTag settings(VirtualModule module) {
        return settings(module,module.effects());
    }
    public static CompoundTag settings(VirtualModule module,java.util.List<dev.sablelife.module.ModuleEffects.Entry> effects) {
        var tag = new CompoundTag();
        tag.put("Effects", dev.sablelife.module.ModuleEffects.save(effects));
        tag.putBoolean("Enabled", module.value("explode") == 1);
        tag.putFloat("Damage", (float) module.value("blastDamage"));
        tag.putFloat("Radius", (float) module.value("blastRadius"));
        tag.putBoolean("Blocks", module.value("blastBlocks") == 1);
        if (module.type().equals("energy_orb")) tag.putFloat("OrbPush", (float)module.value("orbKnockback"));
        if (module.type().equals("homing") || module.type().equals("energy_orb")) {
            tag.putString("Sound", module.text("blastSound")); tag.put("SoundTimeline",module.soundTimeline("blastSound").save());tag.putUUID("SoundOwner",module.id());
            tag.putFloat("SoundVolume", (float)module.value("blastSoundVolume"));
            tag.putFloat("SoundRadius", (float)module.value("blastSoundRadius"));
        }
        if (dev.sablelife.module.OrbParticleBurst.selected(module)) {
            tag.putFloat("BurstRadius",dev.sablelife.module.OrbParticleBurst.radiusOf(module));
            tag.putInt("BurstTicks",(int)module.value("blastDuration"));
            tag.putInt("BurstCount",(int)module.value("blastParticleCount"));
        }
        if(module.type().equals("mortar") || module.type().equals("energy_orb"))tag.put("ImpactVisual",dev.sablelife.module.ImpactVisual.of(module,module.value("blastRadius")).save());
        return tag;
    }
    public static void configure(Entity arrow, VirtualModule module) { var tag=settings(module);if(arrow.getPersistentData().contains(ModuleDamage.ATTACK_NAME))tag.putString(ModuleDamage.ATTACK_NAME,arrow.getPersistentData().getString(ModuleDamage.ATTACK_NAME));arrow.getPersistentData().put(KEY, tag); }
    public static void configure(Entity arrow, VirtualModule module,java.util.List<dev.sablelife.module.ModuleEffects.Entry> effects) {
        var tag=settings(module,effects);
        if(arrow.getPersistentData().contains(ModuleDamage.ATTACK_NAME))tag.putString(ModuleDamage.ATTACK_NAME,arrow.getPersistentData().getString(ModuleDamage.ATTACK_NAME));
        arrow.getPersistentData().put(KEY,tag);
    }
    static void terminalArrowHit(ServerLevel world,ModuleArrow arrow,net.minecraft.world.phys.EntityHitResult hit) {
        var tag=arrow.getPersistentData().getCompound(KEY);
        if (!tag.getBoolean("Enabled") || tag.getBoolean("Spent")) return;
        tag.putBoolean("Spent",true);
        tag.putUUID("EffectVictim",hit.getEntity().getUUID());
        explode(world,arrow,hit.getLocation(),tag);
    }

    public static void impact(ProjectileImpactEvent event) {
        if (event.isCanceled() || !(event.getEntity().level() instanceof ServerLevel world)
                || !(event.getRayTraceResult() instanceof BlockHitResult hit)) return;
        var entity = event.getEntity(); var tag = entity.getPersistentData().getCompound(KEY);
        if (!tag.getBoolean("Enabled") || tag.getBoolean("Spent")) return;
        tag.putBoolean("Spent", true);
        if (entity instanceof ModuleArrow arrow) {
            arrow.recordTracerImpact(hit);
            arrow.emitSurfaceField(hit);
            arrow.playLandingSound(hit);
        }
        explode(world, entity, SableBodyProbe.toWorld(world, hit.getLocation()).add(Vec3.atLowerCornerOf(hit.getDirection().getNormal()).scale(.03)), tag);
        AttackHitCredit.resolveShot(entity);
        entity.discard(); event.setCanceled(true);
    }
    public static void explode(ServerLevel world, Entity source, Vec3 point, CompoundTag tag) {
        if (!tag.getBoolean("Enabled")) return;
        float radius = Math.clamp(tag.getFloat("Radius"), .5F, 16F), damage = Math.clamp(tag.getFloat("Damage"), 0F, 1000F);
        var effects = dev.sablelife.module.ModuleEffects.load(tag.getList("Effects", 10));
        var owner=source!=null && source.getPersistentData().hasUUID("SableLifeAttackOwner") ? source.getPersistentData().getUUID("SableLifeAttackOwner") : null;
        for (var victim : dev.sablelife.module.ModuleTargets.damageQuery(world,owner, new AABB(point, point).inflate(radius),
                e -> e.isAlive() && !e.isSpectator() && !(e instanceof Player p && p.isCreative()))) {
            if (source instanceof ModuleShot shot && shot.protectsFromBlast(victim)) continue;
            var box = victim.getBoundingBox();
            var nearest = new Vec3(Math.clamp(point.x, box.minX, box.maxX), Math.clamp(point.y, box.minY, box.maxY), Math.clamp(point.z, box.minZ, box.maxZ));
            if (nearest.distanceToSqr(point) > radius * radius) continue;
            if (tag.getFloat("OrbPush") > 0 && !victim.isSpectator()) {
                var impulse = box.getCenter().subtract(point).normalize().scale(tag.getFloat("OrbPush"));
                victim.push(impulse.x, impulse.y, impulse.z);
                victim.hurtMarked = true;
            }
            // The warning sphere defines the full area of effect, including its edge.
            // A floor/sublevel voxel must not erase the advertised blast damage.
            if ((damage == 0 || ModuleDamage.hurt(victim, tag.contains(ModuleDamage.ATTACK_NAME)?ModuleDamage.named(ModuleDamage.blast(world, source),tag.getString(ModuleDamage.ATTACK_NAME)):ModuleDamage.blast(world, source), damage))
                    && (!tag.hasUUID("EffectVictim") || !tag.getUUID("EffectVictim").equals(victim.getUUID())))
                dev.sablelife.module.ModuleEffects.apply(victim, effects, source);
        }
        var visual=dev.sablelife.module.ImpactVisual.load(tag.getCompound("ImpactVisual"));
        var calculator=new ExplosionDamageCalculator() {
            @Override public boolean shouldDamageEntity(Explosion explosion, Entity entity) { return false; }
            @Override public float getKnockbackMultiplier(Entity entity) { return 0; }
        };
        var interaction = tag.getBoolean("Blocks") && allowsTerrainBreaking(world, source, source instanceof ModuleShot shot ? shot.attackOwner() : owner)
                ? Level.ExplosionInteraction.TNT : Level.ExplosionInteraction.NONE;
        if(visual.custom()){
            // Keep the native server explosion/protection hooks, suppress its client explosion packet.
            world.explode(source,null,calculator,point.x,point.y,point.z,radius/2,false,interaction,false,net.minecraft.core.particles.ParticleTypes.EXPLOSION,net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER,net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE);
            if(!tag.contains("Sound"))world.playSound(null,point.x,point.y,point.z,net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE.value(),net.minecraft.sounds.SoundSource.BLOCKS,4,(1+(world.random.nextFloat()-world.random.nextFloat())*.2F)*.7F);
            if (tag.contains("BurstCount")) {
                new dev.sablelife.module.OrbParticleBurst(point,tag.getFloat("BurstRadius"),tag.getInt("BurstTicks"),
                        tag.getInt("BurstCount"),visual.particles()).send(world);
            } else visual.emit(world,point);
        }else world.explode(source,null,calculator,point.x,point.y,point.z,radius/2,false,
                interaction,
                net.minecraft.core.particles.ParticleTypes.EXPLOSION, net.minecraft.core.particles.ParticleTypes.EXPLOSION_EMITTER,
                tag.contains("Sound") ? net.minecraft.core.Holder.direct(net.minecraft.sounds.SoundEvents.EMPTY) : net.minecraft.sounds.SoundEvents.GENERIC_EXPLODE);
        if(tag.contains("SoundTimeline")){
            var timeline=dev.sablelife.sound.SoundTimeline.load(tag.getCompound("SoundTimeline"));
            dev.sablelife.module.ModuleAudio.play(world,timeline.authored()&&tag.hasUUID("SoundOwner")?tag.getUUID("SoundOwner"):java.util.UUID.randomUUID(),timeline,point);
        }
        else if (tag.contains("Sound")) dev.sablelife.module.ModuleAudio.play(world, java.util.UUID.randomUUID(), tag.getString("Sound"), point,
                tag.getFloat("SoundVolume"), tag.getFloat("SoundRadius"));
        if(visual.custom())return;
        waves.add(new Wave(world, point, radius, world.getGameTime()));
        dev.sablelife.module.ModuleParticles.send(world, net.minecraft.core.particles.ParticleTypes.EXPLOSION, point.x, point.y + .2, point.z,
                Math.clamp((int) (radius * 4), 4, 64), radius * .4, .4, radius * .4, 0);
    }
    private static boolean allowsTerrainBreaking(ServerLevel world, Entity source, UUID owner) {
        if (SableLifeServerConfig.allowSurvivalHeartCoreTerrainBreaking() || owner == null) return true;
        var data = source.getPersistentData();
        if (data.contains(AttackHitCredit.SURVIVAL_CORE, Tag.TAG_BYTE)) return !data.getBoolean(AttackHitCredit.SURVIVAL_CORE);
        // Older projectiles have no core type. Only known ordinary sources may break terrain under the restriction.
        var core = LoadedCoreIndex.find(world, owner);
        return core != null && !core.isSurvivalCore();
    }
    public static void tick(net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) {
        var iterator = waves.iterator();
        while (iterator.hasNext()) {
            var wave = iterator.next();
            if (event.getServer().getLevel(wave.world.dimension()) != wave.world) { iterator.remove(); continue; }
            long age = wave.world.getGameTime() - wave.start;
            if (age > 8 || age < 0) { iterator.remove(); continue; }
            if (age % 2 != 0) continue;
            double r = wave.radius * Math.max(.15, age / 8.);
            for (int i = 0; i < 64; i++) {
                double a = Math.PI * 2 * i / 64; var p = wave.origin.add(Math.cos(a) * r, .18, Math.sin(a) * r);
                dev.sablelife.module.ModuleParticles.send(wave.world, net.minecraft.core.particles.ParticleTypes.CLOUD, p.x, p.y, p.z, 1, 0, .1, 0, .03);
                if (age == 8 && i % 4 == 0) dev.sablelife.module.ModuleParticles.send(wave.world, net.minecraft.core.particles.ParticleTypes.EXPLOSION, p.x, p.y + .3, p.z, 1, 0, 0, 0, 0);
            }
        }
    }
}
