package dev.sablelife.module;

import dev.sablelife.api.moveset.MoveSetConditionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.world.entity.LivingEntity;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.ryanhcode.sable.Sable;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.*;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.jetbrains.annotations.Nullable;

/** Move set owns these rules. Legacy setting keys remain stable for existing move saves. */
public final class MoveRules {
    static final String OBSTACLE = "dispatchObstacle", INTERRUPT = "dispatchInterrupt";
    static final String DAMAGE = "dispatchDamage", DAMAGE_THRESHOLD = "dispatchDamageThreshold", DAMAGE_WINDOW = "dispatchDamageWindow";
    static final String DAMAGE_SCOPE = "dispatchDamageScope", CHANNEL = "dispatchSignalChannel", CHANNEL_MODE = "dispatchSignalMode";
    static final String RESULT = "dispatchResult", MOTION = "dispatchMotion", MOTION_THRESHOLD = "dispatchMotionThreshold";
    static final String STAGE_LIMIT = "dispatchStageLimit", TARGET_GATE = "dispatchTargetGate";
    public static final String ADDON_CONDITION = "addon_condition";
    private static final int MAX_ADDON_CONDITIONS = 16;
    public static final String DAMAGE_MARK = "DamageMark", GROUND_MARK = "GroundMark";
    private static final Set<String> TARGET_CONDITIONS = Set.of("target", "dispatchNear", "dispatchFar",
            "dispatchCone", "dispatchFront", "lineOfSight", SightMemory.FIELD, "inheritMoveTarget");
    private static final Set<String> OBSTACLE_FIELDS = Set.of(OBSTACLE, "dispatchObstacleDistance",
            "dispatchObstacleWidth", "dispatchObstacleHeight", INTERRUPT);
    private static final Set<String> DAMAGE_FIELDS = Set.of(DAMAGE, DAMAGE_THRESHOLD, DAMAGE_WINDOW, DAMAGE_SCOPE,
            "damage_mark", "damage_preview", "damage_clear");
    private static final Set<String> GROUND_ACTIONS = Set.of("ground_mark", "ground_preview", "ground_clear");
    private static final Set<String> EXTRA_FIELDS = Set.of(CHANNEL, CHANNEL_MODE, RESULT, MOTION, MOTION_THRESHOLD,
            STAGE_LIMIT, TARGET_GATE, ADDON_CONDITION);
    // The old Off (0) and On (1) retain their original meanings.
    private static final int DEFAULT = 0, REQUIRED = 1, IGNORE = 2, ABSENT = 3;
    private boolean legacyReactionInterrupt;
    private final UUID id;
    private String name="";
    private boolean enabled=true;
    private final CompoundTag settings=new CompoundTag();
    private List<ResourceLocation> addonConditions = List.of();
    private MoveObstacle.Mark obstacleMark;
    private ModuleAnchor damageMark, groundMark;
    public MoveRules(){this(UUID.randomUUID());}
    private MoveRules(UUID id){this.id=id;for(var f:ModuleFields.moveRules())settings.putDouble(f.key(),f.initial());settings.putDouble("target",2);}
    public UUID id(){return id;}
    public String name(){return name;}
    public boolean enabled(){return enabled;}
    public MoveObstacle.Mark obstacleMark() { return obstacleMark; }
    void obstacleMark(MoveObstacle.Mark mark) { obstacleMark = mark; }
    public ModuleAnchor damageMark() { return damageMark; }
    void damageMark(ModuleAnchor mark) { damageMark = mark; }
    public ModuleAnchor groundMark() { return groundMark; }
    void groundMark(ModuleAnchor mark) { groundMark = mark; }
    public boolean obstacleEnabled() { return value(OBSTACLE) == 1; }
    public boolean damageEnabled() { return value(DAMAGE) == 1; }
    int damageWindow() { return (int) value(DAMAGE_WINDOW); }
    double damageThreshold() { return value(DAMAGE_THRESHOLD); }
    boolean watchesDamagePart() { return damageEnabled() && value(DAMAGE_SCOPE) == 1; }
    int signalChannel() { return (int) value(CHANNEL) - 1; }
    int signalMode() { return (int) value(CHANNEL_MODE); }
    int outcome() { return (int) value(RESULT); }
    int motion() { return (int) value(MOTION); }
    int stageLimit() { return (int) value(STAGE_LIMIT); }
    private int targetMode() { return (int) value(TARGET_GATE); }
    public boolean requiresTarget() { return requiresTarget(false); }
    public boolean requiresTarget(boolean controlCore) {
        return switch (targetMode()) {
            case DEFAULT -> !reactionEnabled(controlCore, controlCore);
            case IGNORE, ABSENT -> false;
            default -> true;
        };
    }
    boolean requiresAbsence() { return targetMode() == ABSENT; }
    boolean targetFieldLocked(String key, boolean controlCore) {
        if (!targetCondition(key)) return false;
        return requiresAbsence() ? key.equals("inheritMoveTarget") : !requiresTarget(controlCore);
    }
    boolean canInterrupt(boolean skipTarget) { return canInterrupt(skipTarget, false); }
    boolean canInterrupt(boolean skipTarget, boolean controlCore) {
        return reactionEnabled(skipTarget || controlCore, controlCore) || !skipTarget
                && (targetMode() == REQUIRED || requiresAbsence());
    }
    boolean reactionEnabled() { return reactionEnabled(false, false); }
    private boolean reactionEnabled(boolean ignorePhase, boolean controlCore) {
        return obstacleEnabled() || (!controlCore && damageEnabled()) || signalChannel() >= 0 || outcome() != 0 || motion() != 0
                || (!ignorePhase && stageLimit() > 0) || hasAddonConditions();
    }
    boolean hasAddonConditions() { return !addonConditions.isEmpty(); }
    public List<ResourceLocation> addonConditions() { return addonConditions; }
    public boolean addonConditionEnabled(ResourceLocation id) { return addonConditions.contains(id); }
    public boolean canEnableAddonCondition() { return addonConditions.size() < MAX_ADDON_CONDITIONS; }

    boolean setAddonCondition(ResourceLocation id, boolean enabled) {
        if (enabled == addonConditionEnabled(id)) return true;
        if (enabled && !canEnableAddonCondition()) return false;
        var updated = new ArrayList<>(addonConditions);
        if (enabled) updated.add(id);
        else updated.remove(id);
        addonConditions = List.copyOf(updated);
        return true;
    }

    static @Nullable ResourceLocation parseAddonCondition(String value) {
        if (value.length() > MoveSetConditionRegistry.MAX_ID_LENGTH) return null;
        var id = ResourceLocation.tryParse(value);
        return id != null && id.toString().equals(value) ? id : null;
    }
    static boolean targetCondition(String key) { return TARGET_CONDITIONS.contains(key); }
    public static boolean obstacleField(String key) { return OBSTACLE_FIELDS.contains(key); }
    public static boolean damageField(String key) { return DAMAGE_FIELDS.contains(key); }
    static boolean groundAction(String key) { return GROUND_ACTIONS.contains(key); }
    static boolean extraField(String key) { return EXTRA_FIELDS.contains(key) || groundAction(key); }
    MoveObstacle.Region obstacleRegion() {
        return obstacleEnabled() && obstacleMark != null ? new MoveObstacle.Region(obstacleMark,
                value("dispatchObstacleDistance"), value("dispatchObstacleWidth"), value("dispatchObstacleHeight")) : null;
    }
    public double value(String key) {
        if (legacyReactionInterrupt && key.equals(INTERRUPT) && !reactionEnabled()) return 0;
        return key.equals("enabled") ? (enabled ? 1 : 0) : settings.getDouble(key);
    }
    public boolean edit(String key,double value,String text){
        if(!Double.isFinite(value))return false;
        if(key.equals("name")){if(text.codePointCount(0,text.length())>40||text.codePoints().anyMatch(Character::isISOControl))return false;name=text.trim();return true;}
        if(key.equals("enabled")){enabled=value!=0;return true;}
        var field=ModuleFields.moveRules().stream().filter(f->f.key().equals(key)).findFirst().orElse(null);if(field==null)return false;
        if ((obstacleField(key) || damageField(key) || extraField(key))
                && (value < field.min() || value > field.max()
                || (field.choice() || key.equals(CHANNEL) || key.equals(STAGE_LIMIT)) && value != Math.rint(value))) return false;
        if (key.equals(TARGET_GATE) || key.equals(INTERRUPT)) legacyReactionInterrupt = false;
        double next=Math.clamp(value,field.min(),field.max());if(field.scale()==20||field.choice()||key.equals("dispatchWeight"))next=Math.round(next);settings.putDouble(key,next);return true;
    }
    public CompoundTag save(){
        var tag=new CompoundTag();tag.putInt("Version",1);tag.putString("Type","move_rules");tag.putUUID("Id",id);tag.putString("Name",name);tag.putBoolean("Enabled",enabled);tag.put("Settings",settings.copy());
        if (value(INTERRUPT) == 1 && targetMode() == REQUIRED && !legacyReactionInterrupt)
            tag.putBoolean("TargetInterrupt", true);
        if (obstacleMark != null) tag.put("ObstacleMark", obstacleMark.save());
        if (damageMark != null) tag.put(DAMAGE_MARK, damageMark.save());
        if (groundMark != null) tag.put(GROUND_MARK, groundMark.save());
        if (hasAddonConditions()) {
            var list = new ListTag();
            addonConditions.forEach(id -> list.add(StringTag.valueOf(id.toString())));
            tag.put("AddonConditions", list);
        }
        return tag;
    }
    public static MoveRules load(CompoundTag tag){
        var rules=new MoveRules(tag.hasUUID("Id")?tag.getUUID("Id"):UUID.randomUUID());
        rules.edit("name",0,tag.getString("Name"));rules.enabled=tag.getBoolean("Enabled");
        var saved=tag.getCompound("Settings");
        rules.settings.putDouble("inheritMoveTarget", 0);
        for(var f:ModuleFields.moveRules())if(saved.contains(f.key()))rules.edit(f.key(),saved.getDouble(f.key()),"");
        if (tag.contains("ObstacleMark")) rules.obstacleMark = MoveObstacle.Mark.load(tag.getCompound("ObstacleMark"));
        if (tag.contains(DAMAGE_MARK)) rules.damageMark = ModuleAnchor.load(tag.getCompound(DAMAGE_MARK));
        if (tag.contains(GROUND_MARK)) rules.groundMark = ModuleAnchor.load(tag.getCompound(GROUND_MARK));
        for (var entry : tag.getList("AddonConditions", Tag.TAG_STRING)) {
            var id = parseAddonCondition(entry.getAsString());
            if (id != null) rules.setAddonCondition(id, true);
            if (!rules.canEnableAddonCondition()) break;
        }
        // An old Priority move could retain a dormant interrupt after its last reaction was disabled.
        rules.legacyReactionInterrupt = rules.targetMode() == REQUIRED && rules.value(INTERRUPT) == 1
                && !tag.getBoolean("TargetInterrupt") && !rules.reactionEnabled();
        return rules;
    }
    SightMemory.Target firstTarget(HeartBlockEntity heart) { return select(heart, false); }
    public boolean targetPresent(HeartBlockEntity heart) { return firstTarget(heart) != null; }
    int memoryTicks() { return value("lineOfSight") == 1 ? (int) value(SightMemory.FIELD) : 0; }

    private record Search(ServerLevel level, Vec3 center, Vec3 forward, org.joml.Quaterniond orientation,
                          double nearSquared, double farSquared, double coneCosine) {}

    private Search search(HeartBlockEntity heart) {
        if (value("dispatchNear") > value("dispatchFar") || !withinHealthPhase(heart)) return null;
        var level = (ServerLevel) heart.getLevel();
        var center = SableBodyProbe.toWorld(level, heart.getBlockPos().getCenter());
        var body = Sable.HELPER.getContaining(level, heart.getBlockPos());
        var directions = new Direction[]{Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
        var local = Vec3.atLowerCornerOf(directions[(int) value("dispatchFront")].getNormal());
        var orientation = body == null ? new org.joml.Quaterniond() : new org.joml.Quaterniond(body.logicalPose().orientation());
        var forward = dev.sablelife.attack.ContactBox.rotate(orientation, local);
        return new Search(level, center, forward, orientation, Math.pow(value("dispatchNear"), 2),
                Math.pow(value("dispatchFar"), 2), Math.cos(Math.toRadians(value("dispatchCone") / 2)));
    }

    boolean withinHealthPhase(HeartBlockEntity heart) {
        return heart.isControlCore() || HealthPhase.contains(heart.health().current(), heart.health().maximum(),
                value("phaseLower"), value("phaseUpper"));
    }

    private boolean withinDispatch(Search search, Vec3 point) {
        var delta = point.subtract(search.center());
        double distance = delta.lengthSqr();
        return distance >= search.nearSquared() && distance <= search.farSquared()
                && (value("dispatchCone") == 360 || distance <= 1e-6
                    || search.forward().dot(delta) >= search.coneCosine() * Math.sqrt(distance));
    }

    private boolean sees(HeartBlockEntity heart, Search search, LivingEntity target) {
        return value("lineOfSight") != 1
                || ModuleTargets.sensed(search.level(), heart, search.center(), search.orientation(), target, java.util.Set.of());
    }

    private boolean eligible(LivingEntity target) {
        return target != null && !target.isRemoved() && ModuleTargets.matches(target, (int) value("target"));
    }

    SightMemory.Target activeTarget(HeartBlockEntity heart, UUID id) {
        var level = (ServerLevel) heart.getLevel();
        var entity = ModuleTargets.resolve(level, id, heart.creatureId());
        return eligible(entity)
                ? new SightMemory.Target(id, SableBodyProbe.toWorld(level, entity.getBoundingBox().getCenter()), true)
                : null;
    }

    SightMemory.Target observe(HeartBlockEntity heart, SightMemory.Target last) {
        var search = search(heart);
        if (search == null || last == null) return null;
        var entity = ModuleTargets.resolve(search.level(), last.id(), heart.creatureId());
        if (!eligible(entity)) return null;

        var point = SableBodyProbe.toWorld(search.level(), entity.getBoundingBox().getCenter());
        boolean withinCurrent = withinDispatch(search, point);
        boolean withinLast = withinDispatch(search, last.point());
        if (!withinCurrent && !withinLast) return null;
        if (SightMemory.canRecheck(search.center(), point) && sees(heart, search, entity)) return withinCurrent ? new SightMemory.Target(last.id(), point, true) : null;
        return withinLast ? new SightMemory.Target(last.id(), last.point(), false) : null;
    }

    /** Validate the source's observed position. Hidden targets supply only their saved position. */
    SightMemory.Target accept(HeartBlockEntity heart, SightMemory.Target source, boolean verifySight) {
        if (source == null || !source.visible() && value("lineOfSight") != 1) return null;
        var search = search(heart);
        if (search == null || !withinDispatch(search, source.point())) return null;
        var entity = ModuleTargets.resolve(search.level(), source.id(), heart.creatureId());
        return eligible(entity) && (!verifySight || !source.visible() || sees(heart, search, entity)) ? source : null;
    }

    SightMemory.Target select(HeartBlockEntity heart) {
        return select(heart, true);
    }

    private SightMemory.Target select(HeartBlockEntity heart, boolean chooseBest) {
        return select(heart, chooseBest, null);
    }

    SightMemory.Target select(HeartBlockEntity heart, boolean chooseBest, VirtualModule table) {
        var search = search(heart);
        if (search == null) return null;
        var bounds = new AABB(search.center(), search.center()).inflate(value("dispatchFar"));
        return select(heart, search, ModuleTargets.query(search.level(), heart.creatureId(), bounds), chooseBest,
                chooseBest && ModuleTargets.inherits(table) && heart.relations().targetDamagePriority(), table);
    }

    SightMemory.Target damageChallenger(HeartBlockEntity heart, UUID current) {
        if (!heart.relations().targetDamagePriority()) return null;
        var search = search(heart);
        if (search == null) return null;
        return select(heart, search, ModuleTargets.damageChallengers(search.level(), heart, current, null), true, true, null);
    }

    private SightMemory.Target select(HeartBlockEntity heart, Search search, Iterable<? extends LivingEntity> candidates,
                                      boolean chooseBest, boolean prioritizeDamage, VirtualModule table) {
        var order = ModuleTargets.order(heart, table);
        SightMemory.Target best = null;
        LivingEntity previous = null;
        double bestDistance = Double.POSITIVE_INFINITY;
        double bestDamage = 0;
        long now = prioritizeDamage ? search.level().getGameTime() : 0;
        for (var entity : candidates) {
            if (!eligible(entity)) continue;
            var point = SableBodyProbe.toWorld(search.level(), entity.getBoundingBox().getCenter());
            if (!withinDispatch(search, point)) continue;
            var id = entity.getUUID();
            int rank = previous == null ? 0 : order.compare(entity, previous);
            double distance = point.distanceToSqr(search.center());
            double damage = prioritizeDamage ? heart.targetDamageScore(id, now) : 0;
            if (best != null && (damage < bestDamage || damage == bestDamage && (rank > 0 || rank == 0
                    && (distance > bestDistance || distance == bestDistance && id.compareTo(best.id()) >= 0)))) continue;
            if (!sees(heart, search, entity)) continue;
            best = new SightMemory.Target(id, point, true);
            if (!chooseBest) return best;
            previous = entity;
            bestDistance = distance;
            bestDamage = damage;
        }
        return best;
    }
}
