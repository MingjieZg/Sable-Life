package dev.sablelife.client;

import dev.sablelife.module.ModuleFields.Field;
import dev.sablelife.module.VirtualModule;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import java.util.*;

/** Presentation only. Apply after the dashboard's visibility and permission rules. */
final class PropertyLayout {
    record Section(String id, String toggle, OrbSection orb) {
        Component title(VirtualModule module) {
            if (orb != null) return orb.title(module);
            var label = Component.translatable("dashboard.sablelife.tab_" + id);
            if (toggle.isEmpty() || module.value(toggle) != 1) return label;
            return Component.empty().append(Component.literal("✓ ").withStyle(ChatFormatting.GREEN)).append(label);
        }
    }

    private record Group(Section section, String keys) {}
    private static final Map<String, PropertyLayout> LAYOUTS = new HashMap<>();
    private static final List<Section> ORB = Arrays.stream(OrbSection.values())
            .map(tab -> new Section(tab.name(), "", tab)).toList();
    private final Map<String, Section> owner = new HashMap<>();
    private final Map<String, Integer> order = new HashMap<>();
    private final List<Section> sections;

    private PropertyLayout(Group[] groups) {
        sections = Arrays.stream(groups).map(Group::section).toList();
        for (Group group : groups) {
            for (String key : group.keys.split(" +")) {
                owner.putIfAbsent(key, group.section);
                order.putIfAbsent(key, order.size());
            }
        }
    }

    private static Group group(String id, String toggle, String keys) {
        return new Group(new Section(id, toggle, null), keys);
    }

    private static void register(String types, Group... groups) {
        var layout = new PropertyLayout(groups);
        for (String type : types.split(",")) LAYOUTS.put(type, layout);
    }

    // Unknown fields remain reachable at the end of the first section, in source order.
    private Section section(Field field) {
        return owner.getOrDefault(field.key(), sections.getFirst());
    }

    static List<Section> tabs(String type, List<Field> visible) {
        if (type.equals("energy_orb")) return ORB;
        var layout = LAYOUTS.get(type);
        if (layout == null || layout.sections.size() < 2) return List.of();
        var used = new HashSet<Section>();
        for (var field : visible) used.add(layout.section(field));
        return layout.sections.stream().filter(used::contains).toList();
    }

    static List<Field> rows(VirtualModule module, List<Field> visible, Section tab) {
        if (tab != null && tab.orb != null)
            return visible.stream().filter(f -> tab.orb.includes(module, f.key()))
                    .sorted(Comparator.comparing(f -> !f.key().equals("explode"))).toList();
        var layout = LAYOUTS.get(module.type());
        if (layout == null) return visible;
        return visible.stream().filter(f -> tab == null || layout.section(f) == tab)
                .sorted(Comparator.comparingInt(f -> layout.order.getOrDefault(f.key(), Integer.MAX_VALUE))).toList();
    }

    private static final String TARGET = "facingSource facingSensor facingPoint soundLink target sensorTypePriority sensorPriority targetRandomTicks priorityOnly targetMultiple";
    private static final String AIM = "facingSource facingSensor facingPoint soundLink target sensorTypePriority sensorPriority targetRandomTicks priorityOnly targetMultiple targetRange castTargetRange quakeDetectRange facingRange facingCreative lineOfSight sightMemory";
    private static final String SPREAD = "surfaceSpread spreadDistance spreadSpeed spreadAmount surfaceLift spreadSlowdown spreadFade";
    private static final String BLAST = "explode blastDamage blastRadius blastBlocks";
    private static final String PROJECTILE = "projectile projectileSize projectileRotationX projectileRotationY projectileRotationZ";
    private static final String TRAIL = "projectileTrailStyle projectileTrailColor projectileTrailLength projectileTrailWidth particles";
    private static final String IMPACT = "impactVisual impactParticles impactSpreadMode impactSpreadRadius impactCount";
    private static final String AREA = "fieldShape fieldPlacement fieldLength fieldWidth fieldAngle";
    private static final String DISPLAY = "displaySize displayX displayY displayZ displayRotX displayRotY displayRotZ";

    static {
        register("sensor",
                group("target", "", "target sensorTypePriority sensorPriority targetRandomTicks priorityOnly lineOfSight sightMemory"),
                group("range", "", "radius innerRadius shape frontWidth direction"),
                group("output", "", "sensorOutputMode sensorDistanceMin sensorDistanceMax sensorChannel sensorPower sensorInvert redstoneFrequency"));
        register("navigation",
                group("target", "", TARGET + " priorityOnly radius innerRadius navigationFront targetLock lineOfSight sightMemory"),
                group("axes", "", "horizontalTracking deadZone verticalTracking pitchDeadZone"),
                group("output", "", "navigationInvert navigationLeftChannel navigationRightChannel navigationUpChannel navigationDownChannel navigationForwardChannel navigationBackwardChannel"));
        register("melee",
                group("range", "", "interval meleeHitLimit startDistance meleeLength meleeWidth meleeHeight meleeHorizontal meleeVertical"),
                group("damage", "", "damage meleeDisableShield meleeShieldBreakSound meleeVanillaKnockback knockback burn effects"),
                group("blocks", "meleeBreakBlocks", "meleeBreakBlocks meleeProtected meleeDebris meleeDrops"));
        register("flame",
                group("launch", "", "interval direction shotHorizontal shotVertical startDistance flameShape range width flameFanAngle flameSpeed"),
                group("damage", "", "damage flameDirectHit burn effects impactArea"),
                group("spread", "surfaceSpread", SPREAD + " spreadDamage spreadMultiplier spreadFalloff"),
                group("fx", "", "particles fireSound"));
        register("arrow,gun",
                group("launch", "", "shotAim arrows interval direction shotHorizontal shotVertical startDistance speed range endRadius"),
                group("target", "", AIM),
                group("damage", "", "damage pierceEnabled pierceCount pierceRetention arrowHitbox bulletHitbox arrowResidue effects impactArea"),
                group("blast", "explode", BLAST),
                group("look", "", PROJECTILE + " arrowFaceCamera " + TRAIL),
                group("sounds", "", "fireSound flightSound flybySound flybyDistance flybySpeed arrowLandSound"));
        register("mortar",
                group("launch", "", "aimMode interval direction startDistance launchAngle speed"),
                group("target", "", AIM),
                group("damage", "", "damage projectileHitbox effects impactArea"),
                group("blast", "explode", BLAST + " mortarWarningColor " + IMPACT),
                group("look", "", PROJECTILE + " " + TRAIL),
                group("sounds", "", "fireSound flightSound flybySound flybyDistance flybySpeed"));
        register("homing",
                group("deploy", "", "homingCount interval direction startDistance homingPlane homingFan homingOffset homingHeight homingRotation homingVerticalRotation homingDeploy chargeTime"),
                group("target", "", AIM),
                group("flight", "", "homingMode homingTracking speed homingLife projectileHitbox homingIntercept"),
                group("damage", "", "damage effects " + BLAST + " impactArea"),
                group("look", "", PROJECTILE + " " + TRAIL),
                group("sounds", "", "chargeSound fireSound flightSound flybySound flybyDistance flybySpeed impactSound blastSound"));
        register("laser",
                group("target", "", "laserAim " + AIM + " laserTracking laserFollow"),
                group("sweep", "", "interval chargeTime direction shotHorizontal shotVertical startDistance beamLength beamWidth sweepAngle sweepSpeed verticalSweepAngle verticalSweepSpeed"),
                group("damage", "", "damage beamHits hitInterval laserBlockable impactArea"),
                group("blocks", "laserBreakBlocks", "laserBreakBlocks laserBreakMode laserBreakSpeed"),
                group("look", "", "laserVisualStyle beamColor particles laserParticleSpacing"),
                group("sounds", "", "chargeSound fireSound"));
        register("sphere_blast",
                group("target", "", "releasePosition " + AIM + " direction startDistance sphereDistance"),
                group("charge", "", "interval chargeTime sphereChargeSpeed"),
                group("blast", "", "damage blastRadius blastBlocks effects"),
                group("fx", "", "sphereChargeParticles sphereBlastParticles chargeSound blastSound"));
        register("slash",
                group("launch", "", "shotAim slashCount interval direction startDistance slashHorizontal slashVertical"),
                group("target", "", AIM),
                group("flight", "", "slashLength slashWidth slashFan slashRoll slashSpeed range"),
                group("damage", "", "damage slashBlockable slashIgnite burn effects impactArea"),
                group("look", "", "slashVisual slashColor particles"),
                group("sounds", "", "flightSound slashFlightSound"));
        register("ground_strike",
                group("target", "", "strikeMode " + AIM + " direction strikeStart strikeRadius strikeRange strikeRays strikeRandomCount strikeStep"),
                group("timing", "", "interval warningTime waveDelay"),
                group("flight", "", "strikeHeight strikeSpeed projectile projectileHitbox strikeItemSize strikeItemMode strikeItemX strikeItemY strikeItemZ"),
                group("damage", "", "damage impactArea " + IMPACT),
                group("fx", "", "strikeColor particles fallSound impactSound"));
        register("quake",
                group("target", "", "quakeOrigin " + AIM + " direction startDistance"),
                group("wave", "", "quakeMode quakeReverse quakeRange quakeWidth quakeSpeed quakeWaves quakeGap warningTime interval"),
                group("damage", "", "damage quakeLaunch quakePush quakeRise quakeGrounded quakeReach"),
                group("fx", "", "quakeColor particles warningSound quakeSound"));
        register("pull",
                group("target", "", "releasePosition " + AIM + " direction startDistance shotHorizontal shotVertical pullShape pullRadius pullLength pullStartRadius pullEndRadius"),
                group("pull", "", "interval pullMotion pullStrength pullSpeed pullStop pullDuration"),
                group("fx", "", "pullWarning pullWarningColor pullCenterColor particles warningSound pullSound"));
        register("freeze",
                group("target", "", "releasePosition freezeTarget " + AIM + " direction startDistance"),
                group("area", "", AREA + " freezeRadius freezeHeight freezeDuration interval"),
                group("fx", "", "freezeWarning particles warningSound freezeSound"));
        register("pulse",
                group("target", "", "releasePosition " + AIM + " startDistance pulseStart"),
                group("damage", "", "interval radius damage knockback effects"),
                group("fx", "", "pulseVisual pulseExpandTime pulseCenterParticles pulseWaveParticles sound"));
        register("surface_field",
                group("area", "", "fieldRelease " + AIM + " " + AREA + " fieldRadius fieldDuration"),
                group("damage", "", "damage hitInterval fieldBurn burn effects"),
                group("blast", "fieldBlast", "fieldBlast fieldBlastDelay blastDamage blastBlocks fieldBlastParticles blastSound"),
                group("fx", "", "particles density"));
        register("summoned_weapon",
                group("summon", "", "summonAttack summonCount summonDeployGap summonWindup summonDuration"),
                group("position", "", "summonPosition summonFormation summonRadius summonSpacing summonFan summonFormationYaw summonFormationRoll direction startDistance projectile " + DISPLAY),
                group("target", "", "summonAim " + AIM + " summonYaw summonPitch summonTurnSpeed"),
                group("muzzle", "", "summonMuzzleX summonMuzzleY summonMuzzleZ"),
                group("fx", "", "summonSpawnParticles summonEndParticles summonSpawnSound summonEndSound"));
        register("arena",
                group("area", "", "arenaShape arenaRadius warningRange countdown"),
                group("return", "", "arenaDeath arenaPlayerDeathCountdown arenaForceReturn arenaReturn"),
                group("buff", "arenaBuffEnabled", "arenaBuffEnabled arenaBuffGroups"),
                group("respawn", "arenaRespawnEnabled", "arenaRespawnEnabled arenaRespawnDelay arenaRespawnRecord arenaRespawnClear arenaRespawnBattleTimer arenaRespawnBattleLimit"),
                group("messages", "", "arenaDefeatAnnouncement arenaRespawnAnnouncement arenaRespawnBattleTitles arenaRespawnBattleDisplay arenaRespawnBattleTitleStart arenaRespawnBattleTitle10m arenaRespawnBattleTitle5m arenaRespawnBattleTitle1m arenaRespawnBattleTitle10s"));
        register("linear_movement",
                group("direction", "", "linearMode moveAim " + TARGET + " moveTargetRange facingCreative moveTargetVertical direction moveHorizontal moveVertical"),
                group("move", "", "interval chargeTime moveDistance travelSpeed scaleTravelSpeed moveGravity moveStopDistance"),
                group("collision", "", "moveForce moveObstruction moveStep moveStepHeight moveStepCooldown"),
                group("fx", "", "moveChargeParticles moveDepartureParticles moveArrivalParticles moveChargeSound moveDepartureSound moveArrivalSound"));
        register("signal_turn",
                group("turn", "", "turnMode turnSpeed turnMinYaw turnMaxYaw turnCollision turnWithGyro"),
                group("yaw", "", "turnLeftSource turnLeftChannel turnRightSource turnRightChannel"),
                group("pitch", "", "turnUpSource turnUpChannel turnDownSource turnDownChannel"),
                group("roll", "", "turnClockwiseSource turnClockwiseChannel turnCounterclockwiseSource turnCounterclockwiseChannel"));
        register("visual_shockwave",
                group("filter", "filterEnabled", "filterEnabled filterColor filterStrength filterFadeIn filterFadeOut"),
                group("space", "shockWaveEnabled", "shockWaveEnabled shockPattern visualColor visualSize visualTime visualSpeed visualPlacement visualStart visualSymbol visualTrailScope shieldGlow shieldLayout shieldWidth shieldHeight shieldCell shieldExpansion sphereRadius sphereArc sphereCell heatWidth heatHeight heatDepth spriteTexture spriteId spriteSize spriteHeight spriteFacing spriteOpacity spriteBright spriteX spriteY spriteZ spriteRoll spriteAnimation spritePeriod shockRadius shockReverse shockExpansion shockWidth shockDistortion shockBlur shockRadialStrength shockRadialTime shockRadialClear"),
                group("shake", "shockShakeEnabled", "shockShakeEnabled shockShake shockShakeFrequency shockShakeTime"),
                group("zoom", "shockZoomEnabled", "shockZoomEnabled shockZoom shockZoomTime"),
                group("trigger", "", "shockMode shockInterval shockRange shockContact contactDirection contactDistance contactCooldown"));
        register("particles",
                group("pattern", "", "particlePattern particles particleDistribution particleLineMode particleFill density interval"),
                group("size", "", "direction startDistance particleExpandLength particleExpandWidth particleExpandHeight particleLength particleRadius particleRingHeight particleStartRadius particleEndRadius particleArcAngle particleTurns particleStartSize particleEndSize particleAngleX particleAngleY particleAngleZ"),
                group("move", "", "particlePropagation particleSpeed particleAccel particleGravity particleNoise particleSpin trail motionOnly drift"),
                group("spread", "surfaceSpread", SPREAD));
        register("blueprint_spawn",
                group("blueprint", "", "blueprintEditor spawnEvent spawnActivate spawnArenaRole"),
                group("position", "", "spawnPosition spawnAnchor direction startDistance spawnOffsetX spawnOffsetY spawnOffsetZ spawnYaw spawnPitch spawnRoll"),
                group("timing", "", "spawnDelay spawnCooldown spawnLimit"));
        register("contact_sensor",
                group("target", "", "contactMethod contactDetectTerrain contactDetectLiquid contactDetectStructures contactDetectPlayers contactDetectMobs contactDetectProjectiles contactTargetsOnly"),
                group("range", "", "startDistance rayRange contactSizeX contactSizeY contactSizeZ contactHorizontal contactVertical"),
                group("output", "", "contactOutputMode rayOutput sensorChannel sensorPower contactPulse contactCooldown"));
        register("sensor_mine",
                group("deploy", "", "releasePosition startDistance mineDeployMode mineDeployTime mineSpread mineBlastPattern mineDistribution mineLength mineWidth mineLineAngle mineSpacing mineRingRadius mineRingFill mineDensity"),
                group("detect", "", AIM + " mineDetectRadius mineArmDelay mineLifetime mineDetonateOnExpiry"),
                group("blast", "", "blastDamage blastRadius mineKnockback mineVerticalLaunch blastBlocks effects impactArea"),
                group("look", "", "projectile " + DISPLAY),
                group("fx", "", "mineArcTrailParticles mineDeployParticles " + IMPACT + " mineReleaseSound mineArmSound mineTriggerSound"),
                group("output", "", "sensorChannel sensorPower minePulse"));
        register("mob_model",
                group("model", "", "modelKind modelMob modelSkinName modelSkinId modelAxolotl modelCat modelCow modelFox modelHorse modelParrot modelWolf modelWool modelRegion modelProfession modelSeated"),
                group("position", "", "modelX modelY modelZ displayRotX displayRotY displayRotZ modelScaleX modelScaleY modelScaleZ"),
                group("tracking", "modelTrack", "modelTrack " + AIM + " modelYaw modelPitch modelSpeed"),
                group("pilot", "pilotBox", "pilotBox pilotHealth pilotBar pilotMultiplier pilotDeath pilotChannel"),
                group("hitbox", "", "hitboxWidth hitboxHeight hitboxDepth hitboxOffsetX hitboxOffsetY hitboxOffsetZ hitboxSound"));
        register("velocity_sensor",
                group("velocity", "velEnabled", "velEnabled velAxis velDirection velCompare velLimit velOutput velFull sensorChannel sensorPower"),
                group("displacement", "velDisplacement", "velDisplacement dispAxis dispTime dispCompare dispLimit dispOutput dispFull dispChannel dispPower"));
        register("move_set",
                group("", "", "moveSetEditor ignoreConditions " + TARGET));
        register("signal_logic",
                group("", "", "logicMatch signalRules logicMode logicChannel logicPower logicPulse"));
        register("combat_event",
                group("", "", "signalRules"));
        register("health_phase",
                group("", "", "healthPhaseRules"));
        register("hit_counter",
                group("", "", "hitSource hitThreshold hitGap hitChannel hitPower hitPulse redstoneFrequency"));
        register("damage_accumulation",
                group("", "", "accumScope watchedPart accumMode accumThreshold accumWindow accumRequired accumRepeat accumReset accumChannel accumPower accumPulse accumInvert redstoneFrequency"));
        register("sequence",
                group("", "", "sequenceSteps sequenceRepeat stopOnLow resetChannel"));
        register("wireless_redstone",
                group("", "", "redstoneMode redstonePulse redstoneBufferTime redstoneStrengthMode redstonePower redstoneRampStart redstoneRampTime redstoneRampReleaseTime redstoneInvert redstoneChannel redstoneFrequency redstoneFaces"));
        register("command",
                group("", "", "commandEditor"));
        register("grab",
                group("", "", "grabTarget sensorPriority grabRadius lineOfSight sightMemory interval grabWarning grabDuration startDistance grabOffsetX grabOffsetY particles warningSound grabSound"));
        register("armor",
                group("", "", "armorScope armorRules armorProjectileOnly armorFaceShape armorFaceRadius armorFaceOffsetU armorFaceOffsetV"));
        register("health_adjustment",
                group("", "", "healthMode healthUnits healthAmount healthInterval healthLethal"));
        register("auto_facing",
                group("", "", AIM + " facingHorizontal facingVertical facingSpeed facingOffsetLeft facingOffsetUp facingCollision"));
        register("gyroscope",
                group("", "", "gyroCalibrate gyroPitch gyroRoll gyroTilt gyroSpeed gyroReturn gyroCollision"));
        register("hover_anchor",
                group("", "", "hoverMode hoverX hoverY hoverZ hoverYaw hoverPitch hoverRoll hoverStrength hoverDamping hoverOffset hoverAngle"));
        register("distortion_trail",
                group("", "", "trailStyle trailLength trailWidth trailHeight trailLineWidth wingtipTrailColor trailOpacity trailOffset trailOffsetX trailOffsetY trailOffsetZ trailThreshold trailLife wingtipTrailLife trailDistortion trailSpacing trailRange"));
        register("health_bar",
                group("", "", "healthBarStyle healthBarWidth healthBarHeight startDistance healthBarName healthBarNameSize healthBarNameGap healthBarViewDistance healthBarVisibility healthBarHideDelay"));
        register("item_display",
                group("", "", "displayAlways displayItem " + DISPLAY));
        register("trigger_sound",
                group("", "", "soundMode triggerSound cooldown interval contactMode contactDirection contactDistance contactCooldown contactSound"));
        register("sound",
                group("", "", "radius cooldown approach hurt ambient ambientMin ambientMax"));
        register("bgm",
                group("", "", "bgm bgmStart bgmFade"));
        register("loot",
                group("", "", "weighted rolls"));
        register("entity_hitbox",
                group("", "", "hitboxDamageMode hitboxProvokeMobs hitboxRetaliateAgainstWhitelisted hitboxWidth hitboxHeight hitboxDepth hitboxOffsetX hitboxOffsetY hitboxOffsetZ hitboxSound"));
        register("block_interaction",
                group("", "", "interactionSpace interactionMode interactionInterval interactionUseItem interactionItem startDistance interactionSizeX interactionSizeY interactionSizeZ interactionOffsetX interactionOffsetY interactionOffsetZ"));
        register("part_break",
                group("", "", "partBreakMode watchedPart partBreakShape partBreakThreshold partBreakRelease partBreakSound"));
        register("message_display",
                group("", "", "messageEditor"));
        register("propulsion",
                group("", "", "propMode interval propDuration propFrame propWorldDirection propHorizontal propVertical propStrength propLimit propMaxSpeed propOverspeed"));
        register("motion_damping",
                group("", "", "dampMode dampDuration dampFrame dampDirections"));
        register("entity_pass_through",
                group("", "", "passThroughWholeBody"));
        register("light_source",
                group("", "", "displayAlways lightMode lightBrightness lightRadius lightColor lightBlinkPeriod lightTimeline lightLoop"));
        register("altitude_control",
                group("", "", "altMode altMedium " + AIM + " altClearance altDepth altOffset altAhead altAheadRange altRise altFall altAccel altTolerance altStability altBob altAmplitude altPeriod"));
        register("step_assist",
                group("", "", "stepScope stepLift stepHeight stepExtra stepAhead stepDuration stepCooldown stepCeiling stepLanding"));
        register("chat_sensor",
                group("", "", "chatCall chatAll chatAudience chatPlayers chatRadius chatRules chatLabel"));
        register("change_owner",
                group("", "", "ownerAction ownerSource ownerPlayer chatBinding ownerWindow ownerRange ownerReplace ownerOnce ownerFaction ownerCooldown ownerPulse ownerSuccess ownerFailure"));
        register("ender_dodge",
                group("", "", "dodgeChance dodgeCooldown dodgeDirections dodgeSource dodgeFace dodgeOffset dodgeDistance dodgeMax dodgeGround dodgeProjectile dodgeMelee dodgeExplosion dodgeMarked particles dodgeAudio dodgeChannel"));
        register("relative_follow",
                group("", "", AIM + " followMode followHeight followForward followRight followUp facingHorizontal facingVertical followSpeed facingSpeed followTolerance facingCollision followSlide"));
        register("target_state_sensor",
                group("", "", AIM + " watchMatch signalRules watchOutput watchChannel watchPower watchStrength watchCooldown"));
        register("sound_sensor",
                group("", "", "hearWho hearCreative hearRange hearCategories hearMemory hearCooldown hearOutput sensorChannel sensorPower hearPulse"));
    }
}
