package dev.sablelife.client;

import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.DeathPresentation;
import dev.sablelife.module.ArmorWeakPoint;
import dev.sablelife.module.ModuleFields;
import dev.sablelife.module.VirtualModule;
import java.util.Set;

/** Editing increments in display units; never changes saved defaults or validation ranges. */
public final class NumericWheelSteps {
    private static final Set<String> WHOLE=Set.of("grabCount","slashCount","slashRed","slashGreen","slashBlue","damage","blastDamage","arrows","burn","rolls","density","beamHits","meleeHitLimit","strikeRays","strikeRandomCount","quakeWaves","homingCount","sensorChannel","accumChannel","phaseChannel","resetChannel","redstoneChannel","dispatchWeight","hitThreshold","hitSource","hitChannel","phaseUpper","phaseLower");
    private static final Set<String> BLOCKS=Set.of("moveTargetRange","castTargetRange","slashLength","slashSpeed","sphereDistance","range","radius","innerRadius","targetRange","facingRange","arenaRadius","warningRange","bgmRadius","quakeRange","quakeDetectRange","strikeRange","strikeHeight","strikeStep","beamLength","pullRadius","pullLength","dispatchNear","dispatchFar");
    public static double module(String type,String key,double scale,double minimum){
        if (key.equals("pierceCount")) return 1;
        if (key.equals("pierceRetention")) return 5;
        if (type.equals("energy_orb")) return switch (key) {
            case "orbLife" -> 1;
            case "orbAccel" -> .01;
            case "orbBurstWidth","orbBurstLength","orbRingWidth","orbRingRadius","orbArcWidth","orbVortexWidth","orbGlow","orbTracking","orbMargin","speed" -> .05;
            case "orbMultiplier","orbKnockback","orbInitial","orbSize" -> .1;
            case "orbSpin" -> 5;
            default -> scale==20 ? .05 : 1;
        };
        if (key.equals("shieldWidth") || key.equals("shieldHeight")) return 1;
        if (key.equals("sphereArc")) return 1;
        if (key.equals("sphereRadius")) return .1;
        if (key.equals("shieldCell") || key.equals("sphereCell")) return .05;
        if (type.equals("visual_shockwave") && key.startsWith("heat")) return .1;
        if (key.startsWith("sprite")) return key.equals("spriteRoll") ? 1 : .05;
        if (type.equals("velocity_sensor")) return switch (key) {
            case "dispTime" -> .05;
            case "velLimit", "velFull", "dispLimit", "dispFull" -> .1;
            default -> 1;
        };
        if (type.equals("sound_sensor") || type.equals("chat_sensor") || type.equals("change_owner")) return scale == 20 ? .05 : 1;
        if (type.equals(VirtualModule.MOB_MODEL)) {
            if (key.startsWith("modelScale") || key.equals("pilotMultiplier") || key.startsWith("hitbox")) return .05;
            if (Set.of("modelX","modelY","modelZ").contains(key)) return .05;
            if (key.startsWith("displayRot")) return 5;
            return 1;
        }
        if (ModuleFields.signalStrengthField(key)) return 1;
        if (type.equals("armor") && Set.of(ArmorWeakPoint.RADIUS, ArmorWeakPoint.OFFSET_U, ArmorWeakPoint.OFFSET_V).contains(key)) return .05;
        if(type.equals("auto_facing")&&(key.equals("facingOffsetLeft")||key.equals("facingOffsetUp")))return .1;
        if(type.equals("wireless_redstone")&&key.equals("redstoneBufferTime"))return 1;
        if (type.equals("target_state_sensor") || type.equals("relative_follow"))
            return scale == 20 ? .05 : key.equals("followTolerance") ? .05 : key.startsWith("follow") ? .25 : 1;
        if (type.equals("ender_dodge")) return scale == 20 ? .05 : Set.of("dodgeDistance","dodgeOffset","dodgeMax").contains(key) ? .5 : 1;
        if (type.equals(VirtualModule.STEP_ASSIST)) return scale == 20 || key.equals(ModuleFields.STEP_EXTRA) ? .05 : .25;
        if (type.equals("altitude_control")) return switch (key) {
            case "altPeriod", "altTolerance", "altAmplitude", "altRise", "altFall", "altAccel" -> .1;
            default -> 1;
        };
        if(type.equals("contact_sensor")){if(key.equals("contactPulse")||key.equals("contactCooldown"))return .05;if(key.equals("sensorChannel"))return 1;}
        if(type.equals("propulsion")){if(key.equals("propStrength"))return 1;if(key.equals("propMaxSpeed"))return 1;if(key.equals("propDuration")||key.equals("interval"))return .1;}
        if(dev.sablelife.module.ModuleColors.parent(type,key)!=null)return 1;
        if(type.equals("damage_accumulation")&&(key.equals("accumRequired")||key.equals("accumThreshold")))return 5;
        if(type.equals("part_break")&&key.equals("partBreakThreshold"))return 5;
        if(type.equals("move_set")&&key.equals("dispatchDamageThreshold"))return 1;
        if(type.equals("move_set")&&key.equals("dispatchDamageWindow"))return .05;
        if(type.equals("damage_accumulation")&&key.equals("accumWindow"))return 4;
        // Explicit user choices: angles ±5, hit limit ±1; sound mixes keep their own policy.
        if((type.equals("signal_turn")||type.equals("navigation"))&&key.endsWith("Channel"))return 1;
        if(type.equals("linear_movement")){
            if(key.equals("moveTargetRange"))return 8;
            if(Set.of("travelSpeed","interval","chargeTime","moveStopDistance","moveDistance").contains(key))return 1;
        }
        if (key.equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS)) return .05;
        if(type.equals("sensor")&&(key.equals("frontWidth")||ModuleFields.sensorDistanceField(key)))return 1;
        if(type.equals("entity_hitbox")&&Set.of("hitboxWidth","hitboxHeight","hitboxDepth","hitboxOffsetX","hitboxOffsetY","hitboxOffsetZ").contains(key))return 1;
        if(type.equals("health_bar")&&key.equals("healthBarNameSize"))return .05;
        if(type.equals("health_bar")&&key.equals("healthBarNameGap"))return .01;
        if(key.equals("trailLineWidth"))return .01;
        if (key.equals("trailOpacity") || key.equals("trailOffsetX") || key.equals("trailOffsetY")
                || key.equals("trailOffsetZ")) return .05;
        if(key.equals("impactCount")||key.equals("impactSpreadRadius"))return 1;
        if(Set.of("summonTurnSpeed","summonYaw","summonPitch","summonFormationRoll","summonFormationYaw","summonFan").contains(key))return 5;
        if(Set.of("summonCount","summonRadius","summonSpacing").contains(key))return 1;
        if(key.equals("turnSpeed")||key.equals("turnMinYaw")||key.equals("turnMaxYaw"))return 5;
        if(type.equals("laser")&&Set.of("sweepSpeed","verticalSweepSpeed").contains(key))return 5;
        if(type.equals("laser")&&key.equals("laserParticleSpacing"))return .25;
        if(key.equals("hoverAngle"))return 1;
        if(key.equals("hoverStrength"))return 5;
        if(key.equals("shockZoom")||key.equals("shockRadius")||key.equals("shockRange"))return 1;
        if(Set.of("shockDistortion","shockBlur","shockShake").contains(key))return .05;
        if(key.equals("healthAmount")||key.equals("armorWholeModifier"))return 5;
        if(key.equals("armorWholeChannel"))return 1;
        if(key.startsWith("displayRot")||ModuleFields.angle(key)||key.equals("damageModifier"))return 5;
        if(type.equals("arena")){
            if(Set.of("arenaRadius","warningRange").contains(key))return 8;
            if(key.equals("arenaPlayerDeathCountdown")||key.equals("arenaRespawnBattleLimit"))return 5;
            if(key.equals("arenaRespawnDelay"))return 1;
        }
        if(key.startsWith("interactionSize"))return 1;
        if(type.equals("blueprint_spawn")&&Set.of("spawnDelay","spawnCooldown","spawnLimit").contains(key))return 1;
        if(type.equals("surface_field")&&Set.of("fieldRadius","fieldLength","fieldWidth","fieldDuration").contains(key))return 1;
        if(type.equals("surface_field")&&key.equals("fieldBlastDelay"))return .25;
        if(type.equals("quake")&&key.equals("quakeLaunch"))return .25;
        if (type.equals(VirtualModule.SENSOR_MINE)) return switch (key) {
            case ModuleFields.MINE_LINE_ANGLE -> 5;
            case ModuleFields.MINE_DENSITY -> 1;
            case ModuleFields.MINE_DEPLOY_TIME -> .05;
            case ModuleFields.MINE_KNOCKBACK, ModuleFields.MINE_VERTICAL_LAUNCH -> .25;
            case "startDistance", "castTargetRange", "mineLength", "mineWidth", "mineRingRadius", "mineSpacing", "mineLifetime", "blastDamage",
                    "sensorChannel" -> 1;
            case "mineDetectRadius", "blastRadius" -> .25;
            case "minePulse", "mineArmDelay", "displaySize", "displayX", "displayY", "displayZ" -> .05;
            default -> scale != 1 ? .1 : 1;
        };
        if(type.equals("particles")) {
            if(key.startsWith("particleAngle") || key.equals("particleSpin") || key.equals("particleArcAngle"))return 5;
            if(key.equals("particleGravity") || key.equals("particleNoise"))return .01;
            if(key.equals("particleAccel"))return 1;
        }
        if(key.equals("surfaceLift"))return .01;
        if(Set.of("spreadSpeed","spreadAmount","spreadSlowdown","spreadDistance","spreadMultiplier","spreadFalloff").contains(key))return 1;
        if(type.equals("freeze")&&Set.of("freezeHeight","fieldLength","fieldWidth").contains(key))return 1;
        if(scale!=1)return .1;
        if(WHOLE.contains(key)||BLOCKS.contains(key)||key.endsWith("Radius")&&minimum>=1)return 1;
        if(Set.of("pullStrength","homingTracking","laserFollow","particleSpeed","drift").contains(key))return .01;
        if(key.endsWith("Hitbox")||key.equals("projectileHitbox")||key.equals("pullSpeed")||type.equals("homing")&&key.equals("speed"))return .05;
        return .1;
    }
    public static double core(String key){if(key.equals("crushDelay"))return .05;
        if(DeathPresentation.OFFSET_Y.equals(key))return .5;
        if(key.equals(CoreOverrideSettings.CHARGE)||key.equals(CoreOverrideSettings.DURATION)||key.equals(CoreOverrideSettings.COOLDOWN)
                ||key.equals(CoreOverrideSettings.OUTPUT_CHANNEL)||key.equals("crushDisableChannel"))return 1;
        if(key.startsWith("immune"))return .05;
        if(key.equals("knockbackResistance")||key.equals("health")||key.equals("defenseThreshold")||key.equals("regen")||key.equals("regenPercent"))return 5;
        if(key.equals("limbCleanupDelay")||key.equals("voidDeathHeight")||key.equals("regenDelay")||key.equals("deathEffectRadius"))return 1;
        if(key.equals("xp")||key.equals("defenseMaximum")||key.endsWith("Count"))return 1;
        return .1;
    }
    private NumericWheelSteps(){}
}
