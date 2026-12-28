package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.api.core.CoreSetting;
import dev.sablelife.api.core.CoreSettingsPage;
import dev.sablelife.api.core.CoreSettingsRegistry;
import dev.sablelife.heart.CoreOverrideSettings;
import dev.sablelife.heart.DeathPresentation;
import dev.sablelife.heart.HeartSettingsMenu;
import dev.sablelife.heart.HeartWireless;
import dev.sablelife.heart.HitPresentation;
import dev.sablelife.module.ModuleNetworking;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.math.BigDecimal;
import java.util.*;

@EventBusSubscriber(modid=SableLife.MOD_ID,bus=EventBusSubscriber.Bus.MOD,value=Dist.CLIENT)
public final class HeartSettingsScreen extends AbstractContainerScreen<HeartSettingsMenu> {
    static final int BUTTON_GAP = 5;
    private static final int FIELD_LEFT = 150;
    private static final int FIELD_RIGHT = 320;
    private static final int PAIR_WIDTH = (FIELD_RIGHT - FIELD_LEFT - BUTTON_GAP) / 2;
    private static final int SECOND_LEFT = FIELD_LEFT + PAIR_WIDTH + BUTTON_GAP;
    private static final int SECOND_WIDTH = FIELD_RIGHT - SECOND_LEFT;
    private static final int INPUT_WIDTH = 292 - FIELD_LEFT - BUTTON_GAP;
    private static final int LEFT_ACTION_WIDTH = FIELD_LEFT - 10 - BUTTON_GAP;
    private static final int BUTTON_HEIGHT = 16;
    private static final int FIELD_SPACING = 18;
    private static final int LIMB_CLEANUP_NOTE_Y = 90;
    private static final int NOTE_GAP = 5;
    private static final int ADDON_FIRST_ROW_Y = 51;
    private static final String COLLISION_DISABLE_CHANNEL = "crushDisableChannel";
    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) { event.register(SableLife.SETTINGS_MENU.get(),HeartSettingsScreen::new); }
    private int page;
    private boolean pageInitialized;
    private Button rocketSettings;
    private boolean footEditorOpened;
    private boolean controlCore;
    private String[] keys={};
    private final List<EditBox> inputs=new ArrayList<>();
    private final List<Button> applies=new ArrayList<>();
    private final Map<String,Button> toggles=new LinkedHashMap<>(), sounds=new LinkedHashMap<>(), soundNones=new LinkedHashMap<>();
    private final java.text.DecimalFormat lifeFormat=new java.text.DecimalFormat("0.##");
    private Button particle,pattern,preview,restore,experienceMode,release,bossAppearance,targetPriority,hitParticles,relations,override,overrideProtection;
    private List<FormattedCharSequence> limbCleanupNote = List.of();
    private float limbCleanupNoteScale = 1;
    private int overrideY;
    private List<CoreSettingsPage> addonPages = List.of();
    private CoreSettingsPage addonPage;
    private int addonSubpage;
    private int addonSubpages;
    private int addonRowsPerSubpage;
    private final List<AddonRow> addonRows = new ArrayList<>();

    private record AddonRow(CoreSetting setting, EditBox input, Button button) {}

    public HeartSettingsScreen(HeartSettingsMenu menu,Inventory inventory,Component title) { super(menu,inventory,title);imageWidth=330;imageHeight=246; }
    private Component tr(String key) { return Component.translatable("core.sablelife."+key); }
    private String prefix() { return page==3?"vanish":"death"; }
    private Button button(Component text,int x,int y,int width,Runnable action) { return addRenderableWidget(LifeUiStyle.button(text,leftPos+x,topPos+y,width,BUTTON_HEIGHT,action)); }
    private void navigation(int id) { if(minecraft!=null&&minecraft.gameMode!=null)minecraft.gameMode.handleInventoryButtonClick(menu.containerId,id); }
    private void edit(String key,double value,String text) { PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,0,new UUID(0,0),"core",key,value,text)); }
    private void openOverrideProtection() {
        edit(CoreOverrideSettings.PROTECTION_VIEW, 1, "");
        minecraft.setScreen(new OverrideProtectionScreen(this));
    }

    void setOverrideProtection(UUID module, boolean selected) {
        edit(CoreOverrideSettings.PROTECT_MODULE, selected ? 1 : 0, module.toString());
    }

    void closeOverrideProtection() {
        edit(CoreOverrideSettings.PROTECTION_VIEW, 0, "");
        minecraft.setScreen(this);
    }

    private boolean survival(){return menu.snapshot().getBoolean("SurvivalCore");}
    private boolean hitEffectPage(){return page==HeartSettingsMenu.HIT_EFFECT_PAGE;}
    private int builtinPages() { return controlCore ? 1 : survival() ? 3 : 7; }
    private int totalPages() { return builtinPages() + addonPages.size(); }
    private int pageIndex() { return addonPage == null ? page : builtinPages() + addonPages.indexOf(addonPage); }
    private int settingsPage(int next){return next==HeartSettingsMenu.HIT_EFFECT_PAGE?next:Math.clamp(next,0,builtinPages()-1);}
    private boolean immunityPanel;
    private Button immunityOpen;
    private void immunity(boolean open){
        immunityPanel=open;
        rebuildWidgets();
    }
    private void showPage(int next){immunityPanel=false;addonPage=null;page=settingsPage(next);rebuildWidgets();edit("viewPage",page,"");}

    private void turnPage(int direction) {
        int next = pageIndex() + direction;
        if (next < 0 || next >= totalPages()) return;
        if (next < builtinPages()) {
            showPage(next);
            return;
        }
        addonPage = addonPages.get(next - builtinPages());
        addonSubpage = 0;
        rebuildWidgets();
        edit("addonPage", 0, addonPage.id().toString());
    }

    private void addPageButtons() {
        int footer = imageHeight - 22;
        button(Component.literal("<"), 10, footer, 28, () -> turnPage(-1)).active = pageIndex() > 0;
        button(Component.literal(">"), 292, footer, 28, () -> turnPage(1)).active = pageIndex() + 1 < totalPages();
    }

    private void drawPageNumber(GuiGraphics g) {
        var number = Component.literal((pageIndex() + 1) + " / " + totalPages());
        g.drawString(font, number, (imageWidth - font.width(number)) / 2, imageHeight - 18, 0xD9C4ED, false);
    }

    @Override protected void init() {
        var snapshot = menu.snapshot();
        controlCore = snapshot.getBoolean("ControlCore");
        imageHeight = addonPage != null ? Math.min(246, height - 12) : controlCore ? (addonPages.isEmpty() ? 91 : 101)
                : page > 0 ? Math.min(246, height - (page == 6 ? 4 : 12)) : 246;
        super.init();inputs.clear();applies.clear();toggles.clear();sounds.clear();soundNones.clear();particle=pattern=preview=restore=experienceMode=bossAppearance=targetPriority=hitParticles=relations=release=override=overrideProtection=null;
        addonRows.clear();
        immunityOpen=null;
        keys=immunityPanel?new String[]{"immuneTime","immuneMelee","immuneProjectile","immuneExplosion","immuneOther"}:controlCore?new String[]{"ownerName"}:hitEffectPage()?new String[]{"hitParticleCount","hitParticleSpread"}:page==6?new String[]{"limbCleanupDelay",CoreOverrideSettings.CHARGE,CoreOverrideSettings.DURATION,CoreOverrideSettings.COOLDOWN,CoreOverrideSettings.OUTPUT_CHANNEL}:page==5?new String[]{COLLISION_DISABLE_CHANNEL,"crushDelay"}:page==4?new String[]{"defenseThreshold","defenseMaximum","defenseWindow","knockbackResistance"}:page==0?new String[]{"name","health","delay","xp","regen","regenPercent","regenDelay"}:page==1?new String[]{"voidDeathHeight","ownerName"}:page==2?new String[]{"deathCount","deathSpread","deathEffectRadius",DeathPresentation.OFFSET_Y}:page==3?new String[]{"vanishCount","vanishSpread"}:new String[]{};
        if(survival()&&page==0)keys=new String[]{"name","health","regen","regenPercent","regenDelay","ownerName"};
        if(survival()&&page==1)keys=new String[]{};
        button(Component.translatable("manual.sablelife.open"),10,9,75,()->minecraft.setScreen(
                new ManualScreen(this,controlCore?"survival_core":survival()?"survival_heart_core":"core")));
        if (!controlCore || snapshot.getBoolean("TargetRelations"))
            relations=button(Component.translatable("relations.sablelife.title"),90,9,controlCore?170:80,()->minecraft.setScreen(new CoreRelationsScreen(this,menu)));
        if (!controlCore) {
            release=button(Component.translatable("dashboard.sablelife.release").withStyle(net.minecraft.ChatFormatting.RED),175,9,85,()->edit("release",0,""));release.setTooltip(Tooltip.create(Component.translatable("dashboard.sablelife.release_help")));
        }
        var back = button(Component.translatable("dashboard.sablelife.back"),265,9,55,()->{if(immunityPanel)immunity(false);else if(hitEffectPage())showPage(0);else navigation(0);});
        if (addonPage != null) {
            keys = new String[0];
            initAddonRows();
            addPageButtons();
            sync();
            return;
        }
        if (!controlCore && page == 6) layoutLimbCleanupNote();
        for(int i=0;i<keys.length;i++) {
            final int n=i;int y=fieldY(i);var input=new EditBox(font,leftPos+150,topPos+y,textKey(keys[i])?INPUT_WIDTH:85,16,tr(keys[i]));
            if(keys[i].equals("name"))input.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("name_help")));
            input.setMaxLength(keys[i].equals("ownerName")?16:keys[i].equals("name")?64:10);
            if (!textKey(keys[i])) {
                var pattern = switch (keys[i]) {
                    case "voidDeathHeight" -> "-?[0-9]{0,4}";
                    case "hitParticleCount" -> "[0-9]{0,2}";
                    case CoreOverrideSettings.CHARGE, CoreOverrideSettings.DURATION, CoreOverrideSettings.COOLDOWN -> "[0-9]{0,3}";
                    case CoreOverrideSettings.OUTPUT_CHANNEL, COLLISION_DISABLE_CHANNEL -> "[0-9]{0,5}";
                    case DeathPresentation.OFFSET_Y -> "[+-]?[0-9]{0,7}(\\.[0-9]{0,2})?";
                    default -> "[0-9]{0,7}(\\.[0-9]{0,2})?";
                };
                input.setFilter(s -> s.matches(pattern));
            }
            if(keys[i].equals("ownerName"))input.setTooltip(Tooltip.create(tr(controlCore?"owner_control_help":"owner_help")));else if(overrideField(keys[i])||keys[i].equals(COLLISION_DISABLE_CHANNEL))input.setTooltip(Tooltip.create(tr(keys[i]+"_help")));else if(page==6)input.setTooltip(Tooltip.create(tr("limbCleanup_help")));else if(page==5)input.setTooltip(Tooltip.create(tr("crush_help")));else if(page==1)input.setTooltip(Tooltip.create(tr("void_death_help")));else if(page==4||hitEffectPage()||DeathPresentation.OFFSET_Y.equals(keys[i]))input.setTooltip(Tooltip.create(tr(keys[i]+"_help")));else if(page>=2)input.setTooltip(Tooltip.create(tr(keys[i].equals("deathEffectRadius")?"deathEffectRadius_help":page==3?"vanish_help":"death_help")));else if(i>=4)input.setTooltip(Tooltip.create(tr("regen_help")));
            inputs.add(addRenderableWidget(input));applies.add(button(Component.literal("✓"),292,y,28,()->apply(n)));
            if(page==1&&keys[i].equals("voidDeathHeight")){LifeUiStyle.reverse(applies.getLast(),()->{input.setFocused(false);edit("voidDeathDefault",0,"");});applies.getLast().setTooltip(Tooltip.create(tr("void_death_help")));}
        }
        if (controlCore) {
            if (!addonPages.isEmpty()) addPageButtons();
            sync();
            return;
        }
        if(page==0&&!survival()){var heal=button(Component.empty(),150,177,170,()->edit("killHeal",menu.snapshot().getBoolean("killHeal")?0:1,""));LifeUiStyle.reverse(heal,heal::onPress);heal.setTooltip(Tooltip.create(tr("killHeal_help")));toggles.put("killHeal",heal);experienceMode=button(Component.empty(),100,105,FIELD_LEFT-100-BUTTON_GAP,this::switchExperience);experienceMode.setTooltip(Tooltip.create(tr("xp_units_help")));}
        if(page==1) {
            targetPriority=button(Component.empty(),150,31,170,()->minecraft.setScreen(new TargetPriorityScreen(this,(key,value)->edit(key,value,""))));
            targetPriority.setTooltip(Tooltip.create(tr("target_priority_help")));
            String[] options=survival()?new String[]{"explosion","bossbar"}:new String[]{"breaking","miningDrops","explosion","survivalInteraction","bossbar","lifeAttacks","forceChunkLoading"};
            for(int i=0;i<options.length;i++) {
                String key=options[i];
                int row=survival()?i+1:Math.max(1,i);
                var b=button(Component.empty(),key.equals("miningDrops")?SECOND_LEFT:FIELD_LEFT,31+row*settingsStride(),170,()->toggleSetting(key,1));
                b.setHeight(Math.min(16,settingsStride()-2));
                LifeUiStyle.reverse(b,()->toggleSetting(key,-1));
                toggles.put(key,b);
                if(key.equals("breaking"))b.setWidth(PAIR_WIDTH);
                if(key.equals("miningDrops"))b.setWidth(SECOND_WIDTH);
                if(key.equals("bossbar")){
                    b.setWidth(PAIR_WIDTH);
                    bossAppearance=button(BossAppearanceScreen.tr("open"),SECOND_LEFT,b.getY()-topPos,SECOND_WIDTH,
                            ()->minecraft.setScreen(new BossAppearanceScreen(this)));
                    bossAppearance.setHeight(b.getHeight());
                    bossAppearance.setTooltip(Tooltip.create(BossAppearanceScreen.tr("open_help")));
                }
                if(!key.equals("bossbar"))b.setTooltip(Tooltip.create(tr(key.equals("survivalInteraction")?"survivalInteraction_help":key.equals("forceChunkLoading")?"force_chunk_help":key.equals("breaking")?"protection_help":key.equals("explosion")?"explosion_help":key.equals("miningDrops")?"miningDrops_help":"lifeAttacks_help")));
            }
        }
        if(page==1&&!survival())button(tr("limbCleanup_title"),10,imageHeight-44,LEFT_ACTION_WIDTH,()->showPage(6));
        if(page==6){
            var toggle=button(Component.empty(),150,51,170,()->cycleLimbCleanupMode(1));
            LifeUiStyle.reverse(toggle,()->cycleLimbCleanupMode(-1));
            toggle.setTooltip(Tooltip.create(tr("limbCleanup_help")));toggles.put("limbCleanup",toggle);
            override = button(Component.empty(), 150, overrideY, 45,
                    () -> edit(CoreOverrideSettings.ENABLED, menu.snapshot().getBoolean(CoreOverrideSettings.ENABLED) ? 0 : 1, ""));
            override.setTooltip(Tooltip.create(tr("override_help")));
            overrideProtection = button(Component.empty(), 200, overrideY, 120, this::openOverrideProtection);
            overrideProtection.setTooltip(Tooltip.create(tr("override_protection_help")));
        }
        if(page==5){
            String[] options={"crushEnabled","crushFloor","crushDebris","crushDrops"};int[] ys={51,87,141,159};
            for(int i=0;i<options.length;i++){String key=options[i];var b=button(Component.empty(),150,ys[i],key.equals("crushFloor")?45:170,()->edit(key,menu.snapshot().getBoolean(key)?0:1,""));LifeUiStyle.reverse(b,b::onPress);b.setTooltip(Tooltip.create(tr("crush_help")));toggles.put(key,b);}
            var footZones = button(tr("footZones_title"), 200, 87, 120, () -> minecraft.setScreen(new FootProtectionScreen(this)));
            footZones.setTooltip(Tooltip.create(tr("footZones_help")));
            var protectedBlocks=button(tr("crushProtected_open"),150,123,170,()->minecraft.setScreen(new CollisionProtectionScreen(this,menu)));protectedBlocks.setTooltip(Tooltip.create(tr("crushProtected_help")));
        }
        if(immunityPanel){
            for(String key:java.util.List.of("immuneSplit","immuneGlobal")){
                Runnable toggle=()->edit(key,menu.snapshot().getBoolean(key)?0:1,"");
                var b=button(Component.empty(),150,key.equals("immuneSplit")?51:51+6*FIELD_SPACING,170,toggle);
                LifeUiStyle.reverse(b,toggle);
                b.setTooltip(Tooltip.create(tr(key+"_help")));
                toggles.put(key,b);
            }
        }else if(page==4){
            var enabled=button(Component.empty(),150,51,170,()->edit("defenseEnabled",menu.snapshot().getBoolean("defenseEnabled")?0:1,""));
            toggles.put("defenseEnabled",enabled);
            enabled.setTooltip(Tooltip.create(tr("defense_help").copy().append("\n\n").append(tr("defense_note"))));
            immunityOpen=button(tr("immunePanel"),10,51+5*FIELD_SPACING,310,()->immunity(true));
            immunityOpen.setTooltip(Tooltip.create(tr("immuneTime_help")));
        }
        if(page<=1&&!survival())button(tr("defense_open"),150,page==1?imageHeight-44:195,170,()->showPage(4));
        if(page==0)button(tr("hit_particles_title"),10,survival()?169:195,LEFT_ACTION_WIDTH,()->showPage(HeartSettingsMenu.HIT_EFFECT_PAGE));
        if(hitEffectPage()){
            hitParticles=button(Component.empty(),150,51,170,()->navigation(6));
            hitParticles.setTooltip(Tooltip.create(tr("hit_particles_help")));
        }
        rocketSettings=null;
        if(page==2||page==3) {
            if(page==2) {
                var toggle=button(Component.empty(),FIELD_LEFT,123,PAIR_WIDTH,()->toggleSetting(DeathPresentation.FIREWORK,1));
                LifeUiStyle.reverse(toggle,()->toggleSetting(DeathPresentation.FIREWORK,-1));
                toggle.setTooltip(Tooltip.create(tr("rocket_help")));
                toggles.put(DeathPresentation.FIREWORK,toggle);
                rocketSettings=button(tr("rocket_settings"),SECOND_LEFT,123,SECOND_WIDTH,()->minecraft.setScreen(
                        new DeathFireworkScreen(this,menu,(key,value)->edit(key,value,""),this::previewDeath)));
            }
            pattern=button(Component.empty(),150,141,170,this::openPattern);LifeUiStyle.reverse(pattern,this::openPattern);pattern.setTooltip(Tooltip.create(tr("pattern_help")));
            particle=button(Component.empty(),150,159,170,()->navigation(page==3?5:4));particle.setTooltip(Tooltip.create(tr(page==3?"vanish_help":"death_help")));
            soundRow(prefix()+"Sound",177);
            restore=button(tr("restore"),FIELD_LEFT,31,PAIR_WIDTH,()->{inputs.forEach(b->{b.setFocused(false);b.setTextColor(0xE0E0E0);});edit(prefix()+"Restore",0,"");});restore.setTooltip(Tooltip.create(tr("restore_help")));
            preview=button(tr("preview"),SECOND_LEFT,31,SECOND_WIDTH,this::previewDeath);preview.setTooltip(Tooltip.create(tr(page==3?"vanish_help":"death_help")));
        }
        if(hitEffectPage()){
            sync();
            return;
        }
        if(!immunityPanel)addPageButtons();
        sync();
    }

    private void initAddonRows() {
        var settings = addonPage.settings();
        int availableRows = Math.max(1, (imageHeight - 22 - ADDON_FIRST_ROW_Y) / FIELD_SPACING);
        addonRowsPerSubpage = Math.max(1, availableRows - (settings.size() > availableRows && fitsAddonSubpager() ? 1 : 0));
        addonSubpages = Math.max(1, (settings.size() + addonRowsPerSubpage - 1) / addonRowsPerSubpage);
        addonSubpage = Math.clamp(addonSubpage, 0, addonSubpages - 1);
        int first = addonSubpage * addonRowsPerSubpage;
        int end = Math.min(first + addonRowsPerSubpage, settings.size());
        for (int i = first; i < end; i++) {
            var setting = settings.get(i);
            int y = ADDON_FIRST_ROW_Y + (i - first) * FIELD_SPACING;
            var name = Component.translatable(setting.nameKey());
            var details = name.copy();
            if (!setting.descriptionKey().isEmpty()) {
                details.append("\n").append(Component.translatable(setting.descriptionKey()));
            }
            if (setting.kind() == CoreSetting.Kind.CHOICE) {
                var picker = button(Component.empty(), 150, y, 170, () -> openAddonChoice(setting));
                picker.setTooltip(Tooltip.create(details));
                addonRows.add(new AddonRow(setting, null, picker));
                continue;
            }
            if (setting.kind() == CoreSetting.Kind.TOGGLE) {
                var toggle = button(Component.empty(), 150, y, 170, () -> {
                    var data = menu.snapshot();
                    if (addonEditable(data)) {
                        double value = data.getCompound("AddonValues").getDouble(setting.key());
                        editAddonSetting(setting, value == 0 ? 1 : 0);
                    }
                });
                toggle.setTooltip(Tooltip.create(details));
                addonRows.add(new AddonRow(setting, null, toggle));
                continue;
            }
            var input = new EditBox(font, leftPos + 150, topPos + y, INPUT_WIDTH, BUTTON_HEIGHT, name);
            input.setMaxLength(25);
            input.setFilter(setting.kind() == CoreSetting.Kind.INTEGER
                    ? text -> text.matches("[+-]?[0-9]*") : text -> text.matches("[0-9eE.+-]*"));
            details.append("\n").append(addonNumber(setting, setting.minimum()) + " – "
                    + addonNumber(setting, setting.maximum()));
            input.setTooltip(Tooltip.create(details));
            addRenderableWidget(input);
            var apply = button(Component.literal("✓"), 292, y, 28, () -> applyAddonNumber(setting, input));
            if (!setting.descriptionKey().isEmpty()) apply.setTooltip(Tooltip.create(details));
            addonRows.add(new AddonRow(setting, input, apply));
        }
        if (addonSubpages > 1 && fitsAddonSubpager()) {
            int y = topPos + imageHeight - 42;
            addRenderableWidget(LifeUiStyle.verticalArrowButton(leftPos + 10, y, 28, BUTTON_HEIGHT,
                    true, () -> turnAddonSubpage(-1))).active = addonSubpage > 0;
            addRenderableWidget(LifeUiStyle.verticalArrowButton(leftPos + 292, y, 28, BUTTON_HEIGHT,
                    false, () -> turnAddonSubpage(1))).active = addonSubpage + 1 < addonSubpages;
        }
    }

    private boolean fitsAddonSubpager() {
        return imageHeight - 42 >= ADDON_FIRST_ROW_Y + BUTTON_HEIGHT + 2;
    }

    private boolean turnAddonSubpage(int direction) {
        int next = addonSubpage + direction;
        if (next < 0 || next >= addonSubpages) return false;
        addonSubpage = next;
        rebuildWidgets();
        return true;
    }

    private static String addonNumber(CoreSetting setting, double value) {
        return setting.kind() == CoreSetting.Kind.INTEGER ? Integer.toString((int) value)
                : BigDecimal.valueOf(value).stripTrailingZeros().toString();
    }

    private boolean addonValueReady(CompoundTag data) {
        return addonPage != null && data.getBoolean("Ready") && data.getString("AddonPage").equals(addonPage.id().toString());
    }

    private boolean addonEditable(CompoundTag data) {
        return addonValueReady(data) && data.getBoolean("Editable");
    }

    private void openAddonChoice(CoreSetting setting) {
        var page = addonPage;
        if (page == null || editableAddonChoice(page, setting) == null) return;
        minecraft.setScreen(new AddonChoiceScreen(this, setting, () -> editableAddonChoice(page, setting), id -> {
            if (editableAddonChoice(page, setting) != null && setting.findChoice(id) != null) {
                edit("addonChoice", 0, page.id() + "|" + setting.key() + "|" + id);
            }
        }));
    }

    private String editableAddonChoice(CoreSettingsPage page, CoreSetting setting) {
        if (minecraft == null || minecraft.player == null || minecraft.player.containerMenu != menu
                || addonPage != page) return null;
        var data = menu.snapshot();
        if (!addonEditable(data)) return null;
        String id = data.getCompound("AddonValues").getString(setting.key());
        return setting.findChoice(id) == null ? null : id;
    }

    private void editAddonSetting(CoreSetting setting, double value) {
        edit("addonSetting", value, addonPage.id() + "|" + setting.key());
    }

    private void applyAddonNumber(CoreSetting setting, EditBox input) {
        if (!input.active || !addonEditable(menu.snapshot())) return;
        try {
            double value = Double.parseDouble(input.getValue());
            if (setting.accepts(value)) {
                editAddonSetting(setting, value);
                input.setTextColor(0xE0E0E0);
                setFocused(null);
                return;
            }
        } catch (NumberFormatException ignored) {}
        input.setTextColor(0xFF7777);
    }

    private void syncAddonRows(CompoundTag data) {
        boolean ready = addonValueReady(data);
        boolean editable = ready && data.getBoolean("Editable");
        var values = data.getCompound("AddonValues");
        for (var row : addonRows) {
            var setting = row.setting();
            if (setting.kind() == CoreSetting.Kind.CHOICE) {
                var choice = ready ? setting.findChoice(values.getString(setting.key())) : null;
                row.button().active = editable && choice != null;
                row.button().setMessage(choice == null ? Component.literal("–")
                        : Component.translatable(choice.nameKey()).append("  ▾"));
                continue;
            }
            double value = values.getDouble(setting.key());
            boolean present = ready && values.contains(setting.key(), Tag.TAG_ANY_NUMERIC) && setting.accepts(value);
            row.button().active = editable && present;
            var input = row.input();
            if (input == null) {
                row.button().setMessage(present ? tr(value == 0 ? "off" : "on") : Component.literal("–"));
                continue;
            }
            input.active = editable && present;
            input.setEditable(input.active);
            if (!input.active && (getFocused() == input || getFocused() == row.button())) setFocused(null);
            if (!input.isFocused()) {
                String text = present ? addonNumber(setting, value) : "";
                if (!input.getValue().equals(text)) input.setValue(text);
            }
        }
    }

    private boolean scrollAddon(double x, double y, double vertical) {
        if (vertical == 0) return false;
        int direction = vertical > 0 ? 1 : -1;
        var data = menu.snapshot();
        if (addonEditable(data)) {
            for (var row : addonRows) {
                var input = row.input();
                if (input == null || !input.active || !input.isMouseOver(x, y)) continue;
                var setting = row.setting();
                double current = data.getCompound("AddonValues").getDouble(setting.key());
                if (input.isFocused()) {
                    try {
                        double typed = Double.parseDouble(input.getValue());
                        if (setting.accepts(typed)) current = typed;
                    } catch (NumberFormatException ignored) {}
                }
                double next = BigDecimal.valueOf(current).add(BigDecimal.valueOf(direction * setting.step())).doubleValue();
                next = Math.clamp(next, setting.minimum(), setting.maximum());
                if (!setting.accepts(next)) return true;
                input.setValue(addonNumber(setting, next));
                input.setTextColor(0xE0E0E0);
                setFocused(input);
                editAddonSetting(setting, next);
                return true;
            }
        }
        return x >= leftPos && x < leftPos + imageWidth && y >= topPos + ADDON_FIRST_ROW_Y
                && y < topPos + imageHeight - 22 && turnAddonSubpage(-direction);
    }

    private void cycleLimbCleanupMode(int step) {
        edit("limbCleanupMode", Math.floorMod(menu.snapshot().getInt("limbCleanupMode") + step, 3), "");
    }
    private void toggleSetting(String key,int step){
        var data=menu.snapshot();
        edit(key,key.equals("breaking")?Math.floorMod(data.getInt("MiningMode")+step,3):data.getBoolean(key)?0:1,"");
    }

    private void soundRow(String key,int y) {
        var choice=button(Component.empty(),150,y,170,()->edit("soundEditor:"+key,0,""));sounds.put(key,choice);
        choice.setTooltip(Tooltip.create(Component.translatable("sound_timeline.sablelife.open_help")));
    }
    private void layoutLimbCleanupNote() {
        limbCleanupNote = font.split(tr("limbCleanup_help"), imageWidth - 20);
        int noteHeight = limbCleanupNote.size() * font.lineHeight;
        int rowsHeight = BUTTON_HEIGHT + (keys.length - 1) * overrideRowSpacing();
        int available = imageHeight - 22 - LIMB_CLEANUP_NOTE_Y - NOTE_GAP * 2 - rowsHeight;
        limbCleanupNoteScale = Math.min(1F, Math.max(1, available) / (float) Math.max(1, noteHeight));
        overrideY = LIMB_CLEANUP_NOTE_Y + (int) Math.ceil(noteHeight * limbCleanupNoteScale) + NOTE_GAP;
    }
    private int overrideRowSpacing() { return imageHeight < 246 ? BUTTON_HEIGHT + 1 : FIELD_SPACING; }
    private int settingsStride(){return Math.clamp((imageHeight-78)/9,16,18);}
    private int fieldY(int index) {
        if(page==1)return 31+(7+index)*settingsStride();
        if (page == 6) return index == 0 ? 69 : overrideY + index * overrideRowSpacing();
        if (page == 5) return index == 0 ? 69 : 105;
        return (hitEffectPage()?69:page>=5?87:page==4?69:51) + index * FIELD_SPACING;
    }
    private static boolean overrideField(String key) {
        return switch (key) {
            case CoreOverrideSettings.CHARGE, CoreOverrideSettings.DURATION, CoreOverrideSettings.COOLDOWN,
                    CoreOverrideSettings.OUTPUT_CHANNEL -> true;
            default -> false;
        };
    }
    private double maximum(int i) {
        if(immunityPanel)return dev.sablelife.heart.HitImmunity.MAX_SECONDS;
        if (COLLISION_DISABLE_CHANNEL.equals(keys[i])) return HeartWireless.CHANNELS;
        if (overrideField(keys[i])) return CoreOverrideSettings.OUTPUT_CHANNEL.equals(keys[i])
                ? HeartWireless.CHANNELS : CoreOverrideSettings.MAX_SECONDS;
        return switch(keys[i].replace("vanish","death")) { case DeathPresentation.OFFSET_Y->DeathPresentation.MAX_ABS_OFFSET_Y;case "hitParticleCount"->HitPresentation.MAX_COUNT;case "hitParticleSpread"->HitPresentation.MAX_SPREAD;case "health","regen","defenseThreshold"->1000000;case "regenPercent"->100;case "defenseMaximum","knockbackResistance"->100;case "crushDelay","defenseWindow"->10;case "xp"->menu.snapshot().getBoolean("xpLevels")?dev.sablelife.heart.ExperienceUnits.MAX_LEVELS:dev.sablelife.heart.ExperienceUnits.MAX_POINTS;case "voidDeathHeight"->2048;case "limbCleanupDelay"->dev.sablelife.ownership.DetachedLimbCleanup.MAX_SECONDS;case "delay"->60;case "regenDelay"->600;case "deathCount","deathRadius","deathEffectRadius"->256;case "deathSpread"->32;case "deathPitch"->2;case "deathVolume"->4;default->10000; };
    }
    private double minimum(int i) {
        if (overrideField(keys[i])) return CoreOverrideSettings.OUTPUT_CHANNEL.equals(keys[i]) ? 0 : CoreOverrideSettings.MIN_SECONDS;
        if (DeathPresentation.OFFSET_Y.equals(keys[i])) return -DeathPresentation.MAX_ABS_OFFSET_Y;
        return keys[i].equals("deathEffectRadius")?0:keys[i].equals("voidDeathHeight")?-2048:keys[i].equals("defenseThreshold")||keys[i].equals("defenseWindow")?.1:keys[i].equals("health")||keys[i].equals("limbCleanupDelay")||keys[i].endsWith("Radius")?1:keys[i].endsWith("Pitch")?.5:0;
    }
    private static boolean textKey(String key){return key.equals("name")||key.equals("ownerName");}
    private static boolean integerDisplay(String key){return key.equals("voidDeathHeight")||key.equals("hitParticleCount")||key.equals(COLLISION_DISABLE_CHANNEL)||overrideField(key);}
    private boolean valid(int i) {
        if(keys[i].equals("ownerName"))return inputs.get(i).getValue().strip().matches("[A-Za-z0-9_]{0,16}");
        if(keys[i].equals("name"))return true;
        try { double value=Double.parseDouble(inputs.get(i).getValue());return Double.isFinite(value)&&value>=minimum(i)&&value<=maximum(i)&&(!(integerDisplay(keys[i])||keys[i].equals("limbCleanupDelay"))||value==Math.rint(value))&&(!keys[i].equals("xp")||!menu.snapshot().getBoolean("xpLevels")||value==Math.rint(value)); }catch(NumberFormatException ignored){return false;}
    }
    private void apply(int i) { var input=inputs.get(i);if(!input.active)return;if(!valid(i)){input.setTextColor(0xFF7777);return;}edit(keys[i],textKey(keys[i])?0:Double.parseDouble(input.getValue()),textKey(keys[i])?input.getValue():"");input.setTextColor(0xE0E0E0);input.setFocused(false); }
    private void switchExperience(){for(int i=0;i<keys.length;i++)if(keys[i].equals("xp")&&inputs.get(i).isFocused()){if(!valid(i)){inputs.get(i).setTextColor(0xFF7777);return;}apply(i);}edit("xpLevels",menu.snapshot().getBoolean("xpLevels")?0:1,"");}
    private void previewDeath() { for(int i=0;i<inputs.size();i++)if(!valid(i)){inputs.get(i).setTextColor(0xFF7777);return;}for(int i=0;i<inputs.size();i++)apply(i);edit(prefix()+"Preview",0,""); }
    private void openPattern() {
        String key=prefix()+"Pattern";
        var data=menu.snapshot();
        int selected=(int)data.getDouble(key);
        var names=VisualEffectPickerScreen.range(6).stream().map(id->tr("pattern_"+id)).toList();
        var stage=tr(page==3?"vanish_stage":survival()?"depleted_stage":"death_stage");
        minecraft.setScreen(new VisualEffectPickerScreen(this,stage,names,selected,
                id->{ if(id!=selected) edit(key,id,""); },new DeathPatternPreview(page==3,survival(),data),
                ()->navigation(page==3?HeartSettingsMenu.VANISH_PATTERN_PARTICLES:HeartSettingsMenu.DEATH_PATTERN_PARTICLES)));
    }
    private void sync() {
        var data=menu.snapshot();boolean ready=data.getBoolean("Ready"),live=ready&&data.getBoolean("LiveControls");
        if (relations!=null) relations.active=ready;
        if(release!=null)release.active=ready&&data.getBoolean("ReleaseAllowed");
        if (addonPage != null) {
            syncAddonRows(data);
            return;
        }
        boolean overrideAvailable = ready && data.getBoolean("OverrideAvailable");
        boolean overrideEditable = overrideAvailable && data.getBoolean("OverrideEditable");
        boolean overrideEnabled = data.getBoolean(CoreOverrideSettings.ENABLED);
        if (override != null) {
            override.visible = overrideAvailable;
            override.active = overrideEditable;
            override.setMessage(tr(overrideEnabled ? "on" : "off"));
            overrideProtection.visible = overrideAvailable;
            overrideProtection.active = overrideEditable && overrideEnabled;
            overrideProtection.setMessage(Component.translatable("core.sablelife.override_protection_open",
                    data.getInt(HeartSettingsMenu.OVERRIDE_PROTECTION_COUNT)));
        }
        if(targetPriority!=null){targetPriority.active=live;targetPriority.setMessage(TargetPriorityScreen.summary(data).copy().append("  ›"));}
        if(bossAppearance!=null){
            bossAppearance.active=live && BossAppearanceScreen.supported(data);
            bossAppearance.setTooltip(Tooltip.create(BossAppearanceScreen.tr(data.getBoolean("BossInvalid")?"invalid":"open_help")));
        }
        if(preview!=null)preview.active=live;
        if(restore!=null)restore.active=live;
        if(experienceMode!=null){experienceMode.active=ready&&data.getBoolean("Editable");experienceMode.setMessage(tr(data.getBoolean("xpLevels")?"xp_levels":"xp_points"));experienceMode.setTooltip(Tooltip.create(tr("xp_units_help").copy().append("\n").append(Component.translatable(data.getBoolean("xpLevels")?"core.sablelife.xp_actual_levels":"core.sablelife.xp_actual",data.getBoolean("xpLevels")?data.getInt("xp"):data.getInt("xpPoints")))));}
        for (int i = 0; i < inputs.size(); i++) {
            var input = inputs.get(i);
            var apply = applies.get(i);
            String key = keys[i];
            boolean overrideValue = overrideField(key);
            boolean active = overrideValue ? overrideEditable && overrideEnabled
                    : ready && data.getBoolean(textKey(key) || key.equals("voidDeathHeight") || key.startsWith("regen") || page >= 2
                    ? "LiveControls" : "Editable");
            if(immunityPanel)active &= data.getBoolean("immuneSplit") != key.equals("immuneTime");
            if (key.equals("limbCleanupDelay")) active &= data.getBoolean("limbCleanup");
            input.visible = apply.visible = !overrideValue || overrideAvailable;
            input.active = apply.active = active;
            input.setEditable(active);
            if (!active && (getFocused() == input || getFocused() == apply)) setFocused(null);
            if (!input.isFocused() && ready) {
                input.setValue(textKey(key) ? data.getString(key) : key.equals("xp") || integerDisplay(key)
                        ? Integer.toString(data.getInt(key)) : String.format(Locale.ROOT,"%.2f",data.getDouble(key)));
                if (overrideValue) input.setTextColor(0xE0E0E0);
            }
            if (!active) input.setFocused(false);
        }
        if(immunityOpen!=null)immunityOpen.active=live;
        if(rocketSettings!=null) rocketSettings.active=live;
        toggles.forEach((key,b)->{
            boolean locked = key.equals("explosion") && data.getBoolean("ExplosionLocked");
            b.active = key.equals("forceChunkLoading") ? ready && data.getBoolean("ChunkLoadingEditable") : live && !locked;
            if (key.equals("immuneGlobal")) b.active &= data.getBoolean("immuneEnabled");
            var state = tr(switch (key) {
                case "immuneSplit" -> data.getBoolean(key)?"immuneSeparate":"immuneUnified";
                case "immuneGlobal" -> data.getBoolean(key) ? "immuneAll" : "immuneEach";
                case "breaking" -> "mining_mode_"+data.getInt("MiningMode");
                case "limbCleanup" -> "limb_mode_"+data.getInt("limbCleanupMode");
                default -> data.getBoolean(key)?"on":"off";
            });
            if(key.equals("miningDrops")) state=BossAppearanceScreen.tr("drops",state);
            if(key.equals("forceChunkLoading")){
                String status=data.getString("ChunkLoadingStatus");
                if(!status.isBlank() && !status.equals("off"))state=state.copy().append(" · ").append(tr("chunk_"+status));
                state=BossAppearanceScreen.tr("chunks",state,data.getInt("ChunkLoadingCount"));
            }
            b.setMessage(locked ? Component.translatable("core.sablelife.explosion_server",state) : state);
        });
        if(particle!=null){particle.active=pattern.active=live;pattern.setMessage(tr("pattern_"+(int)data.getDouble(prefix()+"Pattern")));particle.setMessage(Component.translatable("particles.sablelife.count",data.getInt(page==3?"VanishParticleCount":"DeathParticleCount")));}
        if(hitParticles!=null){hitParticles.active=live;hitParticles.setMessage(Component.translatable("particles.sablelife.count",data.getInt("HitParticleTypes")));}
        sounds.forEach((key,b)->{b.active=ready;b.setMessage(Component.translatable("sound_timeline.sablelife.count",data.getInt(key+"Count")));});
    }
    @Override protected void containerTick() {
        super.containerTick();
        if (!pageInitialized) {
            var data = menu.snapshot();
            if (data.getBoolean("Ready")) {
                controlCore = data.getBoolean("ControlCore");
                var found = new ArrayList<CoreSettingsPage>();
                var ids = data.getList("AddonPages", Tag.TAG_STRING);
                for (int i = 0; i < ids.size(); i++) {
                    var id = ResourceLocation.tryParse(ids.getString(i));
                    var registered = id == null ? null : CoreSettingsRegistry.find(id);
                    if (registered != null) found.add(registered);
                }
                addonPages = List.copyOf(found);
                page = settingsPage(data.getInt("InitialPage"));
                pageInitialized = true;
                rebuildWidgets();
                if (data.getBoolean("ReturnToPattern") && (page==2||page==3) && data.getBoolean("LiveControls")) {
                    openPattern();
                    return;
                }
            }
        }
        sync();
        var data = menu.snapshot();
        if (!footEditorOpened && page == 5 && data.getBoolean("Ready")
                && (data.getBoolean("FootAreas") || data.hasUUID("FootAreaEditor"))) {
            footEditorOpened = true;
            var areas = new FootProtectionScreen(this);
            if (data.hasUUID("FootAreaReveal")) areas.revealArea(data.getUUID("FootAreaReveal"));
            if (!data.hasUUID("FootAreaEditor") || !areas.openArea(data.getUUID("FootAreaEditor"))) minecraft.setScreen(areas);
        }
    }

    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (addonPage != null && (key == 257 || key == 335)) {
            for (var row : addonRows) {
                if (row.input() != null && row.input().isFocused()) {
                    applyAddonNumber(row.setting(), row.input());
                    return true;
                }
            }
        }
        if(key==257||key==335)for(int i=0;i<inputs.size();i++)if(inputs.get(i).isFocused()){apply(i);return true;}
        if(key!=256)for(var input:inputs)if(input.active&&input.isFocused()){input.keyPressed(key,scan,modifiers);return true;}
        return super.keyPressed(key,scan,modifiers);
    }

    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){if(addonPage!=null)return scrollAddon(x,y,vertical)||super.mouseScrolled(x,y,horizontal,vertical);if(vertical!=0)for(int i=0;i<inputs.size();i++){var input=inputs.get(i);if(textKey(keys[i])||!input.active||!input.isMouseOver(x,y))continue;double value;try{value=Double.parseDouble(input.getValue());}catch(NumberFormatException ignored){value=menu.snapshot().getDouble(keys[i]);}value=Math.clamp(Math.round((value+Math.signum(vertical)*NumericWheelSteps.core(keys[i]))*100)/100.,minimum(i),maximum(i));input.setValue(integerDisplay(keys[i])?Integer.toString((int)value):String.format(Locale.ROOT,"%.2f",value));apply(i);input.setFocused(true);return true;}return super.mouseScrolled(x,y,horizontal,vertical);}
    @Override protected void renderBg(GuiGraphics g,float partial,int x,int y){g.fill(leftPos-2,topPos-2,leftPos+imageWidth+2,topPos+imageHeight+2,0xFF19151D);g.fill(leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xFF9B614E);g.fill(leftPos+3,topPos+3,leftPos+imageWidth-3,topPos+imageHeight-3,0xFF242632);}
    @Override protected void renderLabels(GuiGraphics g,int x,int y){
        if (addonPage != null) {
            renderAddonLabels(g);
            return;
        }
        label(g,controlCore?"redstone_settings":hitEffectPage()?"hit_particles_title":page==6?"limbCleanup_title":page==5?"crush_title":immunityPanel?"immunePanel":page==4?"defense_title":page==2?(survival()?"depleted_stage":"death_stage"):page==3?"vanish_stage":page==1?"target_priority_label":"title",34,page>=1&&page<=3?134:230,0xD9C4ED);
        for(int i=0;i<keys.length;i++){
            if (!inputs.get(i).visible) continue;
            int yLabel=fieldY(i)+4;
            int color = overrideField(keys[i]) && !inputs.get(i).active ? 0x807985 : 0xE6D8EA;
            label(g,keys[i],yLabel,keys[i].equals("xp")?84:134,color);
            if(!textKey(keys[i]))renderFieldLimit(g,i,yLabel);
        }
        if (controlCore) {
            if (!addonPages.isEmpty()) drawPageNumber(g);
            return;
        }
        if(hitEffectPage()){
            label(g,"hit_particles_types",55,134);
            return;
        }
        for(var key:toggles.keySet())if(!key.equals("miningDrops"))label(g,key,toggles.get(key).getY()-topPos+4,134);if(page==2||page==3){label(g,prefix()+"Pattern",145,134);label(g,prefix()+"Particle",163,134);label(g,prefix()+"Sound",181,134);}
        if(immunityPanel)return;
        if (page == 4) {
            var data = menu.snapshot();
            double dps = data.getDouble("DefenseDps");
            var stats = Component.translatable("core.sablelife.defense_dps",
                    String.format(Locale.ROOT,dps > 10000000 ? "%.2e" : "%.1f",dps))
                    .append("   ·   ").append(Component.translatable("core.sablelife.defense_reduction",
                            String.format(Locale.ROOT,"%.1f",data.getDouble("DefenseReduction"))).withStyle(net.minecraft.ChatFormatting.YELLOW));
            fittedLabel(g,stats,Math.min(190,imageHeight-36),310,0xD9C4ED);
            g.drawString(font,Component.literal(data.getString("State")),274,34,0xAEB8C7,false);
        }
        drawPageNumber(g);
        if(page==5){
            label(g,"crushProtected",127,134);
            var note = tr("crush_note");
            int noteY = 184;
            if (noteY + font.split(note, 305).size() * font.lineHeight <= imageHeight - 26)
                g.drawWordWrap(font,note,10,noteY,305,0xAEB8C7);
        }
        if (page == 6) {
            g.pose().pushPose();
            g.pose().translate(10, LIMB_CLEANUP_NOTE_Y, 0);
            g.pose().scale(limbCleanupNoteScale, limbCleanupNoteScale, 1);
            for (int line = 0; line < limbCleanupNote.size(); line++) {
                g.drawString(font, limbCleanupNote.get(line), 0, line * font.lineHeight, 0xAEB8C7, false);
            }
            g.pose().popPose();
            if (override.visible) label(g, "override_allow", overrideY + 4, 134);
        }
        if(page==0&&survival()){
            var data=menu.snapshot();
            float current=data.getFloat("CurrentLife"),maximum=data.getFloat("health");
            int healthColor=current<=0?0xE89A9A:current<maximum*.25F?0xF1B27D:0x9EDCC6;
            var life=Component.literal(lifeFormat.format(current)).withColor(healthColor);
            var limit=Component.literal(lifeFormat.format(maximum)).withColor(0xD7DBE6);
            g.drawString(font,Component.translatable("core.sablelife.current_life",life,limit),10,201,0xAEB8C7,false);
        }
        if(page!=1&&page<4)g.drawString(font,Component.literal(menu.snapshot().getString("State")),10,imageHeight-33,0xAEB8C7,false);
    }

    private void renderAddonLabels(GuiGraphics g) {
        fittedLabel(g, Component.translatable(addonPage.titleKey()), 34, imageWidth - 20, 0xD9C4ED);
        for (var row : addonRows) {
            int color = row.button().active ? 0xE6D8EA : 0xAEB8C7;
            fittedLabel(g, Component.translatable(row.setting().nameKey()), row.button().getY() - topPos + 4, 134, color);
        }
        if (addonSubpages > 1 && fitsAddonSubpager()) {
            int first = addonSubpage * addonRowsPerSubpage;
            var range = Component.translatable("core.sablelife.addon_rows", first + 1, first + addonRows.size(), addonPage.settings().size());
            g.drawString(font, range, (imageWidth - font.width(range)) / 2, imageHeight - 38, 0xAEB8C7, false);
        }
        drawPageNumber(g);
    }

    private void renderFieldLimit(GuiGraphics g,int index,int y){
        String prefix = switch (keys[index]) {
            case DeathPresentation.OFFSET_Y -> "±";
            case CoreOverrideSettings.OUTPUT_CHANNEL, COLLISION_DISABLE_CHANNEL -> "0–";
            default -> "≤";
        };
        var limit=Component.literal(prefix + (int)maximum(index));
        int rate=menu.snapshot().getInt("ActivationTokenRate");
        if(survival()&&page==0&&index==1&&rate>0){
            var price=Component.translatable("survival_tokens.sablelife.hp_rate",rate);
            float scale=Math.min(.8F,48F/Math.max(1,font.width(price)));
            g.drawString(font,limit,240,y-4,0xAEB8C7,false);
            g.pose().pushPose();
            g.pose().translate(240,y+5,0);
            g.pose().scale(scale,scale,1);
            g.drawString(font,price,0,0,0xFFCA54,false);
            g.pose().popPose();
        }else g.drawString(font,limit,240,y,0xAEB8C7,false);
    }

    private void label(GuiGraphics g,String key,int y,int width){label(g,key,y,width,0xE6D8EA);}
    private void label(GuiGraphics g,String key,int y,int width,int color){fittedLabel(g,tr(key),y,width,color);}
    private void fittedLabel(GuiGraphics g, Component text, int y, int width, int color) {
        float scale = Math.min(1, width / (float)Math.max(1, font.width(text)));
        g.pose().pushPose();
        g.pose().translate(10, y, 0);
        g.pose().scale(scale, scale, 1);
        g.drawString(font, text, 0, 0, color, false);
        g.pose().popPose();
    }
    @Override public void render(GuiGraphics g,int x,int y,float partial){sync();renderBackground(g,x,y,partial);super.render(g,x,y,partial);renderTooltip(g,x,y);}
}
