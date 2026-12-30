package dev.sablelife.module;

import java.util.List;
import dev.sablelife.heart.CoreRelations;

/** Shared defaults and limits for current virtual modules. Scale converts ticks to UI seconds. */
public final class ModuleFields {
    // Reserved to keep later saved effects and their network IDs stable.
    public static final int RETIRED_PATTERN = 14;
    public static final int MAX_ATTACK_REACH = 256;
    public static final int MOVE_TARGET_DISTANCE_MAX = 128;
    public static final String STEP_EXTRA = "stepExtra";
    static final double LEGACY_STEP_EXTRA = .035;
    public static final String MELEE_DISABLE_SHIELD = "meleeDisableShield";
    public static final String MELEE_SHIELD_BREAK_SOUND = "meleeShieldBreakSound";
    public static final String MELEE_VANILLA_KNOCKBACK = "meleeVanillaKnockback";
    public static final String REDSTONE_RAMP_RELEASE_TIME = "redstoneRampReleaseTime";
    public static final String SEQUENCE_RESET_CHANNEL = "resetChannel";
    public static final String ARENA_SHAPE = "arenaShape";
    public static final String LASER_BLOCKABLE = "laserBlockable";
    public static final String WINGTIP_TRAIL_LIFE = "wingtipTrailLife";
    public static final String WINGTIP_TRAIL_COLOR = "wingtipTrailColor";
    private static final Field LEGACY_ARMOR_WHOLE_BODY = c("armorWholeBody", "off", "on");
    public static final String INTERACTION_USE_ITEM = "interactionUseItem";
    public static final String INTERACTION_ITEM = "interactionItem";
    public static final String SENSOR_TYPE = "sensorTypePriority";
    public static final String SENSOR_PRIORITY = "sensorPriority";
    public static final String SENSOR_OUTPUT_MODE = "sensorOutputMode";
    public static final String SENSOR_DISTANCE_MIN = "sensorDistanceMin";
    public static final String SENSOR_DISTANCE_MAX = "sensorDistanceMax";
    public static final String MINE_LINE_ANGLE = "mineLineAngle";
    public static final String MINE_RING_FILL = "mineRingFill";
    public static final String MINE_DENSITY = "mineDensity";
    public static final String MINE_DETONATE_ON_EXPIRY = "mineDetonateOnExpiry";
    public static final String MINE_DEPLOY_MODE = "mineDeployMode";
    public static final String MINE_DEPLOY_TIME = "mineDeployTime";
    public static final String MINE_RELEASE_SOUND = "mineReleaseSound";
    public static final String MINE_DEPLOY_PARTICLES = "mineDeployParticles";
    public static final String MINE_ARC_TRAIL_PARTICLES = "mineArcTrailParticles";
    public static final String MINE_KNOCKBACK = "mineKnockback";
    public static final String MINE_VERTICAL_LAUNCH = "mineVerticalLaunch";
    public static final String MINE_TRIGGER_SOUND = "mineTriggerSound";
    public static final String MINE_BLAST_PATTERN = "mineBlastPattern";
    public static final String QUAKE_REVERSE = "quakeReverse";
    private static final int MAX_LAUNCH_HEIGHT = 32;
    public static boolean sensorDistanceOutput(VirtualModule module) {
        return module.type().equals("sensor") && module.value(SENSOR_OUTPUT_MODE) == 1;
    }
    public static boolean sensorDistanceField(String key) {
        return key.equals(SENSOR_DISTANCE_MIN) || key.equals(SENSOR_DISTANCE_MAX);
    }
    public static boolean signalStrengthField(String key) {
        return switch (key) {
            case "redstonePower", "redstoneRampStart", "redstoneRampEnd", "sensorPower", "dispPower",
                    "accumPower", "logicPower", "hitPower", "phasePower", "eventPower" -> true;
            default -> false;
        };
    }
    public static final int ARENA_ANNOUNCEMENT_LENGTH = 256;
    public static final int ARENA_BATTLE_MIN_TICKS = 100;
    public static final int ARENA_BATTLE_MAX_TICKS = 72000;
    private static final class PierceFields {
        static final Field ENABLED=c("pierceEnabled","off","on");
        static final Field COUNT=n("pierceCount",1,16,3);
        static final Field RETENTION=n("pierceRetention",0,100,100);
    }

    public static boolean mineFieldVisible(VirtualModule module, String key) {
        int spread = (int) module.value("mineSpread");
        boolean insideRing = spread == 3 && module.value(MINE_RING_FILL) == 1;
        int deployMode = (int) module.value(MINE_DEPLOY_MODE);
        boolean targetFeet = module.value("releasePosition") == 1;
        boolean customBlast = module.value("impactVisual") == 1;
        boolean expandedBlast = customBlast && module.value(MINE_BLAST_PATTERN) != 0;
        return switch (key) {
            case "startDistance" -> !targetFeet;
            case "castTargetRange" -> targetFeet;
            case "mineDistribution" -> spread != 0;
            case "mineSpacing" -> spread != 0 && !insideRing;
            case "mineLength" -> spread == 1 || spread == 2;
            case MINE_LINE_ANGLE -> spread == 1;
            case "mineWidth" -> spread == 2;
            case "mineRingRadius", MINE_RING_FILL -> spread == 3;
            case MINE_DENSITY -> insideRing;
            case MINE_DEPLOY_TIME, MINE_RELEASE_SOUND -> deployMode != 0;
            case MINE_DEPLOY_PARTICLES -> deployMode == 2;
            case MINE_ARC_TRAIL_PARTICLES -> deployMode == 1;
            case "impactParticles", MINE_BLAST_PATTERN -> customBlast;
            case "impactSpreadMode", "impactCount" -> expandedBlast;
            case "impactSpreadRadius" -> expandedBlast && module.value("impactSpreadMode") == 1;
            default -> true;
        };
    }
    public static boolean facingOffset(String key){return key.equals("facingOffsetLeft")||key.equals("facingOffsetUp");}
    public static boolean arenaAnnouncement(String key) {
        return key.equals("arenaRespawnAnnouncement") || key.equals("arenaDefeatAnnouncement");
    }
    public static boolean textInput(String key) { return key.equals("spriteId") || ChatRules.textField(key) || ModelAppearance.text(key) || arenaText(key); }
    public static boolean arenaText(String key) {
        return arenaAnnouncement(key) || ArenaBattleTitle.isTemplate(key);
    }
    public static boolean angle(String key){return List.of("contactHorizontal","contactVertical","propHorizontal","propVertical","projectileRotationX","projectileRotationY","projectileRotationZ","spawnYaw","spawnPitch","spawnRoll","flameFanAngle","shotHorizontal","shotVertical","strikeItemX","strikeItemY","strikeItemZ","fieldAngle","launchAngle","deadZone","pitchDeadZone","dispatchCone","homingFan","homingRotation","homingVerticalRotation","moveHorizontal","moveVertical","meleeHorizontal","meleeVertical","slashHorizontal","slashVertical","slashFan","slashRoll","sweepAngle","verticalSweepAngle","facingSpeed","gyroTilt","gyroSpeed").contains(key);}
    public record Field(String key, double min, double max, double initial, double scale, List<String> choices) {
        public boolean choice() { return !choices.isEmpty(); }

        /** The first editable choice can have a nonzero saved ID when an older option is retired. */
        public int nextChoice(int current, int direction) {
            int first = (int) min;
            if (current < first) return direction < 0 ? (int) max : first;
            return first + Math.floorMod(current - first + direction, choices.size());
        }

        public String choiceKey(int value) {
            if (key.equals("altMode") && value == 0) return "alt_hold";
            return choices.get(Math.clamp(value - (int) min, 0, choices.size() - 1));
        }
    }
    private static List<Field> impactVisualFields(List<Field> base) {
        var fields = new java.util.ArrayList<>(base);
        fields.add(c("impactVisual","impact_default","impact_custom"));
        return impactParticleFields(fields,24);
    }
    private static List<Field> impactParticleFields(List<Field> base,int count) {
        var fields = new java.util.ArrayList<>(base);
        fields.add(c("impactParticles","particles"));
        fields.add(c("impactSpreadMode","impact_follow","impact_independent"));
        fields.add(n("impactSpreadRadius",0,32,2));
        fields.add(n("impactCount",1,128,count));
        return List.copyOf(fields);
    }
    private static List<Field> arenaWithTitles(List<Field> base) {
        var fields = new java.util.ArrayList<>(base);
        fields.add(c(ArenaBattleTitle.ENABLED_KEY, "off", "on"));
        fields.add(c(ArenaBattleTitle.DISPLAY_KEY, "arena_title", "arena_chat"));
        for (var title : ArenaBattleTitle.values()) fields.add(n(title.key(), 0, ARENA_ANNOUNCEMENT_LENGTH, 0));
        return List.copyOf(fields);
    }
    private static Field n(String key, double min, double max, double value) { return new Field(key, min, max, value, 1, List.of()); }
    private static Field t(String key, double min, double max, double value) { return new Field(key, min, max, value, 20, List.of()); }
    private static Field c(String key, String... values) { return new Field(key, 0, values.length - 1, 0, 1, List.of(values)); }
    private static Field defaultOn(String key) { return new Field(key, 0, 1, 1, 1, List.of("off", "on")); }
    private static Field orbColor(String key,int initial) {
        return new Field(key,0,6,initial,1,List.of("strike_red","strike_orange","strike_blue",
                "strike_purple","strike_green","strike_white","strike_yellow"));
    }
    private static Field target(int initial) { return new Field("target",0,ModuleTargets.CHOICES.size()-1,initial,1,ModuleTargets.CHOICES); }
    private static Field ownerTarget(int initial){return new Field("target",0,4,initial,1,ModuleTargets.OWNER_CHOICES);}
    private static Field direction() { return c("direction", "marked", "down", "up", "north", "south", "west", "east"); }
    private static List<Field> orbExplosion(List<Field> base) {
        var fields = new java.util.ArrayList<>(explosive(base,true));
        fields.add(c("blastStyle","orb_particles","orb_energy","orb_wave","orb_implode","orb_nova","orb_particle_burst"));
        fields.add(n("blastParticleCount",1,128,96));
        fields.add(c("blastTint","orb_inherit","orb_custom"));
        fields.add(orbColor("blastColor",1));
        fields.add(n("blastVisualRadius",0,64,0));
        fields.add(t("blastDuration",2,100,20));
        return fields;
    }

    private static List<Field> explosive(List<Field> fields, boolean enabled) {
        var result = new java.util.ArrayList<>(fields);
        result.add(new Field("explode", 0, 1, enabled ? 1 : 0, 1, List.of("off", "on")));
        result.add(n("blastDamage", 0, 1000, 20)); result.add(n("blastRadius", .5, 16, 4)); result.add(c("blastBlocks", "off", "on"));
        return List.copyOf(result);
    }
    /** Conditions and rhythm belong to Move set, not to a module or wireless channel. */
    public static List<Field> moveRules() {
        return CACHE.computeIfAbsent("move_rules", ignored -> List.of(
                n("dispatchWeight", 1, 1000, 10), t("dispatchCooldown", 0, 12000, 100),
                t("dispatchBusy", 1, 12000, 20), t("dispatchRest", 1, 12000, 20),
                n("phaseUpper", 0, 100, 100), n("phaseLower", 0, 100, 0),
                target(2), n("dispatchNear", 0, MOVE_TARGET_DISTANCE_MAX, 0), n("dispatchFar", .5, MOVE_TARGET_DISTANCE_MAX, 32),
                n("dispatchCone", 0, 360, 360), c("dispatchFront", "north", "south", "west", "east"),
                c("lineOfSight", "off", "on"), t(SightMemory.FIELD, 0, 1200, 0),
                new Field("inheritMoveTarget", 0, 1, 1, 1, List.of("off", "on")), c("dispatchRepeat", "avoid_repeat", "allow_repeat"),
                c(MoveRules.OBSTACLE, "off", "on"), n("dispatchObstacleDistance", .25, 64, 4),
                n("dispatchObstacleWidth", .25, 16, 2), n("dispatchObstacleHeight", .25, 16, 2),
                c(MoveRules.INTERRUPT, "off", "on"), c(MoveRules.DAMAGE, "off", "on"),
                n(MoveRules.DAMAGE_THRESHOLD, .01, 1_000_000, 80), t(MoveRules.DAMAGE_WINDOW, 0, MoveSet.MAX_TICKS, 80),
                c(MoveRules.DAMAGE_SCOPE, "all", "marked"),
                n(MoveRules.CHANNEL, 0, dev.sablelife.heart.HeartWireless.CHANNELS, 0),
                c(MoveRules.CHANNEL_MODE, "powered", "unpowered", "rising"),
                c(MoveRules.RESULT, "off", "hit", "miss", "interrupted", "completed"),
                c(MoveRules.MOTION, "off", "horizontal_fast", "horizontal_slow", "rising", "falling", "turning", "grounded", "landed"),
                n(MoveRules.MOTION_THRESHOLD, 0, 3600, 3), n(MoveRules.STAGE_LIMIT, 0, 64, 0),
                c(MoveRules.TARGET_GATE, "move_auto", "move_require", "move_ignore", "move_absent")));
    }
    /** Presentation order only: settings remain stored and addressed by their stable keys. */
    public static List<Field> forType(String type) {
        if (DatapackModules.isDatapackType(type)) {
            var entry = DatapackModules.entry(type);
            return entry == null ? List.of() : entry.fields();
        }
        var addon = ModuleTypes.find(type);
        if (addon != null) {
            return CACHE.computeIfAbsent(type, ignored -> addon.options().stream()
                    .map(option -> n("addon_" + option.key(), option.minimum(), option.maximum(), option.initial())).toList());
        }
        return VirtualModule.TYPES.contains(type) ? CACHE.computeIfAbsent(type, ModuleFields::withTargetPriority) : List.of();
    }
    private static final java.util.Map<String,List<Field>> CACHE = new java.util.concurrent.ConcurrentHashMap<>();
    private static String attackSightAfter(String type) {
        return switch (type) {
            case "energy_orb", "mortar", "homing", "arrow", "gun", "slash", "summoned_weapon" -> "targetRange";
            case "laser" -> "beamLength";
            case "ground_strike" -> "strikeRange";
            case "quake" -> "quakeDetectRange";
            case "grab" -> "grabRadius";
            case "sphere_blast", "freeze", "pulse" -> "castTargetRange";
            default -> null;
        };
    }

    static boolean legacyAttackSightOff(String type) {
        return attackSightAfter(type) != null && switch (type) {
            case "arrow", "gun", "slash", "laser" -> false;
            default -> true;
        };
    }

    private static List<Field> contactSensorFields() {
        return List.of(c("contactMethod","contact_box","contact_ray"),n("rayRange",1,128,16),
                c("contactDetectLiquid","off","on"),c("rayOutput","contact_hold","contact_pulse","distance_strength"),
                new Field("contactDetectTerrain",0,1,1,1,List.of("off","on")),
                c("contactDetectStructures","off","on"),c("contactDetectPlayers","off","on"),
                c("contactDetectMobs","off","on"),c("contactDetectProjectiles","off","on"),
                new Field("contactTargetsOnly",0,1,1,1,List.of("off","on")),
                n("startDistance",0,128,0),n("contactSizeX",.05,16,1),n("contactSizeY",.05,16,1),n("contactSizeZ",.05,16,1),
                n("contactHorizontal",-180,180,0),n("contactVertical",-180,180,0),
                n("sensorChannel",0,65535,0),n("sensorPower",0,15,15),
                c("contactOutputMode","contact_hold","contact_pulse"),t("contactPulse",1,1200,4),t("contactCooldown",0,1200,4));
    }

    private static Field variant(String key, String ids) {
        return c(key, java.util.Arrays.stream(("default "+ids).split(" "))
                .map(id -> "variant_"+id).toArray(String[]::new));
    }

    public static Field sensorPriorityField() {
        var choices = new java.util.ArrayList<>(targetPriorityField().choices());
        choices.add("sensor_random");
        return c(SENSOR_PRIORITY, choices.toArray(String[]::new));
    }

    public static Field targetPriorityField() {
        return c(SENSOR_PRIORITY, "sensor_core", "sensor_nearest", "sensor_high_hp", "sensor_low_hp", "sensor_high_pct", "sensor_low_pct",
                        "sensor_high_max_hp", "sensor_low_max_hp");
    }

    public static boolean selfTargeting(VirtualModule m) {
        return switch (m.type()) {
            case "move_set" -> !ModuleMoveSet.ignoresTarget(m) && m.value("facingSource") == 0;
            case VirtualModule.MOB_MODEL -> m.value("modelTrack") == 1 && m.value("facingSource") == 0;
            case VirtualModule.ALTITUDE -> m.value("altMode") == 1 && m.value("facingSource") == 0;
            case "auto_facing", "navigation", "relative_follow", "target_state_sensor" -> m.value("facingSource") == 0;
            case "linear_movement" -> m.value("moveAim") == 1;
            case "arrow", "gun", "slash" -> m.value("shotAim") == 1;
            case "energy_orb" -> m.value("orbAim") == 0;
            case "laser" -> m.value("laserAim") == 1;
            case "mortar" -> m.value("aimMode") == 1;
            case "quake" -> m.value("quakeOrigin") == 1;
            case "ground_strike" -> m.value("strikeMode") == 2;
            case "summoned_weapon" -> m.value("summonAim") == 1;
            case VirtualModule.SENSOR_MINE -> MineSpread.targetsFeet(m);
            case "sphere_blast", "pull", "freeze", "pulse" -> TargetCastOrigin.targeted(m);
            default -> true;
        };
    }

    private static List<Field> withTargetPriority(String type) {
        var fields = buildForType(type);
        String after = switch (type) {
            case "move_set" -> "facingSource";
            case "grab" -> "grabTarget";
            case "freeze" -> "freezeTarget";
            case "auto_facing", "navigation", "relative_follow", "target_state_sensor", "linear_movement",
                    VirtualModule.ALTITUDE, VirtualModule.MOB_MODEL, VirtualModule.SENSOR_MINE,
                    "arrow", "gun", "slash", "laser", "energy_orb", "homing", "mortar", "ground_strike", "quake",
                    "sphere_blast", "pull", "pulse", "summoned_weapon" -> "target";
            default -> null;
        };
        if (after == null) return fields;
        var result = new java.util.ArrayList<>(fields);
        int index = 0;
        while (index < fields.size() && !fields.get(index).key().equals(after)) index++;
        result.add(Math.min(index + 1, fields.size()), targetPriorityField());
        return List.copyOf(result);
    }

    private static List<Field> buildForType(String type) {
        if (type.equals("chat_sensor")) return List.of(
                new Field("chatCall",0,3,1,1,List.of("chat_none","chat_name","chat_custom","chat_squad")),
                n("chatLabel",0,0,0), c("chatAll","off","on"),
                c("chatAudience","chat_owner","chat_list","chat_both","chat_faction","chat_allies","chat_any","chat_non_owners"),
                c("chatPlayers","chatPlayers"), n("chatRadius",1,256,32), c("chatRules","chatRules"));
        if (type.equals("change_owner")) return List.of(
                c("ownerAction","owner_set","owner_clear"),
                c("ownerSource","owner_near","owner_interact","owner_damage","owner_chat","owner_specified"),
                n("ownerPlayer",0,0,0), c("chatBinding","chatBinding"), n("ownerRange",1,64,8),
                t("ownerWindow",20,1200,200), c("ownerReplace","off","on"), defaultOn("ownerOnce"),
                c("ownerFaction","owner_keep","owner_reset","owner_inherit"),
                t("ownerCooldown",0,12000,20), n("ownerSuccess",0,dev.sablelife.heart.HeartWireless.CHANNELS,0),
                n("ownerFailure",0,dev.sablelife.heart.HeartWireless.CHANNELS,0), t("ownerPulse",1,12000,10));
        if (type.equals(VirtualModule.MOB_MODEL)) return List.of(
                c("modelKind","model_mob","model_steve","model_alex","model_named","model_wide","model_slim"),
                n("modelMob",0,0,0), n("modelSkinName",0,0,0), n("modelSkinId",0,0,0),
                variant("modelRegion","plains desert jungle savanna snow swamp taiga"),
                variant("modelProfession","none armorer butcher cartographer cleric farmer fisherman fletcher leatherworker librarian mason nitwit shepherd toolsmith weaponsmith"),
                variant("modelCat","tabby black red siamese british_shorthair calico persian ragdoll white jellie all_black"),
                variant("modelWolf","pale spotted snowy black ashen rusty woods chestnut striped"),
                variant("modelHorse","white creamy chestnut brown black gray dark_brown"),
                variant("modelParrot","red_blue blue green yellow_blue gray"),
                variant("modelAxolotl","lucy wild gold cyan blue"),
                variant("modelFox","red snow"), variant("modelCow","red brown"),
                variant("modelWool","white orange magenta light_blue yellow lime pink gray light_gray cyan purple blue brown green red black"),
                c("modelSeated","off","on"),
                n("modelX",-16,16,0), n("modelY",-16,16,.5), n("modelZ",-16,16,0),
                n("displayRotX",-180,180,0), n("displayRotY",-180,180,0), n("displayRotZ",-180,180,0),
                n("modelScaleX",.05,8,1), n("modelScaleY",.05,8,1), n("modelScaleZ",.05,8,1),
                c("modelTrack","off","on"), c("facingSource","facing_self","facing_sensor"),
                c("facingSensor","select_sensor"), ownerTarget(0), n("facingRange",1,128,32),
                c("facingCreative","off","on"), c("lineOfSight","off","on"),
                n("modelYaw",0,90,60), n("modelPitch",0,90,30), n("modelSpeed",1,720,120),
                c("pilotBox","off","on"), n("pilotHealth",1,100000,20), c("pilotBar","off","on"),
                c("hitboxSound","library"), n("pilotMultiplier",.01,100,1),
                c("pilotDeath","pilot_remove","pilot_kill","pilot_pulse"), n("pilotChannel",0,65535,0),
                n("hitboxWidth",.25,16,.6), n("hitboxHeight",.25,16,1.8), n("hitboxDepth",.25,16,.6),
                n("hitboxOffsetX",-16,16,0), n("hitboxOffsetY",-16,16,.9), n("hitboxOffsetZ",-16,16,0));
        if (type.equals("sound_sensor")) return List.of(
                n("hearRange",1,128,32),c("hearWho","hear_all","hear_owner","hear_others"),
                c("hearCreative","off","on"),
                defaultOn("hearSteps"),defaultOn("hearEating"),defaultOn("hearHorn"),defaultOn("hearShots"),
                c(SoundCategories.KEY,"hear_edit"),
                t("hearMemory",2,1200,60),t("hearCooldown",0,1200,0),
                c("hearOutput","hear_hold","hear_pulse"),t("hearPulse",2,200,4),
                n("sensorChannel",0,65535,0),n("sensorPower",1,15,15));
        if (type.equals("velocity_sensor")) return List.of(
                defaultOn("velEnabled"),
                c("velAxis", "vel_total", "vel_world_x", "vel_world_y", "vel_world_z",
                        "vel_local_x", "vel_local_y", "vel_local_z", "vel_angular"),
                c("velDirection", "vel_abs", "vel_pos", "vel_neg"),
                c("velCompare", "vel_above", "vel_below"), n("velLimit", 0, 3600, 3),
                c("velOutput", "sensor_fixed", "vel_dynamic"), n("sensorPower", 1, 15, 15),
                n("velFull", .01, 3600, 15), n("sensorChannel", 0, 65535, 0),
                c("velDisplacement", "off", "on"),
                c("dispAxis", "disp_xyz", "disp_xz", "disp_y"), t("dispTime", 1, 200, 20),
                c("dispCompare", "vel_below", "vel_above"), n("dispLimit", 0, 3600, .5),
                c("dispOutput", "sensor_fixed", "disp_dynamic"), n("dispFull", .01, 3600, 5),
                n("dispPower", 1, 15, 15), n("dispChannel", 0, 65535, 0));
        if (type.equals("contact_sensor")) return contactSensorFields();
        if (type.equals("relative_follow")) return List.of(
                c("facingSource","facing_self","facing_sensor"),c("facingSensor","select_sensor"),ownerTarget(4),
                n("facingRange",1,128,64),defaultOn("facingCreative"),c("lineOfSight","off","on"),
                c("followMode","follow_position","follow_rotation","follow_both"),
                c("followHeight","follow_flat","follow_relative","follow_view"),
                n("followForward",-64,64,-2),n("followRight",-64,64,0),n("followUp",-64,64,0),
                n("followSpeed",.25,32,5),n("followTolerance",.05,4,.2),c("followSlide","off","on"),
                n("facingSpeed",1,720,180),c("facingCollision","off","on"),
                defaultOn("facingHorizontal"),c("facingVertical","off","on"));
        if (type.equals("target_state_sensor")) return List.of(
                c("facingSource","facing_self","facing_sensor"),c("facingSensor","select_sensor"),ownerTarget(4),
                n("facingRange",1,128,64),defaultOn("facingCreative"),c("lineOfSight","off","on"),
                c("watchMatch","signal_all","signal_any"),c("signalRules","signal_rule_editor"),
                c("watchOutput","watch_hold","watch_enter","watch_leave"),t("watchCooldown",0,12000,20),
                c("watchPower","watch_fixed","watch_ratio"),n("watchStrength",1,15,15),
                n("watchChannel",0,dev.sablelife.heart.HeartWireless.CHANNELS,0));
        if (type.equals("ender_dodge")) return List.of(
                c("dodgeDirections","off"), n("dodgeExtra",0,1023,0),
                c("dodgeSource","dodge_attacker","dodge_current"), n("dodgeOffset",.5,64,3),
                c("dodgeFace","off","on"), n("dodgeMax",.5,128,16),
                defaultOn("dodgeLeft"), defaultOn("dodgeRight"), c("dodgeForward","off","on"), c("dodgeBack","off","on"),
                n("dodgeChance",0,100,50), n("dodgeDistance",.5,16,4), t("dodgeCooldown",1,1200,60),
                defaultOn("dodgeGround"),
                defaultOn("dodgeProjectile"),c("dodgeMelee","off","on"),c("dodgeExplosion","off","on"),
                c("dodgeMarked","off","on"),
                c("particles","particles"), c("dodgeAudio","library"), n("dodgeChannel",0,65535,0));
        if (type.equals(VirtualModule.STEP_ASSIST)) return List.of(
                c("stepScope","step_auto","step_selected"), c("stepLift","step_whole","step_physical"),
                n("stepHeight",.25,4,1), n(STEP_EXTRA,0,1,.2), n("stepAhead",.25,4,.5),
                t("stepDuration",1,40,6), t("stepCooldown",0,200,6),
                defaultOn("stepCeiling"), defaultOn("stepLanding"));
        if (type.equals(VirtualModule.ALTITUDE)) return List.of(
                new Field("altMode", 1, 3, 2, 1, List.of("alt_target", "alt_ground", "alt_water")),
                c("altMedium","alt_any","alt_air","alt_submerged"),
                c("facingSource","facing_self","facing_sensor","alt_move"),c("facingSensor","select_sensor"),
                ownerTarget(0),n("facingRange",1,256,64),new Field("facingCreative",0,1,1,1,List.of("off","on")),
                c("lineOfSight","off","on"),t(SightMemory.FIELD,0,1200,0),
                n("altOffset",-256,256,0),n("altClearance",0,256,10),n("altDepth",0,256,5),
                c("altAhead","off","on"),n("altAheadRange",1,128,16),
                n("altRise",.1,40,4),n("altFall",.1,40,4),n("altAccel",.1,80,8),
                n("altTolerance",0,16,.5),n("altStability",0,100,80),
                c("altBob","off","on"),n("altAmplitude",0,16,.8),t("altPeriod",10,1200,120));
        List<String> order = switch (type) {
            case "part_break" -> List.of("partBreakMode","partBreakShape","watchedPart","partBreakThreshold",ModulePartBreak.RELEASE,ModulePartBreak.SOUND);
            case "damage_accumulation" -> List.of("accumScope","watchedPart","accumMode","accumThreshold","accumWindow","accumRequired","accumRepeat","accumChannel","accumPower","accumPulse","accumInvert","redstoneFrequency","accumReset");
            case "gyroscope" -> List.of("gyroCalibrate","gyroPitch","gyroRoll","gyroTilt","gyroSpeed","gyroReturn","gyroCollision");
            case "signal_logic" -> List.of("logicMatch","signalRules","logicChannel","logicPower","logicMode","logicPulse");
            case "combat_event" -> List.of("signalRules");
            case "health_phase" -> List.of("healthPhaseRules");
            case "wireless_redstone" -> List.of("redstoneStrengthMode", "redstonePower", "redstoneRampStart", "redstoneRampEnd", "redstoneRampTime", REDSTONE_RAMP_RELEASE_TIME, "redstoneMode", "redstonePulse", "redstoneBufferTime", "redstoneInvert", "redstoneFaces", "redstoneChannel", "redstoneFrequency");
        case "sequence" -> List.of("sequenceSteps", "sequenceRepeat", "stopOnLow", SEQUENCE_RESET_CHANNEL);
            case "arena" -> List.of(ARENA_SHAPE, "arenaRadius", "warningRange", "countdown", "arenaDeath", "arenaPlayerDeathCountdown", "arenaForceReturn", "arenaReturn", "arenaBuffEnabled", "arenaBuffGroups", "arenaRespawnEnabled", "arenaRespawnDelay", "arenaRespawnRecord", "arenaRespawnClear", "arenaRespawnBattleTimer", "arenaRespawnBattleLimit", "arenaDefeatAnnouncement", "arenaRespawnAnnouncement",
                    ArenaBattleTitle.ENABLED_KEY, ArenaBattleTitle.DISPLAY_KEY, "arenaRespawnBattleTitleStart", "arenaRespawnBattleTitle10m",
                    "arenaRespawnBattleTitle5m", "arenaRespawnBattleTitle1m", "arenaRespawnBattleTitle10s");
            case "blueprint_spawn" -> List.of("blueprintEditor", "spawnActivate", "spawnArenaRole",
                    "spawnPosition", "spawnAnchor", "direction", "startDistance",
                    "spawnOffsetX", "spawnOffsetY", "spawnOffsetZ", "spawnYaw", "spawnPitch", "spawnRoll",
                    "spawnDelay", "spawnCooldown", "spawnLimit", "spawnEvent");
            case "quake" -> List.of("quakeMode", QUAKE_REVERSE, "quakeOrigin", "target", "targetMultiple", "quakeDetectRange", "quakeRange", "quakeWidth", "quakeSpeed", "warningTime", "damage", "quakeLaunch", "quakePush", "quakeRise", "quakeGrounded", "quakeReach", "quakeWaves", "quakeGap", "interval", "direction", "quakeColor", "warningSound", "quakeSound", "particles");
            case "ground_strike" -> List.of("strikeMode", "target", "targetMultiple", "strikeStart", "strikeRadius", "strikeRange", "strikeRays", "strikeRandomCount", "damage", "interval", "warningTime", "projectile", "projectileHitbox", "strikeItemSize", "strikeItemMode", "strikeItemX", "strikeItemY", "strikeItemZ", "particles", "strikeSpeed", "strikeHeight", "strikeColor", "direction", "strikeStep", "waveDelay", "fallSound", "impactSound", "impactVisual","impactParticles","impactSpreadMode","impactSpreadRadius","impactCount");
            case "laser" -> List.of("laserAim", "shotHorizontal", "shotVertical", "laserTracking", "laserFollow", "target", "targetMultiple", "beamLength", "laserBreakBlocks", "laserBreakMode", "laserBreakSpeed", "damage", LASER_BLOCKABLE, "chargeTime", "beamHits", "hitInterval", "interval", "sweepAngle", "sweepSpeed", "verticalSweepAngle", "verticalSweepSpeed", "beamWidth", "direction", "laserVisualStyle", "beamColor", "particles", "laserParticleSpacing", "chargeSound", "fireSound");
            case "slash" -> List.of("shotAim","target","targetMultiple","targetRange","startDistance","slashHorizontal","slashVertical","direction","slashLength","slashWidth","range","slashSpeed","slashCount","slashFan","slashRoll","damage","slashBlockable","slashIgnite","burn","interval","slashVisual","slashColor","particles","effects","flightSound","slashFlightSound");
            case "sphere_blast" -> List.of("releasePosition","target","targetMultiple","castTargetRange","startDistance","sphereDistance","blastRadius","damage","chargeTime","sphereChargeSpeed","interval","direction","blastBlocks","sphereChargeParticles","chargeSound","sphereBlastParticles","blastSound","effects");
            case "armor" -> List.of(ArmorWeakPoint.SCOPE, ArmorWeakPoint.SHAPE, ArmorWeakPoint.RADIUS, ArmorWeakPoint.OFFSET_U, ArmorWeakPoint.OFFSET_V,
                    "armorProjectileOnly", "armorRules");
            case "melee" -> List.of("damage", "interval", MELEE_DISABLE_SHIELD, MELEE_SHIELD_BREAK_SOUND, "meleeHitLimit", "startDistance", "meleeLength", "meleeWidth", "meleeHeight", "meleeHorizontal", "meleeVertical", "knockback", MELEE_VANILLA_KNOCKBACK, "burn", "effects", "meleeBreakBlocks", "meleeProtected", "meleeDebris", "meleeDrops");
            case VirtualModule.SENSOR_MINE -> List.of("releasePosition", "castTargetRange", "mineSpread", "mineDistribution", "mineLength", MINE_LINE_ANGLE, "mineWidth",
                    "mineRingRadius", MINE_RING_FILL, MINE_DENSITY, "mineSpacing", "startDistance", MINE_DEPLOY_MODE,
                    MINE_DEPLOY_TIME, MINE_RELEASE_SOUND, MINE_ARC_TRAIL_PARTICLES, MINE_DEPLOY_PARTICLES, "mineLifetime", MINE_DETONATE_ON_EXPIRY, "mineArmDelay", "mineArmSound",
                    MINE_TRIGGER_SOUND, "target", "mineDetectRadius", "blastDamage", "blastRadius", MINE_KNOCKBACK, MINE_VERTICAL_LAUNCH,
                    "blastBlocks", "impactVisual", "impactParticles", MINE_BLAST_PATTERN, "impactSpreadMode", "impactSpreadRadius", "impactCount",
                    "effects", "impactArea", "sensorChannel", "sensorPower", "minePulse", "projectile", "displaySize", "displayX", "displayY", "displayZ",
                    "displayRotX", "displayRotY", "displayRotZ");
            case "surface_field" -> List.of("fieldRelease","target","fieldShape","fieldRadius","fieldLength","fieldWidth","fieldAngle","fieldPlacement","fieldDuration","damage","hitInterval","fieldBurn","burn","particles","density","effects","fieldBlast","fieldBlastDelay","blastDamage","blastBlocks","fieldBlastParticles","blastSound");
            case "flame" -> List.of("direction", "shotHorizontal", "shotVertical", "range", "damage", "flameDirectHit", "interval", "flameSpeed", "particles", "effects", "flameShape", "flameFanAngle", "width", "burn", "fireSound");
            case "arrow" -> List.of("shotAim","target","targetMultiple","targetRange","startDistance", "projectile", "projectileRotationX", "projectileRotationY", "projectileRotationZ", "arrowFaceCamera", "particles", "direction", "shotHorizontal", "shotVertical", "damage", "pierceEnabled", "pierceCount", "pierceRetention", "interval", "speed", "arrows", "projectileSize", "arrowHitbox", "arrowResidue", "endRadius", "explode", "blastDamage", "blastRadius", "blastBlocks", "effects", "fireSound", "arrowLandSound");
            case "gun" -> List.of("shotAim","target","targetMultiple","targetRange","startDistance", "projectile", "projectileRotationX", "projectileRotationY", "projectileRotationZ", "particles", "direction", "shotHorizontal", "shotVertical", "damage", "pierceEnabled", "pierceCount", "pierceRetention", "interval", "speed", "range", "arrows", "bulletHitbox", "endRadius", "explode", "blastDamage", "blastRadius", "blastBlocks", "effects", "fireSound");
            case "homing" -> List.of("projectile", "projectileHitbox", "homingCount", "homingOffset", "homingHeight", "homingFan", "homingPlane", "homingRotation", "homingVerticalRotation", "direction", "homingDeploy", "chargeTime", "target", "targetMultiple", "targetRange", "lineOfSight", "homingMode", "homingTracking", "speed", "homingLife", "homingIntercept", "damage", "explode", "blastDamage", "blastRadius", "blastBlocks", "blastSound", "interval", "particles", "effects", "chargeSound", "fireSound", "impactSound");
            case "mortar" -> List.of("startDistance", "projectile", "projectileRotationX", "projectileRotationY", "projectileRotationZ", "particles", "projectileHitbox", "damage", "aimMode", "target", "targetMultiple", "targetRange", "lineOfSight", "interval", "speed", "launchAngle", "direction", "explode", "blastDamage", "blastRadius", "mortarWarningColor", "impactVisual","impactParticles","impactSpreadMode","impactSpreadRadius","impactCount", "blastBlocks", "effects", "fireSound");
            case "grab" -> List.of("grabTarget","grabRadius","grabWarning","grabDuration","startDistance","grabOffsetX","grabOffsetY","interval","particles","warningSound","grabSound");
            case "freeze" -> List.of("freezeTarget","releasePosition","targetMultiple","castTargetRange","direction","startDistance","fieldShape","freezeRadius","fieldLength","fieldWidth","freezeHeight","fieldAngle","fieldPlacement","freezeWarning","freezeDuration","interval","particles","warningSound","freezeSound");
        case "pull" -> List.of("releasePosition","target","targetMultiple","castTargetRange", "pullShape", "pullMotion", "startDistance", "direction", "shotHorizontal", "shotVertical", "pullLength", "pullStartRadius", "pullEndRadius", "pullRadius", "pullWarning", "pullDuration", "interval", "pullStrength", "pullSpeed", "pullStop", "pullWarningColor", "pullCenterColor", "lineOfSight", "warningSound", "pullSound", "particles");
            case "pulse" -> List.of("releasePosition","castTargetRange","targetMultiple","pulseStart", "target", "radius", "knockback", "damage", "interval", "pulseVisual", "pulseExpandTime", "pulseCenterParticles", "pulseWaveParticles", "effects", "sound");
            case "health_bar" -> List.of("healthBarStyle","healthBarWidth","healthBarHeight","startDistance","healthBarName","healthBarNameSize","healthBarNameGap","healthBarViewDistance","healthBarVisibility","healthBarHideDelay");
        case "item_display" -> List.of("displayItem","displaySize","displayX","displayY","displayZ","displayRotX","displayRotY","displayRotZ","displayAlways");
            case "particles" -> List.of("particlePattern", "particles", "particleStartRadius", "particleEndRadius", "particleArcAngle", "particleTurns",
                    "particleExpandLength", "particleExpandWidth", "particleExpandHeight", "startDistance", "direction", "particleRadius", "particleRingHeight", "particleLength", "particleDistribution", "particleFill", "particleLineMode", "particlePropagation", "particleSpeed", "particleSpin",
                    "particleStartSize","particleEndSize","particleAccel","particleGravity","particleNoise",
                    "particleAngleX","particleAngleY","particleAngleZ","interval", "density", "trail", "motionOnly", "drift");
            case "sensor" -> List.of("radius", "innerRadius", "frontWidth", "target", SENSOR_TYPE, SENSOR_PRIORITY, CoreRelations.RANDOM_TICKS, "priorityOnly", "shape", "lineOfSight", "direction",
                    SENSOR_OUTPUT_MODE, SENSOR_DISTANCE_MIN, SENSOR_DISTANCE_MAX, "sensorChannel", "sensorPower", "sensorInvert", "redstoneFrequency");
            case "sound" -> List.of("approach", "hurt", "radius", "volume", "pitch", "cooldown", "ambient", "ambientMin", "ambientMax");
            case "trigger_sound" -> List.of("triggerSound", "soundMode", "volume", "pitch", "cooldown", "interval", "contactMode", "contactSound", "contactDirection", "contactDistance", "contactCooldown");
            case "bgm" -> List.of("bgm", "bgmStart", "bgmRadius", "bgmVolume", "bgmFade");
            case "navigation" -> List.of("facingSource","soundLink","facingSensor","target", "priorityOnly", "radius", "innerRadius", "navigationFront", "horizontalTracking", "verticalTracking", "deadZone", "pitchDeadZone", "targetLock", "lineOfSight", "navigationInvert", "navigationLeftChannel", "navigationRightChannel", "navigationUpChannel", "navigationDownChannel", "navigationForwardChannel", "navigationBackwardChannel");
            case "loot" -> List.of("weighted", "rolls");
            default -> List.of();
        };
        var fields = new java.util.ArrayList<>(definitions(type));
        String sightAfter = attackSightAfter(type);
        if (sightAfter != null) {
            var sight = new Field("lineOfSight", 0, 1, 1, 1, List.of("off", "on"));
            fields.removeIf(field -> field.key().equals(sight.key()));
            if (order.isEmpty()) {
                int range = fields.stream().map(Field::key).toList().indexOf(sightAfter);
                fields.add(range + 1, sight);
            } else {
                fields.add(sight);
                var withSight = new java.util.ArrayList<>(order);
                withSight.remove(sight.key());
                withSight.add(withSight.indexOf(sightAfter) + 1, sight.key());
                order = withSight;
            }
        }
        if (List.of("melee", "flame", "arrow", "gun", "mortar", "homing", "laser", "sphere_blast", "slash", "quake", "pull", "pulse").contains(type)) {
            fields.add(n("startDistance", 0, 128, 0));
            var withStart = new java.util.ArrayList<>(order);
            if(!withStart.contains("startDistance"))withStart.add(Math.min(3, withStart.size()), "startDistance");
            order = List.copyOf(withStart);
        }
        if (List.of("arrow", "gun", "mortar", "homing").contains(type)) {
            var audioOrder = new java.util.ArrayList<>(order);
            fields.add(c("flightSound","library"));
            audioOrder.add("flightSound");
            audioOrder.addAll(List.of("flybySound","flybyDistance","flybySpeed"));
            order = List.copyOf(audioOrder);
            fields.add(c("flybySound","library"));
            fields.add(n("flybyDistance",.1,64,4));
            fields.add(n("flybySpeed",0,1024,10));
        }
        if(ModuleSurfaceField.IMPACT_ATTACKS.contains(type)){
            fields.add(c("impactArea","field_select"));
            if (!order.contains("impactArea")) {
                var impactOrder = new java.util.ArrayList<>(order);
                impactOrder.add("impactArea");
                order = List.copyOf(impactOrder);
            }
        }
        if (List.of("flame","arrow","gun","laser").contains(type)) fields.addAll(List.of(n("shotHorizontal",-180,180,0),n("shotVertical",-90,90,0)));
        if (ProjectileTracer.supports(type)) {
            var trailOrder = new java.util.ArrayList<>(order);
            int particleIndex = trailOrder.indexOf("particles");
            trailOrder.add(particleIndex, "projectileTrailStyle");
            trailOrder.addAll(particleIndex + 2, List.of("projectileTrailColor", "projectileTrailLength", "projectileTrailWidth"));
            order = trailOrder;
            fields.add(c("projectileTrailStyle", "projectile_trail_particles", "projectile_trail_tracer"));
            fields.add(new Field("projectileTrailColor", 0, 6, 1, 1,
                    List.of("strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow")));
            fields.add(n("projectileTrailLength", .25, 16, 3));
            fields.add(n("projectileTrailWidth", .02, .5, .08));
        }
        if (sightAfter != null || List.of("sensor", "navigation", "auto_facing", "pull").contains(type)) {
            fields.add(t(SightMemory.FIELD, 0, 1200, 0));
            if (!order.isEmpty()) {
                var withMemory = new java.util.ArrayList<>(order);
                withMemory.add(withMemory.indexOf("lineOfSight") + 1, SightMemory.FIELD);
                order = withMemory;
            }
        }
        final var presentationOrder = order;
        if (List.of("arrow", "gun", "mortar").contains(type)) fields.add(c("particles", "particles"));
        if (List.of("arrow","gun","slash").contains(type)) {
            fields.add(c("shotAim","shot_straight","target_position"));
            fields.add(n("targetRange",1,256,64));
            if(!type.equals("slash"))fields.add(target(2));
        }
        if (type.equals("homing")) fields.add(c("targetMultiple", "homing_each_shot", "homing_spread_targets"));
        else if (List.of("mortar", "ground_strike", "laser", "quake", "arrow", "gun", "slash", "sphere_blast", "pull", "freeze", "pulse").contains(type)) fields.add(c("targetMultiple", "off", "on"));
        if (ModuleEffects.TYPES.contains(type)) fields.add(c("effects", "effects"));
        if (type.equals("particles") || type.equals("flame")) {
            if (type.equals("particles")) {
                fields.addAll(List.of(n("particleStartRadius",0,32,0), n("particleEndRadius",0,32,3),
                        n("particleArcAngle",1,360,90), n("particleTurns",-16,16,2),
                        n("particleSpin",-720,720,0), n("particleStartSize",.1,4,1), n("particleEndSize",.1,4,1),
                        n("particleAccel",-100,100,0), n("particleGravity",-1,1,0), n("particleNoise",0,1,0),
                        n("particleAngleX",-180,180,0), n("particleAngleY",-180,180,0), n("particleAngleZ",-180,180,0)));
            }
            fields.addAll(List.of(c("surfaceSpread", "off", "on"), n("spreadDistance", 1, 128, 4),
                    n("spreadSpeed", 1, 300, 60), n("spreadAmount", 0, 100, 100),
                    n("surfaceLift", 0, 2, .05), n("spreadSlowdown", 0, 100, 0),
                    new Field("spreadFade", 0, 1, 1, 1, List.of("off", "on"))));
        }
        if (type.equals("flame")) {
            fields.addAll(List.of(c("spreadDamage", "off", "on"), n("spreadMultiplier", 1, 300, 100),
                    n("spreadFalloff", 0, 100, 50)));
        }
        var arranged = fields.stream().sorted(java.util.Comparator.comparingInt(f -> { int i = presentationOrder.indexOf(f.key()); return i < 0 ? Integer.MAX_VALUE : i; })).toList();
        var result = new java.util.ArrayList<Field>();
        for (var f : arranged) {
            result.add(f);
            if(ModuleColors.color(type,f.key()))result.addAll(ModuleColors.fields(f.key(),ModuleColors.preset(type,(int)f.initial())));
            if (List.of("warningSound", "chargeSound", "fallSound", "quakeSound").contains(f.key()) || (type.equals("homing") || type.equals("energy_orb")) && List.of("fireSound", "impactSound", "blastSound").contains(f.key())) {
                result.add(n(f.key() + "Volume", 0, 4, 1)); result.add(n(f.key() + "Radius", 1, 256, 32));
            }
        }
        return List.copyOf(result);
    }

    private static List<Field> turnFields() {
        var fields = new java.util.ArrayList<>(List.of(
                c("turnMode", "turn_directional", "turn_random"), n("turnSpeed", 0, 720, 120),
                c("turnCollision", "off", "on"),
                c("turnWithGyro", "off", "on"),
                n("turnMinYaw", -180, 180, -90), n("turnMaxYaw", -180, 180, 90)));
        for (String direction : ModuleSignalTurn.DIRECTIONS) {
            fields.add(c(direction + "Source", "turn_internal", "turn_external"));
            fields.add(n(direction + "Channel", 0, 65535, 0));
        }
        return List.copyOf(fields);
    }

    private static List<Field> definitions(String type) { return switch (type) {
        case "propulsion" -> PhysicsModuleFields.propulsion();
        case "motion_damping" -> PhysicsModuleFields.damping();
        case VirtualModule.LIGHT_SOURCE -> List.of(defaultOn("displayAlways"), c("lightMode", "light_steady", "light_blink", "light_gradient"),
                n("lightBrightness", 0, 15, 12), n("lightRadius", 1, LightSourceState.MAX_RADIUS, 8),
                new Field("lightColor", 0, 7, 7, 1, List.of("strike_red", "strike_orange", "strike_blue",
                        "strike_purple", "strike_green", "strike_white", "strike_yellow", "light_warm_white")),
                t("lightBlinkPeriod", 2, LightSourceState.MAX_BLINK_TICKS, 20),
                new Field("lightLoop", 0, 1, 1, 1, List.of("off", "on")));
        case "distortion_trail" -> List.of(c("trailStyle", "trail_refraction", "trail_wingtip"),
                n("trailLength",.1,64,3),n("trailWidth",.1,64,1),n("trailHeight",.1,64,1),n("trailLineWidth",.01,1,.08),
                new Field(WINGTIP_TRAIL_COLOR, 0, 6, 5, 1,
                        List.of("strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow")),
                n("trailOffset",-64,64,0),n("trailOffsetX",-64,64,0),n("trailOffsetY",-64,64,0),n("trailOffsetZ",-64,64,0),
                n("trailThreshold",0,100,.5),t("trailLife",1,60,10),
                t(WINGTIP_TRAIL_LIFE, 1, WingtipTrailPacket.MAX_LIFE_TICKS, 40),
                n("trailDistortion",0,1,.35),n("trailOpacity",0,1,.65),n("trailSpacing",.1,4,.35),n("trailRange",1,256,64));
        case "summoned_weapon" -> List.of(t("summonWindup",0,12000,0),c("projectile","item"),c("summonAttack","summon_select"),n("displaySize",.05,32,1),n("summonCount",1,32,1),c("summonFormation","homing_arc","homing_line","homing_star","homing_star_vertical","homing_circle","homing_circle_vertical","homing_backslash","homing_slash"),n("summonRadius",0,32,3),n("summonSpacing",0,32,2),n("summonFan",0,180,120),n("summonFormationRoll",-180,180,0),n("summonFormationYaw",-180,180,0),t("summonDeployGap",0,200,0),direction(),n("startDistance",0,64,2),n("displayX",-64,64,0),n("displayY",-64,64,0),n("displayZ",-64,64,0),c("summonPosition","summon_follow","summon_world"),c("summonAim","summon_fixed","summon_target"),target(2),n("targetRange",1,256,64),n("summonTurnSpeed",1,180,15),n("summonYaw",-180,180,0),n("summonPitch",-90,90,0),n("displayRotX",-180,180,0),n("displayRotY",-180,180,0),n("displayRotZ",-180,180,0),n("summonMuzzleX",-32,32,0),n("summonMuzzleY",-32,32,0),n("summonMuzzleZ",-32,32,0),t("summonDuration",1,12000,100),c("summonSpawnParticles","particles"),c("summonSpawnSound","library"),c("summonEndParticles","particles"),c("summonEndSound","library"));
        case "block_interaction" -> List.of(c("interactionSpace","interaction_world","interaction_structure"),c("interactionMode","interaction_once","interaction_repeat"),
                c(INTERACTION_USE_ITEM,"off","on"),c(INTERACTION_ITEM,"interaction_item_slot"),t("interactionInterval",1,1200,20),
                n("interactionSize",1,30,1),n("interactionSizeX",1,30,1),n("interactionSizeY",1,30,1),n("interactionSizeZ",1,30,1),
                n("startDistance",0,128,0),n("interactionOffsetX",-128,128,0),n("interactionOffsetY",-128,128,0),n("interactionOffsetZ",-128,128,0));
        case "health_bar" -> List.of(new Field("healthBarVisibility",0,1,1,1,List.of("health_bar_always","health_bar_on_damage")),t("healthBarHideDelay",2,12000,100),n("healthBarViewDistance",1,256,64),new Field("healthBarStyle",0,1,1,1,List.of("health_bar_rectangle","health_bar_capsule")),n("healthBarWidth",.25,16,1.6),n("healthBarHeight",.05,2,.1),n("startDistance",0,128,.75),new Field("healthBarName",0,1,1,1,List.of("off","on")),n("healthBarNameSize",.05,2,.2),n("healthBarNameGap",0,4,.08));
        case "item_display" -> List.of(c("displayItem","item"),n("displaySize",.05,32,1),n("displayX",-64,64,0),n("displayY",-64,64,0),n("displayZ",-64,64,0),n("displayRotX",-180,180,0),n("displayRotY",-180,180,0),n("displayRotZ",-180,180,0),c("displayAlways","off","on"));

        case "part_break" -> List.of(c("partBreakMode","part_follow_trigger","part_accumulated_damage"),c("partBreakShape","part_single_block","part_box"),c("watchedPart","part_mark"),n("partBreakThreshold",1,1000000,100),c(ModulePartBreak.RELEASE,"off","on"),c(ModulePartBreak.SOUND,"library"));
        case "damage_accumulation" -> List.of(c("accumScope","part_whole_body","part_marked_body"),c("watchedPart","part_mark"),c("accumMode","accum_cumulative","accum_timed"),t("accumWindow",1,12000,100),n("accumRequired",1,1000000,200),c("accumRepeat","accum_once","accum_loop"),n("accumThreshold",1,1000000,100),n("accumChannel",0,65535,0),n("accumPower",1,15,15),t("accumPulse",1,12000,20),c("accumInvert","off","on"),c("redstoneFrequency","frequency"),c("accumReset","accum_reset"));
        case "signal_logic" -> List.of(c("logicMatch","signal_all","signal_any","signal_xor","signal_nand","signal_nor","signal_xnor","signal_not"),c("signalRules","signal_rule_editor"),n("logicChannel",0,65535,0),n("logicPower",1,15,15),c("logicMode","signal_hold","signal_pulse"),t("logicPulse",1,12000,10));
        case "combat_event" -> List.of(c("signalRules","signal_rule_editor"));
        case "health_phase" -> List.of(c("healthPhaseRules","phase_rule_editor"));
        case "wireless_redstone" -> List.of(c("redstoneStrengthMode","redstone_fixed","redstone_follow","redstone_ramp"),n("redstonePower", 0, 15, 15),n("redstoneRampStart",0,15,0),n("redstoneRampEnd",0,15,15),t("redstoneRampTime",1,12000,60),
                t(REDSTONE_RAMP_RELEASE_TIME,0,12000,0), c("redstoneMode", "signal_hold", "signal_pulse"),
                t("redstonePulse", 1, 12000, 20), t("redstoneBufferTime",0,12000,0), c("redstoneInvert", "off", "on"), new Field("redstoneFaces", 0, 1, 1, 1, List.of("all_faces", "marked_face")), n("redstoneChannel",0,65535,0),
                c("redstoneFrequency", "frequency"));
        case "entity_hitbox" -> List.of(new Field("hitboxDamageMode",0,1,1,1,List.of("hitbox_entity_only","hitbox_hybrid")),c("hitboxProvokeMobs","off","on"),c("hitboxRetaliateAgainstWhitelisted","off","on"),c("hitboxSound","library"),n("hitboxWidth",.25,16,1),n("hitboxHeight",.25,16,1),n("hitboxDepth",.25,16,1),n("hitboxOffsetX",-16,16,0),n("hitboxOffsetY",-16,16,0),n("hitboxOffsetZ",-16,16,0));
        case "blueprint_spawn" -> List.of(c("blueprintEditor","blueprint_editor"),c("spawnArenaRole","spawn_independent","spawn_next_stage","spawn_arena_summon"),c("spawnPosition","spawn_fixed","spawn_follow"),c("spawnAnchor","spawn_base","spawn_center"),direction(),n("startDistance",0,128,0),n("spawnOffsetX",-128,128,0),n("spawnOffsetY",-128,128,0),n("spawnOffsetZ",-128,128,0),n("spawnYaw",-180,180,0),n("spawnPitch",-180,180,0),n("spawnRoll",-180,180,0),c("spawnEvent","spawn_signal","spawn_death"),new Field("spawnActivate",0,1,1,1,List.of("off","on")),t("spawnDelay",0,72000,20),t("spawnCooldown",1,72000,100),n("spawnLimit",1,64,1));
        case "move_set" -> List.of(c("moveSetEditor", "move_set_editor"),c("ignoreConditions","move_all_checks","move_no_checks","move_reactions"),c("facingSource","facing_self","facing_sensor"),c("facingSensor","select_sensor"));
        case "command" -> List.of(c("commandEditor", "command_editor"));
        case "message_display" -> List.of(c("messageEditor", "message_editor"), t("messageInterval", 1, 1200, 20),
                n("messageRadius", 1, 256, 64), c("messageGlobal", "off", "on"));
        case "signal_turn" -> turnFields();
        case "hit_counter" -> List.of(n("hitThreshold",1,10000,5),n("hitSource",0,HeartModules.LIMIT,0),t("hitGap",0,1200,0),n("hitChannel",0,65535,0),n("hitPower",1,15,15),t("hitPulse",1,12000,20),c("redstoneFrequency","frequency"));
        case VirtualModule.SENSOR_MINE -> impactVisualFields(List.of(c("releasePosition", "release_marked", "release_target_feet"),
                n("castTargetRange", 1, MAX_ATTACK_REACH, 32), c("mineSpread", "mine_point", "mine_line", "mine_rectangle", "mine_ring"),
                c("mineDistribution", "mine_uniform", "mine_random"), n("mineLength", 1, 32, 6), n(MINE_LINE_ANGLE, -180, 180, 0), n("mineWidth", 1, 32, 4),
                n("mineRingRadius", 1, 16, 3), c(MINE_RING_FILL, "mine_ring_edge", "mine_ring_inside"),
                n(MINE_DENSITY, 1, MineSpread.MAX_BATCH, 12), n("mineSpacing", 1, 16, 2), n("startDistance", 0, 32, 2),
                c(MINE_DEPLOY_MODE, "mine_deploy_direct", "mine_deploy_arc", "mine_deploy_effect"),
                t(MINE_DEPLOY_TIME, 1, 100, 12), c(MINE_RELEASE_SOUND, "library"),
                c(MINE_ARC_TRAIL_PARTICLES, "particles"), c(MINE_DEPLOY_PARTICLES, "particles"),
                t("mineLifetime", 20, 12000, 600), c(MINE_DETONATE_ON_EXPIRY, "off", "on"),
                t("mineArmDelay", 0, 1200, 20), c("mineArmSound", "library"),
                c(MINE_TRIGGER_SOUND, "library"), target(2), n("mineDetectRadius", .25, 16, 1.5),
                n("blastDamage", 0, 1000, 6), n("blastRadius", .5, 16, 3), n(MINE_KNOCKBACK, 0, 8, 0),
                n(MINE_VERTICAL_LAUNCH, 0, MAX_LAUNCH_HEIGHT, 0), c("blastBlocks", "off", "on"),
                c(MINE_BLAST_PATTERN, "mine_blast_center", "mine_blast_disk", "mine_blast_ring", "mine_blast_hemisphere"),
                n("sensorChannel", 0, 65535, 0), n("sensorPower", 1, 15, 15), t("minePulse", 1, 1200, 4),
                c("projectile", "item"), n("displaySize", .05, 4, .35), n("displayX", -4, 4, 0), n("displayY", -4, 4, 0),
                n("displayZ", -4, 4, 0), n("displayRotX", -180, 180, 0), n("displayRotY", -180, 180, 0), n("displayRotZ", -180, 180, 0)));
        case "surface_field" -> List.of(c("fieldRelease","field_impact"),target(2),c("fieldShape","field_circle","field_rectangle"),n("fieldRadius",.25,16,4),n("fieldLength",.25,32,8),n("fieldWidth",.25,32,2),n("fieldAngle",-180,180,0),c("fieldPlacement","field_centered","field_ahead"),t("fieldDuration",1,12000,160),n("damage",0,1000,3),t("hitInterval",1,12000,20),c("fieldBurn","off","on"),n("burn",0,30,3),c("particles","particles"),n("density",0,128,24),
                c("fieldBlast","off","on"),t("fieldBlastDelay",0,12000,20),n("blastDamage",0,1000,20),c("blastBlocks","off","on"),c("fieldBlastParticles","particles"),c("blastSound","library"));
        case "health_adjustment" -> List.of(n("healthAmount",-1000000,1000000,10),c("healthUnits","health_hp","health_percent"),c("healthMode","health_once","health_periodic"),t("healthInterval",1,12000,20),c("healthLethal","off","on"));
        case "visual_shockwave" -> List.of(c("filterEnabled","off","on"),new Field("filterColor",0,6,3,1,List.of("strike_red","strike_orange","strike_blue","strike_purple","strike_green","strike_white","strike_yellow")),n("filterStrength",0,1,.25),t("filterFadeIn",0,200,4),t("filterFadeOut",0,200,8),new Field("shockWaveEnabled",0,1,1,1,List.of("off","on")),c("shockPattern","shock_ring","shock_radial","visual_gather","visual_mechanical","visual_shield","visual_jet","visual_fissures","visual_echo","visual_symbols","visual_deployable_shield","visual_sprite","visual_heat","visual_flare","visual_vortex","off","visual_diamond","visual_barrier","visual_afterimage","visual_arc","visual_beam","visual_dome"),new Field("visualColor",0,6,2,1,List.of("strike_red","strike_orange","strike_blue","strike_purple","strike_green","strike_white","strike_yellow")),
                c("spriteTexture","sprite_dot","sprite_ring","sprite_star","sprite_bolt","sprite_custom"),
                n("spriteSize",.05,8,SpriteVisual.DEFAULT_SIZE),n("spriteHeight",.05,8,SpriteVisual.DEFAULT_SIZE),
                n("spriteId",0,0,0),c("spriteFacing","sprite_face","sprite_camera"),n("spriteOpacity",0,1,1),
                new Field("spriteBright",0,1,1,1,List.of("off","on")),
                n("spriteX",-8,8,0),n("spriteY",-8,8,0),n("spriteZ",-8,8,0),n("spriteRoll",-180,180,0),
                c("spriteAnimation","sprite_static","sprite_loop"),t("spritePeriod",1,200,3),
                defaultOn("shieldGlow"), c("shieldLayout","shield_grid","shield_round"),
                n("shieldWidth",1,64,4),n("shieldHeight",1,64,4),n("shieldCell",.1,4,.5),
                c("shieldExpansion","shield_radial","shield_horizontal","shield_vertical","shield_bottom"),
                n("heatWidth",.1,32,1.68),n("heatHeight",.1,32,2),n("heatDepth",.1,32,1.68),
                n("sphereRadius",.1,32,2),n("sphereArc",5,360,180),n("sphereCell",.1,4,.5),
                n("visualSize",.1,32,2),t("visualTime",1,1200,30),n("visualSpeed",.1,8,1),n("visualStart",0,128,.05),c("visualPlacement","visual_follow","visual_world"),c("visualTrailScope","trail_whole","trail_mark"),c("visualSymbol","symbol_exclamation","symbol_question","symbol_double_exclamation","symbol_question_exclamation","symbol_plus","symbol_ellipsis"),n("shockRadialStrength",0,1,.35),t("shockRadialTime",1,200,12),n("shockRadialClear",0,50,8),new Field("shockShakeEnabled",0,1,1,1,List.of("off","on")),new Field("shockZoomEnabled",0,1,1,1,List.of("off","on")),c("shockContact","off","on"),c("contactDirection","down","up","north","south","west","east"),n("contactDistance",.05,4,.25),t("contactCooldown",1,200,6),n("shockRadius",.5,128,18),c("shockReverse","off","on"),t("shockExpansion",1,200,9),n("shockWidth",.1,16,1.5),n("shockDistortion",0,1,.35),n("shockBlur",0,1,.25),n("shockShake",0,1,.15),n("shockShakeFrequency",.1,2,1),t("shockShakeTime",1,200,8),n("shockZoom",-100,30,4),t("shockZoomTime",1,200,10),n("shockRange",1,256,64),c("shockMode","shock_once","shock_repeat"),t("shockInterval",1,12000,40));
        case "hover_anchor" -> List.of(new Field("hoverX",0,1,1,1,List.of("off","on")),new Field("hoverY",0,1,1,1,List.of("off","on")),new Field("hoverZ",0,1,1,1,List.of("off","on")),c("hoverYaw","off","on"),c("hoverPitch","off","on"),c("hoverRoll","off","on"),c("hoverMode","hover_hard","hover_elastic"),n("hoverStrength",0,1000,20),n("hoverDamping",0,100,0),n("hoverOffset",0,16,2),n("hoverAngle",0,90,0));
        case "gyroscope" -> List.of(c("gyroCalibrate","gyro_record"),defaultOn("gyroPitch"),defaultOn("gyroRoll"),n("gyroTilt",0,180,20),n("gyroSpeed",.1,720,90),c("gyroReturn","gyro_level","gyro_limit"),new Field("gyroCollision",0,1,1,1,List.of("off","on")));
        case "auto_facing" -> List.of(c("facingSource","facing_self","facing_sensor","hear_point"),c("soundLink","select_sensor"),c("facingSensor","select_sensor"),ownerTarget(0),n("facingRange",1,256,64),n("facingSpeed",1,720,180),new Field("facingHorizontal",0,1,1,1,List.of("off","on")),c("facingVertical","off","on"),n("facingOffsetLeft",-64,64,0),n("facingOffsetUp",-64,64,0),c("facingCollision","off","on"),new Field("facingCreative",0,1,1,1,List.of("off","on")),c("lineOfSight","off","on"));
        case "slash" -> List.of(n("slashHorizontal",-180,180,0),n("slashVertical",-180,180,0),direction(),n("slashLength",.5,32,4),n("slashWidth",.1,8,.5),n("range",1,MAX_ATTACK_REACH,24),n("slashSpeed",1,80,16),n("slashCount",1,16,1),n("slashFan",0,180,60),n("slashRoll",-180,180,0),n("damage",0,1000,10),c("slashBlockable","off","on"),c("slashIgnite","off","on"),n("burn",0,30,3),target(2),t("interval",1,12000,40),c("slashVisual","slash_color","slash_particles"),new Field("slashColor",0,6,5,1,List.of("strike_red","strike_orange","strike_blue","strike_purple","strike_green","strike_white","strike_yellow")),c("particles","particles"),c("flightSound","library"),c("slashFlightSound","library"));
        case "sphere_blast" -> List.of(c("releasePosition","release_marked","release_target"),n("castTargetRange",1,256,32),n("sphereDistance",0,MAX_ATTACK_REACH,8),n("blastRadius",.5,16,4),target(2),n("damage",0,1000,20),t("chargeTime",0,1200,40),n("sphereChargeSpeed",.1,20,2),t("interval",1,12000,100),direction(),c("blastBlocks","off","on"),c("sphereChargeParticles","particles"),c("sphereBlastParticles","particles"),c("chargeSound","library"),c("blastSound","library"));
        case "linear_movement" -> List.of(c("linearMode","move_teleport","move_travel"),c("moveAim","move_fixed","facing_self","move_world","hear_point","facing_sensor"),c("facingSensor","select_sensor"),c("soundLink","select_sensor"),ownerTarget(0),n("moveTargetRange",1,256,64),n("moveStopDistance",0,128,2),c("moveTargetVertical","off","on"),new Field("facingCreative",0,1,1,1,List.of("off","on")),n("moveDistance",.1,128,8),n("moveHorizontal",-180,180,0),n("moveVertical",-180,180,0),direction(),t("chargeTime",0,1200,20),n("travelSpeed",.1,40,4),c("scaleTravelSpeed","off","on"),c("moveGravity","off","on"),c("moveStep","off","on"),n("moveStepHeight",.1,2,1),t("moveStepCooldown",4,200,6),c("moveObstruction","on","off"),c("moveForce","off","on"),t("interval",0,12000,100),
                c("moveChargeParticles","particles"),c("moveChargeSound","library"),n("moveChargeSoundVolume",0,4,1),n("moveChargeSoundRadius",1,256,32),
                c("moveDepartureParticles","particles"),c("moveDepartureSound","library"),n("moveDepartureSoundVolume",0,4,1),n("moveDepartureSoundRadius",1,256,32),
                c("moveArrivalParticles","particles"),c("moveArrivalSound","library"),n("moveArrivalSoundVolume",0,4,1),n("moveArrivalSoundRadius",1,256,32));
        case "sequence" -> List.of(c("sequenceSteps", "sequence_editor"), c("sequenceRepeat", "sequence_once", "sequence_repeat"),
                c("stopOnLow", "off", "on"), n(SEQUENCE_RESET_CHANNEL, 0, dev.sablelife.heart.HeartWireless.CHANNELS, 0));
        case "arena" -> arenaWithTitles(List.of(c(ARENA_SHAPE, "arena_circle", "arena_square"), n("arenaRadius", 4, 256, 48), n("warningRange", 4, 256, 64), t("countdown", 20, 1200, 100), new Field("arenaDeath", 0, 1, 1, 1, List.of("off", "on")), t("arenaPlayerDeathCountdown", 20, 1200, 100), c("arenaForceReturn", "off", "on"), c("arenaReturn", "off", "on"),c("arenaBuffEnabled","off","on"),c("arenaBuffGroups","arena_buff_editor"),c("arenaRespawnEnabled","off","on"),t("arenaRespawnDelay",100,72000,1200),c("arenaRespawnRecord","arena_respawn_record"),c("arenaRespawnClear","arena_respawn_clear"),c("arenaRespawnBattleTimer","off","on"),t("arenaRespawnBattleLimit",ARENA_BATTLE_MIN_TICKS,ARENA_BATTLE_MAX_TICKS,6000),n("arenaRespawnAnnouncement",0,ARENA_ANNOUNCEMENT_LENGTH,0),n("arenaDefeatAnnouncement",0,ARENA_ANNOUNCEMENT_LENGTH,0)));
        case "quake" -> List.of(c("quakeMode", "quake_line", "quake_ring", "quake_area"), c(QUAKE_REVERSE, "off", "on"), c("quakeOrigin", "marked", "quake_target_feet"),
                target(0), n("quakeDetectRange", 1, MAX_ATTACK_REACH, 32), n("quakeRange", 1, MAX_ATTACK_REACH, 16), n("quakeWidth", .5, 16, 3), n("quakeSpeed", .1, 4, .6),
                t("warningTime", 1, 1200, 30), n("damage", 0, 1000, 6), n("quakeLaunch", 0, MAX_LAUNCH_HEIGHT, 3), n("quakePush", 0, 3, .5), n("quakeRise", 0, 4, .8),
                c("quakeGrounded", "on", "off"), n("quakeReach", .25, 8, 2), n("quakeWaves", 1, 8, 1), t("quakeGap", 1, 200, 12), t("interval", 1, 12000, 60),
                direction(), c("quakeColor", "strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow"),
                c("warningSound", "library"), c("quakeSound", "library"), c("particles", "particles"));
        case "ground_strike" -> impactVisualFields(List.of(n("strikeItemSize",.1,32,.5),c("strikeItemMode","strike_item_camera","strike_item_fixed"),n("strikeItemX",-180,180,0),n("strikeItemY",-180,180,0),n("strikeItemZ",-180,180,0),n("strikeStart", 0, 128, 0), n("strikeRays", 4, 32, 8), n("strikeRandomCount", 1, 128, 16), c("projectile", "item"), n("projectileHitbox", .05, 2, .5), c("particles", "particles"), c("fallSound", "library"), c("impactSound", "library"), c("strikeMode", "strike_line", "strike_radial", "strike_target", "strike_random"), target(0),
                n("strikeRadius", .5, 16, 2), n("strikeRange", 1, MAX_ATTACK_REACH, 24), n("damage", 0, 1000, 20), t("interval", 5, 12000, 80),
                t("warningTime", 5, 200, 20), n("strikeSpeed", .1, 8, 1), n("strikeHeight", 2, 64, 12),
                c("strikeColor", "strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow"),
                direction(), n("strikeStep", 1, 16, 3), t("waveDelay", 1, 100, 4)));
        case "energy_orb" -> impactParticleFields(orbExplosion(List.of(
                c("orbAim","orb_target","shot_straight"), c("orbPreview", "preview"), orbColor("orbColor", 2), orbColor("orbShellColor", 5),
                orbColor("orbReturnColor", 4), c("orbCore","orb_sphere","orb_plasma","orb_dark","orb_crystal"),
                c("orbRender","orb_3d","orb_2d"),
                new Field("orbShell",0,5,1,1,List.of("orb_rings","off","orb_grid","orb_arcs","orb_vortex","orb_burst")),
                n("orbSpin",0,720,90),
                n("orbRingCount",1,6,2), n("orbRingWidth",.1,4,1), n("orbRingRadius",.8,1.5,1),
                n("orbArcCount",1,8,3), n("orbArcWidth",.1,4,1),
                n("orbVortexCount",1,12,3), n("orbVortexWidth",.1,4,1),
                n("orbBurstCount",1,48,22), n("orbBurstWidth",.1,4,1), n("orbBurstLength",1,4,2),
                n("orbGlow",0,1,0), c("orbRays","off","on"),
                n("orbSize",.25,16,2), n("startDistance",0,128,1),
                c("orbCharge","off","on"), t("chargeTime",1,1200,60), n("orbInitial",.1,16,.4),
                new Field("orbFollow",0,1,1,1,List.of("orb_world","orb_marker")), c("orbInterrupt","off","on"),
                n("orbBreakChannel",0,65535,0), c("chargeSound","library"),
                c("orbDeflect","off","on"), c("orbMeasure","orb_hits","orb_damage"),
                n("orbHits",1,1000,3), n("orbDamage",.1,100000,30), n("orbMargin",0,1,.15),
                c("orbResponse","orb_return","orb_aim","orb_disperse"), n("orbMultiplier",.1,5,1.5),
                n("orbDeflectChannel",0,65535,0), n("orbReturnChannel",0,65535,0),
                target(0), n("targetRange",1,MAX_ATTACK_REACH,48), c("lineOfSight","off","on"),
                n("orbTracking",0,1,0), n("speed",.05,4,.35), n("orbAccel",0,.25,0),
                n("range",1,256,64), t("orbLife",1,1200,600), n("damage",0,1000,8), t("interval",1,12000,100), c("orbRepeat","off","on"),
                PierceFields.ENABLED, PierceFields.COUNT, PierceFields.RETENTION,
                c("fireSound","library"), c("impactSound","library"), c("blastSound","library"),
                n("orbKnockback",0,4,1))),1);
        case "homing" -> explosive(List.of(c("projectile", "item"), n("projectileHitbox", .05, 2, .4), n("homingCount", 1, 32, 1),
                n("homingOffset", .5, 32, 3), n("homingHeight", -16, 32, 2), n("homingFan", 0, 180, 120), c("homingPlane", "homing_arc", "homing_line", "homing_star", "homing_star_vertical", "homing_circle", "homing_circle_vertical", "homing_backslash", "homing_slash"), n("homingRotation", -180, 180, 0), n("homingVerticalRotation", -180, 180, 0), direction(), t("homingDeploy", 0, 200, 20),
                t("chargeTime", 0, 1200, 40), target(0), n("targetRange", 1, MAX_ATTACK_REACH, 32), c("lineOfSight", "off", "on"),
                c("homingMode", "homing_direct", "homing_shulker"), n("homingTracking", .01, 1, .5), n("speed", .05, 2, .3), t("homingLife", 1, 1200, 200), c("homingIntercept","off","on"), n("damage", 0, 1000, 6), t("interval", 1, 12000, 80),
                c("particles", "particles"), c("chargeSound", "library"), c("fireSound", "library"), c("impactSound", "library"), c("blastSound", "library")), false);
        case "laser" -> List.of(c("laserAim", "fixed", "laser_auto"), n("laserTracking", .1, 1, 1), n("laserFollow", .01, 1, .1), target(0),
                n("beamLength", 1, MAX_ATTACK_REACH, 32), c("laserBreakBlocks","off","on"),c("laserBreakMode","laser_clear_line","laser_cut_forward"),n("laserBreakSpeed",.1,128,16), n("damage", .1, 1000, 6), c(LASER_BLOCKABLE,"off","on"), t("chargeTime", 0, 1200, 40),
                n("beamHits", 1, 100, 5), t("hitInterval", 1, 200, 10), t("interval", 1, 12000, 60),
                n("beamWidth", .1, 4, .5), n("sweepAngle", -180, 180, 0), n("sweepSpeed", 0, 720, 0), n("verticalSweepAngle", -180, 180, 0), n("verticalSweepSpeed", 0, 720, 0), n("laserParticleSpacing", .25, 32, 4), direction(), c("laserVisualStyle","laser_continuous","laser_legacy"), c("beamColor", "strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow"),
                c("particles", "particles"), c("chargeSound", "library"), c("fireSound", "library"));
        case "armor" -> List.of(c(ArmorWeakPoint.SCOPE, "armor_part", "armor_whole_body", "armor_weak_point_face"),
                new Field(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, ArmorWeakPoint.BLOCK, ArmorWeakPoint.BLOCK, 1,
                        List.of("armor_face_single", "armor_face_rectangle", "armor_face_block")),
                n(ArmorWeakPoint.RADIUS,0,1,0),n(ArmorWeakPoint.OFFSET_U,-.5,.5,0),n(ArmorWeakPoint.OFFSET_V,-.5,.5,0),
                c("armorProjectileOnly","off","on"),c("armorRules","armor_rule_editor"));
        case VirtualModule.ENTITY_PASS_THROUGH -> List.of(c(VirtualModule.PASS_THROUGH_WHOLE_BODY, "off", "on"));
        case "melee" -> List.of(n("meleeLength",0,128,0), n("meleeWidth",0,128,0), n("meleeHeight",0,128,0), n("meleeHorizontal", -180, 180, 0), n("meleeVertical", -90, 90, 0), n("meleeHitLimit", 0, 1024, 0), c(MELEE_DISABLE_SHIELD,"off","on"), c(MELEE_SHIELD_BREAK_SOUND,"library"), c("meleeBreakBlocks","off","on"), c("meleeProtected","edit_protected"), c("meleeDebris","off","on"), c("meleeDrops","off","on"), n("damage", .1, 1000, 6), n("knockback", 0, 100, 1), new Field(MELEE_VANILLA_KNOCKBACK, 0, 1, 1, 1, List.of("off", "on")), n("burn", 0, 30, 0), t("interval", 1, 12000, 20));
        case "flame" -> List.of(n("range", 1, MAX_ATTACK_REACH, 6), n("damage", 1, 1000, 2), new Field("flameDirectHit", 0, 1, 1, 1, List.of("off", "on")), n("burn", 0, 30, 3), t("interval", 1, 100, 10), c("flameShape", "flame_cone", "flame_fan"), n("flameFanAngle", 5, 180, 60), n("width", .25, 4, .75), direction(), c("fireSound", "library"), n("flameSpeed", .1, 4, .8), c("particles","particles"));
        case "arrow" -> explosive(List.of(c("projectile", "item"), n("projectileRotationX",-180,180,0), n("projectileRotationY",-180,180,0), n("projectileRotationZ",-180,180,0),c("arrowFaceCamera","off","on"), n("projectileSize", .1, 8, 1), n("arrowHitbox", .05, 2, .25), t("arrowResidue", 0, 12000, 200), c("fireSound", "library"), c("arrowLandSound", "library"), n("damage", 1, 1000, 5), PierceFields.ENABLED, PierceFields.COUNT, PierceFields.RETENTION, t("interval", 2, 200, 20), n("speed", .5, 5, 2), n("arrows", 1, 9, 1), n("endRadius", 0, 8, 1), direction()), false);
        case "gun" -> explosive(List.of(c("projectile", "item"), n("projectileRotationX",-180,180,0), n("projectileRotationY",-180,180,0), n("projectileRotationZ",-180,180,0), n("damage", 1, 1000, 5), PierceFields.ENABLED, PierceFields.COUNT, PierceFields.RETENTION, t("interval", 1, 200, 10), n("speed", .5, 8, 4), n("arrows", 1, 9, 1), n("endRadius", 0, 8, 0), direction(), n("range", 1, 256, 64), c("fireSound", "library"), n("bulletHitbox", .05, 2, .2)), false);
        case "mortar" -> impactVisualFields(explosive(List.of(c("projectile", "item"), n("projectileRotationX",-180,180,0), n("projectileRotationY",-180,180,0), n("projectileRotationZ",-180,180,0), n("projectileHitbox", .05, 2, .15), n("damage", 0, 1000, 5), t("interval", 5, 1200, 60), n("speed", .5, 4, 2), n("launchAngle", 45, 85, 65), direction(), c("fireSound", "library"),
                c("aimMode", "fixed", "target_position"), target(0), n("targetRange", 1, MAX_ATTACK_REACH, 64), c("lineOfSight", "off", "on"),
                c("mortarWarningColor", "strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow")), true));
        case "grab" -> List.of(c("grabTarget","players","mobs","grab_players_mobs"),n("grabRadius",.25,8,1.5),t("grabWarning",0,1200,5),t("grabDuration",1,1200,60),n("startDistance",0,16,1.5),n("grabOffsetX",-16,16,0),n("grabOffsetY",-16,16,0),t("interval",1,12000,100),c("particles","particles"),c("warningSound","library"),c("grabSound","library"));
        case "freeze" -> List.of(c("freezeTarget","players","mobs","grab_players_mobs"),c("releasePosition","release_marked","release_target"),n("castTargetRange",1,256,32),direction(),n("startDistance",0,128,0),c("fieldShape","field_circle","field_rectangle"),n("freezeRadius",.5,32,8),n("fieldLength",.5,64,8),n("fieldWidth",.5,64,4),n("freezeHeight",.5,64,16),n("fieldAngle",-180,180,0),c("fieldPlacement","freeze_centered","freeze_ahead"),t("freezeWarning",0,1200,30),t("freezeDuration",1,1200,40),t("interval",1,12000,100),c("particles","particles"),c("warningSound","library"),c("freezeSound","library"));
        case "pull" -> List.of(c("pullShape","pull_sphere","pull_directional"),c("pullMotion","pull_ordinary","pull_stable"),direction(),n("shotHorizontal",-180,180,0),n("shotVertical",-90,90,0),n("pullLength",.5,MAX_ATTACK_REACH,16),n("pullStartRadius",.25,32,1),n("pullEndRadius",.25,32,8),c("releasePosition","release_marked","release_target"),n("castTargetRange",1,256,32),target(0), n("pullRadius", 1, 32, 8), t("pullWarning", 5, 200, 30),
                t("pullDuration", 1, 200, 40), t("interval", 1, 12000, 60), n("pullStrength", .01, 1, .12), n("pullSpeed", .05, 2, .5),
                n("pullStop", .25, 4, .8),
                new Field("pullWarningColor", 0, 7, 1, 1, List.of("strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow", "pull_cyan")),
                new Field("pullCenterColor", 0, 7, 4, 1, List.of("strike_red", "strike_orange", "strike_blue", "strike_purple", "strike_green", "strike_white", "strike_yellow", "pull_cyan")), c("lineOfSight", "on", "off"), c("warningSound", "library"), c("pullSound", "library"), c("particles", "particles"));
        case "pulse" -> List.of(c("releasePosition","release_marked","release_target"),n("castTargetRange",1,256,32),c("pulseStart", "periodic", "target_present"), target(2),
                n("radius", 1, 16, 5), n("damage", 1, 1000, 6), n("knockback", 0, 100, 1), t("interval", 5, 200, 40), c("pulseVisual","pulse_fixed","pulse_outward"), t("pulseExpandTime",1,200,10), c("pulseCenterParticles","particles"), c("pulseWaveParticles","particles"), c("sound", "library"));
        case "particles" -> List.of(c("particlePattern", "particle_area", "particle_point", "particle_line", "particle_ring", "particle_sphere",
                        "particle_cone", "particle_fan", "particle_arc", "particle_helix", "particle_vortex", "particle_disc", "particle_hemisphere"),n("particleExpandLength",0,128,0),n("particleExpandWidth",0,128,0),n("particleExpandHeight",0,128,0),
                n("startDistance", 0, 128, 0), direction(), n("particleRadius", .05, 32, 3), n("particleRingHeight",0,128,0), n("particleLength", .1, 128, 8),
                c("particleDistribution", "particle_random", "particle_even"), c("particleFill", "particle_inside", "particle_surface"),
                c("particleLineMode", "particle_line_place", "particle_line_spray"), c("particlePropagation", "particle_default", "particle_outward", "particle_inward"), n("particleSpeed", .01, 4, .25), c("particles", "particles"), t("interval", 1, 200, 2), n("density", 1, 128, 4), c("trail", "off", "on"), c("motionOnly", "off", "on"), n("drift", 0, .5, 0));
        case "sensor" -> List.of(n("radius", 1, 256, 12), ownerTarget(0),
                c(SENSOR_TYPE, "sensor_core", "sensor_any_type", "sensor_players", "sensor_constructs", "sensor_mobs", "sensor_legacy_type"),
                sensorPriorityField(), t(CoreRelations.RANDOM_TICKS, 1, CoreRelations.MAX_RANDOM_TICKS, CoreRelations.DEFAULT_RANDOM_TICKS),
                c("priorityOnly", "off", "on"), c("lineOfSight", "on", "off"), c("shape", "ring", "front"), n("innerRadius", 0, 31, 0), n("frontWidth", .5, 16, 3), direction(),
                c(SENSOR_OUTPUT_MODE, "sensor_fixed", "sensor_distance"), n(SENSOR_DISTANCE_MIN, 0, 256, 0), n(SENSOR_DISTANCE_MAX, 0, 256, 0),
                n("sensorChannel",0,65535,0), n("sensorPower",1,15,15), c("sensorInvert","off","on"), c("redstoneFrequency","frequency"));
        case "sound" -> List.of(c("approach", "library"), c("hurt", "library"), n("radius", 1, 64, 16), n("volume", 0, 4, 1), n("pitch", .5, 2, 1), t("cooldown", 2, 1200, 20),
                c("ambient", "library"), t("ambientMin", 20, 12000, 100), t("ambientMax", 20, 12000, 200));
        case "trigger_sound" -> List.of(c("triggerSound", "library"), c("soundMode", "signal_once", "signal_repeat"),
                n("volume", 0, 4, 1), n("pitch", .5, 2, 1), t("cooldown", 0, 12000, 20), t("interval", 1, 12000, 60), c("contactMode", "off", "on"), c("contactSound", "library"),
                c("contactDirection", "down", "up", "north", "south", "west", "east"), n("contactDistance", .05, 4, .25), t("contactCooldown", 1, 200, 6));
        case "bgm" -> List.of(c("bgm", "library"), c("bgmStart", "after_hit", "on_approach"), n("bgmRadius", 1, 256, 64), t("bgmFade", 0, 400, 60), n("bgmVolume", 0, 1, 1));
        case "navigation" -> List.of(c("facingSource","facing_self","facing_sensor","facing_world","hear_point"),c("soundLink","select_sensor"),c("facingSensor","select_sensor"),ownerTarget(0), c("priorityOnly", "off", "on"), n("radius", 1, 256, 32), n("innerRadius", 0, 31, 0), c("lineOfSight", "on", "off"),
                defaultOn("horizontalTracking"), defaultOn("verticalTracking"), c("targetLock", "locked", "nearest"), n("deadZone", 0, 45, 3), n("pitchDeadZone", 0, 45, 3),
                c("navigationFront", "marked", "north", "south", "west", "east"), c("navigationInvert", "off", "on"), n("navigationLeftChannel",0,65535,0), n("navigationRightChannel",0,65535,0), n("navigationUpChannel",0,65535,0), n("navigationDownChannel",0,65535,0), n("navigationForwardChannel",0,65535,0), n("navigationBackwardChannel",0,65535,0));
        case "loot" -> List.of(c("weighted", "chance", "weighted"), n("rolls", 1, 27, 1));
        default -> List.of();
    }; }
    public static final List<Field> HURT_FIELDS = List.of(c("hurtMode", "hurt_once", "hurt_timed", "hurt_stay"), t("hurtCooldown", 0, 12000, 0), t("hurtDuration", 1, 12000, 100));
    private static final java.util.Map<String,java.util.Map<String,Field>> LOOKUP=new java.util.concurrent.ConcurrentHashMap<>();
    private static final Field LEGACY_HOVER_ROTATION = c("hoverRotation", "off", "on");
    public static Field find(String type,String key){
        if (type.equals("hover_anchor") && key.equals("hoverRotation")) return LEGACY_HOVER_ROTATION;
        if (type.equals("armor") && key.equals("armorWholeBody")) return LEGACY_ARMOR_WHOLE_BODY;
        if(!type.equals("loot"))for(var f:HURT_FIELDS)if(f.key().equals(key))return f;
        if (DatapackModules.isDatapackType(type)) {
            for (var field : forType(type)) if (field.key().equals(key)) return field;
            return null;
        }
        if(!VirtualModule.supportsType(type))return null;
        return LOOKUP.computeIfAbsent(type,t->{var fields=new java.util.LinkedHashMap<String,Field>();for(var f:forType(t))fields.putIfAbsent(f.key(),f);return java.util.Map.copyOf(fields);}).get(key);
    }
}
