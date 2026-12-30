package dev.sablelife.heart;

import dev.sablelife.SableLife;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.module.SableLifeMenuProvider;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.*;
import net.minecraft.world.item.*;
import net.minecraft.world.item.component.CustomData;
import org.jetbrains.annotations.Nullable;

/** Invisible snapshot slot, with all core mutations validated by the server. */
public final class HeartSettingsMenu extends AbstractContainerMenu {
    public static final int HIT_EFFECT_PAGE = 7;
    public static final String OVERRIDE_PROTECTION_ROWS = "OverrideProtectionRows";
    public static final String OVERRIDE_PROTECTION_COUNT = "OverrideProtectionCount";
    private static final Set<String> CONTROL_RELATIONS = Set.of("excludeName", "removeName", "excludeMob", "removeMob",
            "prioritizeMob", "removePriorityMob", "join", "leave");
    private final HeartBlockEntity heart;
    private final Player viewer;
    private final int initialPage;
    private final boolean returnToPattern;
    public static final int DEATH_PATTERN_PARTICLES=7, VANISH_PATTERN_PARTICLES=8;
    private final boolean footAreas;
    private final @Nullable UUID footAreaEditor;
    private final @Nullable UUID footAreaReveal;
    private final List<CoreSettingsPage> addonPages;
    private final ListTag addonPageIds = new ListTag();
    private @Nullable CoreSettingsPage addonPage;
    private String relationStatus="";
    private java.util.UUID inspectedFaction;
    private BlueprintFaction blueprintSource;
    private UUID blueprintLocal;
    private int blueprintRevision;
    private final SimpleContainer snapshot = new SimpleContainer(1);
    private boolean overrideProtectionView;
    private int overrideModulesRevision = Integer.MIN_VALUE;
    private Set<UUID> selectedOverrideModules = Set.of();
    private ListTag overrideModuleRows = new ListTag();
    public HeartSettingsMenu(int id, Inventory inventory) { this(id, inventory, null); }
    public HeartSettingsMenu(int id, Inventory inventory, HeartBlockEntity heart) {
        this(id, inventory, heart, 0);
    }
    public HeartSettingsMenu(int id, Inventory inventory, HeartBlockEntity heart, int page) {
        this(id, inventory, heart, page, false, null, null);
    }
    HeartSettingsMenu(int id, Inventory inventory, HeartBlockEntity heart, int page, boolean footAreas,
                      @Nullable UUID footAreaEditor, @Nullable UUID footAreaReveal) {
        this(id,inventory,heart,page,footAreas,footAreaEditor,footAreaReveal,false);
    }
    HeartSettingsMenu(int id, Inventory inventory, HeartBlockEntity heart, int page, boolean footAreas,
                      @Nullable UUID footAreaEditor, @Nullable UUID footAreaReveal, boolean returnToPattern) {
        super(SableLife.SETTINGS_MENU.get(), id); this.heart = heart; viewer = inventory.player; this.returnToPattern=returnToPattern;
        this.footAreaEditor = footAreaEditor;
        this.footAreaReveal = footAreaReveal;
        this.footAreas = footAreas;
        if (heart != null && heart.isControlCore()) initialPage = 0;
        else initialPage = page == HIT_EFFECT_PAGE ? page : Math.clamp(page, 0, heart != null && heart.isSurvivalCore() ? 2 : 6);
        addonPages = heart == null ? List.of() : CoreSettingsRegistry.pages(heart.addonSettingsCore());
        for (var addon : addonPages) addonPageIds.add(StringTag.valueOf(addon.id().toString()));
        addSlot(new Slot(snapshot, 0, -10000, -10000) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean isActive() { return false; }
        }); refresh();
    }
    public CompoundTag snapshot() { return snapshot.getItem(0).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag(); }
    private void refresh() {
        if (heart == null) return;
        var tag = new CompoundTag();
        tag.putBoolean("Ready", true);
        tag.putInt("InitialPage", initialPage);
        if (returnToPattern) tag.putBoolean("ReturnToPattern",true);
        if (footAreas) tag.putBoolean("FootAreas", true);
        if (footAreaEditor != null) tag.putUUID("FootAreaEditor", footAreaEditor);
        if (footAreaReveal != null) tag.putUUID("FootAreaReveal", footAreaReveal);
        tag.putString("ownerName", heart.relations().ownerName());
        tag.putString("RelationStatus", relationStatus);
        tag.putBoolean("Editable", heart.canEdit(viewer));
        if (!addonPageIds.isEmpty()) tag.put("AddonPages", addonPageIds);
        if (addonPage != null) {
            tag.putString("AddonPage", addonPage.id().toString());
            var values = new CompoundTag();
            for (var setting : addonPage.settings()) {
                if (setting.kind() == CoreSetting.Kind.CHOICE) {
                    values.putString(setting.key(), heart.addonChoiceValue(addonPage, setting));
                } else {
                    values.putDouble(setting.key(), heart.addonSettingValue(addonPage, setting));
                }
            }
            tag.put("AddonValues", values);
        }
        if (heart.isControlCore()) {
            tag.putBoolean("ControlCore", true);
            tag.putBoolean("LiveControls", heart.canEdit(viewer));
            if (viewer instanceof ServerPlayer player) {
                var relations = heart.relations();
                tag.putBoolean("TargetRelations", true);
                tag.put("Relations", relations.save());
                tag.put("Factions", FactionRegistry.get(player.server).assignmentSnapshot(player, relations.faction()));
            }
            writeSnapshot(tag);
            return;
        }
        tag.putInt("FactionCreationLimit", dev.sablelife.SableLifeServerConfig.maximumFactionsPerPlayer());
        if (viewer instanceof ServerPlayer sp) {
            var registry = FactionRegistry.get(sp.server);
            tag.putBoolean("CreatesServerFaction", FactionRegistry.serverAdmin(sp));
            tag.put("Relations", heart.relations().save());
            tag.put("Factions", registry.snapshot(sp));
            var players = new ListTag();
            for (var player : sp.server.getPlayerList().getPlayers()) {
                var row = new CompoundTag();
                row.putUUID("Id", player.getUUID());
                row.putString("Name", player.getGameProfile().getName());
                players.add(row);
            }
            tag.put("Players", players);
            if (inspectedFaction != null) tag.put("FactionDetail", registry.detail(sp, inspectedFaction));
            var blueprint = blueprintSnapshot(sp, registry);
            if (!blueprint.isEmpty()) tag.put("BlueprintFactionView", blueprint);
        }
        tag.putInt("targetPriority",heart.relations().priority());
        tag.putInt(CoreRelations.RANDOM_MAX, heart.relations().randomMax());
        tag.putInt(CoreRelations.RANDOM_TICKS, heart.relations().randomTicks());
        tag.putInt("targetSort", heart.relations().targetSort());
        tag.putBoolean("targetDamagePriority", heart.relations().targetDamagePriority());
        tag.putInt("targetDamageDuration", heart.relations().targetDamageDuration());
        tag.putInt("targetDamageCooldown", heart.relations().targetDamageCooldown());
        if (heart.supportsOverride() && viewer.isCreative()) {
            var settings = heart.overrideSettings();
            tag.putBoolean("OverrideAvailable", true);
            tag.putBoolean("OverrideEditable", heart.canEditOverride(viewer));
            tag.putBoolean(CoreOverrideSettings.ENABLED, settings.enabled());
            tag.putInt(CoreOverrideSettings.CHARGE, settings.chargeSeconds());
            tag.putInt(CoreOverrideSettings.DURATION, settings.durationSeconds());
            tag.putInt(CoreOverrideSettings.COOLDOWN, settings.cooldownSeconds());
            tag.putInt(CoreOverrideSettings.OUTPUT_CHANNEL, settings.outputChannel());
            tag.putInt(OVERRIDE_PROTECTION_COUNT, settings.protectedModules().size());
            if (overrideProtectionView && settings.enabled() && heart.canEditOverride(viewer)) {
                tag.put(OVERRIDE_PROTECTION_ROWS, overrideModuleRows(settings.protectedModules()));
            }
        }
        if(heart.isSurvivalCore()){
            tag.putInt("ActivationTokenRate",dev.sablelife.SableLifeServerConfig.activationTokenRate());
            tag.putFloat("CurrentLife",heart.health().current());
        }
        tag.putBoolean("SurvivalCore",heart.isSurvivalCore());tag.putBoolean("ReleaseAllowed",viewer.isCreative()&&!heart.isControlCore());
        tag.putBoolean("LiveControls", heart.canToggleBreaking(viewer));
        if (!heart.isControlCore()) {
            tag.putUUID("BossRevision",heart.presentation().revision());
            tag.putString("BossDesign",heart.presentation().json());
            tag.putBoolean("BossInvalid",!heart.presentation().valid());
        }
        tag.putString("name", heart.creatureName()); tag.putFloat("health", heart.health().maximum());
        tag.putDouble("delay", heart.health().deathDelay() / 20.); tag.putInt("xp", heart.displayedExperience());tag.putBoolean("xpLevels",heart.deathExperienceLevels());tag.putInt("xpPoints",heart.deathExperience());
        var protection = heart.explosionPolicy();
        tag.putBoolean("explosion", protection.allowsDestruction(heart.allowExplosion()));
        tag.putBoolean("ExplosionLocked", protection != dev.sablelife.SableLifeServerConfig.ExplosionProtection.PLAYER_CHOICE);
        tag.putInt("MiningMode",heart.miningMode()); tag.putBoolean("miningDrops", heart.miningDrops()); tag.putBoolean("bossbar", heart.showBossBar());
        tag.putBoolean("limbCleanup", heart.limbCleanup().enabled()); tag.putInt("limbCleanupDelay", heart.limbCleanup().delay());
        tag.putInt("limbCleanupMode",heart.limbCleanup().mode());
        tag.putBoolean("killHeal",heart.killHeal());tag.putBoolean("survivalInteraction",heart.allowSurvivalInteraction());tag.putBoolean("lifeAttacks",heart.allowLifeAttacks());tag.putInt("bossbarColor",heart.bossBarColor().ordinal());
        tag.putInt("voidDeathHeight",heart.voidDeathHeight());tag.putBoolean("VoidDeathDefault",heart.defaultVoidDeathHeight());
        tag.putBoolean("forceChunkLoading",heart.forceChunkLoading());tag.putBoolean("ChunkLoadingEditable",heart.canEditChunkLoading(viewer));
        tag.putString("ChunkLoadingStatus",dev.sablelife.ownership.CoreChunkLoading.status(heart));tag.putInt("ChunkLoadingCount",dev.sablelife.ownership.CoreChunkLoading.count(heart));
        tag.putDouble("regenPercent",heart.regenPercentPerSecond());tag.putDouble("regen",heart.regenPerSecond()); tag.putDouble("regenDelay",heart.regenDelay()/20.);
        heart.hitImmunity().snapshot(tag);
        tag.putDouble("knockbackResistance",heart.knockbackResistance());
        var crush=heart.terrainSettings();tag.put("Crush",crush.save());tag.putBoolean("crushEnabled",crush.enabled());tag.putBoolean("crushFloor",crush.floor());tag.putBoolean("crushDebris",crush.debris());tag.putBoolean("crushDrops",crush.drops());tag.putDouble("crushDelay",crush.delay()/20.);
        tag.putInt("crushDisableChannel", crush.disableChannel());
        var defense=heart.adaptiveDefense();tag.putBoolean("defenseEnabled",defense.enabled());tag.putDouble("defenseThreshold",defense.threshold());tag.putDouble("defenseMaximum",defense.maximum());tag.putDouble("defenseWindow",defense.window()/20.);tag.putDouble("DefenseDps",defense.dps());tag.putDouble("DefenseReduction",defense.reduction()*100);
        tag.putString("State", heart.health().state().name());
        var hit = heart.hitPresentation();
        tag.putInt("HitParticleTypes", hit.particleSelection().particles().size());
        tag.putInt("hitParticleCount", hit.count());
        tag.putDouble("hitParticleSpread", hit.spread());
        for (var key : java.util.List.of("deathParticle", "deathSound", "deathSoundLast")) tag.putString(key, heart.deathPresentation().text(key));
        if (tag.getBoolean("LiveControls")) {
            tag.put("deathEntries",dev.sablelife.module.ModuleParticles.saveEntries(heart.deathPresentation().particleSelection().particleEntries()));
            if (!heart.isSurvivalCore())
                tag.put("vanishEntries",dev.sablelife.module.ModuleParticles.saveEntries(heart.removalPresentation().particleSelection().particleEntries()));
        }
        for (String key:DeathPresentation.ROCKET_KEYS) tag.putInt(key,(int)heart.deathPresentation().value(key));
        tag.putInt("DeathParticleCount",heart.deathPresentation().particleSelection().particles().size());
        for (var key : java.util.List.of("deathCount", "deathSpread", "deathDuration", "deathScale", "deathVolume", "deathPitch", "deathRadius", "deathEffectRadius", "deathPattern", DeathPresentation.OFFSET_Y))
            tag.putDouble(key, heart.deathPresentation().value(key));
        tag.putInt("VanishParticleCount",heart.removalPresentation().particleSelection().particles().size());
        for(var suffix:java.util.List.of("Sound","SoundLast"))tag.putString("vanish"+suffix,heart.removalPresentation().text("death"+suffix));
        for(var suffix:java.util.List.of("Count","Spread","Volume","Pitch","Radius","Pattern"))tag.putDouble("vanish"+suffix,heart.removalPresentation().value("death"+suffix));
        for(String key:java.util.List.of("deathSound")){
            tag.putInt(key+"Count",heart.deathPresentation().soundTimeline(key).rows().size());tag.putInt("vanish"+key.substring(5)+"Count",heart.removalPresentation().soundTimeline(key).rows().size());
        }
        writeSnapshot(tag);
    }
    private ListTag overrideModuleRows(Set<UUID> selected) {
        int revision = heart.modules().revision();
        if (overrideModulesRevision == revision && selectedOverrideModules.equals(selected)) return overrideModuleRows;
        var rows = new ListTag();
        var modules = heart.modules().all();
        for (int index = 0; index < modules.size(); index++) {
            var module = modules.get(index);
            var row = new CompoundTag();
            row.putUUID("Id", module.id());
            row.putInt("Number", index + 1);
            row.putString("Name", module.name());
            row.putString("Type", module.type());
            row.putBoolean("Selected", selected.contains(module.id()));
            rows.add(row);
        }
        overrideModulesRevision = revision;
        selectedOverrideModules = selected;
        overrideModuleRows = rows;
        return rows;
    }

    private void writeSnapshot(CompoundTag tag) {
        var stack = new ItemStack(Items.PAPER);
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        snapshot.setItem(0, stack);
    }
    @Override public void broadcastChanges() {
        if (heart != null && (!heart.isControlCore() || heart.getLevel().getGameTime() % 5 == 0)) refresh();
        super.broadcastChanges();
    }
    @Override public boolean stillValid(Player player) {
        return heart == null || heart.canAccessEditor(player)
            && heart.editorInRange(player, 64);
    }
    private long lastBossEdit=Long.MIN_VALUE;
    public boolean applyBossDesign(Player player,UUID revision,String text) {
        if (heart==null || player!=viewer || player.containerMenu!=this || !stillValid(player)) return false;
        long now=player.level().getGameTime();
        if(now==lastBossEdit) return false;
        lastBossEdit=now;
        boolean accepted=heart.editAppearance(player,revision,text);
        refresh();
        super.broadcastChanges();
        return accepted;
    }
    public boolean action(Player player, String key, double value, String text) {
        if (heart == null || !stillValid(player)) return false;
        if (key.equals(ManualFootProtection.MARK) || key.equals(ManualFootProtection.PREVIEW)
                || key.equals(ManualFootProtection.REMOVE) || key.equals(ManualFootProtection.SAVE)
                || key.equals(ManualFootProtection.SAVE_MODE)) {
            if (player != viewer || !ManualFootProtection.action(heart, player, key, value, text)) return false;
            if (key.equals(ManualFootProtection.REMOVE) || key.equals(ManualFootProtection.SAVE)
                    || key.equals(ManualFootProtection.SAVE_MODE)) { refresh(); super.broadcastChanges(); }
            return true;
        }
        if (key.equals(CoreOverrideSettings.PROTECTION_VIEW) || key.equals(CoreOverrideSettings.PROTECT_MODULE)) {
            if (player != viewer || !heart.canEditOverride(player)) return false;
            if (key.equals(CoreOverrideSettings.PROTECTION_VIEW)) {
                if (!text.isEmpty() || value != 0 && (value != 1 || !heart.overrideSettings().enabled())) return false;
                overrideProtectionView = value == 1;
            } else if (!overrideProtectionView || !heart.editCore(player, key, value, text)) {
                return false;
            }
            refresh();
            sendAllDataToRemote();
            return true;
        }
        if (key.equals("addonPage") || key.equals("addonSetting") || key.equals("addonChoice")) {
            if (player != viewer) return false;
            boolean accepted = switch (key) {
                case "addonPage" -> value == 0 && selectAddonPage(text);
                case "addonChoice" -> value == 0 && heart.canEdit(player) && editAddonChoice(text);
                default -> heart.canEdit(player) && editAddonSetting(text, value);
            };
            if (accepted) {
                refresh();
                super.broadcastChanges();
            }
            return accepted;
        }
        if(key.startsWith("relation:")){boolean result=relations(player,key.substring(9),value,text);refresh();sendAllDataToRemote();return result;}
        if(key.equals("viewPage")){
            if (heart.isControlCore() ? value != 0
                    : value != HIT_EFFECT_PAGE && (!Double.isFinite(value) || value < 0
                            || value > (heart.isSurvivalCore() ? 2 : 6) || value != Math.rint(value))) return false;
            if (addonPage != null) {
                addonPage = null;
                refresh();
                super.broadcastChanges();
            }
            dev.sablelife.module.CoreEditorPosition.remember(heart,player.getUUID(),dev.sablelife.module.CoreEditorPosition.Section.SETTINGS,(int)value);return true;
        }
        if (heart.isControlCore() && !key.equals("ownerName")) return false;
        if(key.equals("release"))return CoreRelease.release(heart,player);
        if(key.equals("deathPreview")||key.equals("vanishPreview")){
            if(!heart.canToggleBreaking(player)||heart.isSurvivalCore()&&key.equals("vanishPreview"))return false;
            dev.sablelife.module.CoreEditorPosition.remember(heart,player.getUUID(),dev.sablelife.module.CoreEditorPosition.Section.SETTINGS,key.equals("vanishPreview")?3:2);
            player.closeContainer();return heart.editCore(player,key,value,text);
        }
        if(key.startsWith("soundEditor:")){
            String target=key.substring(12);boolean removal=target.startsWith("vanish");
            if(removal&&heart.isSurvivalCore())return false;
            return dev.sablelife.sound.SoundTimelineMenu.open(player,heart,null,removal?"death"+target.substring(6):target,removal?"vanish":"death");
        }
        boolean result = heart.editCore(player, key, value, text); refresh(); sendAllDataToRemote(); return result;
    }

    private boolean selectAddonPage(String id) {
        if (id.isEmpty()) {
            addonPage = null;
            return true;
        }
        for (var page : addonPages) {
            if (page.id().toString().equals(id) && page.cores().contains(heart.addonSettingsCore())) {
                addonPage = page;
                return true;
            }
        }
        return false;
    }

    private boolean editAddonSetting(String address, double value) {
        var setting = findAddonSetting(address, address.length());
        return setting != null && heart.setAddonSettingValue(addonPage, setting, value);
    }

    private boolean editAddonChoice(String address) {
        int endOfSetting = address.lastIndexOf('|');
        var setting = findAddonSetting(address, endOfSetting);
        return setting != null && heart.setAddonChoiceValue(addonPage, setting, address.substring(endOfSetting + 1));
    }

    private @Nullable CoreSetting findAddonSetting(String address, int endOfSetting) {
        int separator = address.indexOf('|');
        if (addonPage == null || separator < 0 || separator >= endOfSetting
                || !addonPage.id().toString().equals(address.substring(0, separator))
                || !addonPage.cores().contains(heart.addonSettingsCore())) return null;
        return addonPage.setting(address.substring(separator + 1, endOfSetting));
    }
    private void refreshBlueprintRevision() {
        var source = heart.relations().blueprintFaction();
        var local = heart.relations().faction();
        if (!Objects.equals(source, blueprintSource) || !Objects.equals(local, blueprintLocal)) {
            blueprintRevision++;
            blueprintSource = source;
            blueprintLocal = local;
        }
    }

    private CompoundTag blueprintSnapshot(ServerPlayer player, FactionRegistry registry) {
        refreshBlueprintRevision();
        var view = new CompoundTag();
        if (blueprintSource == null) return view;
        view.putInt("Revision", blueprintRevision);
        if (registry.contains(blueprintLocal)) view.putUUID("Bound", blueprintLocal);
        var suggested = registry.resolveBlueprintFaction(player, blueprintSource);
        if (suggested != null) view.putUUID("Suggested", suggested);
        view.putString("CreatedName", registry.suggestBlueprintFactionName(blueprintSource));
        var allies = new ListTag();
        for (var ally : blueprintSource.allies()) {
            var row = new CompoundTag();
            row.putUUID("Id", ally.id());
            var mapped = registry.resolveBlueprintFaction(player, blueprintSource.sourceWorld(), ally.id());
            if (mapped != null) {
                row.putUUID("Mapped", mapped);
                row.putBoolean("Allied", registry.allied(blueprintLocal, mapped));
            }
            allies.add(row);
        }
        view.put("Allies", allies);
        return view;
    }

    private boolean blueprintAction(ServerPlayer player, FactionRegistry registry, String key, double value, String text) {
        int separator = key.lastIndexOf(':');
        relationStatus = "bp_rejected";
        if (separator < 0) return false;
        refreshBlueprintRevision();
        if (blueprintSource == null || Integer.parseInt(key.substring(separator + 1)) != blueprintRevision) {
            relationStatus = "bp_stale";
            return false;
        }
        switch (key.substring(0, separator)) {
            case "bp_bind" -> {
                var target = UUID.fromString(text);
                var current = registry.detail(player, target);
                if (!current.hasUUID("Id")) return false;
                if (value != factionFlags(current.getBoolean("Private"), current.getBoolean("FriendlyFire"), current.getBoolean("AlliedFire"))) {
                    relationStatus = "bp_stale";
                    return false;
                }
                if (!registry.bindBlueprintFaction(player, blueprintSource, target)) return false;
                heart.relations().bindBlueprintFaction(target);
                relationStatus = "bp_bound";
            }
            case "bp_create" -> {
                if (registry.contains(blueprintLocal) || registry.resolveBlueprintFaction(player, blueprintSource) != null) {
                    relationStatus = "bp_use_mapping";
                    return false;
                }
                if (!(value >= 0 && value <= 7 && value == Math.rint(value))) return false;
                int flags = (int) value;
                var creation = registry.createBlueprintFaction(player, blueprintSource, text,
                        (flags & 1) != 0, (flags & 2) != 0, (flags & 4) != 0);
                if (creation.id() == null) {
                    if (creation.error().startsWith("faction_")) relationStatus = creation.error();
                    return false;
                }
                heart.relations().bindBlueprintFaction(creation.id());
                relationStatus = "bp_bound";
            }
            case "bp_clear" -> {
                heart.relations().clearBlueprintFaction();
                relationStatus = "bp_cleared";
            }
            case "bp_ally" -> {
                var ids = text.split("\\|", -1);
                if (ids.length != 2 || blueprintLocal == null) return false;
                var sourceAlly = UUID.fromString(ids[0]);
                var expected = UUID.fromString(ids[1]);
                var mapped = registry.resolveBlueprintFaction(player, blueprintSource.sourceWorld(), sourceAlly);
                if (!expected.equals(mapped)) {
                    relationStatus = "bp_stale";
                    return false;
                }
                if (!registry.confirmBlueprintAlliance(player, blueprintSource, blueprintLocal, sourceAlly)) return false;
                relationStatus = registry.allied(blueprintLocal, mapped) ? "bp_ally_done" : "bp_ally_requested";
            }
            default -> { return false; }
        }
        heart.setChanged();
        return true;
    }

    public static int factionFlags(boolean privateFaction, boolean friendlyFire, boolean alliedFire) {
        return (privateFaction ? 1 : 0) | (friendlyFire ? 2 : 0) | (alliedFire ? 4 : 0);
    }

    private boolean relations(Player player,String key,double value,String text){
        boolean controlCore = heart.isControlCore();
        if (!(player instanceof ServerPlayer sp) || (controlCore
                ? !heart.canEdit(player) || !CONTROL_RELATIONS.contains(key)
                : !heart.canToggleBreaking(player))) {
            relationStatus = "denied";
            return false;
        }
        var registry=FactionRegistry.get(sp.server);boolean result=false;
        if (key.startsWith("bp_")) {
            try { return blueprintAction(sp, registry, key, value, text); }
            catch (IllegalArgumentException ignored) { relationStatus = "bp_rejected"; return false; }
        }
        try{switch(key){
            case "excludeName"->{result=heart.relations().exclude(text);relationStatus=result?"player_added":"invalid_name";}
            case "removeName"->result=heart.relations().remove(text);
            case "excludeMob"->{result=heart.relations().excludeMob(text);relationStatus=result?"mob_added":"invalid_mob";}
            case "removeMob"->result=heart.relations().removeMob(text);
            case "prioritizeMob"->{result=heart.relations().prioritizeMob(text);relationStatus=result?"priority_added":"invalid_mob";}
            case "removePriorityMob"->result=heart.relations().removePriorityMob(text);
            case "create" -> {
                relationStatus = registry.creationError(sp, text);
                if (relationStatus.isEmpty()) {
                    var id = FactionRegistry.serverAdmin(sp) ? registry.createServerManaged(sp, text) : registry.create(sp, text);
                    if (id != null) {
                        heart.relations().faction(id);
                        result = true;
                    }
                    relationStatus = result ? "updated" : "denied";
                }
            }
            case "join" -> {
                var id = UUID.fromString(text);
                if (controlCore) {
                    result = registry.canAssign(sp, id);
                    if (result) heart.relations().bindBlueprintFaction(id);
                } else if (registry.serverManaged(id) ? registry.canAssign(sp, id) : registry.joinPlayer(sp, id)) {
                    heart.relations().faction(id);
                    result = true;
                }
            }
            case "leave"->{heart.relations().faction(null);result=true;}
            case "friendlyFire"->result=registry.toggle(sp,java.util.UUID.fromString(text));
            case "delete"->result=registry.delete(sp,java.util.UUID.fromString(text));
            case "select"->{var id=java.util.UUID.fromString(text);if(registry.contains(id)){inspectedFaction=id;result=true;}}
            case "privacy"->result=registry.privacy(sp,java.util.UUID.fromString(text));
            case "alliedFire"->result=registry.alliedFire(sp,java.util.UUID.fromString(text));
            case "joinPlayer"->result=registry.joinPlayer(sp,java.util.UUID.fromString(text));
            case "accept"->result=registry.accept(sp,java.util.UUID.fromString(text));
            case "decline"->result=registry.decline(sp,java.util.UUID.fromString(text));
            case "leavePlayer"->result=registry.removeMember(sp,java.util.UUID.fromString(text),sp.getUUID());
            case "invite","removeMember","revoke","requestAlliance","acceptAlliance","endAlliance"->{
                var values=text.split("\\|",2);if(values.length!=2)break;var id=java.util.UUID.fromString(values[0]);
                result=switch(key){
                    case "invite"->registry.invite(sp,id,values[1]);
                    case "removeMember"->registry.removeMember(sp,id,java.util.UUID.fromString(values[1]));
                    case "revoke"->registry.revoke(sp,id,java.util.UUID.fromString(values[1]));
                    case "requestAlliance"->registry.requestAlliance(sp,id,java.util.UUID.fromString(values[1]));
                    case "acceptAlliance"->registry.acceptAlliance(sp,id,java.util.UUID.fromString(values[1]));
                    default->registry.endAlliance(sp,id,java.util.UUID.fromString(values[1]));
                };
            }
        }}catch(IllegalArgumentException ignored){}
        if(!key.equals("excludeName")&&!key.equals("removeName")&&!key.equals("excludeMob")&&!key.equals("prioritizeMob")
                &&!key.equals("create"))relationStatus=result?"updated":"denied";
        if(result)heart.setChanged();return result;
    }
    @Override public boolean clickMenuButton(Player player, int button) {
        if (heart == null || !stillValid(player) || heart.isControlCore() && button != 0) return false;
        switch (button) {
            case 0 -> heart.openDashboard(player);
            case 1 -> heart.openWireless(player);
            case 2 -> heart.openDeathLootMenu(player);
            case 3 -> player.closeContainer();
            case 4, 5, 6, DEATH_PATTERN_PARTICLES, VANISH_PATTERN_PARTICLES -> {
                if(!heart.canToggleBreaking(player)||(button==5||button==VANISH_PATTERN_PARTICLES)&&heart.isSurvivalCore()) return false;
                player.openMenu(new SableLifeMenuProvider((id,inventory,ignored)->switch(button){
                    case DEATH_PATTERN_PARTICLES,VANISH_PATTERN_PARTICLES ->
                        dev.sablelife.module.EffectSelectionMenu.pattern(id,inventory,heart,button==VANISH_PATTERN_PARTICLES);
                    case 5 -> dev.sablelife.module.EffectSelectionMenu.removal(id,inventory,heart);
                    case 6 -> dev.sablelife.module.EffectSelectionMenu.hit(id,inventory,heart);
                    default -> dev.sablelife.module.EffectSelectionMenu.death(id,inventory,heart);
                },net.minecraft.network.chat.Component.translatable("particles.sablelife.title")));
            }
            default -> { return false; }
        }
        return true;
    }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
