package dev.sablelife.heart;

import com.mojang.logging.LogUtils;
import dev.sablelife.SableLife;
import dev.sablelife.api.core.CoreActivatedEvent;
import dev.sablelife.api.core.CoreDeathEvent;
import dev.sablelife.api.core.CoreReleasedEvent;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.api.module.ModuleDefinition.Core;
import dev.sablelife.module.ArmorWeakPoint;
import dev.sablelife.module.InteractionStock;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.combat.RecentIncomingDamage;
import dev.sablelife.combat.ImpactKind;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.ownership.BodyOwnership;
import dev.sablelife.ownership.LifeLifecycle;
import dev.sablelife.ownership.LoadedCoreIndex;
import dev.sablelife.module.SableLifeMenuProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.world.BossEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import java.util.List;
import java.util.UUID;
import java.util.HashSet;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidType;
import org.jetbrains.annotations.Nullable;

public final class HeartBlockEntity extends com.simibubi.create.content.decoration.copycat.CopycatBlockEntity {
    public static final float DEFAULT_MAX_HEALTH = 100;
    public static final int DEFAULT_DEATH_DELAY = 60;
    private static final String ADDON_SETTINGS_TAG = "AddonCoreSettings";
    private HeartHealth health = new HeartHealth(DEFAULT_MAX_HEALTH, DEFAULT_DEATH_DELAY);
    private UUID creatureId = UUID.randomUUID();
    public static final String REMOTE_ID_TAG = "CoreRemoteId";
    private UUID remoteId;
    private final CoreRelations relations=new CoreRelations();
    public CoreRelations relations(){return relations;}
    private @Nullable Tag addonSettings;
    private CoreOverrideSettings overrideSettings = CoreOverrideSettings.DEFAULTS;
    public CoreOverrideSettings overrideSettings() { return overrideSettings; }
    void overrideChannelDeleted(int index) { overrideSettings = overrideSettings.channelDeleted(index); }

    public boolean overrideProtectionActive() {
        return overrideSettings.enabled() && modules.anyTriggered(overrideSettings.protectedModules(), this);
    }

    public void overrideModuleRemoved(UUID module) {
        var edited = overrideSettings.protect(module, false);
        if (edited != overrideSettings) {
            overrideSettings = edited;
            setChanged();
        }
    }

    private boolean protectOverrideModule(Player player, double value, String text) {
        if (!canEditOverride(player) || !overrideSettings.enabled() || value != 0 && value != 1
                || text.length() != CoreOverrideSettings.MODULE_ID_LENGTH) return false;
        UUID id;
        try {
            id = UUID.fromString(text);
        } catch (IllegalArgumentException invalidId) {
            return false;
        }
        if (!text.equalsIgnoreCase(id.toString()) || modules.find(id) == null) return false;
        var edited = overrideSettings.protect(id, value == 1);
        if (edited != overrideSettings) {
            overrideSettings = edited;
            setChanged();
        }
        return true;
    }

    public boolean supportsOverride() { return getBlockState().is(SableLife.HEART.get()); }

    public boolean canEditOverride(Player player) {
        return supportsOverride() && player.isCreative() && canAccessEditor(player) && canToggleBreaking(player);
    }

    private void loadOverrideSettings(CompoundTag tag) {
        overrideSettings = supportsOverride() ? CoreOverrideSettings.load(tag.getCompound(CoreOverrideSettings.TAG))
                : CoreOverrideSettings.DEFAULTS;
    }

    Core addonSettingsCore() {
        if (isControlCore()) return Core.REDSTONE;
        return isSurvivalCore() ? Core.SURVIVAL : Core.HEART;
    }

    /** Accessed by the public CoreSettingsRegistry. */
    public double addonSettingValue(ResourceLocation id, String key) {
        var page = CoreSettingsRegistry.find(id);
        var setting = availableAddonSetting(page, key);
        if (setting == null || setting.kind() == CoreSetting.Kind.CHOICE) {
            throw new IllegalArgumentException("Unavailable numeric core setting " + id + "/" + key);
        }
        return addonSettingValue(page, setting);
    }

    /** Accessed by the public CoreSettingsRegistry. */
    public String addonChoiceValue(ResourceLocation id, String key) {
        var page = CoreSettingsRegistry.find(id);
        var setting = availableAddonSetting(page, key);
        if (setting == null || setting.kind() != CoreSetting.Kind.CHOICE) {
            throw new IllegalArgumentException("Unavailable choice core setting " + id + "/" + key);
        }
        return addonChoiceValue(page, setting);
    }

    private @Nullable CoreSetting availableAddonSetting(@Nullable CoreSettingsPage page, String key) {
        return page != null && page.cores().contains(addonSettingsCore()) ? page.setting(key) : null;
    }

    double addonSettingValue(CoreSettingsPage page, CoreSetting setting) {
        var values = savedAddonPage(page);
        if (values != null && values.contains(setting.key(), Tag.TAG_ANY_NUMERIC)) {
            double value = values.getDouble(setting.key());
            if (setting.accepts(value)) return value;
        }
        return setting.initial();
    }

    String addonChoiceValue(CoreSettingsPage page, CoreSetting setting) {
        var values = savedAddonPage(page);
        if (values != null && values.contains(setting.key(), Tag.TAG_STRING)) {
            String value = values.getString(setting.key());
            if (setting.accepts(value)) return value;
        }
        return setting.initialChoice();
    }

    private @Nullable CompoundTag savedAddonPage(CoreSettingsPage page) {
        return addonSettings instanceof CompoundTag saved
                && saved.get(page.id().toString()) instanceof CompoundTag values ? values : null;
    }

    boolean setAddonSettingValue(CoreSettingsPage page, CoreSetting setting, double value) {
        if (!setting.accepts(value)) return false;
        var values = savedAddonPage(page);
        if (values == null) values = new CompoundTag();
        String key = setting.key();
        if (values.contains(key, Tag.TAG_ANY_NUMERIC) && values.getDouble(key) == value) return true;
        values.putDouble(key, value);
        saveAddonPage(page, values);
        return true;
    }

    boolean setAddonChoiceValue(CoreSettingsPage page, CoreSetting setting, String value) {
        if (!setting.accepts(value)) return false;
        var values = savedAddonPage(page);
        if (values == null) values = new CompoundTag();
        String key = setting.key();
        if (values.contains(key, Tag.TAG_STRING) && values.getString(key).equals(value)) return true;
        values.putString(key, value);
        saveAddonPage(page, values);
        return true;
    }

    private void saveAddonPage(CoreSettingsPage page, CompoundTag values) {
        var data = addonSettings instanceof CompoundTag saved ? saved : new CompoundTag();
        data.put(page.id().toString(), values);
        addonSettings = data;
        setChanged();
    }

    private void loadAddonSettings(CompoundTag tag) {
        Tag stored = tag.get(ADDON_SETTINGS_TAG);
        addonSettings = stored == null ? null : stored.copy();
        if (stored == null) return;
        if (!(stored instanceof CompoundTag pages)) {
            LogUtils.getLogger().warn("Invalid addon core settings at {}; preserving data and using defaults", worldPosition);
            return;
        }
        for (String id : pages.getAllKeys()) {
            var pageId = ResourceLocation.tryParse(id);
            var page = pageId == null ? null : CoreSettingsRegistry.find(pageId);
            if (page == null || !page.cores().contains(addonSettingsCore())) continue;
            if (!(pages.get(id) instanceof CompoundTag values)) {
                LogUtils.getLogger().warn("Invalid core settings for page {} at {}; preserving data and using defaults", id, worldPosition);
                continue;
            }
            for (var setting : page.settings()) {
                String key = setting.key();
                if (!values.contains(key)) continue;
                boolean valid = setting.kind() == CoreSetting.Kind.CHOICE
                        ? values.contains(key, Tag.TAG_STRING) && setting.accepts(values.getString(key))
                        : values.contains(key, Tag.TAG_ANY_NUMERIC) && setting.accepts(values.getDouble(key));
                if (!valid) {
                    LogUtils.getLogger().warn("Invalid core setting {} on page {} at {}; preserving data and using the default",
                            key, id, worldPosition);
                }
            }
        }
    }

    private @Nullable RecentIncomingDamage receivedDamage;

    public double recentDamage(UUID attacker, long now) {
        return receivedDamage == null || !relations.targetDamagePriority() ? 0 : receivedDamage.score(attacker, now);
    }

    public Iterable<UUID> recentAttackers(long now) {
        return receivedDamage == null || !relations.targetDamagePriority() ? List.of() : receivedDamage.attackers(now);
    }

    public void clearRecentDamage() {
        receivedDamage = null;
        clearDamagePriorityCycle();
    }

    private UUID boundBody;
    private long damagePriorityUntil, damagePriorityReadyAt;

    private void startDamagePriorityCycle(long now) {
        if (now < damagePriorityReadyAt) return;
        damagePriorityUntil = now + 20L * relations.targetDamageDuration();
        damagePriorityReadyAt = damagePriorityUntil + 20L * relations.targetDamageCooldown();
    }

    private void clearDamagePriorityCycle() {
        damagePriorityUntil = 0;
        damagePriorityReadyAt = 0;
    }

    public boolean damagePriorityActive(long now) {
        return relations.targetDamagePriority() && now < damagePriorityUntil;
    }

    public long damagePriorityCooldown(long now) {
        return relations.targetDamagePriority() && now >= damagePriorityUntil && now < damagePriorityReadyAt
                ? damagePriorityReadyAt : 0;
    }

    public double targetDamageScore(UUID attacker, long now) {
        return damagePriorityActive(now) ? recentDamage(attacker, now) : 0;
    }

    private int pulseSignal;
    private boolean ownershipCaptured;
    public static final int MIN_VOID_DEATH_HEIGHT=-2048,MAX_VOID_DEATH_HEIGHT=2048;
    private Integer customVoidDeathHeight;
    public int voidDeathHeight(){return customVoidDeathHeight!=null?customVoidDeathHeight:level!=null?level.getMinBuildHeight():-64;}
    public boolean defaultVoidDeathHeight(){return customVoidDeathHeight==null;}
    private void loadVoidDeathHeight(CompoundTag tag){double value=tag.getDouble("VoidDeathHeight");customVoidDeathHeight=tag.contains("VoidDeathHeight",99)&&Double.isFinite(value)&&value==Math.rint(value)?(int)Math.clamp(value,MIN_VOID_DEATH_HEIGHT,MAX_VOID_DEATH_HEIGHT):null;}
    public boolean checkVoidDeath(){return level instanceof ServerLevel&&!isControlCore()&&!isSurvivalCore()&&health.state()==HeartState.ALIVE&&SableBodyProbe.toWorld(level,worldPosition.getCenter()).y<voidDeathHeight()&&forceDeath();}
    private boolean forceChunkLoading;
    public boolean forceChunkLoading(){return !isSurvivalCore()&&forceChunkLoading;}
    public boolean canEditChunkLoading(Player player){return !isControlCore()&&!isSurvivalCore()&&canAccessEditor(player)&&loadedAtPosition();}
    private int miningMode;
    private boolean miningDrops;
    private final dev.sablelife.ownership.DetachedLimbCleanup limbCleanup;
    public dev.sablelife.ownership.DetachedLimbCleanup limbCleanup() { return limbCleanup; }
    private boolean allowExplosion;
    private boolean allowLifeAttacks = true;
    private double knockbackResistance;
    public double knockbackResistance(){return knockbackResistance;}
    private final TerrainBreakSettings terrainSettings=new TerrainBreakSettings();
    private final TerrainBreaker terrainBreaker=new TerrainBreaker();
    public TerrainBreakSettings terrainSettings(){return terrainSettings;}
    public TerrainBreaker terrainBreaker(){return terrainBreaker;}
    private boolean killHeal;
    public boolean killHeal(){return killHeal;}
    public boolean healFromPlayerKill(){return killHeal&&!isControlCore()&&!isSurvivalCore()&&health.state()==HeartState.ALIVE&&operational()&&adjustOwnHealth(health.maximum(),false);}
    private boolean allowSurvivalInteraction;
    public boolean allowSurvivalInteraction(){return isSurvivalCore()||allowSurvivalInteraction;}
    private final HitImmunity hitImmunity = new HitImmunity();
    public HitImmunity hitImmunity() { return hitImmunity; }
    private final AdaptiveDefense adaptiveDefense=new AdaptiveDefense();
    public AdaptiveDefense adaptiveDefense(){return adaptiveDefense;}
    private CompoundTag defenseConfiguration(){var tag=new CompoundTag();tag.putBoolean("Enabled",adaptiveDefense.enabled());tag.putDouble("Threshold",adaptiveDefense.threshold());tag.putDouble("Maximum",adaptiveDefense.maximum());tag.putInt("Window",adaptiveDefense.window());return tag;}
    private void loadDefense(CompoundTag parent){
        hitImmunity.load(parent);
        double resistance=parent.getDouble("KnockbackResistance");knockbackResistance=Double.isFinite(resistance)?Math.clamp(resistance,0,100):0;var tag=parent.getCompound("AdaptiveDefense");double threshold=tag.contains("Threshold")?tag.getDouble("Threshold"):100,maximum=tag.contains("Maximum")?tag.getDouble("Maximum"):80;int window=tag.contains("Window")?tag.getInt("Window"):20;
        if(!adaptiveDefense.configure(tag.getBoolean("Enabled"),threshold,maximum,window))adaptiveDefense.configure(false,100,80,20);adaptiveDefense.reset();}
    private float regenPerSecond;
    private double regenPercentPerSecond;
    public double regenPercentPerSecond(){return regenPercentPerSecond;}
    private int regenDelay = 100, regenWait, regenProgress;
    public float regenPerSecond() { return regenPerSecond; }
    public int regenDelay() { return regenDelay; }
    private void loadRegen(CompoundTag tag) {
        double percent=tag.getDouble("RegenPercentPerSecond");regenPercentPerSecond=Double.isFinite(percent)?Math.clamp(percent,0,100):0;
        float rate=tag.getFloat("RegenPerSecond"); regenPerSecond=Float.isFinite(rate) ? Math.clamp(rate,0,1000000) : 0;
        regenDelay=tag.contains("RegenDelay") ? Math.clamp(tag.getInt("RegenDelay"),0,12000) : 100;
        regenWait=Math.clamp(tag.getInt("RegenWait"),0,12000); regenProgress=Math.clamp(tag.getInt("RegenProgress"),0,19);
    }
    public void tickRegeneration() {
        if (health.state()!=HeartState.ALIVE || regenPerSecond<=0&&regenPercentPerSecond<=0) { regenProgress=0; return; }
        if (regenWait>0) { regenWait--; setChanged(); return; }
        setChanged();
        if (++regenProgress>=20) { regenProgress=0; if(heal((float)(regenPerSecond+health.maximum()*regenPercentPerSecond/100))) changed(); }
    }
    private final int[] deathChances = new int[27], deathWeights = new int[27];
    private boolean deathWeighted;
    private int deathRolls = 1;
    { java.util.Arrays.fill(deathChances,100); java.util.Arrays.fill(deathWeights,100); }
    private boolean showBossBar;
    private BossEvent.BossBarColor bossBarColor=BossEvent.BossBarColor.RED;
    private String creatureName = "";
    private ServerBossEvent bossBar;
    private final dev.sablelife.boss.BossPresentation presentation=new dev.sablelife.boss.BossPresentation();
    dev.sablelife.boss.BossPresentation presentation(){return presentation;}
    boolean editAppearance(Player player,UUID expected,String text) {
        if(isControlCore() || !canToggleBreaking(player) || !canAccessEditor(player)
                || !presentation.valid() || !presentation.revision().equals(expected)) return false;
        try {
            presentation.set(dev.sablelife.boss.BossDesign.decode(text));
        } catch(IllegalArgumentException invalid) {return false;}
        bossBarColor=presentation.color();
        if(bossBar!=null) bossBar.setColor(bossBarColor);
        setChanged();
        return true;
    }
    private final HeartWireless wireless = new HeartWireless(this);
    private final dev.sablelife.module.HeartModules modules = new dev.sablelife.module.HeartModules(this);
    private final InteractionStock interactionStock = new InteractionStock(this);
    public InteractionStock interactionStock() { return interactionStock; }
    public dev.sablelife.module.HeartModules modules() { return modules; }

    private static final int BLUEPRINT_CONNECTION_SETTLE_TICKS = 5;
    private static final int BLUEPRINT_ACTIVATION_TIMEOUT = 100;
    private static final long BLUEPRINT_FACTION_WAIT = Long.MAX_VALUE;
    private long blueprintConnectionsSettleUntil = Long.MIN_VALUE;
    private long blueprintActivationDeadline = Long.MIN_VALUE;
    private long blueprintActivationEarliest = Long.MIN_VALUE;
    private boolean waitForBlueprintFaction;
    private final HashSet<UUID> blueprintConnections = new HashSet<>();
    private final java.util.Map<UUID, Vec3> blueprintWaypoints = new java.util.HashMap<>();

    public void blueprintPlaced() {
        if (level instanceof ServerLevel server) {
            blueprintConnectionsSettleUntil = server.getGameTime() + BLUEPRINT_CONNECTION_SETTLE_TICKS;
        }
    }

    public boolean blueprintConnectionsSettling() {
        return level instanceof ServerLevel server && server.getGameTime() < blueprintConnectionsSettleUntil;
    }

    public void expectBlueprintConnection(UUID body) {
        blueprintConnections.add(body);
    }

    public void deferBlueprintWaypoint(UUID module, Vec3 local) {
        if (Double.isFinite(local.lengthSqr())) blueprintWaypoints.put(module, local);
    }

    public boolean awaitingBlueprintActivation() { return blueprintActivationDeadline != Long.MIN_VALUE; }

    public boolean awaitingBlueprintFactionDecision() {
        return waitForBlueprintFaction && awaitingBlueprintActivation() && relations.hasPendingBlueprintFaction();
    }

    /** Called after the native placer has committed every recorded part. */
    public boolean activateAfterBlueprintPlacement(int placedParts) {
        return activateAfterBlueprintPlacement(placedParts, false);
    }

    public boolean activateAfterBlueprintPlacementWaitingForFaction(int placedParts) {
        return activateAfterBlueprintPlacement(placedParts, true);
    }

    private boolean activateAfterBlueprintPlacement(int placedParts, boolean waitForFaction) {
        if (!canActivateForRespawn()) return false;
        if (placedParts > 1 && blueprintConnections.isEmpty()) {
            // Legacy templates lack the saved chain. Allow unmarked joints time to publish too.
            blueprintActivationEarliest = blueprintConnectionsSettleUntil;
            for (var module : modules.all()) {
                for (var mark : module.storedAnchors()) blueprintConnections.add(mark.anchor().bodyId());
            }
        }
        waitForBlueprintFaction = waitForFaction;
        if (waitForBlueprintFaction && relations.hasPendingBlueprintFaction()) {
            blueprintActivationDeadline = BLUEPRINT_FACTION_WAIT;
        } else {
            if (blueprintWaypoints.isEmpty() && blueprintConnectionsReady()) return activateForRespawn();
            blueprintActivationDeadline = level.getGameTime() + BLUEPRINT_ACTIVATION_TIMEOUT;
        }
        dev.sablelife.ownership.LoadedCoreIndex.observe(this);
        setChanged();
        return true;
    }

    private boolean blueprintConnectionsReady() {
        if (level.getGameTime() < blueprintActivationEarliest) return false;
        var body = SableBodyProbe.inspect(level, worldPosition);
        return body.assembled() && body.otherHearts() == 0 && body.connectedBodies().containsAll(blueprintConnections);
    }

    private void finishBlueprintPlacement(ServerLevel server) {
        if (!blueprintWaypoints.isEmpty()) {
            var body = dev.ryanhcode.sable.Sable.HELPER.getContaining(server, worldPosition);
            if (body == null || body.isRemoved()) return;
            blueprintWaypoints.forEach((id, local) -> {
                var module = modules.find(id);
                if (module != null && (module.type().equals("linear_movement") || module.type().equals("navigation"))) {
                    module.arenaCenter(body.logicalPose().transformPosition(local), server.dimension().location().toString());
                }
            });
            blueprintWaypoints.clear();
            modules.changed();
            setChanged();
        }
        if (blueprintActivationDeadline == Long.MIN_VALUE) return;
        if (awaitingBlueprintFactionDecision()) {
            if (blueprintActivationDeadline != BLUEPRINT_FACTION_WAIT) {
                blueprintActivationDeadline = BLUEPRINT_FACTION_WAIT;
                setChanged();
            }
            return;
        }
        if (blueprintActivationDeadline == BLUEPRINT_FACTION_WAIT) {
            blueprintActivationDeadline = server.getGameTime() + BLUEPRINT_ACTIVATION_TIMEOUT;
            setChanged();
        }
        if (blueprintConnectionsReady() && activateForRespawn()) return;
        if (server.getGameTime() >= blueprintActivationDeadline) {
            blueprintActivationDeadline = Long.MIN_VALUE;
            blueprintActivationEarliest = Long.MIN_VALUE;
            waitForBlueprintFaction = false;
            blueprintConnections.clear();
            setChanged();
            com.mojang.logging.LogUtils.getLogger().warn("Blueprint core {} remained dormant because its structure was not ready", creatureId);
        }
    }
    private long combatMusicHits;
    public long combatMusicHits() { return combatMusicHits; }
    public boolean isControlCore(){return getBlockState().getBlock() instanceof RedstoneCoreBlock;}
    public boolean isSurvivalCore(){return getBlockState().getBlock() instanceof SurvivalLifeCoreBlock;}
    private long survivalTokenBalance;
    private final SurvivalFuel survivalFuel;
    private boolean pendingFuelClaim;
    public long survivalTokenBalance(){return survivalTokenBalance;}

    SurvivalFuel survivalFuel() { return survivalFuel; }
    public @Nullable SurvivalLiquidFuel survivalLiquidFuel() { return survivalFuel == null ? null : survivalFuel.liquid(); }

    boolean canRefuel() {
        return isSurvivalCore() && !pendingFuelClaim && !isRemoved()
                && level instanceof ServerLevel server && server.getServer().isSameThread()
                && (health.state() == HeartState.DORMANT || health.state() == HeartState.ALIVE);
    }

    SurvivalTokenTransfers.Claim takeFuelClaim(HolderLookup.Provider registries) {
        var claim = new SurvivalTokenTransfers.Claim(survivalTokenBalance, survivalFuel.save(registries, true));
        survivalTokenBalance = 0;
        survivalFuel.clearContent();
        survivalFuel.liquid().reset();
        survivalFuel.automatic(false);
        setChanged();
        return claim;
    }

    void beginFuelClaim() { pendingFuelClaim = true; }

    void finishFuelClaim(SurvivalTokenTransfers.Claim claim, HolderLookup.Provider registries) {
        pendingFuelClaim = false;
        if (claim == null) return;
        restoreTransferredTokens(claim.balance());
        survivalFuel.load(claim.fuel(), registries);
        setChanged();
    }

    void restoreTransferredTokens(long balance){
        if(balance<=0)return;
        survivalTokenBalance+=Math.min(balance,Long.MAX_VALUE-survivalTokenBalance);
        setChanged();
    }

    public boolean spendAttackTokens(long cost){
        if(cost==0)return true;
        if(!isSurvivalCore()||cost<0||cost>survivalTokenBalance)return false;
        survivalTokenBalance-=cost;
        setChanged();
        return true;
    }

    public void refundAttackTokens(long cost){
        if(cost<=0||!isSurvivalCore())return;
        survivalTokenBalance+=Math.min(cost,Long.MAX_VALUE-survivalTokenBalance);
        setChanged();
    }

    public boolean depositSurvivalTokens(Player player,net.minecraft.world.item.ItemStack stack){
        if(!canRefuel()||!canToggleBreaking(player))return false;
        long value=SurvivalTokens.depositValue(stack);
        if(value<=0||value>Long.MAX_VALUE-survivalTokenBalance)return false;
        survivalTokenBalance+=value;
        stack.setCount(0);
        setChanged();
        return true;
    }
    boolean settleRefuel(){
        if(!canRefuel())return false;
        long value=SurvivalTokens.inputValue(survivalFuel);
        if(value<=0||value>Long.MAX_VALUE-survivalTokenBalance)return false;
        survivalTokenBalance+=value;
        survivalFuel.clearContent();
        setChanged();
        return true;
    }
    boolean settleRefuel(FluidStack expectedFluid, SurvivalFluidPrices.Quote expectedQuote) {
        if (!canRefuel()) return false;
        var tank = survivalLiquidFuel();
        var fluid = tank.getFluid();
        var quote = SurvivalFluidPrices.quote(fluid, Long.MAX_VALUE);
        if (!FluidStack.matches(expectedFluid, fluid) || !quote.equals(expectedQuote)) return false;

        long solidValue = SurvivalTokens.inputValue(survivalFuel);
        long value = solidValue + quote.energy();
        if (value <= 0 || value > Long.MAX_VALUE - survivalTokenBalance) return false;
        if (quote.amount() > 0 && !tank.consume(fluid, quote.amount())) return false;
        survivalTokenBalance += value;
        if (solidValue > 0) survivalFuel.clearContent();
        setChanged();
        return true;
    }
    private void settleAutomaticRefuel() {
        if (!canRefuel()) return;
        if (!survivalFuel.isEmpty()) settleRefuel();

        var tank = survivalFuel.liquid();
        var fluid = tank.getFluid();
        if (fluid.getAmount() < FluidType.BUCKET_VOLUME) return;
        int value = SurvivalFluidPrices.price(fluid.getFluid());
        if (value <= 0 || value > Long.MAX_VALUE - survivalTokenBalance) return;
        if (!tank.consume(fluid, FluidType.BUCKET_VOLUME)) return;
        survivalTokenBalance += value;
        setChanged();
    }
    public boolean canAccessEditor(Player player) {
        if (isRemoved() || player.level() != level || player.isSpectator()) return false;
        if (player.isCreative()) return true;
        if (isSurvivalCore()) return player.getAbilities().mayBuild;
        if (isControlCore()) return dev.sablelife.ownership.BodyInteraction.allowed(player, worldPosition);
        return player.getAbilities().mayBuild && dev.sablelife.SableLifeServerConfig.allowSurvivalLifeCoreEditing();
    }
    private long checkedCoreTick=Long.MIN_VALUE;private boolean uniqueCore;
    public boolean operational(){
        if(!(level instanceof ServerLevel)||isRemoved())return false;
        if(checkedCoreTick!=level.getGameTime()){checkedCoreTick=level.getGameTime();var graph=SableBodyProbe.inspect(level,worldPosition);uniqueCore=graph.otherHearts()==0&&(!isControlCore()||graph.assembled());}
        return uniqueCore&&(isControlCore()||health.state()==HeartState.ALIVE);
    }
    public void openDashboard(Player player) {
        openDashboard(player, null);
    }
    public void openDashboard(Player player, dev.sablelife.module.HeartDashboardMenu.ConditionReturn conditionReturn) {
        if (!(level instanceof ServerLevel) || !canAccessEditor(player)) return;
        dev.sablelife.module.CoreEditorPosition.remember(this,player.getUUID(),dev.sablelife.module.CoreEditorPosition.Section.MODULES,0);
        player.openMenu(new SableLifeMenuProvider((id, inventory, ignored) ->
                new dev.sablelife.module.HeartDashboardMenu(id, inventory, this, conditionReturn), Component.translatable("dashboard.sablelife.title")));
    }
    public HeartWireless wireless() { return wireless; }
    public void openWireless(Player player) { openWireless(player,0); }
    public void openWireless(Player player,int channel) { openWireless(player,channel,-1); }
    public void openWireless(Player player,int channel,int outputRow) {
        if (!(level instanceof ServerLevel) || !canAccessEditor(player)) return;
        dev.sablelife.module.CoreEditorPosition.remember(this,player.getUUID(),dev.sablelife.module.CoreEditorPosition.Section.WIRELESS,0);
        player.openMenu(new SableLifeMenuProvider((id, inventory, ignored) -> new HeartWirelessMenu(id, inventory, this,channel,outputRow),
                Component.translatable("menu.sablelife.wireless")));
    }
    private ResourceLocation deathLoot = ResourceLocation.withDefaultNamespace("empty");
    private int deathExperience;
    private boolean deathExperienceLevels;
    private final DeathPresentation deathPresentation = new DeathPresentation();
    public DeathPresentation deathPresentation() { return deathPresentation; }
    private final DeathPresentation removalPresentation = new DeathPresentation(true);
    public DeathPresentation removalPresentation() { return removalPresentation; }
    private final HitPresentation hitPresentation = new HitPresentation();
    public HitPresentation hitPresentation() { return hitPresentation; }
    private boolean deathTemplateMode;
    private final net.minecraft.core.NonNullList<net.minecraft.world.item.ItemStack> deathTemplates =
            net.minecraft.core.NonNullList.withSize(27, net.minecraft.world.item.ItemStack.EMPTY);
    public boolean miningDrops() { return isSurvivalCore() || miningDrops; }
    public int miningMode(){return miningMode;}
    public boolean allowBreaking(){
        return isSurvivalCore()||miningMode==1||miningMode==2&&(health.state()==HeartState.DYING||health.state()==HeartState.DEAD);
    }
    private void readMiningMode(CompoundTag tag){
        miningMode=tag.contains("MiningMode",99)?Math.clamp(tag.getInt("MiningMode"),0,2):tag.getBoolean("AllowBreaking")?1:0;
    }
    private void writeMiningMode(CompoundTag tag){
        tag.putInt("MiningMode",miningMode);
        tag.putBoolean("AllowBreaking",miningMode==1);
    }
    public boolean allowExplosion() { return allowExplosion; }
    dev.sablelife.SableLifeServerConfig.ExplosionProtection explosionPolicy() {
        return isSurvivalCore() ? dev.sablelife.SableLifeServerConfig.survivalHeartCoreExplosionProtection()
                : dev.sablelife.SableLifeServerConfig.ExplosionProtection.PLAYER_CHOICE;
    }
    public boolean allowLifeAttacks() { return isSurvivalCore() || allowLifeAttacks; }
    public boolean acceptsLifeAttack(UUID attacker) { return attacker == null || !attacker.equals(creatureId) && allowLifeAttacks() && CoreRelations.damageAllowed(this,attacker); }
    public int chance(int slot) { return deathChances[slot]; }
    public int weight(int slot) { return deathWeights[slot]; }
    public int[] chances() { return deathChances.clone(); }
    public int[] weights() { return deathWeights.clone(); }
    public boolean weighted() { return deathWeighted; }
    public int rolls() { return deathRolls; }
    public boolean canEditTemplates(Player player) { return canEdit(player); }
    public boolean setLootTemplate(Player player,int slot,net.minecraft.world.item.ItemStack sample) { return setDeathTemplate(player,slot,sample); }
    public java.util.List<net.minecraft.world.item.ItemStack> lootTemplates() { return deathTemplates(); }
    public boolean adjustLootRule(Player player,int slot,int direction,boolean large) {
        if(!canEdit(player) || Math.abs(direction)!=1) return false;
        if(slot>=0 && slot<27 && !deathTemplates.get(slot).isEmpty()) {
            int[] rules=deathWeighted ? deathWeights : deathChances;
            rules[slot]=Math.clamp(rules[slot]+direction*(large?25:5),0,100);
        } else if(slot==31) deathWeighted=!deathWeighted;
        else if(slot==32) deathRolls=Math.clamp(deathRolls+direction*(large?5:1),1,27);
        else return false;
        deathTemplateMode=true; changed(); return true;
    }
    public boolean editLootRule(Player player,int slot,String key,double value){
        if(!canEdit(player)||!Double.isFinite(value)||value!=Math.rint(value))return false;
        switch(key){
            case "weighted"->{if(value<0||value>1)return false;deathWeighted=value==1;}
            case "rolls"->{if(value<1||value>27)return false;deathRolls=(int)value;}
            case "rule"->{if(slot<0||slot>=27||deathTemplates.get(slot).isEmpty()||value<0||value>100)return false;(deathWeighted?deathWeights:deathChances)[slot]=(int)value;}
            case "quantity"->{if(slot<0||slot>=27||deathTemplates.get(slot).isEmpty()||value<0||value>deathTemplates.get(slot).getMaxStackSize())return false;return setDeathTemplate(player,slot,value==0?net.minecraft.world.item.ItemStack.EMPTY:deathTemplates.get(slot).copyWithCount((int)value));}
            case "clear"->{if(slot<0||slot>=27)return false;return setDeathTemplate(player,slot,net.minecraft.world.item.ItemStack.EMPTY);}
            default->{return false;}
        }
        deathTemplateMode=true;changed();return true;
    }
    private void loadDeathRules(CompoundTag tag) {
        deathWeighted=tag.getBoolean("DeathWeighted"); deathRolls=tag.contains("DeathRolls")?Math.clamp(tag.getInt("DeathRolls"),1,27):1;
        var chances=tag.getIntArray("DeathChances"); var weights=tag.getIntArray("DeathWeights");
        for(int i=0;i<27;i++) { deathChances[i]=i<chances.length?Math.clamp(chances[i],0,100):100; deathWeights[i]=i<weights.length?Math.clamp(weights[i],0,100):100; }
    }
    public boolean showBossBar() { return showBossBar; }
    public BossEvent.BossBarColor bossBarColor(){return bossBarColor;}
    private void loadBossBarColor(CompoundTag tag){
        try{bossBarColor=BossEvent.BossBarColor.valueOf(tag.getString("BossBarColor"));}
        catch(IllegalArgumentException invalid){bossBarColor=BossEvent.BossBarColor.RED;}
        presentation.load(tag,bossBarColor);
        bossBarColor=presentation.color();
    }
    public String creatureName() { return creatureName; }
    public Component displayName() { return creatureName.isBlank() ? Component.translatable("entity.sablelife.creature") : CreatureNames.formatted(creatureName); }
    public ResourceLocation deathLoot() { return deathLoot; }
    public int deathExperience() { return deathExperience; }
    public boolean deathExperienceLevels(){return deathExperienceLevels;}
    public int displayedExperience(){return deathExperienceLevels?ExperienceUnits.levels(deathExperience):deathExperience;}
    public boolean deathTemplateMode() { return deathTemplateMode; }
    public java.util.List<net.minecraft.world.item.ItemStack> deathTemplates() {
        return deathTemplates.stream().map(net.minecraft.world.item.ItemStack::copy).toList();
    }
    public boolean canEdit(Player player) {
        return canAccessEditor(player) && loadedAtPosition() && health.state()==HeartState.DORMANT;
    }
    private boolean loadedAtPosition() {
        return level instanceof ServerLevel server && dev.sablelife.ownership.LoadedCoreIndex.isLoadedCore(server, this);
    }
    /** Portable authoring configuration. Creature identity, ownership and runtime are never copied. */
    public CompoundTag copyConfiguration() {
        var saved = saveWithoutMetadata(level.registryAccess()); var result = new CompoundTag();
        result.putInt("Version", 1);
        for (String key : java.util.List.of("Relations", "MaxHealth", "DeathDelay", "RegenPerSecond", "RegenPercentPerSecond", "RegenDelay", "AdaptiveDefense", "KnockbackResistance", "VoidDeathHeight", "ForceChunkLoading", "AllowBreaking", "MiningMode", "MiningDrops", "AllowExplosion", "AllowLifeAttacks", "AllowSurvivalInteraction", "KillHeal", "TerrainBreaking", "DeathChances", "DeathWeights", "DeathWeighted", "DeathRolls", "ShowBossBar", "BossBarColor", dev.sablelife.boss.BossPresentation.TAG, "CreatureName", "DeathLoot", "DeathExperience", "DeathExperienceLevels", "DeathTemplateMode", "DeathTemplates", "Wireless"))
            if (saved.contains(key)) result.put(key, saved.get(key).copy());
        result.getCompound("Relations").remove(BlueprintFaction.TAG);
        result.getCompound("TerrainBreaking").remove(ManualFootProtection.AREAS_TAG);
        if (saved.contains(CoreOverrideSettings.TAG))
            result.put(CoreOverrideSettings.TAG, saved.getCompound(CoreOverrideSettings.TAG));
        result.put("DetachedLimbCleanup", limbCleanup.saveSettings());
        result.getCompound("Wireless").putLong("Elapsed", 0);
        result.put("DeathPresentation", deathPresentation.save());
        result.put("RemovalPresentation", removalPresentation.save());
        if (saved.contains("HitPresentation")) result.put("HitPresentation", saved.getCompound("HitPresentation"));
        var list = new net.minecraft.nbt.ListTag();
        for (var module : modules.all()) if (module.known()) {
            var tag = module.save(); tag.putUUID("CopySourceId", module.id());
            for (String key : java.util.List.of("Id", "GyroDown", "Anchors", "ParticleAreaAnchors", "ParticlePointAnchors", "ArenaCenter", "ImportSource", "RewardOwner", "Invalidated", "Detached",
                    ArmorWeakPoint.RECTANGLE_ANCHORS, VirtualModule.ARMOR_RECTANGLE_INVALIDATED, VirtualModule.ARMOR_RECTANGLE_DETACHED)) tag.remove(key);
            list.add(tag);
        }
        result.put("Modules", list); return result;
    }
    public boolean pasteConfiguration(Player player, CompoundTag data) {
        if (!canEdit(player) || data.getInt("Version") != 1) return false;
        // Validate a copied design before applying any other settings or refunding stock.
        if(data.contains(dev.sablelife.boss.BossPresentation.TAG)) {
            try { dev.sablelife.boss.BossDesign.decode(data.getString(dev.sablelife.boss.BossPresentation.TAG)); }
            catch(IllegalArgumentException invalid) {return false;}
        }
        var copiedRelations=data.getCompound("Relations");
        if(player instanceof net.minecraft.server.level.ServerPlayer sp&&copiedRelations.hasUUID("Faction")){
            var registry=FactionRegistry.get(sp.server);var id=copiedRelations.getUUID("Faction");
            if(registry.contains(id)&&!registry.canAssign(sp,id))return false;
        }
        boolean allowConfiguredMessages = (isSurvivalCore() || isControlCore()) && dev.sablelife.module.ModuleAvailability.enabled(this, "message_display");
        if (!dev.sablelife.module.AuthoringLimits.configuration(data)
                || !player.canUseGameMasterBlocks() && dev.sablelife.module.AuthoringLimits.containsOperatorModules(data, allowConfiguredMessages)) return false;
        float maximum = data.getFloat("MaxHealth");
        if (!Float.isFinite(maximum) || maximum < 1 || maximum > HeartHealth.MAX_CONFIGURED_HEALTH) return false;
        // Decode first, then replace the target's authoring settings in one server operation.
        var copiedModules = new net.minecraft.nbt.ListTag(); var copiedIds = new java.util.HashMap<java.util.UUID, java.util.UUID>(); var incoming = data.getList("Modules", 10);
        if (incoming.size() > dev.sablelife.module.HeartModules.LIMIT) return false;
        for (int i = 0; i < incoming.size(); i++) {
            var tag = incoming.getCompound(i).copy();
            if (player.canUseGameMasterBlocks() || allowConfiguredMessages && tag.getString("Type").equals("message_display"))
                tag.remove("CommandApprovalRequired");
            for (String key : java.util.List.of("GyroDown", "Anchors", "ParticleAreaAnchors", "ParticlePointAnchors", "ArenaCenter", "ImportSource", "RewardOwner", "Invalidated", "Detached",
                    ArmorWeakPoint.RECTANGLE_ANCHORS, VirtualModule.ARMOR_RECTANGLE_INVALIDATED, VirtualModule.ARMOR_RECTANGLE_DETACHED)) tag.remove(key);
            var newId = java.util.UUID.randomUUID();
            UUID sourceId = tag.hasUUID("CopySourceId") ? tag.getUUID("CopySourceId") : null;
            dev.sablelife.module.ChatControl.sanitizePortable(tag);
            tag.remove("CopySourceId"); tag.putUUID("Id", newId);
            if (dev.sablelife.module.VirtualModule.load(tag).known()) {
                if (sourceId != null) copiedIds.put(sourceId, newId);
                copiedModules.add(tag);
            }
        }
        for (int i = 0; i < copiedModules.size(); i++) {
            var copied = dev.sablelife.module.VirtualModule.load(copiedModules.getCompound(i));
            if (copied.type().equals("move_set")) copied.moveSet().remap(copiedIds);
            if (copied.type().equals("change_owner")) copied.chatRules().remap(copiedIds);
            if(copied.impactFieldId()!=null)copied.impactField(copiedIds.getOrDefault(copied.impactFieldId(),copied.impactFieldId()));
            if(copied.summonAttackId()!=null)copied.summonAttack(copiedIds.getOrDefault(copied.summonAttackId(),copied.summonAttackId()));
            if(copied.hitSourceId()!=null)copied.hitSource(copiedIds.getOrDefault(copied.hitSourceId(),copied.hitSourceId()),0);
            if (copied.facingSensorId() != null) copied.facingSensor(copiedIds.getOrDefault(copied.facingSensorId(), copied.facingSensorId()));
            if(dev.sablelife.module.SignalRules.supported(copied.type()))for(var row:copied.signalRules().rows())if(row.source()!=null)row.source(copiedIds.getOrDefault(row.source(),row.source()));
            copiedModules.set(i,copied.save());
        }
        var moduleData = new CompoundTag(); moduleData.put("Modules", copiedModules); moduleData.putInt("Revision", modules.revision() + 1);
        var templates = net.minecraft.core.NonNullList.withSize(27, net.minecraft.world.item.ItemStack.EMPTY);
        net.minecraft.world.ContainerHelper.loadAllItems(data.getCompound("DeathTemplates"), templates, level.registryAccess());
        String name = data.getString("CreatureName");
        if (name.codePointCount(0, name.length()) > 64 || name.codePoints().anyMatch(Character::isISOControl)) name = "";
        var loot = ResourceLocation.tryParse(data.getString("DeathLoot"));
        configureDormantHealth(maximum,Math.clamp(data.getInt("DeathDelay"), 0, HeartHealth.MAX_DEATH_DELAY));
        var configurationRelations = copiedRelations.copy();
        configurationRelations.remove(BlueprintFaction.TAG);
        relations.load(configurationRelations);
        if (level instanceof ServerLevel server) OwnershipService.resolveOnline(this, server);
        if (canEditOverride(player)) {
            loadOverrideSettings(data);
            overrideSettings = overrideSettings.remapProtection(copiedIds);
        }
        clearRecentDamage();
        combatMusicHits = 0;
        terrainSettings.load(data.getCompound("TerrainBreaking"));terrainBreaker.clear();
        loadRegen(data); loadDefense(data); regenWait=regenDelay; regenProgress=0;
        allowSurvivalInteraction=data.getBoolean("AllowSurvivalInteraction");killHeal=data.getBoolean("KillHeal");
        allowLifeAttacks = !data.contains("AllowLifeAttacks") || data.getBoolean("AllowLifeAttacks"); loadDeathRules(data);
        creatureName = name; loadVoidDeathHeight(data); forceChunkLoading=data.getBoolean("ForceChunkLoading"); readMiningMode(data); miningDrops = data.getBoolean("MiningDrops"); limbCleanup.loadSettings(data.getCompound("DetachedLimbCleanup")); allowExplosion = data.getBoolean("AllowExplosion"); showBossBar = data.getBoolean("ShowBossBar");loadBossBarColor(data);
        deathLoot = loot == null ? ResourceLocation.withDefaultNamespace("empty") : loot;
        deathExperience = Math.clamp(data.getInt("DeathExperience"), 0, ExperienceUnits.MAX_POINTS);deathExperienceLevels=data.getBoolean("DeathExperienceLevels"); deathTemplateMode = data.getBoolean("DeathTemplateMode");
        deathPresentation.load(data.getCompound("DeathPresentation"));
        removalPresentation.load(data.getCompound("RemovalPresentation"));
        hitPresentation.load(data.getCompound("HitPresentation"));
        for (int i = 0; i < 27; i++) {
            var stack = templates.get(i); if (!stack.isEmpty()) stack.setCount(Math.min(stack.getCount(), stack.getMaxStackSize()));
            deathTemplates.set(i, stack);
        }
        var wirelessData = data.getCompound("Wireless").copy(); wirelessData.putLong("Elapsed", 0);
        // The configuration copier has no mapping between the source and destination structures.
        for (var channel : wirelessData.getList("Channels",10))
            ((CompoundTag)channel).remove(WirelessChannel.OUTPUT_FACES_TAG);
        wireless.load(wirelessData, level.registryAccess());
        interactionStock.refundConfiguration(player);
        modules.load(moduleData); if(isSurvivalCore())SurvivalLifeCorePolicy.sanitize(this); if(isControlCore()){RedstoneCorePolicy.sanitize(this);health=new HeartHealth(DEFAULT_MAX_HEALTH,DEFAULT_DEATH_DELAY);boundBody=null;ownershipCaptured=false;}wireless.finishMigration(); changed(); return true;
    }
    public boolean canToggleBreaking(Player player) {
        return (player.isCreative() || !isControlCore() && canAccessEditor(player)) && player.level() == level && loadedAtPosition()
                && (health.state() == HeartState.DORMANT || health.state() == HeartState.ALIVE);
    }
    public boolean editCore(Player player, String key, double value, String text) {
        if (key.equals(CoreOverrideSettings.PROTECT_MODULE)) return protectOverrideModule(player, value, text);
        boolean controlCore = isControlCore();
        if (CoreOverrideSettings.editableKey(key)) {
            if (!canEditOverride(player) || !text.isEmpty()) return false;
            var edited = overrideSettings.edit(key, value);
            if (edited == null) return false;
            if (!edited.equals(overrideSettings)) {
                overrideSettings = edited;
                setChanged();
            }
            return true;
        }
        if (key.equals("ownerName")) return OwnershipService.manual(this, player, text);
        if(controlCore)return false;
        if(isSurvivalCore()&&!SurvivalLifeCorePolicy.allowsSetting(key))return false;
        if (key.equals(CoreRelations.RANDOM_RANGE)) {
            if (!canToggleBreaking(player) || !text.isEmpty() || !relations.randomRange(value)) return false;
            changed();
            return true;
        }
        if (key.equals(CoreRelations.RANDOM_TICKS)) {
            if (!canToggleBreaking(player) || !Double.isFinite(value) || value != Math.rint(value)
                    || value < 1 || value > CoreRelations.MAX_RANDOM_TICKS) return false;
            relations.randomTicks((int)value);
            changed();
            return true;
        }
        if (key.equals("targetSort")) {
            if (!canToggleBreaking(player) || !Double.isFinite(value) || value < 1 || value > CoreRelations.RANDOM_SORT || value != Math.rint(value)) return false;
            relations.targetSort((int) value);
            changed();
            return true;
        }
        if(key.equals("targetPriority")){if(!canToggleBreaking(player)||!Double.isFinite(value)||value<0||value>3||value!=Math.rint(value))return false;relations.priority((int)value);changed();return true;}
        if (key.equals("targetDamagePriority")) {
            if (!canToggleBreaking(player) || (value != 0 && value != 1)) return false;
            boolean enabled = value == 1;
            if (relations.targetDamagePriority() != enabled) {
                relations.targetDamagePriority(enabled);
                clearRecentDamage();
                changed();
            }
            return true;
        }
        if (key.equals("targetDamageDuration") || key.equals("targetDamageCooldown")) {
            if (!canToggleBreaking(player) || !Double.isFinite(value) || value != Math.rint(value)
                    || value < 1 || value > CoreRelations.MAX_TARGET_DAMAGE_SECONDS) return false;
            int seconds = (int) value;
            if (key.equals("targetDamageDuration")) relations.targetDamageDuration(seconds);
            else relations.targetDamageCooldown(seconds);
            changed();
            return true;
        }
        if(key.startsWith("crush")){if(!canToggleBreaking(player)||!terrainSettings.edit(key,value,text))return false;terrainBreaker.clear();changed();return true;}
        if(key.equals("voidDeathHeight")||key.equals("voidDeathDefault")){
            if(!canToggleBreaking(player)||!Double.isFinite(value))return false;
            if(key.equals("voidDeathHeight")){if(value<MIN_VOID_DEATH_HEIGHT||value>MAX_VOID_DEATH_HEIGHT||value!=Math.rint(value))return false;customVoidDeathHeight=(int)value;}
            else customVoidDeathHeight=null;
            changed();return true;
        }
        if(key.equals("forceChunkLoading")){
            if(!canEditChunkLoading(player)||(value!=0&&value!=1))return false;
            forceChunkLoading=value==1;LifeLifecycle.get(((ServerLevel)level).getServer()).deathLoading(creatureId,forceChunkLoading);if(!forceChunkLoading)dev.sablelife.ownership.CoreChunkLoading.release(this);else dev.sablelife.ownership.CoreChunkLoading.observe(this);changed();return true;
        }
        if(key.equals("killHeal")){
            if(isControlCore()||!canToggleBreaking(player)||(value!=0&&value!=1))return false;
            killHeal=value==1;changed();return true;
        }
        if(key.equals("survivalInteraction")){
            if(!canToggleBreaking(player)||(value!=0&&value!=1))return false;
            allowSurvivalInteraction=value==1;
            if(health.state()!=HeartState.DORMANT)LifeLifecycle.get(((ServerLevel)level).getServer()).setInteractionAllowed(creatureId,allowSurvivalInteraction());
            changed();return true;
        }
        if (key.equals("name")) {
            if (!canToggleBreaking(player)) return false;
            String name = text.trim();
            if (name.codePointCount(0, name.length()) > 64 || name.codePoints().anyMatch(Character::isISOControl)) return false;
            creatureName = name;
        } else if (key.startsWith("immune")) {
            if (isSurvivalCore() || !canToggleBreaking(player) || !text.isEmpty() || !hitImmunity.edit(key,value)) return false;
        } else if(key.equals("knockbackResistance")){
            if(!canToggleBreaking(player)||!Double.isFinite(value)||value<0||value>100)return false;
            knockbackResistance=value;
        } else if(key.startsWith("defense")) {
            if(!canToggleBreaking(player)||!Double.isFinite(value))return false;
            boolean enabled=adaptiveDefense.enabled();double threshold=adaptiveDefense.threshold(),maximum=adaptiveDefense.maximum();int window=adaptiveDefense.window();
            switch(key){case "defenseEnabled"->{if(value!=0&&value!=1)return false;enabled=value!=0;}case "defenseThreshold"->threshold=value;case "defenseMaximum"->maximum=value;case "defenseWindow"->{if(value<.1||value>10)return false;window=(int)Math.round(value*20);}default->{return false;}}
            if(!adaptiveDefense.configure(enabled,threshold,maximum,window))return false;
        } else if (key.equals("regen") || key.equals("regenPercent") || key.equals("regenDelay")) {
            if (!canToggleBreaking(player) || !Double.isFinite(value) || value<0 || value>(key.equals("regen") ? 1000000 : key.equals("regenPercent")?100:600)) return false;
            if(key.equals("regen")) regenPerSecond=(float)value; else if(key.equals("regenPercent"))regenPercentPerSecond=value;else regenDelay=(int)Math.round(value*20);
            regenWait=regenDelay; regenProgress=0;
        } else if (key.equals("hitParticleCount") || key.equals("hitParticleSpread")) {
            if (!canToggleBreaking(player) || !hitPresentation.edit(key, value)) return false;
        } else if(key.equals("deathRestore")||key.equals("vanishRestore")){
            if(!canToggleBreaking(player))return false;
            (key.equals("vanishRestore")?removalPresentation:deathPresentation).restoreDefaults();
        } else if (key.equals("vanishPreview")) {
            if (!canToggleBreaking(player)) return false;
            removalPresentation.play(this);
            return true;
        } else if (key.startsWith("vanish")) {
            if (!canToggleBreaking(player) || !removalPresentation.edit("death"+key.substring(6),value,text)) return false;
        } else if (key.equals("deathPreview")) {
            if (!canToggleBreaking(player)) return false;
            deathPresentation.play(this);
            return true;
        } else if (key.startsWith("death")) {
            if (!canToggleBreaking(player) || !deathPresentation.edit(key, value, text)) return false;
        } else if(key.equals("bossbarColor")) {
            if(!canToggleBreaking(player)||!Double.isFinite(value)||value!=Math.rint(value)||value<0||value>=BossEvent.BossBarColor.values().length)return false;
            bossBarColor=BossEvent.BossBarColor.values()[(int)value];
            if(presentation.valid()) {
                var d=presentation.design();
                presentation.set(d.skin(100,d.normal().with(dev.sablelife.boss.BossDesign.Option.vanillaColor,(int)value)));
            }
            if(bossBar!=null)bossBar.setColor(bossBarColor);
        } else if (key.equals("limbCleanupMode") || key.equals("limbCleanup") || key.equals("limbCleanupDelay")) {
            if (isControlCore() || isSurvivalCore() || !canToggleBreaking(player) || !limbCleanup.edit(key, value)) return false;
        } else if (key.equals("miningDrops")) {
            if (!canToggleBreaking(player) || (value != 0 && value != 1)) return false;
            miningDrops = value == 1;
            if (health.state() == HeartState.ALIVE) LifeLifecycle.get(((ServerLevel) level).getServer()).setMiningDrops(creatureId, miningDrops);
        } else if (key.equals("breaking") || key.equals("explosion") || key.equals("bossbar") || key.equals("lifeAttacks")) {
            if (!canToggleBreaking(player)) return false;
            if (key.equals("breaking")) {
                if(value<0||value>2||value!=Math.rint(value))return false;
                miningMode=(int)value;
                if (health.state() == HeartState.ALIVE) {
                    LifeLifecycle.get(((ServerLevel) level).getServer()).setBreakable(creatureId, allowBreaking());
                    LifeLifecycle.get(((ServerLevel) level).getServer()).setExplodable(creatureId, allowExplosion);
                }
            } else if (key.equals("explosion")) {
                if (explosionPolicy() != dev.sablelife.SableLifeServerConfig.ExplosionProtection.PLAYER_CHOICE
                        || (value != 0 && value != 1)) return false;
                allowExplosion = value != 0;
                if (health.state() == HeartState.ALIVE) LifeLifecycle.get(((ServerLevel) level).getServer()).setExplodable(creatureId, allowExplosion);
            } else if (key.equals("lifeAttacks")) { allowLifeAttacks = value != 0; } else { showBossBar = value != 0; if (!showBossBar) clearBossBar(); }
        } else {
            if (!canEdit(player) || !Double.isFinite(value)) return false;
            switch (key) {
                case "health" -> { if (value < 1 || value > HeartHealth.MAX_CONFIGURED_HEALTH) return false; configureDormantHealth((float)value,health.deathDelay()); }
                case "delay" -> { if (value < 0 || value > 60) return false; health = new HeartHealth(health.maximum(), (int) Math.round(value * 20)); }
                case "xp" -> { if (value < 0 || value > (deathExperienceLevels?ExperienceUnits.MAX_LEVELS:ExperienceUnits.MAX_POINTS)||deathExperienceLevels&&value!=Math.rint(value)) return false; deathExperience = deathExperienceLevels?ExperienceUnits.points((int)value):(int)Math.round(value); }
                case "xpLevels" -> {if(value!=0&&value!=1)return false;deathExperienceLevels=value==1;}
                default -> { return false; }
            }
        }
        changed(); return true;
    }
    public boolean setCreatureName(Player player, net.minecraft.world.item.ItemStack sample) {
        if (!canToggleBreaking(player) || !sample.is(net.minecraft.world.item.Items.NAME_TAG)
                || !sample.has(net.minecraft.core.component.DataComponents.CUSTOM_NAME)) return false;
        String name = sample.getHoverName().getString().trim();
        if (name.isEmpty() || name.codePointCount(0, name.length()) > 64 || name.codePoints().anyMatch(Character::isISOControl)) return false;
        creatureName = name;
        changed();
        return true;
    }
    public boolean clearCreatureName(Player player) {
        if (!canToggleBreaking(player)) return false;
        creatureName = "";
        changed();
        return true;
    }
    public void openSettings(Player player) {
        openSettings(player,dev.sablelife.module.CoreEditorPosition.get(this,player.getUUID()).page());
    }
    public void openLastEditor(Player player){
        if (reopenLastPreview(player)) return;
        var position=dev.sablelife.module.CoreEditorPosition.get(this,player.getUUID());
        switch(position.section()){case SETTINGS->openSettings(player,position.page());case WIRELESS->openWireless(player);case LOOT->openDeathLootMenu(player);default->openDashboard(player);}
    }
    public boolean reopenLastPreview(Player player) {
        if (!(level instanceof ServerLevel) || !canAccessEditor(player) || !editorInRange(player, 64)) return false;
        var preview = dev.sablelife.module.CoreEditorPosition.takePreview(this, player.getUUID());
        if (preview == null) return false;
        if (preview.step() != null) {
            return dev.sablelife.module.StepParts.reopen(this, player, preview.step());
        }
        if (preview.conditions() != null) {
            var destination = preview.conditions();
            var table = modules().find(destination.tableId());
            if (table == null || !table.type().equals("move_set") || table.moveSet().moves().stream()
                    .noneMatch(move -> move.config().id().equals(destination.moveId()))) return false;
            dev.sablelife.module.DashboardSelection.set(this, player.getUUID(), table.id());
            openDashboard(player, destination);
        } else if (preview.footAreaEditor()) {
            openFootAreaSettings(player, preview.footArea());
        } else {
            openSettings(player, 5, true, null, preview.footArea());
        }
        return true;
    }
    public void openSettings(Player player, int page) {
        openSettings(player, page, false, null, null);
    }
    void openFootAreaSettings(Player player, UUID area) {
        openSettings(player, 5, true, area, null);
    }
    public void openSettings(Player player, int page, boolean returnToPattern) {
        openSettings(player,page,false,null,null,returnToPattern);
    }
    private void openSettings(Player player, int page, boolean footAreas, UUID footAreaEditor, UUID footAreaReveal) {
        openSettings(player,page,footAreas,footAreaEditor,footAreaReveal,false);
    }
    private void openSettings(Player player, int page, boolean footAreas, UUID footAreaEditor, UUID footAreaReveal, boolean returnToPattern) {
        if (!(level instanceof ServerLevel) || !canAccessEditor(player)) return;
        int initialPage = isControlCore() ? 0 : page;
        dev.sablelife.module.CoreEditorPosition.remember(this,player.getUUID(),dev.sablelife.module.CoreEditorPosition.Section.SETTINGS,initialPage);
        player.openMenu(new SableLifeMenuProvider((id, inventory, ignored) -> new HeartSettingsMenu(id, inventory, this, initialPage, footAreas, footAreaEditor, footAreaReveal,returnToPattern),
                Component.translatable(isControlCore() ? "core.sablelife.redstone_settings" : canEdit(player) ? "menu.sablelife.heart"
                        : canToggleBreaking(player) ? "menu.sablelife.heart_live" : "menu.sablelife.heart_locked")));
    }
    public void openDeathLootMenu(Player player) {
        if(isSurvivalCore()){
            if(canToggleBreaking(player)&&player instanceof net.minecraft.server.level.ServerPlayer serverPlayer)
                serverPlayer.openMenu(new SableLifeMenuProvider((id,inventory,ignored)->new SurvivalTopUpMenu(id,inventory,this),
                        Component.translatable("survival_tokens.sablelife.top_up")));
            return;
        }
        if(isControlCore()){openDashboard(player);return;}
        if (!(level instanceof ServerLevel) || !canAccessEditor(player)) return;
        dev.sablelife.module.CoreEditorPosition.remember(this,player.getUUID(),dev.sablelife.module.CoreEditorPosition.Section.LOOT,0);
        player.openMenu(new SableLifeMenuProvider((id, inventory, ignored) -> new HeartLootMenu(id, inventory, this),
                Component.translatable(canEdit(player) ? "menu.sablelife.heart_loot" : "menu.sablelife.heart_loot_locked")));
    }
    public boolean adjust(Player player, int slot, int direction, boolean large) {
        if (slot == 12 && canToggleBreaking(player) && Math.abs(direction) == 1) {
            miningMode=Math.floorMod(miningMode+(direction>0?1:-1),3);
            if (health.state() == HeartState.ALIVE) {
                LifeLifecycle.get(((ServerLevel) level).getServer()).setBreakable(creatureId, allowBreaking());
                LifeLifecycle.get(((ServerLevel) level).getServer()).setExplodable(creatureId, allowExplosion);
        LifeLifecycle.get(((ServerLevel) level).getServer()).setInteractionAllowed(creatureId,allowSurvivalInteraction());
            }
            changed(); return true;
        }
        if (slot == 15 && canToggleBreaking(player) && Math.abs(direction) == 1) {
            showBossBar = !showBossBar;
            if (!showBossBar) clearBossBar();
            changed(); return true;
        }
        if (!canEdit(player) || Math.abs(direction) != 1) return false;
        switch (slot) {
            case 10 -> health = new HeartHealth(Math.clamp(health.maximum() + direction * (large ? 1000 : 10),
                    1, HeartHealth.MAX_CONFIGURED_HEALTH), health.deathDelay());
            case 11 -> health = new HeartHealth(health.maximum(), Math.clamp(health.deathDelay()
                    + direction * (large ? 100 : 20), 0, HeartHealth.MAX_DEATH_DELAY));
            case 14 -> deathExperience = Math.clamp(deathExperience + direction * (large ? 10 : 1), 0, ExperienceUnits.MAX_POINTS);
            default -> { return false; }
        }
        changed(); return true;
    }
    public boolean setDeathTemplate(Player player, int slot, net.minecraft.world.item.ItemStack sample) {
        if (!canEdit(player) || slot < 0 || slot >= 27) return false;
        var copy = sample.copy();
        if (!copy.isEmpty()) copy.setCount(Math.min(copy.getCount(), copy.getMaxStackSize()));
        deathTemplates.set(slot, copy); if(copy.isEmpty()) { deathChances[slot]=100; deathWeights[slot]=100; } deathTemplateMode = true; changed(); return true;
    }
    public boolean configureOptions(boolean breaking, ResourceLocation loot, int experience) {
        if (!(level instanceof ServerLevel server) || health.state() != HeartState.DORMANT || experience < 0 || experience > ExperienceUnits.MAX_POINTS) return false;
        miningMode=breaking?1:0; deathLoot = loot; deathExperience = experience;
        deathTemplateMode = false;
        changed();
        return true;
    }

    public HeartBlockEntity(BlockPos position, BlockState state) {
        super(SableLife.HEART_ENTITY.get(), position, state);
        survivalFuel = isSurvivalCore() ? new SurvivalFuel(this) : null;
        limbCleanup = new dev.sablelife.ownership.DetachedLimbCleanup(!isSurvivalCore() && !isControlCore());
        if(state.getBlock() instanceof SurvivalLifeCoreBlock)
            health=HeartHealth.restore(DEFAULT_MAX_HEALTH,0,0,HeartState.DORMANT,0);
    }

    /** Core NBT can contain level-2 command programs; creative mode alone is not authorization. */
    @Override public boolean onlyOpCanSetNbt() { return true; }

    @Override public void onLoad() {
        super.onLoad();
        if (level instanceof ServerLevel server) OwnershipService.resolveOnline(this, server);
        var faction = relations.faction();
        if (level instanceof ServerLevel server && relations.blueprintFaction() != null && faction != null
                && !FactionRegistry.get(server.getServer()).known(faction)) {
            relations.bindBlueprintFaction(null);
            setChanged();
        }
        dev.sablelife.ownership.LoadedCoreIndex.observe(this);
        dev.sablelife.ownership.LoadedCoreIndex.observeRemote(this);
    }
    @Override public void setLevel(Level next) {
        if(level!=null&&level!=next){dev.sablelife.ownership.LoadedCoreIndex.remove(this);dev.sablelife.compat.sable.SableBodyProbe.invalidate(level);}
        super.setLevel(next);checkedCoreTick=Long.MIN_VALUE;
        dev.sablelife.ownership.LoadedCoreIndex.observe(this);
        dev.sablelife.ownership.LoadedCoreIndex.observeRemote(this);
    }

    public HeartHealth health() { return health; }
    public int pulseSignal() { return pulseSignal; }
    public UUID creatureId() { return creatureId; }
    public UUID remoteId() { return remoteId; }
    public UUID bindRemote() {
        if (remoteId == null) {
            setRemoteId(UUID.randomUUID());
            setChanged();
        }
        return remoteId;
    }
    public void clearRemoteId() {
        if (remoteId == null) return;
        setRemoteId(null);
        setChanged();
    }
    private void setRemoteId(UUID next) {
        if (java.util.Objects.equals(remoteId, next)) return;
        dev.sablelife.ownership.LoadedCoreIndex.forgetRemote(this);
        remoteId = next;
        dev.sablelife.ownership.LoadedCoreIndex.observeRemote(this);
    }
    public boolean editorInRange(Player player, double distanceSquared) {
        return dev.sablelife.item.CoreRemoteItem.editorInRange(this, player, distanceSquared);
    }

    public void tryActivate(Player player) {
        if(isControlCore())return;
        if (level == null || level.isClientSide) return;
        if(isSurvivalCore()&&!canAccessEditor(player))return;
        if (awaitingBlueprintFactionDecision()) {
            player.displayClientMessage(Component.translatable("command.sablelife.blueprint.faction_pending"), false);
            return;
        }
        if (blueprintActivationDeadline != Long.MIN_VALUE || !blueprintWaypoints.isEmpty()) return;
        if (health.state() == HeartState.DYING || health.state() == HeartState.DEAD) {
            player.displayClientMessage(Component.translatable("message.sablelife.dead"), false);
            return;
        }
        if (health.state() == HeartState.ALIVE) {
            player.displayClientMessage(Component.translatable("message.sablelife.already_active", health.current(), health.maximum()), false);
            return;
        }
        var body = SableBodyProbe.inspect(level, worldPosition);
        if (!body.assembled()) {
            player.displayClientMessage(Component.translatable("message.sablelife.requires_structure"), false);
            return;
        }
        if (body.otherHearts() > 0) {
            player.displayClientMessage(Component.translatable("message.sablelife.multiple_hearts"), false);
            return;
        }
        if (relations.hasPendingBlueprintFaction()) {
            player.displayClientMessage(Component.translatable("command.sablelife.blueprint.faction_pending"), false);
            return;
        }
        if(isSurvivalCore()&&!prepareSurvivalActivation()){
            player.displayClientMessage(Component.translatable("survival_tokens.sablelife.activation_funds"),true);
            return;
        }
        activateAssembled(body.rootId(), player.getUUID());
        player.displayClientMessage(Component.translatable("message.sablelife.activated"), false);
        if(isSurvivalCore()&&health.current()<health.maximum())
            player.displayClientMessage(Component.translatable("survival_tokens.sablelife.activation_partial"),true);
    }
    public boolean activateForRespawn() {
        if (!canActivateForRespawn() || awaitingBlueprintFactionDecision()) return false;
        var body=SableBodyProbe.inspect(level,worldPosition);if(!body.assembled()||body.otherHearts()>0)return false;
        activateAssembled(body.rootId(), null);return true;
    }
    private boolean canActivateForRespawn() {
        return !isControlCore() && !isSurvivalCore() && level instanceof ServerLevel
                && !isRemoved() && health.state() == HeartState.DORMANT;
    }
    private void activateAssembled(UUID root, @Nullable UUID playerId) {
        blueprintActivationDeadline = Long.MIN_VALUE;
        blueprintActivationEarliest = Long.MIN_VALUE;
        waitForBlueprintFaction = false;
        blueprintConnections.clear();
        boundBody = root;
        boolean activated = health.activate();
        if (activated) modules.mobModels.reset();
        adaptiveDefense.reset(); hitImmunity.reset();
        dev.sablelife.ownership.LoadedCoreIndex.geometryChanged((ServerLevel)level);
        wireless.start();
        BodyOwnership.get((ServerLevel) level).capture(this);
        LifeLifecycle.get(((ServerLevel) level).getServer()).setBreakable(creatureId, allowBreaking());
        LifeLifecycle.get(((ServerLevel) level).getServer()).setExplodable(creatureId, allowExplosion, isSurvivalCore());
        LifeLifecycle.get(((ServerLevel) level).getServer()).setMiningDrops(creatureId, miningDrops());
        LifeLifecycle.get(((ServerLevel) level).getServer()).setInteractionAllowed(creatureId,allowSurvivalInteraction());
        ownershipCaptured = true;
        level.setBlock(worldPosition, getBlockState().setValue(HeartBlock.ACTIVE, true), 3);
        changed();
        if (activated) {
            var server = (ServerLevel) level;
            CoreEvents.post(new CoreActivatedEvent(server, creatureId, addonSettingsCore(),
                    SableBodyProbe.toWorld(server, worldPosition.getCenter()), playerId), creatureId);
        }
    }

    /** Hit-aware entry point for combat; administrative damage(float) intentionally has no body location. */
    public boolean damageAt(BlockPos hit, float amount) {
        return damageAt(hit, amount, null);
    }
    public boolean damageAt(BlockPos hit, float amount, net.minecraft.world.entity.Entity attacker) {
        return damageAt(hit, amount, attacker, false);
    }
    public boolean damageAt(BlockPos hit, float amount, net.minecraft.world.entity.Entity attacker, boolean projectileHit) {
        return damageAt(hit, amount, attacker, projectileHit ? dev.sablelife.module.ArmorRules.HitType.PROJECTILE : dev.sablelife.module.ArmorRules.HitType.OTHER);
    }
    public boolean damageAt(BlockPos hit, float amount, Entity attacker, dev.sablelife.module.ArmorRules.HitType hitType) {
        return damageAt(hit, amount, attacker, hitType, null, null);
    }

    public boolean damageAtFromCreature(BlockPos hit, float amount, UUID source, dev.sablelife.module.ArmorRules.HitType hitType) {
        return damageAtFromCreature(hit, amount, source, hitType, null);
    }

    public boolean damageAtFromCreature(BlockPos hit, float amount, UUID source, dev.sablelife.module.ArmorRules.HitType hitType,
                                        @Nullable BlockHitResult preciseHit) {
        return damageAt(hit, amount, null, hitType, null, source, preciseHit);
    }

    /** Preserve the legacy Arena attribution while carrying the full damage source for incoming-damage targeting. */
    public boolean damageAt(BlockPos hit, float amount, @Nullable Entity attacker, dev.sablelife.module.ArmorRules.HitType hitType,
                            @Nullable DamageSource source, @Nullable UUID creatureAttacker) {
        return damageAt(hit, amount, attacker, hitType, source, creatureAttacker, null);
    }

    /** Only collision routes with a real surface hit supply preciseHit. */
    public boolean damageAt(BlockPos hit, float amount, @Nullable Entity attacker, dev.sablelife.module.ArmorRules.HitType hitType,
                            @Nullable DamageSource source, @Nullable UUID creatureAttacker, @Nullable BlockHitResult preciseHit) {
        if (!(level instanceof ServerLevel) || health.state() != HeartState.ALIVE || dev.sablelife.combat.EntityHitboxes.blocksStructure(this)) return false;
        return damageFromHit(hit, dev.sablelife.module.ModuleArmor.damage(this, hit, amount, hitType, preciseHit),
                attacker, source, creatureAttacker, hitType);
    }
    public boolean damage(float amount) { return damageFromHit(null, amount); }
    /** Applies a settled hit whose part armor, if any, has already been evaluated. */
    public boolean damageFromHit(BlockPos hit, float amount) {
        return damageFromHit(hit, amount, null);
    }
    public boolean damageFromHit(BlockPos hit, float amount, Entity attacker) {
        return damageFromHit(hit, amount, attacker, null, null);
    }

    public boolean damageFromHit(BlockPos hit, float amount, @Nullable Entity attacker,
                                 @Nullable DamageSource source, @Nullable UUID creatureAttacker) {
        return damageFromHit(hit,amount,attacker,source,creatureAttacker,dev.sablelife.module.ArmorRules.HitType.OTHER);
    }
    private boolean damageFromHit(BlockPos hit,float amount,@Nullable Entity attacker,@Nullable DamageSource source,
                                  @Nullable UUID creatureAttacker,dev.sablelife.module.ArmorRules.HitType hint){
        if(level==null||level.isClientSide||health.state()!=HeartState.ALIVE||!Float.isFinite(amount)||amount<=0)return false;
        var kind=ImpactKind.classify(source,attacker,hint,level.getGameTime());
        if (!isSurvivalCore() && hitImmunity.ticks(kind)>0 &&
                hitImmunity.blocked(kind,RecentIncomingDamage.attacker(creatureAttacker, source, attacker), level.getGameTime()))
            return false;
        if (kind.dodge!=null && modules().dodgeDamage(this,kind,attacker,source,creatureAttacker))return false;
        float reduced=isSurvivalCore()?amount:adaptiveDefense.apply(amount,level.getGameTime());
        // Preserve positive health loss when adaptive mitigation would round a valid hit to zero at high HP.
        if(adaptiveDefense.enabled())reduced=Math.min(amount,Math.max(reduced,Math.ulp(health.current())));
        return applyDamage(reduced, attacker, source, creatureAttacker, hit, kind);
    }

    /** A critical pilot bypasses mitigation but keeps the normal death and attacker attribution path. */
    public void pilotDeath(DamageSource source) {
        if (!isControlCore() && health.state() == HeartState.ALIVE)
            applyDamage(health.current(), source.getEntity(), source, null, null, null);
    }

    /** Physical destruction of the core must end life regardless of combat defenses. */
    public boolean forceDeath() {
        return applyDamage(health.maximum(), null, null, null, null, null);
    }

    private boolean applyDamage(float amount, @Nullable Entity attacker, @Nullable DamageSource source,
                                @Nullable UUID creatureAttacker, @Nullable BlockPos hit, @Nullable ImpactKind kind) {
        boolean recordBodyDamage=kind!=null;
        if (!(level instanceof ServerLevel server)) return false;
        var deathPulses=!isSurvivalCore()&&health.state()==HeartState.ALIVE&&Float.isFinite(amount)&&amount>=health.current()?DeathSignals.prepare(this):java.util.List.<DeathSignals.Pulse>of();
        float previousHealth=health.current();
        if(!health.hurt(amount))return false;
        if (recordBodyDamage && hitImmunity.ticks(kind) > 0 && !isSurvivalCore() && health.current() < previousHealth)
            hitImmunity.record(kind,RecentIncomingDamage.attacker(creatureAttacker, source, attacker), server.getGameTime());
        var death = coreDeathEvent(server);
        if(health.current()<previousHealth){
            if (health.state() == HeartState.ALIVE && (source != null || attacker != null)
                    && creatureAttacker == null && !(source instanceof dev.sablelife.attack.CreatureAttackSource))
                dev.sablelife.module.ChatControl.damage(this, source, attacker, (double)previousHealth - health.current());
            if (relations.targetDamagePriority() && health.state() == HeartState.ALIVE) {
                UUID id = RecentIncomingDamage.attacker(creatureAttacker, source, attacker);
                if (id != null && !id.equals(creatureId)) {
                    if (receivedDamage == null) receivedDamage = new RecentIncomingDamage();
                    long now = server.getGameTime();
                    receivedDamage.record(id, now, (double) previousHealth - health.current());
                    startDamagePriorityCycle(now);
                }
            }
            modules.healthBars.damaged(this);
            if(attacker instanceof net.minecraft.world.entity.projectile.Projectile projectile)attacker=projectile.getOwner();
            if(attacker instanceof ServerPlayer player)dev.sablelife.ownership.ArenaRespawns.playerHit(server,this,player);
        }
        DeathSignals.enqueue(this,deathPulses);
        dev.sablelife.ownership.BlueprintSpawns.deathTrigger(this,deathPulses);
        regenWait=regenDelay; regenProgress=0;
        combatMusicHits = combatMusicHits == Long.MAX_VALUE ? 1 : combatMusicHits + 1;
        modules.hurtTriggers.hurt(this);
        modules.events().hurt(this);
        finishOwnDeath();
        changed();
        if (recordBodyDamage && (!isSurvivalCore() || health.state() == HeartState.ALIVE)) {
            double loss = Math.max(0, (double) previousHealth - health.current());
            modules.damageAccumulation.record(this, hit, loss);
            if (health.state() == HeartState.ALIVE) modules.recordMoveDamage(this, hit, server.getGameTime(), loss);
            if (hit != null) modules.partBreak.record(this, hit, loss);
        }
        postCoreDeath(death);
        return true;
    }

    public boolean adjustOwnHealth(double signed,boolean lethal){
        if(!(level instanceof ServerLevel server)||health.state()!=HeartState.ALIVE||!Double.isFinite(signed)||signed==0)return false;
        var deathPulses=!isSurvivalCore()&&lethal&&signed<=-health.current()?DeathSignals.prepare(this):java.util.List.<DeathSignals.Pulse>of();
        float previousHealth=health.current();
        boolean applied;
        if(signed>0)applied=heal((float)Math.min(signed,health.maximum()));
        else {double loss=Math.min(-signed,lethal?health.current():Math.max(0,health.current()-1));applied=loss>0&&health.hurt((float)loss);}
        if (!applied) return false;
        var death = coreDeathEvent(server);
        if (health.current() < previousHealth) modules.healthBars.damaged(this);
        DeathSignals.enqueue(this, deathPulses);
        dev.sablelife.ownership.BlueprintSpawns.deathTrigger(this, deathPulses);
        finishOwnDeath();
        changed();
        postCoreDeath(death);
        return true;
    }

    private @Nullable CoreDeathEvent coreDeathEvent(ServerLevel server) {
        return switch (health.state()) {
            case DYING, DEAD -> new CoreDeathEvent(server, creatureId, addonSettingsCore(),
                    SableBodyProbe.toWorld(server, worldPosition.getCenter()));
            default -> null;
        };
    }

    private static void postCoreDeath(@Nullable CoreDeathEvent death) {
        if (death != null) CoreEvents.post(death, death.creatureId());
    }
    public boolean expireWildEncounter() {
        if (!(level instanceof ServerLevel server) || isRemoved()) return false;
        if (health.state() != HeartState.ALIVE && (health.state() != HeartState.DORMANT
                || !creatureId.equals(BodyOwnership.get(server).owner(worldPosition)))) return false;
        if (!LifeLifecycle.get(server.getServer()).scheduleNaturalRemoval(this)) return false;
        blueprintActivationDeadline = Long.MIN_VALUE;
        blueprintActivationEarliest = Long.MIN_VALUE;
        waitForBlueprintFaction = false;
        blueprintConnections.clear();
        blueprintWaypoints.clear();
        health = HeartHealth.restore(health.maximum(), 0, health.deathDelay(), HeartState.DEAD, 0);
        clearRecentDamage();
        dev.sablelife.ownership.BlueprintSpawns.release(this);
        dev.sablelife.ownership.ArenaRespawns.releaseAfterNaturalRemoval(this);
        modules.clearRuntime();
        terrainBreaker.clear();
        adaptiveDefense.reset(); hitImmunity.reset();
        wireless.stop();
        clearBossBar();
        pulseSignal = 0;
        changed();
        return true;
    }

    void removeWaitingBlueprintCore() {
        if (waitForBlueprintFaction && awaitingBlueprintActivation()) expireWildEncounter();
    }

    private void finishOwnDeath(){
        if (health.state() != HeartState.ALIVE) {
            CoreOverride.end(this);
            clearRecentDamage();
            if(isSurvivalCore()){
                deathPresentation.play(this);
                releaseLife(0);
                return;
            }
            if(miningMode==2)LifeLifecycle.get(((ServerLevel)level).getServer()).setBreakable(creatureId,true);
            // Register death before stopping signals: mounted controllers can react synchronously.
            LifeLifecycle.get(((ServerLevel) level).getServer()).schedule(this);
            adaptiveDefense.reset(); hitImmunity.reset();modules.clearRuntime();
            wireless.stop();
            pulseSignal = 0;
        }
    }

    public boolean configure(float maximum, int deathDelay) {
        if (level == null || level.isClientSide || health.state() != HeartState.DORMANT) return false;
        configureDormantHealth(maximum,deathDelay);
        changed();
        return true;
    }

    private void configureDormantHealth(float maximum,int deathDelay){
        health=isSurvivalCore()?HeartHealth.restore(maximum,Math.min(maximum,health.current()),0,HeartState.DORMANT,0)
                :new HeartHealth(maximum,deathDelay);
    }

    /** Releases life/runtime state while retaining the author's core and module configuration. */
    public boolean resetForCreative(Player player) {
        if (level == null || level.isClientSide || player.level() != level || !player.isCreative() || isRemoved()) return false;
        releaseByPlayer(player, isSurvivalCore() ? health.current() : health.maximum());
        return true;
    }

    public boolean resetForSurvival(Player player){
        if(!isSurvivalCore()||!canAccessEditor(player)||!(level instanceof ServerLevel)
                ||isRemoved()||level.getBlockEntity(worldPosition)!=this)return false;
        releaseByPlayer(player, health.current());
        return true;
    }

    private void releaseByPlayer(Player player, float remainingHealth) {
        if (health.state() != HeartState.ALIVE || isControlCore()) {
            releaseLife(remainingHealth);
            return;
        }
        var server = (ServerLevel) level;
        var previous = creatureId;
        var type = addonSettingsCore();
        var position = SableBodyProbe.toWorld(server, worldPosition.getCenter());
        releaseLife(remainingHealth);
        LoadedCoreIndex.observe(this);
        CoreEvents.post(new CoreReleasedEvent(server, previous, type, position, player.getUUID(), creatureId), previous);
    }

    private void releaseLife(float remainingHealth) {
        modules.mobModels.reset();
        clearRecentDamage();
        var nextCreature=UUID.randomUUID();
        CoreOverride.release(this, nextCreature);
        dev.sablelife.ownership.ArenaRespawns.resetForRelease(this,nextCreature);
        dev.sablelife.ownership.BlueprintSpawns.resetForRelease(this,nextCreature);
        dev.sablelife.ownership.CoreChunkLoading.release(this);
        wireless.stop();
        modules.clearRuntime();terrainBreaker.clear();
        for (var dimension : ((ServerLevel) level).getServer().getAllLevels()) BodyOwnership.get(dimension).release(creatureId);
        LifeLifecycle.get(((ServerLevel) level).getServer()).cancel(creatureId);
        limbCleanup.clear();
        clearBossBar();
        ownershipCaptured = false;
        blueprintActivationDeadline = Long.MIN_VALUE;
        blueprintActivationEarliest = Long.MIN_VALUE;
        waitForBlueprintFaction = false;
        blueprintConnections.clear();
        health = HeartHealth.restore(health.maximum(),remainingHealth,isSurvivalCore()?0:health.deathDelay(),HeartState.DORMANT,0);
        combatMusicHits = 0; regenWait=regenDelay; regenProgress=0;
        creatureId = nextCreature;adaptiveDefense.reset(); hitImmunity.reset();
        boundBody = null;
        pulseSignal = 0;
        if(level.getBlockState(worldPosition).getBlock()==getBlockState().getBlock())
            level.setBlock(worldPosition, getBlockState().setValue(HeartBlock.ACTIVE, false), 3);
        changed();
    }

    public Component status() {
        Component core = isControlCore() || isSurvivalCore() ? getBlockState().getBlock().getName()
                : Component.translatable("message.sablelife.life_core");
        return inspection(core, health, displayName());
    }

    static Component inspection(Component core, HeartHealth health, Component name) {
        var state = health.state();
        int color = switch (state) {
            case DORMANT -> 0xAAAAAA;
            case ALIVE -> 0x55FF55;
            case DYING -> 0xFFAA00;
            case DEAD -> 0xFF5555;
        };
        return Component.translatable("message.sablelife.status", core,
                Component.translatable("message.sablelife.state." + state.name().toLowerCase(java.util.Locale.ROOT)).withColor(color),
                Component.literal("HP: " + statusHp(health.current()) + "/" + statusHp(health.maximum())).withColor(0xFF8888),
                name);
    }

    private static String statusHp(float hp) {
        return new java.math.BigDecimal(Float.toString(hp)).stripTrailingZeros().toPlainString();
    }

    public void showInspection(Player player) {
        player.displayClientMessage(status(), false);
        if (health.state() != HeartState.ALIVE) {
            player.displayClientMessage(interactionHint(), true);
        }
    }

    public Component interactionHint() {
        String key = switch (health.state()) {
            case DORMANT -> "message.sablelife.hint";
            case ALIVE -> "message.sablelife.hint_active";
            case DYING, DEAD -> "message.sablelife.dead";
        };
        return Component.translatable(key);
    }

    public static void serverTick(Level level, BlockPos position, BlockState state, HeartBlockEntity heart) {
        long started = dev.sablelife.diagnostics.CoreProfiler.begin(level.getServer());
        if (started == 0) {
            tickCore(level, heart);
            return;
        }
        try {
            tickCore(level, heart);
        } finally {
            dev.sablelife.diagnostics.CoreProfiler.endCoreTick(heart, started);
        }
    }

    private static void tickCore(Level level, HeartBlockEntity heart) {
        dev.sablelife.ownership.LoadedCoreIndex.observe(heart);
        CoreOverride.tick(heart);
        if (!heart.isControlCore() && LifeLifecycle.get(level.getServer()).naturalRemovalPending(heart.creatureId)) return;
        if (!heart.blueprintWaypoints.isEmpty() || heart.blueprintActivationDeadline != Long.MIN_VALUE) {
            heart.finishBlueprintPlacement((ServerLevel)level);
            if (heart.blueprintActivationDeadline != Long.MIN_VALUE) return;
        }
        if(heart.isControlCore()){RedstoneCorePolicy.sanitize(heart);heart.wireless.tick((ServerLevel)level);heart.modules.tick(heart);return;}
        if(heart.isSurvivalCore()&&(heart.health.state()==HeartState.DYING||heart.health.state()==HeartState.DEAD)){
            heart.finishOwnDeath();
            return;
        }
        if (heart.survivalFuel != null && heart.survivalFuel.automatic()
                && (level.getGameTime() & 7) == 0) heart.settleAutomaticRefuel();
        heart.checkVoidDeath();
        heart.tickRegeneration();
        heart.updateBossBar((ServerLevel) level);
        heart.wireless.tick((ServerLevel) level);
        heart.adaptiveDefense.tick(level.getGameTime());
        heart.modules.tick(heart);if(!heart.isSurvivalCore())heart.terrainBreaker.tick(heart);
        if (!heart.ownershipCaptured && heart.health.state() != HeartState.DORMANT) {
            BodyOwnership.get((ServerLevel) level).capture(heart);
            LifeLifecycle.get(((ServerLevel) level).getServer()).setBreakable(heart.creatureId, heart.allowBreaking());
            LifeLifecycle.get(((ServerLevel) level).getServer()).setExplodable(heart.creatureId, heart.allowExplosion, heart.isSurvivalCore());
            LifeLifecycle.get(((ServerLevel) level).getServer()).setMiningDrops(heart.creatureId, heart.miningDrops());
            LifeLifecycle.get(((ServerLevel) level).getServer()).setInteractionAllowed(heart.creatureId,heart.allowSurvivalInteraction());
            heart.ownershipCaptured = true;
        }
        if(!heart.isSurvivalCore())heart.limbCleanup.tick(heart, (ServerLevel)level);
        boolean dying = heart.health.state() == HeartState.DYING;
        if (dying || heart.health.state() == HeartState.DEAD) LifeLifecycle.get(((ServerLevel) level).getServer()).schedule(heart);
        boolean finished = heart.health.tick();
        dev.sablelife.ownership.CoreChunkLoading.observe(heart);
        // Core activation never emits an implicit clock; signals come from configured modules.
        int pulse = 0;
        if (pulse != heart.pulseSignal || finished) {
            heart.pulseSignal = pulse;
            heart.changed();
        } else if (dying) {
            heart.setChanged();
        }
    }

    private void updateBossBar(ServerLevel server) {
        if (!showBossBar || health.state() != HeartState.ALIVE) { clearBossBar(); return; }
        if (bossBar == null) bossBar = new ServerBossEvent(displayName(), bossBarColor, BossEvent.BossBarOverlay.PROGRESS);
        bossBar.setName(displayName());bossBar.setColor(bossBarColor);
        bossBar.setProgress(Math.clamp(health.current() / health.maximum(), 0, 1));
        var center = SableBodyProbe.toWorld(server, worldPosition.getCenter());
        var nearby = new HashSet<ServerPlayer>();
        int distance=presentation.design().distance();
        for (var player : server.players()) {
            if (!player.isSpectator() && SableBodyProbe.toWorld(server, player.position()).distanceToSqr(center) <= distance * distance) {
                nearby.add(player);
                if (!bossBar.getPlayers().contains(player)) {
                    bossBar.addPlayer(player);
                    presentation.joined(bossBar,player,health.current(),health.maximum());
                }
            }
        }
        for (var player : java.util.List.copyOf(bossBar.getPlayers())) if (!nearby.contains(player)) {
            presentation.left(bossBar,player);
            bossBar.removePlayer(player);
        }
        presentation.changed(bossBar,health.current(),health.maximum());
    }
    private void clearBossBar() {
        if (bossBar != null) {
            for(var player:bossBar.getPlayers()) presentation.left(bossBar,player);
            bossBar.removeAllPlayers();
            bossBar = null;
        }
    }
    @Override public void invalidate() { clearRecentDamage();dev.sablelife.module.ModuleSignals.forget(this);dev.sablelife.ownership.LoadedCoreIndex.remove(this);wireless.stop(); modules.suspendRuntime();terrainBreaker.clear(); adaptiveDefense.reset(); hitImmunity.reset(); clearBossBar(); super.invalidate();dev.sablelife.compat.sable.SableBodyProbe.invalidate(level); }
    @Override public void onChunkUnloaded() { clearRecentDamage();dev.sablelife.module.ModuleSignals.forget(this);dev.sablelife.ownership.LoadedCoreIndex.remove(this);clearBossBar();wireless.stop(); modules.suspendRuntime();terrainBreaker.clear(); adaptiveDefense.reset(); hitImmunity.reset(); super.onChunkUnloaded();dev.sablelife.compat.sable.SableBodyProbe.invalidate(level); }

    /** Restore an active creature after an Arena reset; never revive a dying core. */
    public void restoreFullHealth() {
        if (!(level instanceof ServerLevel)||health.state()!=HeartState.ALIVE)return;
        adaptiveDefense.reset(); hitImmunity.reset();regenWait = 0; regenProgress = 0;
        modules.mobModels.reset();
        setChanged();
        if(heal(health.maximum()))changed();
    }

    private boolean prepareSurvivalActivation(){
        float current=health.current();
        long cost=SurvivalTokens.healthCost(current,health.maximum(),dev.sablelife.SableLifeServerConfig.activationTokenRate());
        if(cost>survivalTokenBalance)return current>0;
        survivalTokenBalance-=cost;
        health=new HeartHealth(health.maximum(),0);
        return true;
    }

    private boolean heal(float amount){
        if(!isSurvivalCore())return health.heal(amount);
        if(health.state()!=HeartState.ALIVE||!Float.isFinite(amount)||amount<=0)return false;
        float previous=health.current();
        int rate=dev.sablelife.SableLifeServerConfig.healingTokenRate();
        float target=SurvivalTokens.affordableHealth(previous,Math.min(health.maximum(),previous+amount),survivalTokenBalance,rate);
        if(target<=previous)return false;
        long cost=SurvivalTokens.healthCost(previous,target,rate);
        if(cost>survivalTokenBalance)return false;
        health=HeartHealth.restore(health.maximum(),target,0,HeartState.ALIVE,0);
        survivalTokenBalance-=cost;
        return true;
    }

    void ownerChanged() {
        dev.sablelife.module.CoreOverrideTargets.reset(this);
        if (isControlCore()) setChanged();
        else changed();
    }

    private void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), 3);
            level.updateNeighborsAt(worldPosition, getBlockState().getBlock());
            level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
        }
    }

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) {
            writeMiningMode(tag);
            tag.putUUID("CreatureId",creatureId);tag.putString("CreatureName",creatureName);
            tag.putString("LifeState",health.state().name());tag.putFloat("MaxHealth",health.maximum());tag.putFloat("Health",health.current());
            tag.putInt("DeathDelay",health.deathDelay());tag.putInt("RemainingDeathTicks",health.remainingDeathTicks());
            return;
        }
        tag.put("Relations",relations.save());
        if (addonSettings != null) tag.put(ADDON_SETTINGS_TAG, addonSettings.copy());
        if (supportsOverride() && !overrideSettings.equals(CoreOverrideSettings.DEFAULTS))
            tag.put(CoreOverrideSettings.TAG, overrideSettings.save());
        if (blueprintActivationDeadline != Long.MIN_VALUE || !blueprintWaypoints.isEmpty()) {
            var pending = new CompoundTag();
            pending.putLong("Deadline", blueprintActivationDeadline);
            pending.putLong("Earliest", blueprintActivationEarliest);
            if (awaitingBlueprintActivation() && waitForBlueprintFaction) pending.putBoolean("WaitForFaction", true);
            var parts = new net.minecraft.nbt.ListTag();
            blueprintConnections.forEach(part -> parts.add(net.minecraft.nbt.NbtUtils.createUUID(part)));
            pending.put("Parts", parts);
            var waypoints = new net.minecraft.nbt.ListTag();
            blueprintWaypoints.forEach((id, local) -> {
                var point = new CompoundTag();
                point.putUUID("Module", id);
                point.putDouble("X", local.x); point.putDouble("Y", local.y); point.putDouble("Z", local.z);
                waypoints.add(point);
            });
            pending.put("Waypoints", waypoints);
            tag.put("PendingBlueprintActivation", pending);
        }
        if(isSurvivalCore()){
            tag.putLong("SurvivalTokens",survivalTokenBalance);
            var fuel = survivalFuel.save(registries, !clientPacket);
            if (!fuel.isEmpty()) tag.put(SurvivalFuel.TAG, fuel);
        }
        tag.putInt("DataVersion", 1);
        tag.putLong("CombatMusicHits", combatMusicHits);
        tag.putUUID("CreatureId", creatureId);
        if (remoteId != null) tag.putUUID(REMOTE_ID_TAG, remoteId);
        if (boundBody != null) tag.putUUID("BoundBody", boundBody);
        tag.putString("LifeState", health.state().name());
        tag.putFloat("MaxHealth", health.maximum());
        tag.putFloat("Health", health.current());
        tag.putInt("DeathDelay", health.deathDelay());
        tag.putDouble("RegenPercentPerSecond",regenPercentPerSecond);tag.putFloat("RegenPerSecond",regenPerSecond); tag.putInt("RegenDelay",regenDelay);
        hitImmunity.save(tag);
        tag.putDouble("KnockbackResistance",knockbackResistance);tag.put("AdaptiveDefense",defenseConfiguration());tag.putInt("RegenWait",regenWait); tag.putInt("RegenProgress",regenProgress);
        tag.putInt("RemainingDeathTicks", health.remainingDeathTicks());
        tag.putBoolean("AllowLifeAttacks",allowLifeAttacks);tag.putBoolean("AllowSurvivalInteraction",allowSurvivalInteraction);tag.putBoolean("KillHeal",killHeal);tag.put("TerrainBreaking",terrainSettings.save());
        tag.putIntArray("DeathChances",deathChances); tag.putIntArray("DeathWeights",deathWeights); tag.putBoolean("DeathWeighted",deathWeighted); tag.putInt("DeathRolls",deathRolls);
        if(customVoidDeathHeight!=null)tag.putInt("VoidDeathHeight",customVoidDeathHeight);
        tag.putBoolean("ForceChunkLoading",forceChunkLoading);
        writeMiningMode(tag); tag.putBoolean("MiningDrops", miningDrops); tag.put("DetachedLimbCleanup", limbCleanup.save()); tag.putBoolean("AllowExplosion", allowExplosion);
        tag.putBoolean("ShowBossBar", showBossBar);tag.putString("BossBarColor",bossBarColor.name());
        presentation.save(tag);
        tag.putString("CreatureName", creatureName);
        tag.putString("DeathLoot", deathLoot.toString());
        tag.putInt("DeathExperience", deathExperience);tag.putBoolean("DeathExperienceLevels",deathExperienceLevels);
        tag.put("DeathPresentation", deathPresentation.save());
        tag.put("RemovalPresentation", removalPresentation.save());
        if (!isControlCore()) tag.put("HitPresentation", hitPresentation.save());
        tag.putBoolean("DeathTemplateMode", deathTemplateMode);
        var savedTemplates = new CompoundTag();
        net.minecraft.world.ContainerHelper.saveAllItems(savedTemplates, deathTemplates, registries);
        tag.put("DeathTemplates", savedTemplates);
        tag.put("Wireless", wireless.save(registries));
        tag.put("VirtualModules", modules.save());
        if (isControlCore()) tag.putBoolean("RedstoneMoveConditions", true);
        var pilots = modules.mobModels.save();
        if (!pilots.isEmpty()) tag.put(dev.sablelife.module.MobModels.HEALTH, pilots);
        var altitude = modules.saveAltitude();
        if (!altitude.isEmpty()) tag.put("AltitudeHold", altitude);
        interactionStock.save(tag, registries);
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        if (clientPacket || level != null && level.isClientSide) {
            readMiningMode(tag);
            if(tag.hasUUID("CreatureId"))creatureId=tag.getUUID("CreatureId");
            creatureName=tag.getString("CreatureName");
            if(creatureName.codePointCount(0,creatureName.length())>64||creatureName.codePoints().anyMatch(Character::isISOControl))creatureName="";
            if(tag.contains("LifeState"))try {
                int delay=Math.clamp(tag.getInt("DeathDelay"),0,HeartHealth.MAX_DEATH_DELAY);
                health=HeartHealth.restore(tag.getFloat("MaxHealth"),tag.getFloat("Health"),delay,HeartState.valueOf(tag.getString("LifeState")),Math.clamp(tag.getInt("RemainingDeathTicks"),0,delay));
            }catch(IllegalArgumentException error){health=HeartHealth.restore(100,0,60,HeartState.DEAD,0);}
            return;
        }
        relations.load(tag.getCompound("Relations"));
        loadAddonSettings(tag);
        loadOverrideSettings(tag);
        clearRecentDamage();
        var pending = tag.getCompound("PendingBlueprintActivation");
        blueprintActivationDeadline = pending.contains("Deadline", 4) ? pending.getLong("Deadline") : Long.MIN_VALUE;
        blueprintActivationEarliest = pending.contains("Earliest", 4) ? pending.getLong("Earliest") : Long.MIN_VALUE;
        waitForBlueprintFaction = awaitingBlueprintActivation() && pending.getBoolean("WaitForFaction");
        blueprintConnections.clear();
        for (var part : pending.getList("Parts", 11)) {
            if (part instanceof net.minecraft.nbt.IntArrayTag uuid && uuid.size() == 4)
                blueprintConnections.add(net.minecraft.nbt.NbtUtils.loadUUID(part));
        }
        blueprintWaypoints.clear();
        for (var node : pending.getList("Waypoints", 10)) {
            var point = (CompoundTag)node;
            if (point.hasUUID("Module") && point.contains("X", Tag.TAG_ANY_NUMERIC)
                    && point.contains("Y", Tag.TAG_ANY_NUMERIC) && point.contains("Z", Tag.TAG_ANY_NUMERIC)) {
                deferBlueprintWaypoint(point.getUUID("Module"),
                        new Vec3(point.getDouble("X"), point.getDouble("Y"), point.getDouble("Z")));
            }
        }
        survivalTokenBalance=isSurvivalCore()?Math.max(0,tag.getLong("SurvivalTokens")):0;
        if (survivalFuel != null) survivalFuel.load(tag.getCompound(SurvivalFuel.TAG), registries);
        combatMusicHits = Math.max(0, tag.getLong("CombatMusicHits"));
        loadRegen(tag); loadDefense(tag);
        wireless.load(tag.getCompound("Wireless"), registries);
        modules.load(tag.getCompound("VirtualModules"));
        // Before target checks were editable, saved mode 0 on this core ran like mode 2.
        // Only migrate old block data. Imported presets and copied designs carry their own choices.
        if (isControlCore() && !tag.getBoolean("RedstoneMoveConditions")) {
            for (var table : modules.all()) {
                if (table.type().equals("move_set") && table.value("ignoreConditions") == 0)
                    table.edit("ignoreConditions", 2, "");
            }
        }
        modules.loadAltitude(tag.getCompound("AltitudeHold"));
        modules.mobModels.load(tag.getCompound(dev.sablelife.module.MobModels.HEALTH), modules);
        interactionStock.load(tag, registries);
        if(isSurvivalCore())SurvivalLifeCorePolicy.sanitize(this);
        if(isControlCore()){health=new HeartHealth(DEFAULT_MAX_HEALTH,DEFAULT_DEATH_DELAY);ownershipCaptured=false;RedstoneCorePolicy.sanitize(this);}
        wireless.finishMigration();
        ownershipCaptured = false;
        loadVoidDeathHeight(tag);
        forceChunkLoading=tag.getBoolean("ForceChunkLoading");
        readMiningMode(tag);
        miningDrops = tag.getBoolean("MiningDrops");
        limbCleanup.load(tag.getCompound("DetachedLimbCleanup"));
        allowExplosion = tag.getBoolean("AllowExplosion");
        allowSurvivalInteraction=tag.getBoolean("AllowSurvivalInteraction");killHeal=tag.getBoolean("KillHeal");terrainSettings.load(tag.getCompound("TerrainBreaking"));terrainBreaker.clear();
        allowLifeAttacks = !tag.contains("AllowLifeAttacks") || tag.getBoolean("AllowLifeAttacks"); loadDeathRules(tag);
        showBossBar = tag.getBoolean("ShowBossBar");loadBossBarColor(tag);
        creatureName = tag.getString("CreatureName");
        if (creatureName.codePointCount(0, creatureName.length()) > 64 || creatureName.codePoints().anyMatch(Character::isISOControl)) creatureName = "";
        var loot = ResourceLocation.tryParse(tag.getString("DeathLoot"));
        deathLoot = loot == null ? ResourceLocation.withDefaultNamespace("empty") : loot;
        deathExperience = Math.clamp(tag.getInt("DeathExperience"), 0, ExperienceUnits.MAX_POINTS);deathExperienceLevels=tag.getBoolean("DeathExperienceLevels");
        deathPresentation.load(tag.getCompound("DeathPresentation"));
        removalPresentation.load(tag.getCompound("RemovalPresentation"));
        hitPresentation.load(tag.getCompound("HitPresentation"));
        deathTemplateMode = tag.getBoolean("DeathTemplateMode");
        deathTemplates.clear();
        net.minecraft.world.ContainerHelper.loadAllItems(tag.getCompound("DeathTemplates"), deathTemplates, registries);
        if (tag.hasUUID("CreatureId")) creatureId = tag.getUUID("CreatureId");
        setRemoteId(tag.hasUUID(REMOTE_ID_TAG) ? tag.getUUID(REMOTE_ID_TAG) : null);
        boundBody = tag.hasUUID("BoundBody") ? tag.getUUID("BoundBody") : null;
        pulseSignal = 0;
        if (!tag.contains("LifeState")) return;
        try {
            int delay=Math.clamp(tag.getInt("DeathDelay"),0,HeartHealth.MAX_DEATH_DELAY);
            var state=HeartState.valueOf(tag.getString("LifeState"));
            float current=isSurvivalCore()&&state==HeartState.DORMANT&&!tag.contains("SurvivalTokens",4)?0:tag.getFloat("Health");
            health = HeartHealth.restore(tag.getFloat("MaxHealth"),current,delay,state,Math.clamp(tag.getInt("RemainingDeathTicks"),0,delay));
        } catch (IllegalArgumentException error) {
            // Invalid saved cores fail closed rather than reactivating an already rewarded creature.
            health = HeartHealth.restore(100, 0, 60, HeartState.DEAD, 0);
            LogUtils.getLogger().warn("Invalid Heart data at {}; keeping the core dead", worldPosition, error);
        }
        if(isControlCore()){health=new HeartHealth(DEFAULT_MAX_HEALTH,DEFAULT_DEATH_DELAY);ownershipCaptured=false;boundBody=null;}
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        var tag=new CompoundTag();write(tag,registries,true);return tag;
    }
    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() { return ClientboundBlockEntityDataPacket.create(this); }
}
