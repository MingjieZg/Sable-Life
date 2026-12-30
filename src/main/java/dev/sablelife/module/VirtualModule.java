package dev.sablelife.module;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import java.util.UUID;
import java.util.List;
import java.util.ArrayList;

/** Persistent authoring settings shared by the dashboard and validated server runtime. */
public final class VirtualModule {
    public static final String DISPLAY_MODEL_OMITTED = "DisplayModelOmitted";
    public static final String ENTITY_PASS_THROUGH = "entity_pass_through";
    public static final String SENSOR_MINE = "sensor_mine";
    public static final String MOB_MODEL = "mob_model";
    public static final String STEP_ASSIST = "step_assist";
    public static final String ALTITUDE = "altitude_control";
    public static final String LIGHT_SOURCE = "light_source";
    public static final String PASS_THROUGH_WHOLE_BODY = "passThroughWholeBody";
    public static final String ARMOR_RECTANGLE_INVALIDATED = "ArmorRectangleInvalidated";
    public static final String ARMOR_RECTANGLE_DETACHED = "ArmorRectangleDetached";
    private static final String INTERACTION_DYE_TAG = "InteractionDyeSample";
    private static final String INTERACTION_BLOCK_TAG = "InteractionBlockSample";
    private static final String INTERACTION_USES_STOCK = "InteractionUsesStock";
    private static final String LEGACY_SEQUENCE_RESET_SOURCE = "resetSource";
    private static final String SEQUENCE_RESET_FOLLOWS_CHANNEL = "ResetFollowsChannel";
    public static final List<String> TYPES = List.of("move_set", "signal_logic", "combat_event", "health_phase", "hit_counter", "health_adjustment", "damage_accumulation", "sequence", "wireless_redstone", "command", "linear_movement", "auto_facing", "signal_turn", "gyroscope", "hover_anchor", "visual_shockwave", "distortion_trail", "sensor", "navigation", "arena", "armor", "melee", "flame", "arrow", "gun", "mortar", "homing", "laser", "sphere_blast", "slash", "ground_strike", "quake", "pull", "freeze", "grab", "pulse", "surface_field", "summoned_weapon", "particles", "health_bar", "item_display", "trigger_sound", "sound", "bgm", "loot", "blueprint_spawn", "entity_hitbox", "block_interaction", "part_break", "message_display", "propulsion", "motion_damping", "contact_sensor", "entity_pass_through", SENSOR_MINE, LIGHT_SOURCE, ALTITUDE, STEP_ASSIST, MOB_MODEL, "chat_sensor", "change_owner", "ender_dodge", "relative_follow", "target_state_sensor", "velocity_sensor", "sound_sensor", "energy_orb");
    /** Stable built-in capability order. The picker groups and sorts types for display. */
    public static final List<String> AVAILABLE_TYPES = List.of(
            "move_set", "signal_logic", "combat_event", "health_phase", "hit_counter", "damage_accumulation", "sequence", "wireless_redstone", "command", "sensor", "navigation",
            "melee", "flame", "arrow", "gun", "mortar", "homing", "laser", "sphere_blast", "slash", "ground_strike", "quake", "pull", "freeze", "grab", "pulse", "surface_field", "summoned_weapon",
            "arena", "armor", "health_adjustment", "linear_movement", "auto_facing", "signal_turn", "gyroscope", "hover_anchor", "visual_shockwave", "distortion_trail", "particles", "health_bar", "item_display", "trigger_sound", "sound", "bgm", "loot", "blueprint_spawn", "entity_hitbox", "block_interaction", "part_break", "message_display", "propulsion", "motion_damping", "contact_sensor", "entity_pass_through", "sensor_mine", "light_source", "altitude_control", "step_assist", "mob_model", "chat_sensor", "change_owner", "ender_dodge", "relative_follow", "target_state_sensor", "velocity_sensor", "sound_sensor", "energy_orb");
    public record Emitter(net.minecraft.world.phys.Vec3 position,net.minecraft.world.phys.Vec3 direction,org.joml.Quaterniond rotation,UUID audioOwner){}
    private Emitter emitter;
    public Emitter emitter(){return emitter;}
    public void emitter(Emitter value){emitter=value;}
    public UUID audioId(){return emitter==null?id:emitter.audioOwner();}
    public UUID summonAttackId(){return settings.hasUUID("SummonAttackId")?settings.getUUID("SummonAttackId"):null;}
    public void summonAttack(UUID value){if(value==null)settings.remove("SummonAttackId");else settings.putUUID("SummonAttackId",value);}
    private final java.util.Map<String,VirtualModule> movementParticles = new java.util.HashMap<>();
    public VirtualModule movementParticles(String stage) { return movementParticles.get(stage); }
    public static String particleStage(String key){if(key.equals(ModuleFields.MINE_DEPLOY_PARTICLES))return "MineDeploy";if(key.equals(ModuleFields.MINE_ARC_TRAIL_PARTICLES))return "MineTrail";if(key.equals("fieldBlastParticles"))return "Blast";if(key.startsWith("summon")&&key.endsWith("Particles"))return key.substring(6,key.length()-9);if(key.equals("impactParticles"))return "Impact";if(key.startsWith("pulse")&&key.endsWith("Particles"))return key.substring(5,key.length()-9);if(key.startsWith("move")&&key.endsWith("Particles"))return key.substring(4,key.length()-9);if(key.startsWith("sphere")&&key.endsWith("Particles"))return key.substring(6,key.length()-9);return null;}
    private SignalRules signalRules;
    public SignalRules signalRules(){if(signalRules==null)signalRules=new SignalRules(type);return signalRules;}
    private ChatRules chatRules;
    public ChatRules chatRules() {
        if (chatRules == null) chatRules = new ChatRules();
        return chatRules;
    }
    private boolean ownershipUsed;
    public boolean ownershipUsed() { return ownershipUsed; }
    public void markOwnershipUsed() { ownershipUsed=true; }

    private final HealthPhaseRules healthPhaseRules=new HealthPhaseRules();
    public HealthPhaseRules healthPhaseRules(){return healthPhaseRules;}
    private final ArmorRules armorRules=new ArmorRules();
    public ArmorRules armorRules(){return armorRules;}
    private MeleeBlockProtection meleeProtection;
    private boolean legacyMeleeProtection, legacyMeleeDrops;
    public MeleeBlockProtection meleeProtection(){if(meleeProtection==null)meleeProtection=new MeleeBlockProtection();return meleeProtection;}
    /** One-time copy for 445 modules that previously read the core's list. New modules start empty. */
    public MeleeBlockProtection meleeProtection(dev.sablelife.heart.HeartBlockEntity heart){
        if(legacyMeleeDrops){settings.putDouble("meleeDrops",heart.terrainSettings().drops()?1:0);legacyMeleeDrops=false;heart.setChanged();}
        if(legacyMeleeProtection){meleeProtection().load(heart.terrainSettings().save());legacyMeleeProtection=false;heart.setChanged();}
        return meleeProtection();
    }
    private final CommandProgram commands = new CommandProgram();
    public CommandProgram commands() { return commands; }
    private MessageProgram messages;
    public MessageProgram messages() {
        if (messages == null) messages = new MessageProgram();
        return messages;
    }
    private final MoveSet moveSet = new MoveSet();
    public MoveSet moveSet() { return moveSet; }
    private final List<PulseSequence.Step> sequence = new ArrayList<>();
    public List<PulseSequence.Step> sequence() { return List.copyOf(sequence); }
    public boolean editSequence(String key, int index, double value) {
        if (!type.equals("sequence") || !Double.isFinite(value)) return false;
        if (key.equals("add")) { if (sequence.size() >= PulseSequence.LIMIT) return false; sequence.add(new PulseSequence.Step(false, 1, 15, 20)); return true; }
        if (index < 0 || index >= sequence.size()) return false;
        var old = sequence.get(index);
        switch (key) {
            case "delete" -> sequence.remove(index);
            case "up", "down" -> { int next = index + (key.equals("up") ? -1 : 1); if (next < 0 || next >= sequence.size()) return false; java.util.Collections.swap(sequence, index, next); }
            case "mode" -> sequence.set(index, new PulseSequence.Step(value != 0, old.channel(), old.power(), old.ticks()));
            case "channel" -> sequence.set(index, new PulseSequence.Step(old.waiting(), Math.clamp((int) Math.round(value), 1, 65535), old.power(), old.ticks()));
            case "power" -> sequence.set(index, new PulseSequence.Step(old.waiting(), old.channel(), (int) Math.round(value), old.ticks()));
            case "time" -> sequence.set(index, new PulseSequence.Step(old.waiting(), old.channel(), old.power(), (int) Math.round(value * 20)));
            default -> { return false; }
        }
        return true;
    }
    private net.minecraft.world.phys.Vec3 gyroDown;
    public net.minecraft.world.phys.Vec3 gyroDown() { return gyroDown; }
    public boolean gyroDown(net.minecraft.world.phys.Vec3 value) {
        if (!type.equals("gyroscope")) return false;
        if (value == null) { gyroDown = null; return true; }
        double length = value.lengthSqr();
        if (!Double.isFinite(value.x) || !Double.isFinite(value.y) || !Double.isFinite(value.z) || !Double.isFinite(length) || length < 1e-10) return false;
        gyroDown = value.normalize(); return true;
    }
    private net.minecraft.world.phys.Vec3 arenaCenter;
    private String arenaDimension = "";
    public net.minecraft.world.phys.Vec3 arenaCenter() { return arenaCenter; }
    public String arenaDimension() { return arenaDimension; }
    public boolean supportsFixedPoint() {
        return type.equals("arena") || type.equals("blueprint_spawn") || type.equals("linear_movement") || type.equals("navigation");
    }
    public void arenaCenter(net.minecraft.world.phys.Vec3 point, String dimension) {
        if (!supportsFixedPoint() || !Double.isFinite(point.x) || !Double.isFinite(point.y) || !Double.isFinite(point.z)
                || Math.abs(point.x) > 30000000 || Math.abs(point.z) > 30000000 || Math.abs(point.y) > 30000000
                || net.minecraft.resources.ResourceLocation.tryParse(dimension) == null) return;
        arenaCenter = point; arenaDimension = dimension;
        if (type.equals("arena") || type.equals("blueprint_spawn")) invalidated = detached = false;
    }
    private final UUID id;
    private final String type;
    private String name = "";
    private String group="";
    int folderPosition=Integer.MAX_VALUE;
    public String group(){return group;}
    public boolean group(String value){if(!ModuleFolders.valid(value))return false;if(!group.equals(value.trim()))folderPosition=Integer.MAX_VALUE;group=value.trim();return true;}
    private boolean enabled = true;
    private boolean invalidated;
    private boolean detached;
    private ModuleAnchor watchedPart;
    public static final String POWER_INPUT = "PowerInput";
    // A present but empty list means the chosen input was lost. Never power from a fallback in that case.
    private boolean customPower;
    private ModuleAnchor powerInput;
    public boolean customPower() { return customPower; }
    public ModuleAnchor powerInput() { return powerInput; }
    void powerInput(ModuleAnchor mark) { customPower = true; powerInput = mark; }
    void resetPowerInput() { customPower = false; powerInput = null; }

    public ModuleAnchor watchedPart() { return watchedPart; }
    public void watchedPart(ModuleAnchor anchor) { watchedPart = anchor; }
    public boolean listensToPart() {
        return type.equals("part_break") && value("partBreakMode") == 1
                || type.equals("damage_accumulation") && value("accumScope") == 1;
    }
    private UUID rewardOwner;
    public UUID rewardOwner() { return rewardOwner; }
    public void rewardOwner(UUID owner) { rewardOwner = owner; }
    private final CompoundTag settings = new CompoundTag();
    private TargetSequence targetSequence = TargetSequence.NONE;
    public TargetSequence targetSequence() { return targetSequence; }

    private void targetSequence(TargetSequence next) {
        targetSequence = next;
        settings.putString(TargetSequence.KEY, next.encode());
    }
    private CompoundTag redBlue = new CompoundTag();
    public net.minecraft.world.item.ItemStack redBlue(boolean blue, net.minecraft.core.HolderLookup.Provider registries) { return net.minecraft.world.item.ItemStack.parseOptional(registries,redBlue.getCompound(blue ? "Blue" : "Red")); }
    public void redBlue(boolean blue, net.minecraft.world.item.ItemStack sample, net.minecraft.core.HolderLookup.Provider registries) {
        if(!List.of("wireless_redstone","damage_accumulation","sensor","hit_counter").contains(type)) return;
        String key=blue ? "Blue" : "Red";
        if(sample.isEmpty()) redBlue.remove(key); else redBlue.put(key,sample.copyWithCount(1).save(registries));
    }
    public boolean hasRedBlue() { return !redBlue.isEmpty(); }
    private CompoundTag lootSamples = new CompoundTag();
    public boolean coreModule() {
        var addon = ModuleTypes.find(type);
        if (addon != null) return addon.markMode() == dev.sablelife.api.module.ModuleDefinition.MarkMode.NONE;
        if (type.equals("ender_dodge")) return value("dodgeMarked")==0;
        if (type.equals(STEP_ASSIST) || type.equals("target_state_sensor") || type.equals("sound_sensor")) return true;
        if (type.equals(ENTITY_PASS_THROUGH)) return value(PASS_THROUGH_WHOLE_BODY) == 1;
        return SignalRules.supported(type)||type.equals("surface_field")||type.equals("armor")&&value("armorWholeBody")==1||List.of("chat_sensor","change_owner","bgm", "health_phase", "hit_counter", "health_adjustment", "damage_accumulation", "sequence", "move_set", "command", "message_display").contains(type);
    }
    public boolean area() {
        var addon = ModuleTypes.find(type);
        if (addon != null) return addon.markMode() == dev.sablelife.api.module.ModuleDefinition.MarkMode.AREA;
        return type.equals("melee") || type.equals("particles") && value("particlePattern") == 0
                || type.equals("part_break") && value("partBreakShape") == 1 || ArmorWeakPoint.rectangle(this);
    }
    private final List<String> particles = new ArrayList<>();
    public List<String> particles() { return List.copyOf(particles); }
    private final java.util.Map<String, ModuleParticles.Entry> particleProperties = new java.util.HashMap<>();
    public List<ModuleParticles.Entry> particleEntries() { return particles.stream().map(this::particleEntry).toList(); }
    public ModuleParticles.Entry particleEntry(String id) { return particleProperties.getOrDefault(id, new ModuleParticles.Entry(id, 0, 1F)); }
    public static boolean supportsParticles(String type){return List.of("ender_dodge","grab","freeze","surface_field","particles","flame","quake","ground_strike","pull","laser","slash","arrow","gun","mortar","homing").contains(type);}
    public boolean editParticle(String operation, String particle) { return editParticle(operation, particle, 0); }
    public boolean editParticle(String operation, String particle, double value) {
        if (!supportsParticles(type) || !ModuleParticles.valid(particle)) return false;
        if (!Double.isFinite(value)) return false;
        if (operation.equals("remove")) { particleProperties.remove(particle); return particles.remove(particle); }
        if(particles.contains(particle)&&operation.equals("color")){
            if(!ModuleParticles.colorable(particle)||value!=Math.rint(value)||value< -1||value>0xFFFFFF)return false;
            var old=particleEntry(particle);particleProperties.put(particle,new ModuleParticles.Entry(particle,old.ticks(),old.size(),(int)value));return true;
        }
        if (particles.contains(particle) && (operation.equals("duration") || operation.equals("size"))) {
            var old = particleEntry(particle);
            particleProperties.put(particle, new ModuleParticles.Entry(particle,
                    operation.equals("duration") ? (int) Math.round((value <= 0 ? 0 : Math.clamp(value, .05, 60)) * 20) : old.ticks(),
                    operation.equals("size") ? (float) Math.clamp(value, .1, 4) : old.size(),old.color())); return true;
        }
        if (!operation.equals("add") || particles.contains(particle) || particles.size() >= ModuleParticles.LIMIT) return false;
        particles.add(particle); return true;
    }
    private final ArenaBuffs arenaBuffs=new ArenaBuffs();
    public ArenaBuffs arenaBuffs(){return arenaBuffs;}
    private final List<ModuleEffects.Entry> effects = new ArrayList<>();
    public List<ModuleEffects.Entry> effects() { return List.copyOf(effects); }
    public boolean editEffect(String operation, String id, double value) {
        if (!known() || !ModuleEffects.TYPES.contains(type) || !ModuleEffects.valid(id) || !Double.isFinite(value)) return false;
        int index = -1;
        for (int i = 0; i < effects.size(); i++) if (effects.get(i).id().equals(id)) { index = i; break; }
        if (operation.equals("add")) {
            if (index >= 0 || effects.size() >= ModuleEffects.LIMIT) return false;
            effects.add(new ModuleEffects.Entry(id, 60, 1));
        } else {
            if (index < 0) return false;
            var old = effects.get(index);
            switch (operation) {
                case "remove" -> effects.remove(index);
                case "duration" -> effects.set(index, new ModuleEffects.Entry(id, Math.clamp((int) Math.round(value * 20), 0, 1200), old.level()));
                case "level" -> effects.set(index, new ModuleEffects.Entry(id, old.ticks(), Math.clamp((int) Math.round(value), 1, 5)));
                default -> { return false; }
            }
        }
        importData.remove("LegacyEffect"); return true;
    }
    private CompoundTag projectileItem = new CompoundTag();
    private ModuleItemDisplay.Model displayModel;
    private net.minecraft.core.HolderLookup.Provider displayModelRegistries;

    ModuleItemDisplay.Model displayModel(net.minecraft.core.HolderLookup.Provider registries) {
        if (displayModel == null || displayModel.item != projectileItem || displayModelRegistries != registries) {
            displayModel = new ModuleItemDisplay.Model(projectileItem);
            displayModelRegistries = registries;
        }
        return displayModel;
    }
    boolean omitDisplayModelInEditor(net.minecraft.core.HolderLookup.Provider registries) {
        return unknown == null && (type.equals("item_display") || type.equals(SENSOR_MINE))
                && !projectileItem.isEmpty() && displayModel(registries).bytes() < 0;
    }

    /** Restore saved components verbatim, including items supplied by optional mods. */
    public void restoreBlueprintDisplayItem(CompoundTag item) {
        if ((type.equals("item_display") || type.equals(SENSOR_MINE)) && unknown == null && projectileItem.isEmpty()) {
            projectileItem = item.copy();
        }
    }
    public net.minecraft.world.item.ItemStack projectileItem(net.minecraft.core.HolderLookup.Provider registries) { return net.minecraft.world.item.ItemStack.parseOptional(registries, projectileItem); }
    public void projectileItem(net.minecraft.world.item.ItemStack sample, net.minecraft.core.HolderLookup.Provider registries) { projectileItem = sample.isEmpty() ? new CompoundTag() : (CompoundTag) sample.copyWithCount(1).save(registries); }
    // Sample identity is portable. The real inventory and stack components stay on the core.
    private int interactionDyeSample;
    private ResourceLocation interactionBlockSample;
    private boolean interactionUsesStock;

    public boolean interactionUsesStock() { return interactionUsesStock; }

    public boolean interactionUsesStock(boolean useStock) {
        if (!type.equals("block_interaction") || !known() || interactionUsesStock == useStock) return false;
        interactionUsesStock = useStock;
        return true;
    }

    public ItemStack interactionSample() {
        if (interactionBlockSample != null) {
            var item = BuiltInRegistries.ITEM.getOptional(interactionBlockSample).orElse(null);
            if (!(item instanceof BlockItem)) return ItemStack.EMPTY;
            var stack = new ItemStack(item);
            return InteractionStock.supportedItem(stack) ? stack : ItemStack.EMPTY;
        }
        return interactionDyeSample == 0 ? ItemStack.EMPTY
                : new ItemStack(DyeItem.byColor(DyeColor.byId(interactionDyeSample - 1)));
    }

    public boolean interactionSampleUnavailable() {
        return interactionBlockSample != null && interactionSample().isEmpty();
    }

    public boolean interactionSample(ItemStack sample) {
        if (!type.equals("block_interaction") || !known()) return false;
        if (!sample.isEmpty() && !InteractionStock.supportedItem(sample)) return false;
        if (sample.getItem() instanceof BlockItem block) {
            var key = BuiltInRegistries.ITEM.getKey(block);
            if (key == null || BuiltInRegistries.ITEM.get(key) != block) return false;
            interactionBlockSample = key;
            interactionDyeSample = 0;
        } else {
            interactionBlockSample = null;
            interactionDyeSample = sample.getItem() instanceof DyeItem dye ? dye.getDyeColor().getId() + 1 : 0;
        }
        return true;
    }

    private CompoundTag importData = new CompoundTag();
    private ModuleAnchor source;
    public ModuleAnchor source() { return source; }
    public void source(ModuleAnchor anchor) { source = anchor; }
    public CompoundTag importData() { return importData.copy(); }
    public void imported(ModuleAnchor anchor, CompoundTag data) { source = anchor; importData = data.copy(); }
    private int trigger, channel;
    private final List<ModuleAnchor> particlePointAnchors = new ArrayList<>();
    private final java.util.Map<UUID, String> stepNames = new java.util.HashMap<>();
    public String stepName(UUID body) { return stepNames.getOrDefault(body, ""); }
    void stepName(UUID body, String name) {
        if (name.isBlank()) stepNames.remove(body);
        else stepNames.put(body, name.strip());
    }
    private final List<ModuleAnchor> anchors = new ArrayList<>();
    private final List<ModuleAnchor> armorRectangleAnchors = new ArrayList<>();
    private boolean armorRectangleInvalidated, armorRectangleDetached;
    private long invalidRedstoneFaces;
    private CompoundTag unknown;
    public VirtualModule(String type) {
        this(UUID.randomUUID(), TargetHealthSensor.canonical(type));
        // The loading constructor keeps historical defaults for saved modules missing these fields.
        switch (type) {
            case "energy_orb", "quake", "ground_strike", "homing", "laser", "mortar", "pull",
                    "sensor", "navigation", "auto_facing", "linear_movement", MOB_MODEL, ALTITUDE ->
                    settings.putDouble("target", ModuleTargets.CHOICES.indexOf("all"));
            case "grab" -> settings.putDouble("grabTarget", 2);
            case "freeze" -> settings.putDouble("freezeTarget", 2);
            case "sound_sensor" -> settings.putDouble(SoundCategories.KEY, SoundCategories.MOTION|SoundCategories.DRINK|SoundCategories.ATTACK);
            case "flame" -> settings.putDouble("surfaceSpread", 1);
            case LIGHT_SOURCE -> settings.putDouble("lightBrightness", 15);
            default -> {}
        }
        String searchField = switch (type) {
            case "sensor", "navigation" -> "radius";
            case "homing", "energy_orb" -> "targetRange";
            case "quake" -> "quakeDetectRange";
            case "freeze", "pull", "pulse", "sphere_blast", SENSOR_MINE -> "castTargetRange";
            default -> null;
        };
        if (searchField != null) settings.putDouble(searchField, 64);
        if (!DatapackModules.isDatapackType(type)) for (var field : ModuleFields.forType(type)) {
            if (!field.choices().equals(List.of("library"))) continue;
            if (settings.contains(field.key() + "Radius"))
                settings.putDouble(field.key() + "Radius", dev.sablelife.sound.SoundTimeline.DEFAULT_RADIUS);
            else wideDefaultAudio = true;
        }
        if (type.equals("visual_shockwave")) edit("visualColorRgb", 1, "102,204,255");
        if (type.equals("energy_orb")) {
            settings.putDouble("blastStyle",1);
            edit("orbColorRgb", 1, "255,191,56");
            edit("orbShellColorRgb", 1, "255,230,155");
            settings.putDouble("orbGlow", 0.4);
            settings.putDouble("orbRays", 1);
        }
        if (type.equals("part_break")) settings.putString(ModulePartBreak.SOUND, "minecraft:entity.zombie.break_wooden_door");
        if (type.equals(SENSOR_MINE)) {
            // Apply new authoring defaults here so missing fields in saved mines keep their legacy behavior.
            settings.putDouble("mineDetectRadius", .75);
            settings.putDouble(ModuleFields.MINE_DEPLOY_MODE, 1);
            settings.putString(ModuleFields.MINE_RELEASE_SOUND, "minecraft:block.dispenser.fail");
            var triggerSound = ModuleFields.MINE_TRIGGER_SOUND;
            settings.putString(triggerSound, "minecraft:block.stone_pressure_plate.click_on");
            var triggerMix = soundTimeline(triggerSound);
            triggerMix.edit("add", null, 0, "minecraft:entity.generic.explode");
            soundTimeline(triggerSound, triggerMix);
            settings.putDouble("displaySize", .70);
        }
    }
    private VirtualModule(UUID id, String type) {
        if(type.equals("health_phase"))healthPhaseRules.add();
        this.id = id; this.type = type;
        if(SignalRules.supported(type))signalRules().add();
        for(var f:ModuleFields.HURT_FIELDS) settings.putDouble(f.key(),f.initial());
        if (!DatapackModules.isDatapackType(type)) ModuleFields.forType(type).forEach(f -> {
            if (ArenaBattleTitle.isTemplate(f.key())) return;
            if (f.key().equals("modelMob")) { settings.putString(f.key(), "minecraft:villager"); return; }
            if (f.key().equals("spriteId") || ChatRules.textField(f.key()) || ModelAppearance.text(f.key()) || ModuleFields.arenaAnnouncement(f.key()) || f.choices().equals(List.of("library"))) settings.putString(f.key(), "");
            else settings.putDouble(f.key(), f.initial());
        });
        if(type.equals("energy_orb")||type.equals("mortar")||type.equals("ground_strike")){var child=new VirtualModule("particles");child.editParticle("add","minecraft:explosion");movementParticles.put("Impact",child);}
        if (type.equals(SENSOR_MINE)) {
            movementParticles.put("MineDeploy", new VirtualModule("particles"));
            movementParticles.put("MineTrail", new VirtualModule("particles"));
            var impact = new VirtualModule("particles");
            impact.editParticle("add", "minecraft:poof");
            movementParticles.put("Impact", impact);
        }
        if(type.equals("summoned_weapon")){
            projectileItem.putString("id","minecraft:dispenser");projectileItem.putInt("count",1);
            for(String stage:List.of("Spawn","End")){var child=new VirtualModule("particles");if(stage.equals("Spawn"))child.editParticle("add","sablelife:random_starburst");movementParticles.put(stage,child);}
            settings.putString("summonSpawnSound","minecraft:entity.firework_rocket.launch");
        }
        if(type.equals("surface_field")){
            particles.add("minecraft:effect");
            var blast = new VirtualModule("particles");
            blast.editParticle("add", "minecraft:explosion_emitter");
            movementParticles.put("Blast", blast);
            settings.putString("blastSound", "minecraft:entity.generic.explode");
        }
        if(type.equals("flame"))particles.add("minecraft:flame");
        if (type.equals("linear_movement")) {
            trigger=2;
            for(String stage:List.of("Charge","Departure","Arrival")){var selection=new VirtualModule("particles");selection.editParticle("add",stage.equals("Charge")?"minecraft:portal":stage.equals("Departure")?"minecraft:poof":"minecraft:portal");movementParticles.put(stage,selection);}
            settings.putString("moveChargeSound","minecraft:block.respawn_anchor.charge");settings.putString("moveDepartureSound","minecraft:entity.enderman.teleport");settings.putString("moveArrivalSound","minecraft:entity.enderman.teleport");
        }
        if(type.equals("sphere_blast")){
            for(String stage:List.of("Charge","Blast")){var selection=new VirtualModule("particles");if(stage.equals("Charge")){selection.editParticle("add","minecraft:small_flame");selection.editParticle("add","minecraft:firework");}else selection.editParticle("add","minecraft:explosion");movementParticles.put(stage,selection);}
            settings.putString("chargeSound","minecraft:entity.warden.sonic_charge");settings.putString("blastSound","minecraft:entity.generic.explode");
        }
        if(type.equals("slash"))settings.putString("flightSound","minecraft:entity.player.attack.sweep");
        if (type.equals("ender_dodge")) {
            editParticle("add", "minecraft:portal");
            settings.putString("dodgeAudio", DODGE_SOUND);
        }
        if(type.equals("grab")){editParticle("add","minecraft:crit");editParticle("duration","minecraft:crit",.6);}
        if(type.equals("freeze")){editParticle("add","minecraft:snowflake");editParticle("duration","minecraft:snowflake",.6);editParticle("size","minecraft:snowflake",.75);}
        if (type.equals("pulse")) {settings.putString("sound", "minecraft:entity.warden.sonic_boom");for(var stage:List.of("Center","Wave")){var child=new VirtualModule("particles");child.editParticle("add",stage.equals("Center")?"minecraft:sonic_boom":"minecraft:electric_spark");movementParticles.put(stage,child);}}
        if (type.equals("flame")) settings.putString("fireSound", "minecraft:item.firecharge.use");
        if (type.equals("arrow")) { settings.putString("fireSound", "minecraft:entity.arrow.shoot"); settings.putString("arrowLandSound", "minecraft:entity.arrow.hit"); }
        if (type.equals("laser")) settings.putString("fireSound", "minecraft:entity.warden.sonic_boom");
        if (type.equals("laser")) settings.putString("chargeSound", "minecraft:entity.warden.sonic_charge");
        if (type.equals("gun")) settings.putString("fireSound", "minecraft:entity.firework_rocket.blast");
        if (type.equals("energy_orb")) {
            settings.putString("chargeSound", "minecraft:entity.beacon.activate");
            settings.putString("fireSound", "minecraft:entity.blaze.shoot");
            settings.putString("impactSound", "minecraft:entity.shulker_bullet.hit");
            settings.putString("blastSound", "minecraft:entity.generic.explode");
        }
        if (type.equals("homing")) { settings.putString("chargeSound", "minecraft:entity.firework_rocket.launch"); settings.putString("fireSound", "minecraft:entity.firework_rocket.shoot"); settings.putString("impactSound", "minecraft:entity.shulker_bullet.hit"); settings.putString("blastSound", "minecraft:entity.generic.explode"); }
        if (type.equals("mortar")) settings.putString("fireSound", "minecraft:entity.generic.explode");
        if (type.equals("bgm")) settings.putString("bgm", "");
        if(type.equals("pull")){settings.putString("warningSound","minecraft:block.beacon.activate");settings.putString("pullSound","minecraft:block.beacon.ambient");}
        if (type.equals("ground_strike")) settings.putString("impactSound", "minecraft:entity.generic.explode");
        if (type.equals("quake")) settings.putString("quakeSound", "minecraft:entity.generic.explode");
        // An existing live channel must not claim a new module before the author configures it.
        if (type.equals("change_owner")) { trigger = 2; channel = -1; }
        if (type.equals("wireless_redstone")) trigger = 2;
        if (type.equals("trigger_sound")) { trigger = 1; }
        if (type.equals("sound")) {
            settings.putString("approach", "minecraft:entity.ender_dragon.growl"); settings.putString("hurt", "minecraft:entity.iron_golem.hurt");
            settings.putString("ambient", ""); settings.putString("contactSound", "");
            settings.putString("bgm", "");
        }
    }
    public UUID id() { return id; }
    public String type() { return type; }
    public String name() { return name; }
    public boolean enabled() { return enabled; }
    public boolean invalidated() { return ArmorWeakPoint.rectangle(this) ? armorRectangleInvalidated : invalidated; }
    public boolean detached() { return ArmorWeakPoint.rectangle(this) ? armorRectangleDetached : detached; }
    public void detach() {
        if (ArmorWeakPoint.rectangle(this)) armorRectangleDetached = true;
        else detached = true;
    }
    public void invalidate() {
        if (ArmorWeakPoint.rectangle(this)) armorRectangleInvalidated = true;
        else invalidated = true;
    }
    public boolean invalidateArmorAnchor(String group) {
        if (!type.equals("armor")) return false;
        if (group.equals(ArmorWeakPoint.RECTANGLE_ANCHORS)) {
            if (armorRectangleInvalidated) return false;
            armorRectangleInvalidated = true;
        } else if (group.equals("Anchors")) {
            if (invalidated) return false;
            invalidated = true;
        } else return false;
        return true;
    }
    public static boolean supportsType(String type) {
        return TYPES.contains(TargetHealthSensor.canonical(type)) || ModuleTypes.find(type) != null;
    }
    public boolean known() { return unknown == null && supportsType(type); }
    private boolean commandApprovalRequired;
    public boolean commandApprovalRequired() { return AuthoringLimits.requiresOperator(type) && commandApprovalRequired; }
    public void approveCommands() { commandApprovalRequired = false; }
    public record StoredAnchor(String group, int index, ModuleAnchor anchor) {}
    /** Both particle mark sets are persistent, even when only one set is currently selected. */
    public List<StoredAnchor> storedAnchors() {
        var result = new ArrayList<StoredAnchor>();
        if (source != null) result.add(new StoredAnchor("ImportSource", 0, source));
        if (powerInput != null) result.add(new StoredAnchor(POWER_INPUT, 0, powerInput));
        if (watchedPart != null) result.add(new StoredAnchor("WatchedPart", 0, watchedPart));
        for (int i = 0; i < anchors.size(); i++) result.add(new StoredAnchor("Anchors", i, anchors.get(i)));
        if (type.equals("particles")) for (int i = 0; i < particlePointAnchors.size(); i++)
            result.add(new StoredAnchor("ParticlePointAnchors", i, particlePointAnchors.get(i)));
        if (type.equals("armor")) for (int i = 0; i < armorRectangleAnchors.size(); i++)
            result.add(new StoredAnchor(ArmorWeakPoint.RECTANGLE_ANCHORS, i, armorRectangleAnchors.get(i)));
        return List.copyOf(result);
    }
    public boolean replaceStoredAnchor(String group, int index, ModuleAnchor anchor) {
        if (group.equals(POWER_INPUT) && index == 0 && powerInput != null) { powerInput(anchor); return true; }
        if (group.equals("WatchedPart")) { if (watchedPart == null) return false; watchedPart = anchor; return true; }
        if (group.equals("ImportSource")) { if (source == null) return false; source = anchor; return true; }
        var values = switch (group) {
            case "Anchors" -> anchors;
            case "ParticlePointAnchors" -> type.equals("particles") ? particlePointAnchors : null;
            case ArmorWeakPoint.RECTANGLE_ANCHORS -> type.equals("armor") ? armorRectangleAnchors : null;
            default -> null;
        };
        if (values == null || index < 0 || index >= values.size()) return false;
        if (type.equals("gyroscope") && !values.get(index).bodyId().equals(anchor.bodyId())) gyroDown = null;
        if (type.equals(STEP_ASSIST)) {
            var old = values.get(index).bodyId();
            if (!old.equals(anchor.bodyId())) {
                if (values.stream().anyMatch(a -> a.bodyId().equals(anchor.bodyId()))) return false;
                stepName(anchor.bodyId(), stepName(old));
                stepNames.remove(old);
            }
        }
        values.set(index, anchor); return true;
    }
    private List<ModuleAnchor> activeAnchors() {
        if (ArmorWeakPoint.rectangle(this)) return armorRectangleAnchors;
        return type.equals("particles") && !area() ? particlePointAnchors : anchors;
    }
    public List<ModuleAnchor> anchors() { return List.copyOf(activeAnchors()); }
    public void clearMarks() { anchors(List.of()); arenaCenter=null; arenaDimension=""; }
    public void clearFixedPoint(){
        if (!supportsFixedPoint()) return;
        arenaCenter = null; arenaDimension = "";
        if (type.equals("arena") || type.equals("blueprint_spawn")) invalidated = detached = false;
    }
    public void anchors(List<ModuleAnchor> values) {
        if (type.equals("gyroscope") && !anchors().equals(values)) gyroDown = null;
        var active = activeAnchors();
        active.clear();
        if (type.equals(STEP_ASSIST)) {
            var seen = new java.util.HashSet<UUID>();
            for (var anchor : values) {
                if (active.size() == StepParts.LIMIT) break;
                if (seen.add(anchor.bodyId())) active.add(anchor);
            }
            stepNames.keySet().retainAll(seen);
        } else active.addAll(type.equals("wireless_redstone") && values.size() > ModuleRedstone.MAX_OUTPUT_FACES
                ? values.subList(0, ModuleRedstone.MAX_OUTPUT_FACES) : values);
        if (ArmorWeakPoint.rectangle(this)) armorRectangleInvalidated = armorRectangleDetached = false;
        else invalidated = detached = false;
        invalidRedstoneFaces = 0L;
    }
    public int redstoneFaceCount() { return type.equals("wireless_redstone") ? anchors.size() : 0; }
    ModuleAnchor redstoneFace(int index) { return anchors.get(index); }
    public boolean redstoneFaceInvalid(int index) { return invalidated || detached || (invalidRedstoneFaces & (1L << index)) != 0; }
    String redstoneFaceStatus(int index, dev.sablelife.heart.HeartBlockEntity heart) {
        if (detached) return "disconnected";
        return redstoneFaceInvalid(index) ? "destroyed" : redstoneFace(index).status(heart);
    }
    boolean invalidateRedstoneFace(int index) {
        if (redstoneFaceInvalid(index)) return false;
        invalidRedstoneFaces |= 1L << index;
        return true;
    }
    private void preserveInvalidRedstoneFaces() {
        if (invalidated || detached)
            invalidRedstoneFaces = anchors.size() == Long.SIZE ? -1L : (1L << anchors.size()) - 1;
        invalidated = detached = false;
    }
    boolean setRedstoneFace(int index, ModuleAnchor anchor) {
        if (!ModuleRedstone.validIndex(this, index, true)) return false;
        for (int i = 0; i < anchors.size(); i++) {
            if (i != index && anchors.get(i).equals(anchor) && !redstoneFaceInvalid(i)) return false;
        }
        preserveInvalidRedstoneFaces();
        if (index == anchors.size()) anchors.add(anchor);
        else anchors.set(index, anchor);
        invalidRedstoneFaces &= ~(1L << index);
        return true;
    }
    boolean removeRedstoneFace(int index) {
        if (!ModuleRedstone.validIndex(this, index, false)) return false;
        preserveInvalidRedstoneFaces();
        anchors.remove(index);
        long lower = (1L << index) - 1;
        invalidRedstoneFaces = (invalidRedstoneFaces & lower) | ((invalidRedstoneFaces >>> 1) & ~lower);
        return true;
    }
    public CompoundTag lootSamples() { return lootSamples.copy(); }
    public void lootSamples(CompoundTag tag) { lootSamples = tag.copy(); importData.putBoolean("TableMode", false); }
    void importSound(String key, String value) { settings.putString(key, value); }
    private static final String DODGE_SOUND = "minecraft:entity.enderman.teleport";

    // Older versions kept inactive editor contents behind Off (0) and Default (1).
    // Keep those selections separate from the active lists when importing them.
    private void loadDodgeEffects(CompoundTag saved) {
        int visual = saved.contains("dodgeParticles") ? saved.getInt("dodgeParticles") : 1;
        int sound = saved.contains("dodgeSound") ? saved.getInt("dodgeSound") : 1;
        var inactive = saved.getCompound("InactiveDodgeEffects").copy();
        if (visual != 2) {
            if (!particles.isEmpty()) {
                inactive.put("Particles", ModuleParticles.save(particles));
                inactive.put("ParticleProperties", ModuleParticles.saveEntries(particleEntries()));
            }
            particles.clear();
            particleProperties.clear();
            if (visual != 0) editParticle("add", "minecraft:portal");
        }
        if (sound != 2) {
            if (hasSoundTimeline("dodgeAudio") || !saved.getString("dodgeAudio").isEmpty())
                inactive.put("Audio", soundTimeline("dodgeAudio").save());
            soundTimelines.remove("dodgeAudio");
            settings.putString("dodgeAudio", sound == 0 ? "" : DODGE_SOUND);
        }
        if (!inactive.isEmpty()) settings.put("InactiveDodgeEffects", inactive);
    }

    private dev.sablelife.sound.ProjectileAudio projectileAudio;
    public dev.sablelife.sound.ProjectileAudio projectileAudio() {
        if (projectileAudio == null) projectileAudio = dev.sablelife.sound.ProjectileAudio.from(this);
        return projectileAudio;
    }
    // Built-in sounds without their own radius used 32 blocks before this change.
    private boolean wideDefaultAudio;
    private CompoundTag soundTimelines = new CompoundTag();
    public boolean hasSoundTimeline(String key) { return soundTimelines.contains(key); }
    public boolean soundKey(String key) { return ModuleFields.forType(type).stream().anyMatch(f -> f.key().equals(key) && f.choices().equals(List.of("library"))); }
    public dev.sablelife.sound.SoundTimeline soundTimeline(String key) {
        if (soundTimelines.contains(key)) return dev.sablelife.sound.SoundTimeline.load(soundTimelines.getCompound(key));
        double volume = 1, pitch = 1, radius = wideDefaultAudio ? dev.sablelife.sound.SoundTimeline.DEFAULT_RADIUS : 32;
        if (type.equals("sound") || type.equals("trigger_sound")) { volume=value("volume");pitch=value("pitch");radius=Math.max(16,16*volume); }
        else if (key.equals("bgm")) { volume=value("bgmVolume");radius=value("bgmRadius"); }
        else if (ModuleFields.find(type,key+"Volume")!=null) { volume=value(key+"Volume");radius=value(key+"Radius"); }
        return dev.sablelife.sound.SoundTimeline.legacy(key,text(key),volume,pitch,radius);
    }
    public void soundTimeline(String key, dev.sablelife.sound.SoundTimeline timeline) { if(soundKey(key)) { soundTimelines.put(key,timeline.save()); projectileAudio=null; } }
    public boolean hasSound(String key) { return soundTimeline(key).audible(); }
    /** A known preset has a known schema; do not retain unrelated hidden payload groups. */
    public void sanitizeImportedAuthoring() {
        var sounds=new CompoundTag();
        for(var field:ModuleFields.forType(type))if(field.choices().equals(List.of("library"))&&soundTimelines.contains(field.key()))
            sounds.put(field.key(),dev.sablelife.sound.SoundTimeline.load(soundTimelines.getCompound(field.key())).save());
        soundTimelines=sounds;
        projectileAudio=null;
        if(!List.of("arrow","gun","mortar","homing","ground_strike","item_display","summoned_weapon",SENSOR_MINE).contains(type))projectileItem=new CompoundTag();
        if(!List.of("wireless_redstone","damage_accumulation","sensor","hit_counter").contains(type))redBlue=new CompoundTag();
        else {var frequencies=new CompoundTag();for(var key:List.of("Red","Blue"))if(redBlue.contains(key))frequencies.put(key,redBlue.get(key).copy());redBlue=frequencies;}
        if(!type.equals("loot"))lootSamples=new CompoundTag();
        else {var samples=new CompoundTag();for(int i=0;i<27;i++)for(var prefix:List.of("Slot","Chance","Weight")){var key=prefix+i;if(lootSamples.contains(key))samples.put(key,lootSamples.get(key).copy());}lootSamples=samples;}
        impactField(null);summonAttack(null);facingSensor(null);soundLink(null);
        if(type.equals("velocity_sensor"))settings.putDouble("dispChannel",0);
        if(type.equals("contact_sensor") || type.equals("velocity_sensor") || type.equals("sound_sensor") || type.equals(SENSOR_MINE))settings.putDouble("sensorChannel",0);
        if(type.equals("hit_counter")){settings.putDouble("hitChannel",0);hitSource(null,0);}
        if (type.equals(MOB_MODEL)) settings.putDouble("pilotChannel",0);
        if (type.equals("target_state_sensor")) settings.putDouble("watchChannel",0);
        if (type.equals("ender_dodge")) settings.putDouble("dodgeChannel",0);
        if(type.equals("wireless_redstone"))settings.putDouble("redstoneChannel",0);
        if (ChatControl.supports(type)) {
            chatRules().unbind();
            chatRules().remap(java.util.Map.of());
            if (type.equals("change_owner")) {
                settings.putDouble("ownerSuccess",0);
                settings.putDouble("ownerFailure",0);
            }
        }
        arenaBuffs.unbind();armorRules.unbind();healthPhaseRules.unbind();
        if(SignalRules.supported(type)){signalRules().unbind();if(type.equals("signal_logic"))settings.putDouble("logicChannel",0);}
        movementParticles.values().forEach(VirtualModule::sanitizeImportedAuthoring);
    }
    public UUID impactFieldId(){return settings.hasUUID("ImpactFieldId")?settings.getUUID("ImpactFieldId"):null;}
    public void impactField(UUID id){if(id==null)settings.remove("ImpactFieldId");else settings.putUUID("ImpactFieldId",id);}
    public UUID hitSourceId(){return settings.hasUUID("HitSourceId")?settings.getUUID("HitSourceId"):null;}
    public void hitSource(UUID id,int index){if(id==null)settings.remove("HitSourceId");else settings.putUUID("HitSourceId",id);settings.putDouble("hitSource",index);}
    public boolean usesSound() {
        return switch(type) {
            case "auto_facing" -> value("facingSource")==2;
            case "navigation" -> value("facingSource")==3;
            case "linear_movement" -> value("moveAim")==3;
            default -> false;
        };
    }
    public UUID soundLinkId(){return settings.hasUUID("SoundLinkId") ? settings.getUUID("SoundLinkId") : null;}
    public void soundLink(UUID id){
        if(id==null)settings.remove("SoundLinkId");
        else settings.putUUID("SoundLinkId",id);
    }
    public UUID facingSensorId() { return settings.hasUUID("FacingSensorId") ? settings.getUUID("FacingSensorId") : null; }
    public void facingSensor(UUID id) {
        if (id == null) settings.remove("FacingSensorId");
        else settings.putUUID("FacingSensorId", id);
    }
    public boolean hasText(String key) { return settings.contains(key, Tag.TAG_STRING); }
    private java.util.Set<String> soundIds=java.util.Set.of();
    java.util.Set<String> soundIds(){return soundIds;}
    private java.util.Set<String> blockedSounds=java.util.Set.of();
    java.util.Set<String> blockedSounds(){return blockedSounds;}

    public String text(String key) { return settings.getString(key); }
    boolean sequenceResetFollowsMode() {
        return !settings.contains(LEGACY_SEQUENCE_RESET_SOURCE, Tag.TAG_ANY_NUMERIC);
    }
    boolean legacySequenceResetUsesInput() {
        return settings.getDouble(LEGACY_SEQUENCE_RESET_SOURCE) == 0;
    }
    /** Preserve the referenced signal when rows shift; a deleted reference stays unbound. */
    public boolean wirelessChannelDeleted(int index) {
        boolean changed = false;
        if (channel >= index) { channel = channel == index ? -1 : channel - 1; changed = true; }
        if(type.equals("hit_counter")){int output=(int)value("hitChannel");if(output>index){settings.putDouble("hitChannel",output==index+1?0:output-1);changed=true;}}
        if (type.equals(MOB_MODEL)) {
            int output = (int)value("pilotChannel");
            if (output > index) {
                settings.putDouble("pilotChannel",output == index+1 ? 0 : output-1);
                changed = true;
            }
        }
        if (type.equals("chat_sensor")) changed |= chatRules().channelDeleted(index);
        if (type.equals("change_owner") || type.equals("target_state_sensor") || type.equals("ender_dodge")) for (String key :
                type.equals("target_state_sensor") ? List.of("watchChannel") : type.equals("ender_dodge") ? List.of("dodgeChannel") : List.of("ownerSuccess","ownerFailure")) {
            int channel=(int)value(key);
            if (channel>index) {
                settings.putDouble(key, channel==index+1 ? 0 : channel-1);
                changed=true;
            }
        }
        if(type.equals("health_phase"))changed|=healthPhaseRules.channelDeleted(index);
        if(type.equals("move_set"))changed|=moveSet.channelDeleted(index);
        if(SignalRules.supported(type)){changed|=signalRules().channelDeleted(index);int c=(int)value("logicChannel");if(type.equals("signal_logic")&&c>index){settings.putDouble("logicChannel",c==index+1?0:c-1);changed=true;}}
        if(type.equals("navigation"))for(String direction:TargetNavigation.DIRECTIONS){String key="navigation"+direction+"Channel";int output=(int)value(key);if(output>index){settings.putDouble(key,output==index+1?0:output-1);changed=true;}}
        if(type.equals("signal_turn"))for(String direction:ModuleSignalTurn.DIRECTIONS){int output=(int)value(direction+"Channel");if(output>index){settings.putDouble(direction+"Channel",output==index+1?0:output-1);changed=true;}}
        if(type.equals("wireless_redstone")){int output=(int)value("redstoneChannel");if(output>index){settings.putDouble("redstoneChannel",output==index+1?0:output-1);changed=true;}}
        if (type.equals("velocity_sensor")) {
            int output=(int)value("dispChannel");
            if(output>index){settings.putDouble("dispChannel",output==index+1?0:output-1);changed=true;}
        }
        if (type.equals("sensor")) {
            var next = targetSequence.removeChannel(index);
            if (next != targetSequence) {
                targetSequence(next);
                changed = true;
            }
        }
        if(type.equals("sensor")||type.equals("contact_sensor") || type.equals("velocity_sensor") || type.equals("sound_sensor")||type.equals(SENSOR_MINE)){int output=(int)value("sensorChannel");if(output>index){settings.putDouble("sensorChannel",output==index+1?0:output-1);changed=true;}}
        if (type.equals("damage_accumulation")) {
            int output=(int)value("accumChannel");
            if(output>index){settings.putDouble("accumChannel",output==index+1?0:output-1);changed=true;}
        }
        if (type.equals("sequence")) {
            for (int i = 0; i < sequence.size(); i++) {
                var step = sequence.get(i); if (step.channel() <= index) continue;
                int next = step.channel() == index + 1 ? 0 : step.channel() - 1;
                sequence.set(i, new PulseSequence.Step(step.waiting(), next, step.power(), step.ticks())); changed = true;
            }
            int reset = (int) value(ModuleFields.SEQUENCE_RESET_CHANNEL);
            if (reset == index + 1) {
                settings.putDouble(ModuleFields.SEQUENCE_RESET_CHANNEL, 0);
                settings.remove(LEGACY_SEQUENCE_RESET_SOURCE);
                changed = true;
            } else if (reset > index + 1) {
                settings.putDouble(ModuleFields.SEQUENCE_RESET_CHANNEL, reset - 1);
                changed = true;
            }
        }
        changed|=arenaBuffs.channelDeleted(index);changed|=armorRules.channelDeleted(index);
        return changed;
    }
    public int randomMax() {
        return Math.max((int)value(dev.sablelife.heart.CoreRelations.RANDOM_TICKS), settings.getInt(dev.sablelife.heart.CoreRelations.RANDOM_MAX));
    }
    public double value(String key) {
        if (StateConditions.supports(type) && StateConditions.rowKey(key))
            return signalRules().firstValue(key);
        if (type.equals("hover_anchor") && key.equals("hoverRotation"))
            return ModuleHoverAnchor.Locks.of(this).all() ? 1 : 0;
        if (type.equals("armor") && key.equals("armorWholeBody"))
            return settings.getDouble(ArmorWeakPoint.SCOPE) == ArmorWeakPoint.WHOLE_BODY ? 1 : 0;
        if(type.equals("health_phase")&&HealthPhaseRules.FIELDS.contains(key))return healthPhaseRules.rows().isEmpty()?0:healthPhaseRules.rows().getFirst().value(key);if(type.equals("slash")&&List.of("slashRed","slashGreen","slashBlue").contains(key))key="slashColor"+key.substring(5);
        if (key.startsWith("addon_") && DatapackModules.isDatapackType(type)) {
            var field = ModuleFields.find(type, key);
            if (field != null) {
                double value = settings.contains(key, 99) ? settings.getDouble(key) : field.initial();
                return Double.isFinite(value) ? Math.clamp(value, field.min(), field.max()) : field.initial();
            }
        }
        return switch (key) {
        case "trigger" -> trigger; case "channel" -> channel;
        case "enabled" -> enabled ? 1 : 0; default -> settings.getDouble(key);
    }; }
    public boolean canEditMeleeVanillaKnockback() {
        return type.equals("melee") && value("knockback") == 0;
    }

    public boolean legacyOrbPrice() { return settings.getBoolean("LegacyOrbPrice"); }
    public boolean legacyDome() { return settings.getBoolean("LegacyDome"); }

    public boolean edit(String key, double value, String text) {
        if ("shockPattern".equals(key) && Math.round(value)==ModuleFields.RETIRED_PATTERN) return false;
        projectileAudio=null;
        if (key.equals(dev.sablelife.heart.CoreRelations.RANDOM_RANGE)) {
            if (!type.equals("sensor") || !text.isEmpty() || !dev.sablelife.heart.CoreRelations.validRange(value)) return false;
            settings.putDouble(dev.sablelife.heart.CoreRelations.RANDOM_TICKS, (int)value >>> 14);
            settings.putInt(dev.sablelife.heart.CoreRelations.RANDOM_MAX, (int)value & 16383);
            return true;
        }
        if (key.equals(TargetSequence.KEY)) {
            if (!type.equals("sensor") || value != 0) return false;
            var program = TargetSequence.parse(text);
            if (program == null) return false;
            targetSequence(program);
            return true;
        }
        if (type.equals("ender_dodge") && key.equals("dodgePick")) {
            if (!text.isEmpty() || !Double.isFinite(value) || value != Math.rint(value)
                    || value < 0 || value > DodgeDirections.ALL) return false;
            int mask = (int)value;
            for (int i=0; i<DodgeDirections.LEGACY.size(); i++)
                settings.putDouble(DodgeDirections.LEGACY.get(i), (mask >> i) & 1);
            settings.putDouble("dodgeExtra", mask >> 4);
            return true;
        }
        if ((key.equals("dodgeExtra") && type.equals("ender_dodge") || key.equals("displayAlways") && type.equals(LIGHT_SOURCE))
                && (!Double.isFinite(value) || value != Math.rint(value) || !text.isEmpty()
                    || value < 0 || value > (key.equals("displayAlways") ? 1 : 1023))) return false;
        if (type.equals("sound_sensor") && (SoundCategories.KEY.equals(key) || SoundCategories.EDIT.equals(key))) {
            boolean mixed=SoundCategories.EDIT.equals(key);
            if (mixed ? !SoundCategories.validMix(value,text) : !SoundCategories.valid(value,text)) return false;
            String blocked=mixed?text.substring(text.indexOf('|')+1):"";
            if (mixed) text=text.substring(0,text.indexOf('|'));
            if (blocked.isEmpty()) settings.remove(SoundCategories.BLOCKED);
            else settings.putString(SoundCategories.BLOCKED,blocked);
            blockedSounds=blocked.isEmpty()?java.util.Set.of():java.util.Set.copyOf(java.util.List.of(blocked.split(",")));
            for(int i=0;i<SoundCategories.LEGACY.size();i++)
                settings.putDouble(SoundCategories.LEGACY.get(i), ((int)value>>i)&1);
            settings.putDouble(SoundCategories.KEY, ((int)value & ~15) | (mixed?SoundCategories.MIX:0));
            if (text.isEmpty()) settings.remove("hearIds"); else settings.putString("hearIds",text);
            soundIds=text.isEmpty()?java.util.Set.of():java.util.Set.copyOf(java.util.List.of(text.split(",")));
            return true;
        }
        if (StateConditions.supports(type) && StateConditions.rowKey(key))
            return known() && signalRules().editFirst(key, value);
        if (!known() || !Double.isFinite(value)) return false;
        if (type.equals("visual_shockwave") && key.equals(SpriteVisual.EDIT)) {
            var selection = SpriteVisual.Selection.parse(value,text);
            if (selection == null || !edit("spriteId",1,selection.id())) return false;
            settings.putDouble("spriteSize", selection.width());
            settings.putDouble("spriteHeight", selection.height());
            return true;
        }
        if (value != 0 && value != 1 && switch (type) {
            case "part_break" -> key.equals(ModulePartBreak.RELEASE);
            case "auto_facing" -> key.equals("facingHorizontal");
            case "navigation" -> key.equals("horizontalTracking");
            case "gyroscope" -> key.equals("gyroPitch") || key.equals("gyroRoll");
            case "hover_anchor" -> key.equals("hoverRotation") || key.equals("hoverYaw")
                    || key.equals("hoverPitch") || key.equals("hoverRoll");
            default -> false;
        }) return false;
        if (type.equals("hover_anchor") && key.equals("hoverRotation")) {
            settings.putDouble("hoverYaw", value);
            settings.putDouble("hoverPitch", value);
            settings.putDouble("hoverRoll", value);
            return true;
        }
        if (type.equals("move_set") && key.equals("ignoreConditions")
                && (value != Math.rint(value) || value < 0 || value > 2)) return false;
        if (type.equals(LIGHT_SOURCE) && key.equals(ModuleLightSource.TIMELINE)) {
            var timeline = LightTimeline.parse(text);
            if (timeline == null) return false;
            settings.putString(key, timeline.encode());
            return true;
        }
        if (type.equals(LIGHT_SOURCE) && (key.equals("lightBrightness") || key.equals("lightMode")
                || key.equals("lightLoop")) && value != Math.rint(value)) return false;
        if (key.equals(ModuleFields.MELEE_VANILLA_KNOCKBACK)
                && (!canEditMeleeVanillaKnockback() || (value != 0 && value != 1))) return false;
        if (key.equals(ModuleFields.SENSOR_OUTPUT_MODE) && value != 0 && value != 1) return false;
        if (key.equals(ModuleFields.INTERACTION_ITEM)) return false;
        if (key.equals(ModuleFields.INTERACTION_USE_ITEM) && (value != 0 && value != 1 || !text.isEmpty())) return false;
        if (type.equals(ENTITY_PASS_THROUGH) && key.equals(PASS_THROUGH_WHOLE_BODY) && value != 0 && value != 1) return false;
        if(type.equals("melee")&&List.of("meleeBreakBlocks","meleeDebris","meleeDrops",ModuleFields.MELEE_DISABLE_SHIELD).contains(key)&&value!=0&&value!=1)return false;
        if(type.equals("melee")&&key.equals("meleeDrops"))legacyMeleeDrops=false;
        if(type.equals("health_phase")&&HealthPhaseRules.FIELDS.contains(key)){if(healthPhaseRules.rows().isEmpty())healthPhaseRules.add();return healthPhaseRules.rows().getFirst().edit(key,value);}
        if(type.equals("wireless_redstone")&&key.equals("redstoneRampRange")){
            var pair=text.split("\\|",-1);if(pair.length!=2)return false;
            try{double from=Double.parseDouble(pair[0]),to=Double.parseDouble(pair[1]);
                if(!Double.isFinite(from)||!Double.isFinite(to)||from!=Math.rint(from)||to!=Math.rint(to)||from<0||from>15||to<0||to>15)return false;
                return edit("redstoneRampStart",from,"")&&edit("redstoneRampEnd",to,"");
            }catch(NumberFormatException invalid){return false;}
        }
        if (type.equals("armor") && key.equals("armorWholeBody")) {
            if (value != Math.rint(value)) return false;
            return edit(ArmorWeakPoint.SCOPE, value > 0 ? ArmorWeakPoint.WHOLE_BODY : ArmorWeakPoint.PART, text);
        }
        if (type.equals("armor") && key.equals(ArmorWeakPoint.SCOPE)
                && value != ArmorWeakPoint.PART && value != ArmorWeakPoint.WHOLE_BODY && value != ArmorWeakPoint.FACE) return false;
        if (type.equals("armor") && key.equals(ArmorWeakPoint.SHAPE)
                && value != ArmorWeakPoint.SINGLE && value != ArmorWeakPoint.RECTANGLE && value != ArmorWeakPoint.BLOCK) return false;
        if (type.equals("armor") && key.equals("armorProjectileOnly") && value != Math.rint(value)) return false;
        if(type.equals("armor")&&List.of("damageModifier","reduction","armorWhen").contains(key))return false;
        if(type.equals("slash")&&List.of("slashRed","slashGreen","slashBlue").contains(key)){edit("slashColorRgb",1,"");key="slashColor"+key.substring(5);}
        switch (key) {
            case "name" -> {
                if (text.codePointCount(0, text.length()) > 40 || text.codePoints().anyMatch(Character::isISOControl)) return false;
                name = text.trim();
            }
            case "enabled" -> enabled = value != 0;
            case "trigger" -> { if (type.equals("loot")) return false; trigger = Math.clamp((int) value, 0, 5); if(trigger==4 && !MoveSet.supportsModule(type)) trigger=5; }
            case "channel" -> { if (type.equals("loot") || trigger < 2) return false; channel = Math.clamp((int) value, 1, dev.sablelife.heart.HeartWireless.CHANNELS) - 1; }
            case ModuleFields.SEQUENCE_RESET_CHANNEL -> {
                if (!type.equals("sequence") || !text.isEmpty() || value < 0
                        || value > dev.sablelife.heart.HeartWireless.CHANNELS || value != Math.rint(value)) return false;
                settings.putDouble(key, value);
                // Confirming the same channel explicitly adopts mode-based reset.
                settings.remove(LEGACY_SEQUENCE_RESET_SOURCE);
            }
            default -> {
                var field = ModuleFields.find(type, key); if (field == null) return false;
                if (key.equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS) && (!text.isEmpty() || !Double.isFinite(value)
                        || value != Math.rint(value) || value < field.min() || value > field.max())) return false;
                if (key.equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS)) settings.remove(dev.sablelife.heart.CoreRelations.RANDOM_MAX);
                if (key.equals(ModuleFields.SENSOR_TYPE) && (!text.isEmpty() || !Double.isFinite(value)
                        || value != Math.rint(value) || value < field.min() || value > field.max())) return false;
                if (key.equals(ModuleFields.SENSOR_PRIORITY)) {
                    if (!text.isEmpty() || !Double.isFinite(value) || value != Math.rint(value)
                            || value < field.min() || value > field.max()) return false;
                    if (targetSequence.mode() != TargetSequence.OFF) targetSequence(targetSequence.disabled());
                }
                if (type.equals(ALTITUDE) && key.equals("altMode")
                        && (value != Math.rint(value) || value < field.min() || value > field.max())) return false;
                if (key.equals("spriteId")) {
                    if (!SpriteVisual.validId(text)) return false;
                    if (value == 1 && !text.isEmpty()) {
                        // One edit commits the picker choice while preserving dormant custom IDs.
                        int index = SpriteVisual.BUILTINS.indexOf(text);
                        settings.putDouble("spriteTexture", index < 0 ? SpriteVisual.CUSTOM : index);
                        if (index >= 0) return true;
                    } else if (value != 0) return false;
                    settings.putString(key, text);
                    return true;
                }
                if (type.equals("energy_orb") && (key.startsWith("orbRing") || key.startsWith("orbArc") || key.startsWith("orbVortex") || key.startsWith("orbBurst"))
                        && (!text.isEmpty() || !Double.isFinite(value) || value < field.min() || value > field.max()
                        || key.endsWith("Count") && value != Math.rint(value))) return false;
                if (type.equals("visual_shockwave") && (key.startsWith("shield") || key.startsWith("sphere"))
                        && (!text.isEmpty() || value < field.min() || value > field.max()
                        || field.choice() && value != Math.rint(value))) return false;
                if (type.equals("change_owner")) {
                    if (key.equals("ownerFaction") && value==2 && value("ownerAction")==1) return false;
                    if (key.equals("ownerAction") && value==1 && text.isEmpty() && value("ownerFaction")==2)
                        settings.putDouble("ownerFaction",0);
                }
                if ((type.equals(MOB_MODEL) || type.equals("ender_dodge") || type.equals("relative_follow") || type.equals("target_state_sensor") || type.equals("velocity_sensor") || type.equals("sound_sensor") || ChatControl.supports(type)) && !field.choices().equals(List.of("library"))) {
                    if (ChatRules.textField(key)) {
                        if (value != 0 || !ChatRules.validField(key,text)) return false;
                        settings.putString(key, text.strip());
                        return true;
                    }
                    if (ModelAppearance.text(key)) {
                        if (value != 0 || !ModelAppearance.valid(key,text)) return false;
                        settings.putString(key, key.equals("modelMob") ? MobModels.parse(text).toString() : text);
                        return true;
                    }
                    if (!text.isEmpty() || value < field.min() || value > field.max()
                            || (field.choice() || key.equals("sensorChannel") || key.equals("sensorPower") || key.equals("dispChannel") || key.equals("dispPower") || key.equals("pilotChannel") || key.equals("dodgeChannel") || key.equals("watchChannel") || key.equals("watchStrength") || ChatControl.supports(type)) && value != Math.rint(value)) return false;
                }
                if (ModuleFields.arenaText(key)) {
                    if (text.length() > ModuleFields.ARENA_ANNOUNCEMENT_LENGTH
                            || text.codePoints().anyMatch(Character::isISOControl)) return false;
                    settings.putString(key, text.strip());
                    return true;
                }
                if (key.equals("effect")) importData.remove("LegacyEffect");
                if (field.choices().equals(List.of("library"))) {
                    if (!dev.sablelife.sound.SoundLibrary.contains(text)) return false;
                    soundTimelines.remove(key); settings.putString(key, text); if (!text.isEmpty()) settings.putString(key + "Last", text);
                } else {
                    var color=ModuleColors.parent(type,key);
                    if(color!=null&&key.equals(color+"Rgb")&&!text.isEmpty()){String[] parts=text.split(",",-1);if(parts.length!=3)return false;double[] channels=new double[3];for(int i=0;i<3;i++){try{channels[i]=Double.parseDouble(parts[i]);}catch(NumberFormatException e){return false;}if(!Double.isFinite(channels[i])||channels[i]<0||channels[i]>255)return false;}String[] suffix={"Red","Green","Blue"};for(int i=0;i<3;i++)settings.putDouble(color+suffix[i],Math.round(channels[i]));settings.putDouble(color+"RgbSet",1);}
                    if(color!=null&&key.equals(color+"Rgb")&&value!=0&&settings.getDouble(color+"RgbSet")==0){var rgb=ModuleColors.preset(type,(int)value(color));settings.putDouble(color+"Red",Math.round(rgb.x*255));settings.putDouble(color+"Green",Math.round(rgb.y*255));settings.putDouble(color+"Blue",Math.round(rgb.z*255));settings.putDouble(color+"RgbSet",1);}
                    if(color!=null&&(key.endsWith("Red")||key.endsWith("Green")||key.endsWith("Blue")))settings.putDouble(color+"RgbSet",1);
                    double next = Math.clamp(value, field.min(), field.max());
                    if(color!=null)next=Math.round(next);
                    if (field.scale() == 20 || field.choice() || key.startsWith("interactionSize") || ModuleFields.sensorDistanceField(key) || key.equals(ModuleFields.MINE_DENSITY)
                            || type.equals(SENSOR_MINE) && key.equals("impactCount")
                            || (type.equals("signal_turn")||type.equals("navigation"))&&key.endsWith("Channel") || List.of("pierceCount","slashCount","slashRed","slashGreen","slashBlue","arrows", "burn", "rolls", "radius", "innerRadius", "direction", "effectLevel", "density", "strikeRays", "strikeRandomCount", "beamHits", "sensorChannel", "sensorPower", "accumChannel", "accumPower", "phaseChannel", "phasePower", "redstoneChannel", "redstonePower", "quakeWaves", "homingCount", "summonCount", "meleeHitLimit","hitThreshold","hitSource","hitChannel","hitPower").contains(key)) next = Math.round(next);
                    if (key.equals("innerRadius")) next = Math.min(next, value("radius") - 1);
                    if ((key.equals("sphereArc") || key.equals("sphereCell")) && next != value(key))
                        settings.remove("LegacyDome");
                    if ((key.equals("orbSize") || key.equals("pierceEnabled")) && next!=value(key))
                        settings.remove("LegacyOrbPrice");
                    if (key.equals("shockPattern") && type.equals("visual_shockwave") && next != value(key)) {
                        double oldDefault = value(key) == 17 ? .3 : 1;
                        if (value("visualSpeed") == oldDefault)
                            settings.putDouble("visualSpeed", next == 17 ? .3 : 1);
                    }
                    settings.putDouble(key, next);
                    if (key.equals("interactionSize")) {
                        // The legacy cube size is loaded before any saved per-axis dimensions.
                        settings.putDouble("interactionSizeX", next);
                        settings.putDouble("interactionSizeY", next);
                        settings.putDouble("interactionSizeZ", next);
                    }
                    if (key.equals("particlePattern")) { invalidated = false; detached = false; }
                    if (key.equals("radius") && (type.equals("sensor") || type.equals("navigation")))
                        settings.putDouble("innerRadius", Math.min(value("innerRadius"), next - 1));
                    if (key.equals("ambientMin")) settings.putDouble("ambientMax", Math.max(value("ambientMax"), next));
                    if (key.equals("ambientMax")) settings.putDouble("ambientMin", Math.min(value("ambientMin"), next));
                }
            }
        }
        return true;
    }
    CompoundTag dashboardHeader() {
        var tag = new CompoundTag();
        if (unknown != null) tag.putInt("Version", unknown.getInt("Version"));
        tag.putUUID("Id", id);
        tag.putString("Type", type);
        tag.putString("Group", group);
        if(folderPosition!=Integer.MAX_VALUE)tag.putInt("FolderPos",folderPosition);
        tag.putString("Name", unknown == null ? name : unknown.getString("Name"));
        tag.putBoolean("Enabled", enabled);
        return tag;
    }

    CompoundTag dashboardDetails(net.minecraft.core.HolderLookup.Provider registries) {
        boolean omitted = omitDisplayModelInEditor(registries);
        var tag = save(!omitted);
        if (omitted) tag.putBoolean(DISPLAY_MODEL_OMITTED, true);
        return tag;
    }

    public CompoundTag save() { return save(true); }

    private CompoundTag save(boolean includeItem) {
        if (unknown != null) return unknown.copy();
        var tag = dashboardHeader();
        tag.putInt("ColorControlsVersion", 1);
        tag.putInt("Version", 1);
        tag.putBoolean("Invalidated", invalidated);
        tag.putBoolean("Detached", detached);
        tag.putInt("Trigger", trigger);
        tag.putInt("Channel", channel);
        if (type.equals("gyroscope") && gyroDown != null) { var down = new CompoundTag(); down.putDouble("X",gyroDown.x); down.putDouble("Y",gyroDown.y); down.putDouble("Z",gyroDown.z); tag.put("GyroDown",down); }
        if (ChatControl.supports(type)) tag.put("ChatRules",chatRules().save());
        if (ownershipUsed) tag.putBoolean("OwnershipUsed",true);
        if(type.equals("health_phase"))tag.put("HealthPhaseRules",healthPhaseRules.save());
        if(SignalRules.supported(type))tag.put("SignalRules",signalRules().save());
        if(type.equals("armor"))tag.put("ArmorRules",armorRules.save());
        if(type.equals("melee")&&!legacyMeleeProtection)tag.put("MeleeProtection",meleeProtection().save());
        if(type.equals("arena"))tag.put("ArenaBuffGroups",arenaBuffs.save());
        if (arenaCenter != null) {
            var center = new CompoundTag(); center.putDouble("X", arenaCenter.x); center.putDouble("Y", arenaCenter.y); center.putDouble("Z", arenaCenter.z);
            center.putString("Dimension", arenaDimension); tag.put("ArenaCenter", center);
        }
        if (type.equals("move_set")) { tag.put("Moves", moveSet.save()); moveSet.saveFolders(tag); }
        if (type.equals("command")) tag.put("Commands", commands.save());
        if (type.equals("message_display")) tag.put("Messages", messages().save());
        if (commandApprovalRequired) tag.putBoolean("CommandApprovalRequired", true);
        if(!movementParticles.isEmpty()){var stages=new CompoundTag();movementParticles.forEach((stage,selection)->stages.put(stage,selection.save()));tag.put("MovementParticles",stages);}
        if (type.equals("homing")) tag.putInt("HomingFormationVersion", 4);
        if (rewardOwner != null) tag.putUUID("RewardOwner", rewardOwner);
        if (wideDefaultAudio) tag.putBoolean("WideDefaultAudio", true);
        tag.put("SoundTimelines",soundTimelines.copy());
        tag.put("RedBlue",redBlue.copy());
        if(type.equals("flame"))tag.putInt("FlameParticleSelectionVersion",1);
        tag.put("ParticleProperties", ModuleParticles.saveEntries(particleEntries())); tag.put("Particles", ModuleParticles.save(particles)); tag.put("Effects", ModuleEffects.save(effects));
        if (includeItem) tag.put("ProjectileItem", projectileItem.copy());
        if (interactionBlockSample != null) tag.putString(INTERACTION_BLOCK_TAG, interactionBlockSample.toString());
        else if (interactionDyeSample != 0) tag.putInt(INTERACTION_DYE_TAG, interactionDyeSample);
        if (interactionUsesStock) tag.putBoolean(INTERACTION_USES_STOCK, true);
        var savedSettings = settings.copy();
        // Older readers also play the editor contents in mode 2, including empty lists.
        if (type.equals("ender_dodge")) {
            savedSettings.putDouble("dodgeParticles", 2);
            savedSettings.putDouble("dodgeSound", 2);
        }
        if (type.equals("hover_anchor")) savedSettings.putDouble("hoverRotation", value("hoverRotation"));
        if (type.equals("armor")) savedSettings.putDouble("armorWholeBody", value("armorWholeBody"));
        if (type.equals("sequence") && sequenceResetFollowsMode()) savedSettings.putBoolean(SEQUENCE_RESET_FOLLOWS_CHANNEL, true);
        tag.put("Settings", savedSettings); tag.put("LootSamples", lootSamples.copy());
        var steps = new ListTag();
        for (var step : sequence) { var row = new CompoundTag(); row.putBoolean("Wait", step.waiting()); row.putInt("Channel", step.channel()); row.putInt("Power", step.power()); row.putInt("Ticks", step.ticks()); steps.add(row); }
        if (!steps.isEmpty()) tag.put("Sequence", steps);
        tag.put("ImportData", importData.copy()); if (source != null) tag.put("ImportSource", source.save());
        if (customPower) {
            var input = new ListTag();
            if (powerInput != null) input.add(powerInput.save());
            tag.put(POWER_INPUT, input);
        }
        if (watchedPart != null) { var part = new ListTag(); part.add(watchedPart.save()); tag.put("WatchedPart", part); }
        var list = new ListTag();
        // Keep the original armor mark in its existing save slot, regardless of the selected face shape.
        var active = type.equals("armor") ? anchors : activeAnchors();
        for (int i = 0; i < active.size(); i++) {
            var mark = active.get(i).save();
            if (type.equals(STEP_ASSIST)) mark.putString(StepParts.NAME_TAG, stepName(active.get(i).bodyId()));
            if (type.equals("wireless_redstone") && (invalidRedstoneFaces & (1L << i)) != 0)
                mark.putBoolean("Invalidated", true);
            list.add(mark);
        }
        tag.put("Anchors", list);
        if (type.equals("armor") && !armorRectangleAnchors.isEmpty()) {
            var corners = new ListTag();
            armorRectangleAnchors.forEach(anchor -> corners.add(anchor.save()));
            tag.put(ArmorWeakPoint.RECTANGLE_ANCHORS, corners);
            if (armorRectangleInvalidated) tag.putBoolean(ARMOR_RECTANGLE_INVALIDATED, true);
            if (armorRectangleDetached) tag.putBoolean(ARMOR_RECTANGLE_DETACHED, true);
        }
        if (type.equals("particles")) {
            var areaMarks = new ListTag(); anchors.forEach(a -> areaMarks.add(a.save())); tag.put("ParticleAreaAnchors", areaMarks);
            var pointMarks = new ListTag(); particlePointAnchors.forEach(a -> pointMarks.add(a.save())); tag.put("ParticlePointAnchors", pointMarks);
        }
        if(legacyMeleeDrops)tag.getCompound("Settings").remove("meleeDrops");
        return tag;
    }
    public static VirtualModule load(CompoundTag tag) {
        var module = new VirtualModule(tag.hasUUID("Id") ? tag.getUUID("Id") : UUID.randomUUID(), TargetHealthSensor.canonical(tag.getString("Type")));
        boolean datapack = DatapackModules.isDatapackType(module.type);
        if ((!datapack && !module.known()) || tag.getInt("Version") > 1) { module.unknown = tag.copy(); module.enabled = false; return module; }
        module.group(tag.getString("Group")); if(tag.contains("FolderPos"))module.folderPosition=Math.clamp(tag.getInt("FolderPos"),0,HeartModules.LIMIT);module.edit("name", 0, tag.getString("Name")); module.enabled = tag.getBoolean("Enabled");
        if (datapack) {
            String name = tag.getString("Name");
            if (name.codePointCount(0, name.length()) <= 40 && name.codePoints().noneMatch(Character::isISOControl)) module.name = name.trim();
        }
        module.invalidated = tag.getBoolean("Invalidated");
        module.detached = tag.getBoolean("Detached");
        module.commandApprovalRequired = tag.getBoolean("CommandApprovalRequired");
        module.rewardOwner = tag.hasUUID("RewardOwner") ? tag.getUUID("RewardOwner") : null;
        for (String key : List.of("damage", "knockback", "interval", "range")) {
            String nbt = Character.toUpperCase(key.charAt(0)) + key.substring(1);
            if (tag.contains(nbt)) module.edit(key, tag.getDouble(nbt), "");
        }
        if(SignalRules.supported(module.type)&&tag.contains("SignalRules"))module.signalRules().load(tag.getList("SignalRules",10));
        var saved = tag.getCompound("Settings");
        if (StateConditions.supports(module.type) && !tag.contains("SignalRules"))
            TargetHealthSensor.migrate(module, saved);
        // Old Step Assist modules always added a fixed gap above the ledge.
        if (module.type.equals(STEP_ASSIST) && !saved.contains(ModuleFields.STEP_EXTRA, Tag.TAG_ANY_NUMERIC))
            module.settings.putDouble(ModuleFields.STEP_EXTRA, ModuleFields.LEGACY_STEP_EXTRA);
        // Seed all three axes from legacy saves. Explicit per-axis values below take precedence.
        if (module.type.equals("hover_anchor") && saved.contains("hoverRotation", Tag.TAG_ANY_NUMERIC))
            module.edit("hoverRotation", saved.getDouble("hoverRotation"), "");
        // Hold (0) was the original default. Preserve it only on load, including sparse legacy presets.
        if (module.type.equals(ALTITUDE) && (!saved.contains("altMode")
                || saved.contains("altMode", Tag.TAG_ANY_NUMERIC) && saved.getDouble("altMode") == 0))
            module.settings.putDouble("altMode", 0);
        if(module.type.equals("melee")){
            // Older melee used the core's drop preference and emitted no flying debris.
            module.legacyMeleeDrops=!saved.contains("meleeDrops",99);
            if(!saved.contains("meleeDebris",99))module.settings.putDouble("meleeDebris",0);
        }
        // Particle saves predating the trail field filled motion gaps by default.
        if (module.type.equals("particles") && !saved.contains("trail", Tag.TAG_ANY_NUMERIC))
            module.settings.putDouble("trail", 1);
        // New modules default Off; old modules lacking this field historically checked collisions.
        if ((module.type.equals("auto_facing") || module.type.equals(RelativeFollow.TYPE))
                && !saved.contains("facingCollision", Tag.TAG_ANY_NUMERIC))
            module.settings.putDouble("facingCollision", 1);
        if (module.type.equals("signal_turn") && !saved.contains("turnCollision", Tag.TAG_ANY_NUMERIC))
            module.settings.putDouble("turnCollision", 1);
        // Older attack modules either had no sight check or defaulted to Off.
        if (ModuleFields.legacyAttackSightOff(module.type) && !saved.contains("lineOfSight", 99))
            module.settings.putDouble("lineOfSight", 0);
        if(ModuleSurfaceField.impactAttack(module)&&saved.hasUUID("ImpactFieldId"))module.impactField(saved.getUUID("ImpactFieldId"));
        if(module.type.equals("summoned_weapon")&&saved.hasUUID("SummonAttackId"))module.summonAttack(saved.getUUID("SummonAttackId"));
        if(module.type.equals("hit_counter")&&saved.hasUUID("HitSourceId"))module.settings.putUUID("HitSourceId",saved.getUUID("HitSourceId"));
        if (saved.hasUUID("SoundLinkId") && List.of("linear_movement","navigation","auto_facing").contains(module.type))
            module.soundLink(saved.getUUID("SoundLinkId"));
        if (SightMemory.sensorSource(module.type) && saved.hasUUID("FacingSensorId")) module.facingSensor(saved.getUUID("FacingSensorId"));
        if (ChatControl.supports(module.type)) {
            module.chatRules().load(tag.getCompound("ChatRules"));
            module.ownershipUsed = module.type.equals("change_owner") && tag.getBoolean("OwnershipUsed");
        }
        if(module.type.equals("health_phase")){
            if(tag.contains("HealthPhaseRules",9))module.healthPhaseRules.load(tag.getList("HealthPhaseRules",10));
            else for(var key:HealthPhaseRules.FIELDS)if(saved.contains(key))module.edit(key,saved.getDouble(key),"");
        }
        for(var f:ModuleFields.HURT_FIELDS) if(saved.contains(f.key())) module.edit(f.key(),saved.getDouble(f.key()),"");
        if (datapack) {
            for (String key : saved.getAllKeys()) {
                if (key.startsWith("addon_") && key.length() <= 64 && saved.contains(key, 99) && Double.isFinite(saved.getDouble(key))) {
                    module.settings.putDouble(key, saved.getDouble(key));
                }
            }
        }
        if (module.type.equals(LIGHT_SOURCE) && !saved.contains("displayAlways"))
            module.settings.putDouble("displayAlways",0);
        if (!datapack) for (var field : ModuleFields.forType(module.type)) if (saved.contains(field.key())) {
            if (field.key().equals(SoundCategories.KEY)) continue;
            if (ArenaBattleTitle.isTemplate(field.key()) && !saved.contains(field.key(), Tag.TAG_STRING)) continue;
            if (field.choices().equals(List.of("library"))) module.settings.putString(field.key(), saved.getString(field.key()));
            else if (field.key().equals(ModuleFields.MELEE_VANILLA_KNOCKBACK)) {
                // The saved choice is dormant while extra knockback is above zero.
                if (!saved.contains(field.key(), Tag.TAG_ANY_NUMERIC)) continue;
                double choice = saved.getDouble(field.key());
                if (choice == 0 || choice == 1) module.settings.putDouble(field.key(), choice);
            } else module.edit(field.key(), saved.getDouble(field.key()), ModuleFields.textInput(field.key()) ? saved.getString(field.key()) : "");
        }
        if (module.type.equals("sensor")) {
            int max = saved.getInt(dev.sablelife.heart.CoreRelations.RANDOM_MAX);
            if (max > module.randomMax() && max <= dev.sablelife.heart.CoreRelations.MAX_RANDOM_TICKS)
                module.settings.putInt(dev.sablelife.heart.CoreRelations.RANDOM_MAX, max);
            if (!saved.contains(ModuleFields.SENSOR_TYPE) && (module.value(ModuleFields.SENSOR_PRIORITY) != 0 || saved.contains(TargetSequence.KEY)))
                module.settings.putDouble(ModuleFields.SENSOR_TYPE, 5);
        }
        // Restore after the fixed priority field, which disables a sequence when edited.
        if (module.type.equals("sensor") && saved.contains(TargetSequence.KEY)) {
            module.settings.put(TargetSequence.KEY, saved.get(TargetSequence.KEY).copy());
            var program = TargetSequence.parse(saved.getString(TargetSequence.KEY));
            if (program != null) module.targetSequence = program;
        }
        if (SurfaceFieldSettings.isDeployableShield(module) && !saved.contains("shieldLayout", Tag.TAG_ANY_NUMERIC))
            module.settings.putDouble("shieldLayout", 1); // Legacy shields retain their radius and circular lattice.
        if (module.type.equals("visual_shockwave")) {
            if (!saved.contains("sphereRadius", Tag.TAG_ANY_NUMERIC))
                module.settings.putDouble("sphereRadius", module.value("visualSize"));
            // Older saves without a speed used the shared pattern default.
            if (!saved.contains("visualSpeed", Tag.TAG_ANY_NUMERIC))
                module.settings.putDouble("visualSpeed", 1);
            // All saved shields now use independent cells. Keep the legacy barrier's circular footprint.
            module.settings.remove("LegacyDome");
            if (module.value("shockPattern")==ShieldVisualPacket.OLD_BARRIER) {
                module.settings.putDouble("shockPattern",ShieldVisualPacket.MODULE_PATTERN);
                module.settings.putDouble("shieldLayout",1);
            }
        }
        // 582 used one shared output and displacement replaced speed while active.
        if (module.type.equals("velocity_sensor") && !saved.contains("velEnabled")
                && module.value("velDisplacement") == 1) {
            module.settings.putDouble("velEnabled", 0);
            module.settings.putDouble("dispChannel", module.value("sensorChannel"));
            module.settings.putDouble("dispPower", module.value("sensorPower"));
            module.settings.putDouble("sensorChannel", 0);
        }
        if (module.type.equals("visual_shockwave") && module.value("shockPattern")==HeatHaze.PATTERN) {
            // The old camera-facing sheet was 84% as wide as it was tall.
            double height=module.value("visualSize");
            for (String key : List.of("heatWidth","heatHeight","heatDepth"))
                if (!saved.contains(key,Tag.TAG_ANY_NUMERIC))
                    module.settings.putDouble(key,key.equals("heatHeight")?height:Math.max(.1,height*.84));
        }
        // Earlier blueprints stored one side length for both axes.
        if (module.type.equals("visual_shockwave") && saved.getInt("shockPattern")==ModuleFields.RETIRED_PATTERN)
            module.edit("shockWaveEnabled",0,"");
        if (module.type.equals("visual_shockwave") && !saved.contains("spriteHeight", Tag.TAG_ANY_NUMERIC))
            module.settings.putDouble("spriteHeight", module.value("spriteSize"));
        if (module.type.equals("sound_sensor")) {
            // Legacy masks only contain the four individual switches. Never widen old listeners.
            // Earlier sensors heard creative players. New sensors save an explicit zero.
            if (!saved.contains("hearCreative")) module.settings.putDouble("hearCreative", 1);
            double extra=saved.getDouble(SoundCategories.KEY);
            boolean mixed=((int)extra & SoundCategories.MIX)!=0;
            String ids=saved.getString("hearIds");
            String blocked=saved.getString(SoundCategories.BLOCKED);
            double bits=extra-(mixed?SoundCategories.MIX:0);
            if (!(mixed ? SoundCategories.validMix(bits,ids+"|"+blocked) : SoundCategories.valid(bits,ids))
                    || !module.edit(mixed?SoundCategories.EDIT:SoundCategories.KEY, ((int)bits & ~15) | (SoundCategories.mask(module)&15),
                            mixed?ids+"|"+blocked:ids)) {
                module.edit(SoundCategories.KEY,0,"");
                com.mojang.logging.LogUtils.getLogger().warn("Invalid Sound Sensor filter on module {}",module.id());
            }
        }
        if (module.type.equals("sequence") && module.value(ModuleFields.SEQUENCE_RESET_CHANNEL) > 0
                && !saved.getBoolean(SEQUENCE_RESET_FOLLOWS_CHANNEL)) {
            // Old saves without an explicit source used external RX. Keep that binding until edited.
            double source = saved.getDouble(LEGACY_SEQUENCE_RESET_SOURCE);
            module.settings.putDouble(LEGACY_SEQUENCE_RESET_SOURCE, Double.isFinite(source) && source >= .5 ? 1 : 0);
        }
        if (module.type.equals(LIGHT_SOURCE) && saved.contains(ModuleLightSource.TIMELINE, Tag.TAG_STRING))
            module.edit(ModuleLightSource.TIMELINE, 0, saved.getString(ModuleLightSource.TIMELINE));
        if (module.type.equals("distortion_trail") && !saved.contains(ModuleFields.WINGTIP_TRAIL_LIFE, Tag.TAG_ANY_NUMERIC)) {
            // Older modules shared one lifetime between the two trail styles.
            module.edit(ModuleFields.WINGTIP_TRAIL_LIFE, module.value("trailLife"), "");
        }
        if (module.type.equals("armor")) {
            if (!saved.contains(ArmorWeakPoint.SCOPE) && saved.contains("armorWholeBody", Tag.TAG_ANY_NUMERIC))
                module.edit("armorWholeBody", saved.getDouble("armorWholeBody"), "");
            // Old weak points without a valid shape read as one face.
            if (ArmorWeakPoint.selected(module) && (!saved.contains(ArmorWeakPoint.SHAPE, Tag.TAG_ANY_NUMERIC)
                    || saved.getDouble(ArmorWeakPoint.SHAPE) != module.value(ArmorWeakPoint.SHAPE)))
                module.edit(ArmorWeakPoint.SHAPE, ArmorWeakPoint.SINGLE, "");
        }
        if(module.type.equals("melee")){
            if(tag.contains("MeleeProtection",Tag.TAG_COMPOUND))module.meleeProtection().load(tag.getCompound("MeleeProtection"));
            else module.legacyMeleeProtection=module.value("meleeBreakBlocks")==1;
        }
        if (module.type.equals("energy_orb")) {
            if (saved.contains("impactVisual") && saved.getDouble("impactVisual")==0)
                module.edit("impactCount",1,"");
            if (module.value("pierceEnabled")==0 && (saved.getBoolean("LegacyOrbPrice") || !saved.contains("pierceEnabled")))
                module.settings.putBoolean("LegacyOrbPrice",true);
            // Older orbs used a bright center and, before the rays option, crossed rings.
            if (!saved.contains("orbGlow")) module.settings.putDouble("orbGlow",.7);
            if (!saved.contains("orbRays") && !saved.contains("orbShell")) module.settings.putDouble("orbShell",0);
        }
        // Older Arena modules shared one countdown between lethal and nonlethal warnings.
        if (module.type.equals("arena") && !saved.contains("arenaPlayerDeathCountdown"))
            module.edit("arenaPlayerDeathCountdown", module.value("countdown"), "");
        // Legacy blueprint modules defaulted to placing their core dormant.
        if (module.type.equals("blueprint_spawn") && !saved.contains("spawnActivate"))
            module.edit("spawnActivate", 0, "");
        if(module.type.equals("slash")&&tag.getInt("ColorControlsVersion")==0&&saved.contains("slashRed")){module.settings.putDouble("slashColorRgb",1);module.settings.putDouble("slashColorRgbSet",1);for(var channel:List.of("Red","Green","Blue"))module.settings.putDouble("slashColor"+channel,Math.clamp(Math.round(saved.getDouble("slash"+channel)),0,255));}
        for (var field : ModuleFields.forType(module.type)) if (field.choices().equals(List.of("library")) && saved.contains(field.key() + "Last")) module.settings.putString(field.key() + "Last", saved.getString(field.key() + "Last"));
        if (module.type.equals("homing")) {
            if (tag.getInt("HomingFormationVersion") < 3) module.edit("homingPlane", tag.getInt("HomingFormationVersion") == 2 && saved.getDouble("homingPlane") >= 2 ? 1 : 0, "");
            if (tag.getInt("HomingFormationVersion") < 4) {
                int old=(int)module.value("homingPlane");
                module.edit("homingPlane", old==2 ? 3 : old==3 ? 5 : old>=4 ? old+2 : old, "");
            }
            for (String suffix : List.of("", "Last")) {
                if (module.text("chargeSound" + suffix).equals("minecraft:entity.shulker.ambient")) module.settings.putString("chargeSound" + suffix,"minecraft:entity.firework_rocket.launch");
                if (module.text("fireSound" + suffix).equals("minecraft:entity.shulker.shoot")) module.settings.putString("fireSound" + suffix,"minecraft:entity.firework_rocket.shoot");
            }
        }
        if(module.type.equals("ground_strike")&&!saved.contains("strikeItemSize"))module.edit("strikeItemSize",Math.clamp(module.value("projectileHitbox"),.1,32),"");
        if (module.type.equals("gyroscope") && tag.contains("GyroDown")) { var down=tag.getCompound("GyroDown"); module.gyroDown(new net.minecraft.world.phys.Vec3(down.getDouble("X"),down.getDouble("Y"),down.getDouble("Z"))); }
        if (tag.contains("ArenaCenter", Tag.TAG_COMPOUND)) {
            var center = tag.getCompound("ArenaCenter");
            if (!module.type.equals("navigation")
                    || center.contains("X", Tag.TAG_ANY_NUMERIC) && center.contains("Y", Tag.TAG_ANY_NUMERIC)
                    && center.contains("Z", Tag.TAG_ANY_NUMERIC) && center.contains("Dimension", Tag.TAG_STRING)) {
                module.arenaCenter(new net.minecraft.world.phys.Vec3(center.getDouble("X"), center.getDouble("Y"),
                        center.getDouble("Z")), center.getString("Dimension"));
            }
        }
        module.projectileItem = tag.getCompound("ProjectileItem").copy();
        if (module.type.equals("block_interaction")) {
            module.interactionUsesStock = tag.getBoolean(INTERACTION_USES_STOCK);
            if (tag.contains(INTERACTION_BLOCK_TAG, Tag.TAG_STRING))
                module.interactionBlockSample = ResourceLocation.tryParse(tag.getString(INTERACTION_BLOCK_TAG));
            if (module.interactionBlockSample == null && tag.contains(INTERACTION_DYE_TAG, Tag.TAG_INT)) {
                int color = tag.getInt(INTERACTION_DYE_TAG);
                if (color > 0 && color <= DyeColor.values().length) module.interactionDyeSample = color;
            }
        }
        module.redBlue=tag.getCompound("RedBlue").copy();
        module.wideDefaultAudio = tag.getBoolean("WideDefaultAudio");
        module.soundTimelines=tag.getCompound("SoundTimelines").copy();
        if (module.type.equals("sequence")) {
            var steps = tag.getList("Sequence", 10);
            for (int i = 0; i < Math.min(steps.size(), PulseSequence.LIMIT); i++) { var row = steps.getCompound(i); module.sequence.add(new PulseSequence.Step(row.getBoolean("Wait"), row.getInt("Channel"), row.getInt("Power"), row.getInt("Ticks"))); }
        }
        if (module.type.equals("move_set")) { module.moveSet.load(tag.getList("Moves", 10)); module.moveSet.loadFolders(tag); }
        if (module.type.equals("command")) module.commands.load(tag.getList("Commands", 10));
        if (module.type.equals("message_display")) module.messages().load(tag.getCompound("Messages"));
        if(!module.movementParticles.isEmpty()){
            var stages=tag.getCompound("MovementParticles");
            module.movementParticles.replaceAll((stage, selection) -> {
                if(!stages.contains(stage, Tag.TAG_COMPOUND))return selection;
                var child=stages.getCompound(stage).copy();
                child.putString("Type","particles");
                child.remove("MovementParticles");
                return VirtualModule.load(child);
            });
        }
        module.lootSamples = tag.getCompound("LootSamples").copy();
        module.importData = tag.getCompound("ImportData").copy();
        if(module.type.equals("flame")||module.type.equals("surface_field"))module.particles.clear();
        if(module.type.equals("freeze")||module.type.equals("grab")||module.type.equals("ender_dodge")){module.particles.clear();module.particleProperties.clear();}
        if (!module.type.equals("energy_orb")) {
            module.particles.addAll(ModuleParticles.load(tag.getList("Particles", 8)));
            for (var e : ModuleParticles.loadEntries(tag.getList("ParticleProperties", 10), module.particles)) module.particleProperties.put(e.id(), e);
        }
        if (module.type.equals("ender_dodge")) module.loadDodgeEffects(saved);
        if(module.type.equals("flame")&&!tag.contains("FlameParticleSelectionVersion")){
            module.particles.clear();module.particleProperties.clear();
            String particle=saved.getDouble("flameVisual")==1?"minecraft:soul_fire_flame":"minecraft:flame";
            module.particles.add(particle);module.particleProperties.put(particle,new ModuleParticles.Entry(particle,0,saved.contains("flameParticleSize")?(float)saved.getDouble("flameParticleSize"):1F));
        }
        if(module.type.equals("armor"))module.armorRules.load(tag.getList("ArmorRules",10));
        if(module.type.equals("arena"))module.arenaBuffs.load(tag.getList("ArenaBuffGroups",10));
        if (tag.contains("Effects")) module.effects.addAll(ModuleEffects.load(tag.getList("Effects", 10)));
        else if (module.type.equals("melee")) {
            var legacyChoices = List.of("none", "slowness", "weakness", "poison", "wither", "blindness", "mining_fatigue", "hunger", "glowing", "levitation");
            int oldIndex = Math.clamp((int) saved.getDouble("effect"), 0, legacyChoices.size() - 1);
            String effect = module.importData.getString("LegacyEffect");
            if (effect.isEmpty() && oldIndex > 0) effect = "minecraft:" + legacyChoices.get(oldIndex);
            if (ModuleEffects.valid(effect)) module.effects.add(new ModuleEffects.Entry(effect,
                    saved.contains("effectTicks") ? Math.clamp((int) saved.getDouble("effectTicks"), 0, 1200) : 60,
                    saved.contains("effectLevel") ? Math.clamp((int) saved.getDouble("effectLevel"), 1, 5) : 1));
        }
        if (tag.contains(POWER_INPUT)) {
            var input = tag.getList(POWER_INPUT, 10);
            module.powerInput(input.size() == 1 && input.getCompound(0).contains("Offset", 4)
                    ? ModuleAnchor.load(input.getCompound(0)) : null);
        }
        var watched = tag.getList("WatchedPart", 10);
        if (!watched.isEmpty() && (module.type.equals("part_break") || module.type.equals("damage_accumulation")))
            module.watchedPart = ModuleAnchor.load(watched.getCompound(0));
        if (tag.contains("ImportSource")) module.source = ModuleAnchor.load(tag.getCompound("ImportSource"));
        if (datapack) module.trigger = Math.clamp(tag.getInt("Trigger"), 0, 5);
        else module.edit("trigger", tag.getInt("Trigger"), "");
        module.channel = Math.clamp(tag.getInt("Channel"), -1, dev.sablelife.heart.HeartWireless.CHANNELS - 1);
        var list = tag.getList("Anchors", 10);
        int markLimit = module.type.equals(STEP_ASSIST) ? StepParts.LIMIT : module.type.equals("wireless_redstone") ? ModuleRedstone.MAX_OUTPUT_FACES : 2;
        for (int i = 0; i < Math.min(markLimit, list.size()); i++) {
            var mark = list.getCompound(i);
            var anchor = ModuleAnchor.load(mark);
            if (anchor == null) continue;
            var active = module.type.equals("armor") ? module.anchors : module.activeAnchors();
            if (module.type.equals("wireless_redstone") && mark.getBoolean("Invalidated"))
                module.invalidRedstoneFaces |= 1L << active.size();
            if (module.type.equals(STEP_ASSIST)) {
                if (active.stream().anyMatch(a -> a.bodyId().equals(anchor.bodyId()))) continue;
                String name = mark.getString(StepParts.NAME_TAG);
                if (StepParts.validName(name)) module.stepName(anchor.bodyId(), name);
            }
            active.add(anchor);
        }
        if (module.type.equals("armor")) {
            var corners = tag.getList(ArmorWeakPoint.RECTANGLE_ANCHORS, Tag.TAG_COMPOUND);
            for (int i = 0; i < Math.min(2, corners.size()); i++) {
                var anchor = ModuleAnchor.load(corners.getCompound(i));
                if (anchor != null) module.armorRectangleAnchors.add(anchor);
            }
            module.armorRectangleInvalidated = tag.getBoolean(ARMOR_RECTANGLE_INVALIDATED);
            module.armorRectangleDetached = tag.getBoolean(ARMOR_RECTANGLE_DETACHED);
        }
        if (module.type.equals("particles") && tag.contains("ParticleAreaAnchors")) {
            module.anchors.clear(); module.particlePointAnchors.clear();
            for (String key : List.of("ParticleAreaAnchors", "ParticlePointAnchors")) {
                var marks = tag.getList(key, 10); var target = key.equals("ParticleAreaAnchors") ? module.anchors : module.particlePointAnchors;
                for (int i = 0; i < Math.min(key.equals("ParticleAreaAnchors") ? 2 : 1, marks.size()); i++) {
                    var anchor = ModuleAnchor.load(marks.getCompound(i)); if (anchor != null) target.add(anchor);
                }
            }
        }
        // Editing the loaded pattern must not erase saved destruction/runtime-detachment state.
        if (module.type.equals("particles")) { module.invalidated = tag.getBoolean("Invalidated"); module.detached = tag.getBoolean("Detached"); }
        return module;
    }
}
