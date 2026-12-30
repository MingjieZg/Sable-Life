package dev.sablelife.client;

import dev.sablelife.SableLife;
import dev.sablelife.SableLifeServerConfig;
import dev.sablelife.module.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

@EventBusSubscriber(modid = SableLife.MOD_ID, bus = EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class HeartDashboardScreen extends AbstractContainerScreen<HeartDashboardMenu> {
    private static final java.util.regex.Pattern BUILTIN_NUMBER = java.util.regex.Pattern.compile("-?[0-9]{0,5}(\\.[0-9]{0,2})?");
    private static final java.util.regex.Pattern ADDON_NUMBER = java.util.regex.Pattern.compile("[-+]?[0-9]*(\\.[0-9]*)?([eE][-+]?[0-9]*)?");
    private static final java.util.regex.Pattern PRECISE_NUMBER = java.util.regex.Pattern.compile("-?[0-9]{0,3}(\\.[0-9]{0,6})?");
    private static final java.util.regex.Pattern SENSOR_DISTANCE_NUMBER = java.util.regex.Pattern.compile("[0-9]{0,3}");
    private static final java.util.regex.Pattern TWO_DIGIT_NUMBER = java.util.regex.Pattern.compile("[0-9]{0,2}");
    private static final java.util.regex.Pattern CHANNEL_NUMBER = java.util.regex.Pattern.compile("[0-9]{0,5}");
    private static final ModuleFields.Field LIGHT_TIMELINE_FIELD =
            new ModuleFields.Field("lightTimeline", 0, 0, 0, 1, List.of("light_gradient"));
    public static boolean marking;
    private static final UUID NONE = new UUID(0, 0);
    private UUID selected = NONE, last = NONE;
    private int page, parameterPage, deleteUntil;
    private Set<UUID> beforeAdd;
    private String addingType="";
    private int addExpires;
    private Button savePreset,moveModuleUp,moveModuleDown,copyModule;
    private EditBox moduleSearch;
    private String moduleQuery="";
    private List<VirtualModule> filteredModules=List.of();
    private List<ModuleFolders.Row> folderRows=List.of();
    private final Set<String> collapsedGroups=new HashSet<>();
    private final Set<UUID> groupSelection = new LinkedHashSet<>();
    private final Map<UUID, Boolean> groupMembershipEdits = new LinkedHashMap<>();
    private UUID groupSelectionAnchor;
    private ModuleFolders.Row groupDestination;
    private Button moveToGroup, ungroupSelection, cancelGroupSelection, confirmGroupMembers;
    private UUID pendingJump;private int pendingMove=-1;
    void inspectAction(String operation,UUID id,double value,String text){PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,menu.snapshot().getInt("Revision"),id,operation,"",value,text));}
    UUID selectedId(){return selected;}
    void openGraphProperties(UUID id) {
        if (groupDestination != null) endGroupAssignment();
        clearGroupSelection();
        activeFolder = "";
        parameterPage = 0;
        jumpTo(id, -1);
    }
    void jumpTo(UUID id,int move){sync();var target=modules.stream().filter(m->m.id().equals(id)).findFirst().orElse(null);if(target==null)return;moduleQuery="";collapsedGroups.remove(target.group());moduleSearch.setValue("");selected=id;refreshSidebar();page=Math.max(0,sidebarIndex(id))/Math.max(1,sidebarSlots);pendingJump=id;pendingMove=move;inspectAction("select",id,0,"");minecraft.setScreen(this);}
    private int sidebarIndex(UUID id){for(int i=0;i<folderRows.size();i++)if(!folderRows.get(i).header()&&folderRows.get(i).module().id().equals(id))return i;return -1;}
    private int sidebarCapacity() { return Math.max(1, sidebarSlots - (groupDestination == null ? 0 : 1)); }
    private int lastSidebarPage() { return Math.max(0, (folderRows.size() - 1) / sidebarCapacity()); }
    private int sidebarPosition(int index) { return page * sidebarCapacity() + index - (groupDestination == null ? 0 : 1); }

    private ModuleFolders.Row visibleSidebarRow(int index) {
        if (groupDestination != null && index == 0) return groupDestination;
        int position = sidebarPosition(index);
        return position < folderRows.size() ? folderRows.get(position) : null;
    }

    private void clickSidebar(int index, boolean control, boolean shift) {
        var row = visibleSidebarRow(index);
        if (row == null) return;
        if (row.header()) {
            if (groupDestination != null && row.group().equals(groupDestination.group())) return;
            if (groupDestination == null && control && canGroup()) {
                modules.stream().filter(module -> module.group().equals(row.group()))
                        .map(VirtualModule::id).forEach(groupSelection::add);
            } else {
                activeFolder=row.group();
                if (!collapsedGroups.add(row.group())) collapsedGroups.remove(row.group());
                refreshSidebar();
            }
        } else if (canGroup() && groupDestination != null) {
            editGroupMembership(row.module(), sidebarPosition(index), shift);
        } else if (canGroup() && (control || shift)) {
            UUID id = row.module().id();
            int anchor = sidebarIndex(groupSelectionAnchor == null ? selected : groupSelectionAnchor);
            if (shift && anchor >= 0) {
                int position = sidebarPosition(index);
                for (var entry : folderRows.subList(Math.min(anchor, position), Math.max(anchor, position) + 1)) {
                    if (!entry.header()) groupSelection.add(entry.module().id());
                }
            } else if (!groupSelection.add(id)) {
                groupSelection.remove(id);
            }
            groupSelectionAnchor = id;
        } else {
            clearGroupSelection();
            activeFolder="";
            selected = row.module().id();
            action("select", "", 0, "");
        }
        sync();
    }

    private void clearGroupSelection() {
        groupSelection.clear();
        groupSelectionAnchor = null;
    }

    private void startGroupAssignment(ModuleFolders.Row group) {
        clearGroupSelection();
        groupDestination = group;
        collapsedGroups.remove(group.group());
        refreshSidebar();
        page = 0;
        updateGroupConfirmTooltip();
        sync();
    }

    private void endGroupAssignment() {
        String group = groupDestination.group();
        groupDestination = null;
        groupMembershipEdits.clear();
        clearGroupSelection();
        refreshSidebar();
        for (int i = 0; i < folderRows.size(); i++) {
            var row = folderRows.get(i);
            if (row.header() && row.group().equals(group)) {
                page = i / sidebarCapacity();
                break;
            }
        }
    }

    private boolean canGroup() { return snapshot.getBoolean("GroupTools") && snapshot.getBoolean("Editable"); }
    private boolean canRemoveGroupMembers() { return snapshot.getBoolean("GroupMemberEditing"); }

    private void updateGroupConfirmTooltip() {
        confirmGroupMembers.setTooltip(net.minecraft.client.gui.components.Tooltip.create(
                tr(canRemoveGroupMembers() ? "group_members_help" : "group_confirm_help")));
    }

    private boolean isGroupMember(VirtualModule module) {
        return module.group().equals(groupDestination.group());
    }

    private boolean groupMemberChecked(VirtualModule module) {
        return groupMembershipEdits.getOrDefault(module.id(), isGroupMember(module));
    }

    private void setGroupMemberChecked(VirtualModule module, boolean checked) {
        boolean member = isGroupMember(module);
        if (member && !canRemoveGroupMembers()) return;
        if (member == checked) groupMembershipEdits.remove(module.id());
        else groupMembershipEdits.put(module.id(), checked);
    }

    private void editGroupMembership(VirtualModule module, int position, boolean shift) {
        boolean checked = !groupMemberChecked(module);
        int anchor = sidebarIndex(groupSelectionAnchor);
        if (shift && anchor >= 0) {
            for (var row : folderRows.subList(Math.min(anchor, position), Math.max(anchor, position) + 1)) {
                if (!row.header()) setGroupMemberChecked(row.module(), checked);
            }
        } else {
            setGroupMemberChecked(module, checked);
        }
        groupSelectionAnchor = module.id();
    }

    private void confirmGroupMembership() {
        sync();
        if (groupDestination == null || groupMembershipEdits.isEmpty()) return;
        if (canRemoveGroupMembers()) {
            var members = modules.stream().filter(this::groupMemberChecked).map(VirtualModule::id).toList();
            PacketDistributor.sendToServer(ModuleNetworking.Action.groupMembers(
                    menu.containerId, snapshot.getInt("Revision"), members, groupDestination.group()));
        } else if (!assignGroup(groupMembershipEdits.keySet(), groupDestination.group())) {
            return;
        }
        endGroupAssignment();
        sync();
    }

    private final FolderLayout layout=new FolderLayout();
    private boolean grouped,viewChosen;
    private int visualReorderRevision=-1;
    private String activeFolder="";
    void openFolderManager(ModuleInspectorScreen inspector){
        sync();
        if(canGroup())minecraft.setScreen(new FolderManagerScreen(this,inspector));
    }
    // Use the dashboard's actual rows and pagination while the properties area hosts the editor.
    String folderSearch(String value){
        String previous=moduleQuery;
        moduleQuery=value;
        refreshSidebar();
        return previous;
    }
    int folderPanelX(){return leftPos+detailX;}
    int folderPanelWidth(){return detailWidth;}
    int folderPanelY(){return topPos+Math.max(0,(imageHeight-186)/2);}
    int folderRevision(){return snapshot.getInt("Revision");}
    boolean refreshFolders(){
        sync();
        return canGroup();
    }
    void focusFolder(String group){
        activeFolder=group;
        for(int i=0;i<folderRows.size();i++){
            var row=folderRows.get(i);
            if(row.header() && row.group().equals(group)){
                page=i/sidebarCapacity();
                break;
            }
        }
        sync();
    }
    void drawFolderSidebar(GuiGraphics g,int x,int y,float partial){
        g.fill(leftPos-2,topPos-2,leftPos+imageWidth+2,topPos+imageHeight+2,0xff9b614e);
        g.fill(leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xff242632);
        int separator=leftPos+detailX-8;
        g.fill(separator,topPos+8,separator+2,topPos+imageHeight-8,0xff9573b1);
        g.drawCenteredString(font,font.plainSubstrByWidth(tr("modules").getString(),detailX-20),
                leftPos+(detailX-5)/2,topPos+28,0xffefdef7);
        for(var row:rows)if(row.visible)row.render(g,-1,-1,partial);
        previousModules.render(g,x,y,partial);
        nextModules.render(g,x,y,partial);
        LifeUiStyle.drawPageNumber(g,font,Component.literal((page+1)+" / "+(lastSidebarPage()+1)),
                previousModules,nextModules,0,0);
    }
    void scrollFolderList(int delta){
        page=Math.clamp(page+delta,0,lastSidebarPage());
        sync();
    }
    String folderAt(double x,double y){
        if(previousModules.isMouseOver(x,y))scrollFolderList(-1);
        else if(nextModules.isMouseOver(x,y))scrollFolderList(1);
        for(int i=0;i<rows.size();i++){
            if(!rows.get(i).isMouseOver(x,y))continue;
            var row=visibleSidebarRow(i);
            if(row!=null && row.header())return row.group();
        }
        return "";
    }
    List<String> groups() { return layout.names(modules); }
    boolean grouped(){return grouped;}
    String folderName(){return activeFolder;}
    int folderColor(String group){return layout.color(group);}
    void folderView(boolean enabled,Boolean collapse){
        grouped=enabled;viewChosen=true;
        activeFolder="";
        clearGroupSelection();
        if(collapse!=null){
            collapsedGroups.clear();
            if(collapse)collapsedGroups.addAll(groups());
        }
        refreshSidebar();
        page=Math.max(0,sidebarIndex(selected))/sidebarCapacity();
    }
    void folderChange(String op,int index,String text){
        action("folder",op,index,text);
        if(op.equals("color"))return;
        grouped=true;viewChosen=true;
        if(op.equals("create")||op.equals("rename"))activeFolder=text.trim();
        if(op.equals("delete"))activeFolder="";
        if(op.equals("create")||op.equals("rename"))collapsedGroups.remove(activeFolder);
    }
    private int folderIndex(){return activeFolder.isEmpty()?-1:groups().indexOf(activeFolder);}
    private boolean canMoveRow(int direction){
        if(!moduleQuery.isBlank())return false;
        int folder=folderIndex();
        if(folder>=0)return folder+direction>=0 && folder+direction<groups().size();
        int index=sidebarIndex(selected);
        if(index<0 || index+direction<0 || index+direction>=folderRows.size())return false;
        var next=folderRows.get(index+direction);
        return !next.header() && next.group().equals(folderRows.get(index).group());
    }

    void moveToGroup(String name) {
        if (assignGroup(groupSelection, name)) {
            grouped=true;viewChosen=true;activeFolder="";
            clearGroupSelection();
            sync();
        }
    }

    private boolean assignGroup(Collection<UUID> ids, String name) {
        var current = menu.snapshot();
        if (ids.isEmpty() || !current.getBoolean("GroupTools") || !current.getBoolean("Editable") || !ModuleFolders.valid(name)) return false;
        collapsedGroups.remove(name.trim());
        PacketDistributor.sendToServer(ModuleNetworking.Action.groupBatch(menu.containerId, current.getInt("Revision"), ids, name));
        return true;
    }

    private int reorderDestination=-1,reorderExpires;
    private int parameterSlots, rowPitch, detailX, inputX, applyX, detailWidth;
    private DashboardPageMemory.View view=new DashboardPageMemory.View();
    private boolean restoreProperties, detailReady;
    private String currentSection="";

    private void rememberProperties() {
        if (!detailReady || last.equals(NONE) || parameters.isEmpty()) return;
        var memory=view.modules.computeIfAbsent(last,k->new DashboardPageMemory.Properties());
        memory.active=currentSection;
        int first=Math.clamp(parameterPage*Math.max(1,parameterSlots),0,parameters.size()-1);
        memory.positions.put(currentSection,new DashboardPageMemory.Position(parameters.get(first).key(),parameterPage));
    }

    private List<String> sidebarKeys() {
        return folderRows.stream().map(row->row.header()?"folder:"+row.group():row.module().id().toString()).toList();
    }

    private void rememberSidebar() {
        if(!selectionRestored || groupDestination!=null || !moduleQuery.isBlank()) return;
        view.grouped=viewChosen?grouped:null;
        view.collapsed=Set.copyOf(collapsedGroups);
        view.selection=selected;
        var keys=sidebarKeys();
        int first=page*sidebarCapacity();
        int index=keys.indexOf(selected.toString());
        if(index>=first && index<first+sidebarCapacity()) first=index;
        view.sidebar=first<keys.size()?new DashboardPageMemory.Position(keys.get(first),page):null;
    }
    private final List<Button> propertyTabs=new java.util.ArrayList<>();
    private List<PropertyLayout.Section> visibleTabs=List.of();
    private int propertyY=63;

    private void selectPropertyTab(int index) {
        var state=view.modules.get(selected);
        if(state==null || index>=visibleTabs.size()) return;
        var tab=visibleTabs.get(index);
        if(tab.orb()==OrbSection.APPEARANCE) {
            var module=selected();
            if(!detailReady || !parameterEditorsEnabled || module==null || !module.type().equals("energy_orb")) return;
            rememberProperties();
            clearParameterFocus();
            minecraft.setScreen(new OrbPreviewScreen(this,module));
            return;
        }
        if(state.active.equals(tab.id())) return;
        rememberProperties();
        clearParameterFocus();
        state.active=tab.id();
        restoreProperties=true;
        sync();
    }

    private void layoutPropertyTabs(VirtualModule module,PropertyLayout.Section state) {
        int y=state==null?63:63+rowPitch+2;
        if(propertyY!=y) {
            propertyY=y;
            for(int i=0;i<fields.size();i++) {
                int top=topPos+y+i*rowPitch;
                fields.get(i).setY(top);
                for(var group:List.of(choices,applyButtons,rgbButtons,noneButtons,soundFolders,vanillaFolders,outputPreviews,outputRemovals))
                    group.get(i).setY(top-1);
            }
        }
        parameterSlots=slotsAt(propertyY);
        int count=visibleTabs.size();
        for(int i=0;i<propertyTabs.size();i++) {
            var button=propertyTabs.get(i);
            button.visible=i<count;
            if(!button.visible) continue;
            int start=i*(detailWidth+2)/count;
            int end=(i+1)*(detailWidth+2)/count;
            button.setX(leftPos+detailX+start);
            button.setWidth(end-start-2);
            var tab=visibleTabs.get(i);
            button.active=tab.orb()!=OrbSection.APPEARANCE || (detailReady && parameterEditorsEnabled);
            button.setMessage(tab.title(module));
            LifeUiStyle.selectedTab(button,state==tab);
        }
    }
    private int sidebarSlots = 8;
    private int sidebarPitch;
    private float textScale() { return LifeUiStyle.scale(); }
    private int slotsAt(int y) { return Math.max(1,(pagerY()-y)/rowPitch); }
    private int pagerY() { return imageHeight - 99; }
    private int triggerY() { return imageHeight - 73; }
    private int markY() { return imageHeight - 51; }
    private int bottomY() { return imageHeight - 20; }
    private int moduleHelpX() { return applyX - 22; }
    private void changeDensity() {
        changeDensity(1);
    }
    private void changeDensity(int direction) {
        LifeUiStyle.cycle(direction);
        // Changing layout must not silently discard typed edits.
        for (int i = 0; i < fields.size(); i++) if (fields.get(i).isFocused() && fields.get(i).active) apply(i);
        if (name.active && name.isFocused()) { action("edit", "name", 0, name.getValue()); name.setFocused(false); }
        if (channel.active && channel.isFocused()) applyChannel();
        if(rampEnd!=null&&rampEnd.isFocused())applyRange(rampRow);
        rebuildWidgets();
    }
    private boolean selectionRestored;
    private Button samples, hurtSettings;
    private final List<Button> rgbButtons=new ArrayList<>();
    private String pendingRgb="";private double pendingRgbMode;
    private Button releaseLife, tokenHelp;
    private static final int HEADER_GAP = 4;
    private static final int HEADER_OPTION_WIDTH = 45;
    private Button settingsNav, lootNav, languageNav, densityNav, closeNav;
    private final List<Button> rows = new ArrayList<>(), edits = new ArrayList<>();
    private final List<EditBox> fields = new ArrayList<>();
    private final List<Button> applyButtons = new ArrayList<>(), choices = new ArrayList<>(), soundFolders = new ArrayList<>(), vanillaFolders = new ArrayList<>(), noneButtons = new ArrayList<>();
    private final List<Button> outputPreviews = new ArrayList<>(), outputRemovals = new ArrayList<>();
    private static final String OUTPUT_ROW = "__output_face_";
    private static final String ADD_OUTPUT_ROW = "__add_output_face";
    private static final ModuleFields.Field NAVIGATION_POINT_FIELD = new ModuleFields.Field(
            MarkingSessions.NAVIGATION_POINT, 0, 0, 0, 1, List.of("facing_world"));
    private Button powerMark, powerPreview;
    private Button add, toggle, trigger, remove, mark, preview, channelApply, previousParameters, nextParameters, previousModules, nextModules;
    private EditBox name, channel;
    private CompoundTag snapshot = new CompoundTag();
    private net.minecraft.world.item.component.CustomData decodedData;
    private final List<VirtualModule> modules = new ArrayList<>();
    private final List<String> statuses = new ArrayList<>();
    private List<ModuleFields.Field> parameters = List.of();
    private boolean parameterEditorsEnabled;
    private EditBox rampEnd;
    private boolean randomRange;
    private static boolean rangeField(String key) {
        return key.equals("redstoneRampStart") || key.equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS);
    }
    private int rampRow=-1;
    private int rampHalf(){return (applyX-inputX-20)/2;}
    public HeartDashboardScreen(HeartDashboardMenu menu,Inventory inventory,Component title){super(menu,inventory,title);imageWidth=360;imageHeight=234;}
    private Component tr(String key) { return Component.translatable("dashboard.sablelife." + key); }
    private Button button(Component text, int x, int y, int width, Runnable action) {
        return addRenderableWidget(LifeUiStyle.button(text, leftPos + x, topPos + y, width, 18, action));
    }
    private void action(String operation, String key, double value, String text) {
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, snapshot.getInt("Revision"), selected, operation, key, value, text));
    }
    private void mark(boolean watchedPart) {
        var module = selected();
        if (module != null && module.type().equals(VirtualModule.STEP_ASSIST)) {
            if (module.value("stepScope") == 1) minecraft.setScreen(new StepPartsScreen(this, module, null));
            return;
        }
        PacketDistributor.sendToServer(ModuleNetworking.Action.mark(menu.containerId, snapshot.getInt("Revision"), selected, watchedPart));
    }
    boolean canAddModule(){var snapshot=menu.snapshot();return snapshot.getBoolean("Editable")&&snapshot.getList("Modules",10).size()<moduleLimit(snapshot);}
    private static int moduleLimit(CompoundTag snapshot){return snapshot.contains("ModuleLimit")?snapshot.getInt("ModuleLimit"):SableLifeServerConfig.DEFAULT_MODULES_PER_CREATURE;}
    void addType(String type){sync();trackAdd(type);action("add",type,0,folderIndex()>=0?activeFolder:"");activeFolder="";}
    void addPreset(CompoundTag tag){
        sync();
        trackAdd(tag.getString("Type"));
        var portable=ModulePreset.portable(tag);
        if(folderIndex()>=0)portable.putString("Group",activeFolder);
        action("add_preset",tag.getString("Type"),0,portable.toString());
        activeFolder="";
    }
    private void reorderModule(int direction){
        sync();
        if(grouped){
            if(!canMoveRow(direction))return;
            int folder=folderIndex();
            visualReorderRevision=snapshot.getInt("Revision");
            if(folder>=0)folderChange(direction<0?"up":"down",folder,"");
            else action("folder","item",direction,"");
            return;
        }
        if(selected()!=null){reorderDestination=modules.indexOf(selected())+direction;reorderExpires=tickCount+100;action("reorder","",direction,"");}}
    private void trackAdd(String type){beforeAdd=new HashSet<>(modules.stream().map(VirtualModule::id).toList());addingType=type;addExpires=tickCount+100;}
    boolean savePreset(String name){sync();var module=selected();if(module==null||displayModelOmitted(module))return false;try{ModulePresetLibrary.save(name,module.save());return true;}catch(java.io.IOException e){return false;}}
    public List<String> availableTypes() {
        var data = menu.snapshot();
        return data.getList("AvailableTypes", 8).stream().map(value -> value.getAsString())
                .filter(type -> HeartDashboardMenu.canChooseModule(data, type)).toList();
    }
    private List<VirtualModule> sidebarModules() { return filteredModules; }
    private void refreshSidebar(){var result=new ArrayList<VirtualModule>();for(int i=0;i<modules.size();i++){var m=modules.get(i);if(ModuleSearch.matches(m,ModuleText.name(m.type()).getString(),i+1,moduleQuery)||!moduleQuery.isBlank()&&m.group().toLowerCase(Locale.ROOT).contains(moduleQuery.toLowerCase(Locale.ROOT)))result.add(m);}filteredModules=List.copyOf(result);folderRows=grouped ? layout.rows(modules,filteredModules,collapsedGroups,!moduleQuery.isBlank())
                : filteredModules.stream().map(m->new ModuleFolders.Row("",m,0)).toList();
        if (groupDestination != null) {
            String group = groupDestination.group();
            int memberCount = (int) modules.stream().filter(module -> module.group().equals(group)).count();
            groupDestination = new ModuleFolders.Row(group, null, memberCount);
            var ordered = new ArrayList<ModuleFolders.Row>(folderRows.size());
            folderRows.stream().filter(row -> row.group().equals(group) && !row.header()).forEach(ordered::add);
            folderRows.stream().filter(row -> !row.group().equals(group)).forEach(ordered::add);
            folderRows = List.copyOf(ordered);
        }
    }


    private VirtualModule selected() { return modules.stream().filter(m -> m.id().equals(selected)).findFirst().orElse(null); }
    private boolean displayModelOmitted(VirtualModule module) {
        return module != null && (module.type().equals("item_display") || module.type().equals(VirtualModule.SENSOR_MINE))
                && snapshot.getList("Modules", 10).getCompound(modules.indexOf(module)).getBoolean(VirtualModule.DISPLAY_MODEL_OMITTED);
    }
    private Component projectileAppearance(VirtualModule module) {
        if (minecraft.level != null && !module.save().getCompound("ProjectileItem").isEmpty())
            return module.projectileItem(minecraft.level.registryAccess()).getHoverName();
        return tr(switch (module.type()) {
            case "item_display" -> "display_empty";
            case "arrow" -> "projectile_default_arrow";
            case "homing" -> "projectile_default_homing";
            case VirtualModule.SENSOR_MINE -> "mineDefaultItem";
            default -> "projectile_default";
        });
    }
    private Component interactionItemLabel(VirtualModule module) {
        if (snapshot.getBoolean("ControlCore") || snapshot.getBoolean("SurvivalCore") || module.interactionUsesStock())
            return tr("choice_interaction_item_slot");
        var sample = module.interactionSample();
        if (!sample.isEmpty()) return sample.getHoverName();
        return tr(module.interactionSampleUnavailable() ? "choice_interaction_item_unavailable" : "choice_interaction_item_slot");
    }
    private int frequencySlotsX() { return inputX-2*(Math.min(16,rowPitch-2)+5)-8; }
    private int frequencyButtonX() { return inputX; }
    private int frequencyButtonWidth() { return Math.max(45,Math.min(65,Math.round(detailWidth*.2f))); }
    @Override protected void init() {
        int sidebarFirst=page*sidebarCapacity();
        refreshSidebar();
        int oldFirst=parameterPage*parameterSlots;
        String topField=oldFirst<parameters.size()?parameters.get(oldFirst).key():null;
        imageWidth = Math.max(300, Math.min(480, width - 14));
        imageHeight = Math.max(200, height - 14);
        rowPitch = Math.max(12,(int)Math.ceil((font.lineHeight+8)*textScale()));
        parameterSlots = slotsAt(63);
        sidebarPitch = Math.max(14,(int)Math.ceil(font.lineHeight*textScale())+8);
        sidebarSlots = Math.max(1,(imageHeight - 44 - 47)/sidebarPitch);
        if(topField!=null)for(int i=0;i<parameters.size();i++)if(parameters.get(i).key().equals(topField)){parameterPage=i/slotsAt(propertyY);break;}
        if(groupDestination==null && groupSelection.isEmpty())
            page=Math.min(lastSidebarPage(),sidebarFirst/sidebarCapacity());
        detailX = Math.min(143,Math.max(103,Math.round(imageWidth*.30f))); detailWidth = imageWidth - detailX - 11;
        inputX = detailX + Math.round(detailWidth * .46f); applyX = imageWidth - 49;
        propertyY=63;
        super.init(); rows.clear(); edits.clear(); fields.clear(); applyButtons.clear(); choices.clear(); soundFolders.clear(); vanillaFolders.clear(); noneButtons.clear();rgbButtons.clear();
        outputPreviews.clear(); outputRemovals.clear();
        int headerRight = detailX + detailWidth;
        int closeX = headerRight - 16;
        int releaseX = moduleHelpX();
        int densityX = releaseX - HEADER_GAP - HEADER_OPTION_WIDTH;
        int languageX = densityX - HEADER_GAP - HEADER_OPTION_WIDTH;
        int navX = 11;
        int navWidth = (languageX - navX - 3 * HEADER_GAP) / 3;
        int navStep = navWidth + HEADER_GAP;
        int wirelessX = navX + navStep;
        settingsNav = button(tr("settings"), navX, 8, navWidth, () -> {
            var snapshot = menu.snapshot();
            if (snapshot.getBoolean("ControlCore") && !snapshot.getBoolean("OwnerSettings"))
                minecraft.setScreen(new ManualScreen(this, "survival_core"));
            else action("settings", "", 0, "");
        });
        button(tr("wireless"), wirelessX, 8, navWidth, () -> action("wireless", "", 0, ""));
        lootNav = button(tr("loot"), navX + 2 * navStep, 8, navWidth, () -> action("loot", "", 0, ""));
        languageNav = button(Component.translatable("language_picker.sablelife.button"), languageX, 8,
                HEADER_OPTION_WIDTH, () -> minecraft.setScreen(new LanguagePickerScreen(this)));
        languageNav.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("language_picker.sablelife.help")));
        densityNav = button(tr("density_" + LifeUiStyle.density()), densityX, 8, HEADER_OPTION_WIDTH, this::changeDensity);
        LifeUiStyle.reverse(densityNav, () -> changeDensity(-1));
        densityNav.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("density_help")));
        releaseLife = button(tr("release").copy().withStyle(net.minecraft.ChatFormatting.RED), releaseX, 8,
                closeX - HEADER_GAP - releaseX, () -> action("release", "", 0, ""));
        releaseLife.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("release_help")));
        closeNav = button(Component.literal("\u00d7"), closeX, 8, 16, this::onClose);
        closeNav.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("close")));
        int searchY = 30;
        Component searchLabel = tr("module_search");
        moduleSearch = new EditBox(font, leftPos + navX, topPos + searchY, navWidth, 16, searchLabel);
        moduleSearch.setMaxLength(80);
        int hintWidth = moduleSearch.getInnerWidth();
        moduleSearch.setHint(font.width(searchLabel) <= hintWidth ? searchLabel : Component.literal(
                font.plainSubstrByWidth(searchLabel.getString(), hintWidth - font.width("…")) + "…"));
        moduleSearch.setValue(moduleQuery);
        moduleSearch.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("module_search_help")));
        moduleSearch.setResponder(value->{moduleQuery=value;refreshSidebar();page=0;});addRenderableWidget(moduleSearch);
        int sidebarRight = detailX - 16;
        var manager = button(Component.literal("…"), wirelessX, searchY, sidebarRight - wirelessX,
                () -> minecraft.setScreen(new ModuleInspectorScreen(this)));
        manager.setHeight(moduleSearch.getHeight());
        manager.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("inspector.sablelife.title")));
        for (int i = 0; i < sidebarSlots; i++) {
            int index = i;
            rows.add(button(Component.empty(), navX, 47 + i * sidebarPitch, sidebarRight - navX, () -> {
                clickSidebar(index, hasControlDown(), hasShiftDown());
            }));
            rows.getLast().setHeight(sidebarPitch - 2);
        }
        previousModules = button(Component.literal("‹"), 11, imageHeight - 44, 27, () -> { page = Math.max(0, page - 1); sync(); });
        nextModules = button(Component.literal("›"), detailX-43, imageHeight - 44, 27, () -> {
            page = Math.min(lastSidebarPage(), page + 1); sync();
        });
        int strip=detailX-27,arrow=strip>=110?19:14,space=strip-2*arrow-9,addWidth=(int)Math.ceil(space*.6),copyWidth=space-addWidth;
        int confirmWidth = 30;
        confirmGroupMembers = button(tr("group_confirm"), 11 + strip - confirmWidth, 47, confirmWidth, this::confirmGroupMembership);
        confirmGroupMembers.setHeight(sidebarPitch - 2);
        updateGroupConfirmTooltip();
        add=button(tr("add_short"),11,bottomY(),addWidth,()->minecraft.setScreen(new ModulePickerScreen(this,availableTypes())));
        copyModule=button(tr("copy_module"),14+addWidth,bottomY(),copyWidth,()->{sync();var current=selected();if(current!=null){trackAdd(current.type());action("copy","",0,"");}});
        copyModule.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("copy_module_help")));
        moveModuleUp=button(Component.literal("↑"),17+addWidth+copyWidth,bottomY(),arrow,()->reorderModule(-1));
        moveModuleDown=button(Component.literal("↓"),20+addWidth+copyWidth+arrow,bottomY(),arrow,()->reorderModule(1));
        moveModuleUp.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("module_picker.sablelife.move_up")));
        moveModuleDown.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("module_picker.sablelife.move_down")));
        int cancelWidth = 14, ungroupWidth = Math.min(35, strip / 4);
        int moveWidth = strip - ungroupWidth - cancelWidth - 6;
        moveToGroup = button(Component.empty(), 11, bottomY(), moveWidth,
                () -> minecraft.setScreen(new ModuleGroupPickerScreen(this, groupSelection.size())));
        moveToGroup.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("group_move_help")));
        ungroupSelection = button(tr("group_remove_short"), 14 + moveWidth, bottomY(), ungroupWidth, () -> moveToGroup(""));
        ungroupSelection.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("group_remove")));
        cancelGroupSelection = button(Component.literal("×"), 17 + moveWidth + ungroupWidth, bottomY(), cancelWidth,
                () -> { clearGroupSelection(); sync(); });
        cancelGroupSelection.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("group_select_done")));
        tokenHelp=button(Component.literal("?"),imageWidth-26,51,15,()->{});
        tokenHelp.setHeight(11);
        tokenHelp.visible=false;
        name = new EditBox(font, leftPos + detailX, topPos + 34, detailWidth - 65, 16, tr("name")); name.setMaxLength(40); addRenderableWidget(name);
        button(Component.literal("?"), moduleHelpX(), 33, 19, () -> {
            var module = selected();
            minecraft.setScreen(new ManualScreen(this, module == null || module.type().indexOf(':') >= 0 ? "getting_started" : module.type()));
        }).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("manual.sablelife.help")));
        edits.add(button(Component.literal("✓"), applyX, 33, 38, () -> { action("edit", "name", 0, name.getValue()); name.setFocused(false); }));
        for (int i = 0; i < parameterSlots; i++) {
            int index = i, y = propertyY + i * rowPitch;
            var box = new EditBox(font, leftPos + inputX, topPos + y, applyX - inputX - 32, rowPitch - 2, Component.empty());
            box.setMaxLength(8); box.setFilter(s -> BUILTIN_NUMBER.matcher(s).matches()); fields.add(box); addRenderableWidget(box);
            var apply = button(Component.literal("✓"), applyX, y - 1, 38, () -> apply(index)); apply.setHeight(rowPitch - 1); applyButtons.add(apply); edits.add(apply);
            var choice = button(Component.empty(), inputX, y - 1, imageWidth - inputX - 11, () -> cycle(index, 1)); choice.setHeight(rowPitch - 1); choices.add(choice); edits.add(choice);
            LifeUiStyle.reverse(choice, () -> cycle(index, -1));
            var outputPreview = button(tr("preview"), inputX, y - 1, 40, () -> outputFaceAction(index, "preview"));
            outputPreview.setHeight(rowPitch - 1); outputPreviews.add(outputPreview);
            var outputRemoval = button(Component.literal("×").withStyle(net.minecraft.ChatFormatting.RED),
                    imageWidth - 29, y - 1, 18, () -> outputFaceAction(index, "face_remove"));
            outputRemoval.setHeight(rowPitch - 1);
            outputRemoval.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("remove_output_face")));
            outputRemovals.add(outputRemoval);
            var rgb=button(Component.literal("RGB"),inputX,y-1,36,()->toggleRgb(index));rgb.setHeight(rowPitch-1);rgb.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("rgb_help")));rgbButtons.add(rgb);
            var none = button(Component.empty(), inputX, y - 1, 18, () -> toggleNone(index));
            none.setHeight(rowPitch - 1); none.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("none_toggle"))); noneButtons.add(none);
            var vanilla = button(tr("vanilla_folder"), applyX - 2, y - 1, 19, () -> openVanillaSound(index));
            vanilla.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("vanilla_folder_help"))); vanilla.setHeight(rowPitch - 1); vanillaFolders.add(vanilla);
            var folder = button(tr("custom_folder"), applyX + 19, y - 1, 19, () -> net.minecraft.Util.getPlatform().openPath(dev.sablelife.sound.SoundLibrary.folder()));
            folder.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("sound_folder_help")));
            folder.setHeight(rowPitch - 1); soundFolders.add(folder);
        }
        rampEnd=new EditBox(font,0,0,40,rowPitch-2,tr("redstoneRampEnd"));
        rampEnd.setMaxLength(2);rampEnd.setFilter(s->TWO_DIGIT_NUMBER.matcher(s).matches());addRenderableWidget(rampEnd);
        propertyTabs.clear();
        for(int i=0;i<6;i++) {
            int index=i;
            var control=button(Component.empty(),detailX,62,1,()->selectPropertyTab(index));
            control.setHeight(rowPitch-1);
            propertyTabs.add(control);
        }
        previousParameters = button(Component.literal("‹"), detailX, pagerY(), 27, () -> changeParameterPage(-1));
        nextParameters = button(Component.literal("›"), imageWidth - 38, pagerY(), 27, () -> changeParameterPage(1));
        trigger = button(Component.empty(), detailX, triggerY(), detailWidth - 89, () -> chooseTrigger(1));
        LifeUiStyle.reverse(trigger, () -> chooseTrigger(-1));
        edits.add(trigger);
        int powerWidth = Math.min(78, (detailWidth - 10) / 4);
        powerMark = button(tr("power_mark"), detailX + detailWidth - powerWidth * 2 - 5, triggerY(), powerWidth,
                () -> action("mark", VirtualModule.POWER_INPUT, 0, ""));
        LifeUiStyle.reverse(powerMark, () -> {
            if (selected() != null && selected().customPower()) action("mark", VirtualModule.POWER_INPUT, -1, "");
        });
        powerPreview = button(tr("power_preview"), detailX + detailWidth - powerWidth, triggerY(), powerWidth,
                () -> action("preview", VirtualModule.POWER_INPUT, 0, ""));
        hurtSettings = button(tr("hurt_settings"), imageWidth - 94, triggerY(), 83, () -> { var m=selected(); if(m!=null) minecraft.setScreen(new HurtSettingsScreen(menu,minecraft.player.getInventory(),title,m.id())); });
        samples = button(tr("samples"), detailX, triggerY(), detailWidth, () -> action("samples", "", 0, ""));
        channel = new EditBox(font, leftPos + imageWidth - 94, topPos + triggerY() + 1, 47, 16, tr("channel"));
        channel.setMaxLength(5); channel.setFilter(s -> s.matches("[0-9]{0,5}")); addRenderableWidget(channel);
        channelApply = button(Component.literal("✓"), imageWidth - 42, triggerY(), 31, this::applyChannel); edits.add(channelApply);
        mark = button(tr("mark"), detailX, markY(), (detailWidth - 6) / 2, () -> mark(false)); edits.add(mark);
        preview = button(tr("preview"), detailX + (detailWidth + 6) / 2, markY(), (detailWidth - 6) / 2, () -> {
            var module = selected();
            action("preview", module != null && module.type().equals("wireless_redstone") ? ModuleRedstone.OUTPUT_FACE : "", 0, "");
        });
        toggle = button(Component.empty(), detailX, bottomY(), (detailWidth - 12) / 3, () -> {
            var m = selected(); if (m != null) action("edit", "enabled", m.enabled() ? 0 : 1, "");
        }); LifeUiStyle.reverse(toggle, toggle::onPress); edits.add(toggle);
        int bottomWidth=(detailWidth-12)/3;
        savePreset=button(Component.translatable("module_picker.sablelife.save"),detailX+bottomWidth+6,bottomY(),bottomWidth,()->minecraft.setScreen(new SaveModulePresetScreen(this)));
        savePreset.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("module_picker.sablelife.portable")));
        remove = button(tr("remove"), detailX+2*(bottomWidth+6), bottomY(), detailWidth-2*(bottomWidth+6), () -> {
            if (deleteUntil > tickCount) { action("remove", "", 0, ""); deleteUntil = 0; }
            else deleteUntil = tickCount + 60;
        }); edits.add(remove); sync();
    }
    private static boolean releaseRampLocksBuffer(VirtualModule module, String key) {
        return key.equals("redstoneBufferTime") && module != null && ModuleRedstone.releaseRampEnabled(module);
    }
    private static double displayedMaximum(VirtualModule module, ModuleFields.Field field) {
        double maximum = field.max() / field.scale();
        return field.key().equals("innerRadius") ? Math.min(maximum, Math.max(0, module.value("radius") - 1)) : maximum;
    }
    private static boolean preciseNumber(VirtualModule module, String key) {
        return key.equals(ModuleFields.STEP_EXTRA)
                || module.type().equals("auto_facing") && ModuleFields.facingOffset(key);
    }
    private static String formatParameterNumber(VirtualModule module, String key, double value, boolean precise) {
        if (twoDigitInteger(key) || threeDigitInteger(module, key) || channelInteger(key)) {
            return Integer.toString((int) value);
        }
        if (precise) return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
        return String.format(Locale.ROOT, "%.2f", value);
    }
    private static boolean channelInteger(String key) {
        return key.equals(ModuleFields.SEQUENCE_RESET_CHANNEL) || key.equals("dodgeChannel") || key.equals("sensorChannel") || key.equals("dispChannel")
                || key.equals("ownerSuccess") || key.equals("ownerFailure");
    }
    private static boolean twoDigitInteger(String key) {
        return ModuleFields.signalStrengthField(key) || key.equals(ModuleFields.MINE_DENSITY)
                || key.equals("lightBrightness");
    }
    private static boolean threeDigitInteger(VirtualModule module, String key) {
        return key.equals("ownerRange") || key.equals("chatRadius") || ModuleFields.sensorDistanceField(key)
                || module.type().equals(VirtualModule.SENSOR_MINE) && key.equals("impactCount");
    }
    private void apply(int index) {
        if (parameterPage * parameterSlots + index >= parameters.size()) return;
        var field = parameters.get(parameterPage * parameterSlots + index);
        if(field.key().equals("arenaRespawnRecord")){action("arena_clear","",0,"");return;}
        var box = fields.get(index);
        if (!box.visible || !box.active || field.choice() || releaseRampLocksBuffer(selected(), field.key())) return;
        if (field.key().equals("spriteId") && !SpriteVisual.validId(box.getValue())
                || ChatRules.textField(field.key()) && !ChatRules.validField(field.key(),box.getValue())
                || ModelAppearance.text(field.key()) && !ModelAppearance.valid(field.key(),box.getValue())) {
            box.setTextColor(0xFF7777);
            return;
        }
        if (ModuleFields.textInput(field.key())) {
            box.setTextColor(0xE0E0E0);
            action("edit", field.key(), field.key().equals("spriteId") && !box.getValue().isEmpty() ? 1 : 0, box.getValue());
            box.setFocused(false);
            return;
        }
        if(rangeField(field.key())){applyRange(index);return;}
        try {
            double n = Double.parseDouble(box.getValue());
            double min = field.min() / field.scale(), max = field.max() / field.scale();
            if (!Double.isFinite(n) || n < min || n > max) { box.setTextColor(0xFF7777); return; }
            double stored = n * field.scale();
            if (ChatControl.supports(selected().type()) || field.key().equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS)) {
                // Durations use whole ticks. Reject fractions while tolerating double round-off.
                if (Math.abs(stored - Math.rint(stored)) > 1e-9) { box.setTextColor(0xFF7777); return; }
                stored = Math.rint(stored);
            }
            action("edit", field.key(), stored, ""); box.setFocused(false); box.setTextColor(0xE0E0E0);
        } catch (NumberFormatException ignored) { box.setTextColor(0xFF7777); }
    }
    private void applyRange(int row){
        if(row<0||row>=fields.size()||!rampEnd.visible||!rampEnd.active)return;
        var start=fields.get(row);
        try{
            if (randomRange) {
                int range = RandomInterval.range(start.getValue(), rampEnd.getValue());
                if (range == 0) throw new NumberFormatException();
                action("edit",dev.sablelife.heart.CoreRelations.RANDOM_RANGE,range,"");
            } else {
                int from=Integer.parseInt(start.getValue()),to=Integer.parseInt(rampEnd.getValue());
                if(from<0||from>15||to<0||to>15)throw new NumberFormatException();
                action("edit","redstoneRampRange",0,from+"|"+to);
            }
            start.setFocused(false);rampEnd.setFocused(false);start.setTextColor(0xE0E0E0);rampEnd.setTextColor(0xE0E0E0);
        }catch(NumberFormatException invalid){start.setTextColor(0xFF7777);rampEnd.setTextColor(0xFF7777);}
    }
    private void clearParameterFocus() {
        var focused = getFocused();
        if (focused == rampEnd || fields.contains(focused) || choices.contains(focused)
                || applyButtons.contains(focused) || rgbButtons.contains(focused) || noneButtons.contains(focused)
                || soundFolders.contains(focused) || vanillaFolders.contains(focused)
                || outputPreviews.contains(focused) || outputRemovals.contains(focused)) setFocused(null);
        rampEnd.setFocused(false);
        fields.forEach(box -> box.setFocused(false));
    }
    private void changeParameterPage(int delta) {
        clearParameterFocus();
        parameterPage = Math.clamp(parameterPage + delta, 0, Math.max(0, (parameters.size() - 1) / parameterSlots));
        sync();
    }
    private void chooseTrigger(int direction) {
        var module = selected();
        if (module == null || !trigger.active) return;
        int max = snapshot.getBoolean("ControlCore") ? dev.sablelife.heart.RedstoneCorePolicy.maxTrigger(module.type()) : 5;
        var ids = java.util.stream.IntStream.rangeClosed(0,max)
                .filter(id -> id != 4 || MoveSet.supportsModule(module.type())).boxed().toList();
        chooseProperty(module, "trigger", direction, ids, tr("trigger_picker"), id -> tr("trigger_" + id));
    }

    private void chooseProperty(VirtualModule module, String key, int direction, List<Integer> ids,
                                Component title, java.util.function.IntFunction<Component> label) {
        int revision = snapshot.getInt("Revision");
        if (module.type().equals("energy_orb") && key.equals("blastStyle")) {
            VisualEffectPickerScreen.orbBlast(this,title,module,ids,label,
                    value -> PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,
                            revision,module.id(),"edit",key,value,"")));
            return;
        }
        VisualEffectPickerScreen.choose(this, title, ids, (int)module.value(key), direction, label,
                value -> PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,
                        revision, module.id(), "edit", key, value, "")));
    }
    private void applyChannel() {
        if (!channel.active) return;
        try { int n = Integer.parseInt(channel.getValue()); if (n >= 1 && n <= dev.sablelife.heart.HeartWireless.CHANNELS) { action("edit", "channel", n, ""); channel.setFocused(false); } } catch (NumberFormatException ignored) {}
    }
    private static boolean vanillaKnockbackLocked(VirtualModule module, String key) {
        return key.equals(ModuleFields.MELEE_VANILLA_KNOCKBACK) && !module.canEditMeleeVanillaKnockback();
    }
    private void cycle(int index, int direction) {
        if (parameterPage * parameterSlots + index >= parameters.size() || selected() == null) return;
        var field = parameters.get(parameterPage * parameterSlots + index); var m = selected();
        if (vanillaKnockbackLocked(m, field.key())) return;
        if (field.key().startsWith(OUTPUT_ROW) || field.key().equals(ADD_OUTPUT_ROW)) {
            if (direction > 0) outputFaceAction(index, "mark");
            return;
        }
        if(m.type().equals("wireless_redstone")&&m.value("redstoneStrengthMode")==2&&List.of("redstoneInvert","redstoneMode","redstonePulse").contains(field.key()))return;
        if(field.key().equals("summonAttack")){minecraft.setScreen(new SurfaceFieldPickerScreen(this,modules,m.summonAttackId(),indexValue->action("edit","summonAttack",indexValue,""),ModuleSummonedWeapon.ATTACKS,"summonAttack"));return;}
        if(field.key().equals("impactArea")){minecraft.setScreen(new SurfaceFieldPickerScreen(this,modules,m.impactFieldId(),indexValue->action("edit","impactArea",indexValue,"")));return;}
        if (field.key().equals("dodgeDirections")) {
            minecraft.setScreen(new DodgeDirectionsScreen(this,m,snapshot.getInt("Revision")));
            return;
        }
        if (field.key().equals(SoundCategories.KEY)) {
            minecraft.setScreen(new SoundCategoriesScreen(this,m,snapshot.getInt("Revision")));
            return;
        }
        if (field.key().equals("soundLink")) {
            int revision = snapshot.getInt("Revision");
            minecraft.setScreen(new SurfaceFieldPickerScreen(this, modules, m.soundLinkId(),
                    sensorIndex -> PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,
                            revision, m.id(), "edit", "soundLink", sensorIndex, "")), Set.of("sound_sensor"), "soundLink"));
            return;
        }
        if (field.key().equals("facingSensor")) {
            int revision = snapshot.getInt("Revision");
            minecraft.setScreen(new SurfaceFieldPickerScreen(this, modules, m.facingSensorId(),
                    sensorIndex -> PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,
                            revision, m.id(), "edit", "facingSensor", sensorIndex, "")), Set.of("sensor"), "facingSensor"));
            return;
        }
        if (field.key().equals(MarkingSessions.NAVIGATION_POINT)) {
            if (direction > 0) action("mark", MarkingSessions.NAVIGATION_POINT, 0, "");
            return;
        }
        if (field.key().equals("spriteTexture") || field.key().equals("spriteId")) {
            if (choices.get(index).active) {
                int revision = snapshot.getInt("Revision");
                minecraft.setScreen(new SpritePickerScreen(this, SpriteVisual.selectedTexture(m), (int)m.value("spritePeriod"),
                        m.value("spriteSize"), m.value("spriteHeight"),
                        choice -> PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,
                                revision, m.id(), "edit", SpriteVisual.EDIT, choice.width(), choice.encoded()))));
            }
            return;
        }
        if(field.key().equals("dampDirections")){minecraft.setScreen(new MotionDampingScreen(this,menu,m.id()));return;}
        if (field.equals(LIGHT_TIMELINE_FIELD)) {
            minecraft.setScreen(new LightTimelineScreen(this, menu, m.id(), LightTimeline.decode(m.text(field.key()))));
            return;
        }
        if (field.key().equals("particlePattern") || field.key().equals("shockPattern") || field.key().equals("logicMatch")) {
            minecraft.setScreen(new VisualEffectPickerScreen(this, field.choices(), (int) m.value(field.key()), value ->
                    PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,
                            menu.snapshot().getInt("Revision"), m.id(), "edit", field.key(), value, "")),
                    tr(field.key().equals("particlePattern") ? "particlePattern" : field.key().equals("logicMatch") ? "logic_gate_picker" : "visual_pattern_picker"),
                    field.key().equals("shockPattern") ? m : null));
            return;
        }
        if(field.key().equals("blueprintEditor")){minecraft.setScreen(new BlueprintSpawnScreen(this,menu,m.id()));return;}
        if(field.key().equals("arenaRespawnRecord")){action("arena_record","",0,"");return;}
        if(field.key().equals("arenaRespawnClear")){action("arena_clear","",0,"");return;}
        if (ChatSetupScreen.handles(field.key())) {
            if (snapshot.getBoolean("Editable")) minecraft.setScreen(new ChatSetupScreen(this, m, field.key()));
            return;
        }
        if(field.key().equals("signalRules")){action("signal_rules","",0,"");return;}
        if(field.key().equals("healthPhaseRules")){action("phase_rules","",0,"");return;}
        if(field.key().equals("armorRules")){action("armor_rules","",0,"");return;}
        if(field.key().equals("meleeProtected")){minecraft.setScreen(new CollisionProtectionScreen(this,menu,m.id()));return;}
        if(field.key().equals("arenaBuffGroups") || field.key().equals("armorRules")){action("arena_buffs","",0,"");return;}
        if (field.key().equals("commandEditor")) { minecraft.setScreen(new CommandProgramScreen(menu, minecraft.player.getInventory(), title, m.id())); return; }
        if (field.key().equals("messageEditor")) { minecraft.setScreen(new MessageDisplayScreen(this, menu, m.id())); return; }
        if (field.key().equals("moveSetEditor")) { minecraft.setScreen(new MoveSetScreen(menu, minecraft.player.getInventory(), title, m.id())); return; }
        if (m.type().equals("sensor") && field.key().equals(ModuleFields.SENSOR_PRIORITY)) {
            int revision = snapshot.getInt("Revision");
            var names = field.choices().stream().map(key -> tr("choice_" + key)).toList();
            VisualEffectPickerScreen.targetPriority(this, ModulePropertyHelp.label(m, field.key()), names,
                    (int) m.value(field.key()), value -> PacketDistributor.sendToServer(new ModuleNetworking.Action(
                            menu.containerId, revision, m.id(), "edit", field.key(), value, "")),
                    m.targetSequence().mode() != TargetSequence.OFF,
                    () -> minecraft.setScreen(new TargetSequenceScreen(this, m, text ->
                            PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId, revision,
                                    m.id(), "edit", TargetSequence.KEY, 0, text)))));
            return;
        }
        if (field.key().equals("sequenceSteps")) { action("sequence", "", 0, ""); return; }
        if(field.key().equals("accumReset")){action("accum_reset","",0,"");return;}
        if(field.key().equals("watchedPart")){mark(true);return;}
        if (field.key().equals("gyroCalibrate")) { action("gyro_calibrate","",0,""); return; }
        if (field.key().equals("redstoneFrequency")) { action("frequency", "", 0, ""); return; }
        if (field.key().equals("effects") || field.key().equals("particles") || VirtualModule.particleStage(field.key())!=null) { action("effects", field.key(), 0, ""); return; }
        if (field.key().equals(ModuleFields.INTERACTION_ITEM)) { action(BlockInteractionItemMenu.OPEN, "", 0, ""); return; }
        if (field.choices().equals(List.of("item"))) { action("projectile", "", 0, ""); return; }
        if (field.choices().equals(List.of("library"))) {
            action("sound_editor",field.key(),0,"");
        } else {
            boolean survival = snapshot.getBoolean("SurvivalCore");
            var ids = java.util.stream.IntStream.range((int)field.min(), (int)field.min()+field.choices().size())
                    // Wireframe remains readable for old orbs only.
                    .filter(id -> !field.key().equals("orbShell") || id != 2)
                    .filter(id -> !(field.key().equals("ownerFaction") && m.value("ownerAction") == 1 && id == 2))
                    .filter(id -> !survival || dev.sablelife.heart.SurvivalLifeCorePolicy.targetModeAllowed(m,field.key(),id))
                    .boxed().toList();
            // Keep the two targeting choices together without changing saved world/sound IDs.
            if (field.key().equals("moveAim")) {
                ids = List.of(0, 1, 4, 2, 3).stream().filter(ids::contains).toList();
            }
            chooseProperty(m, field.key(), direction, ids, ModulePropertyHelp.label(m,field.key()),
                    id -> tr(field.key().equals("ignoreConditions") && snapshot.getBoolean("ControlCore") && id == 2
                            ? "choice_move_ignore" : "choice_" + field.choiceKey(id)));
        }
    }

    private void outputFaceAction(int slot, String operation) {
        int row = parameterPage * parameterSlots + slot;
        var module = selected();
        if (module == null || row >= parameters.size()) return;
        String key = parameters.get(row).key();
        if (key.equals(ADD_OUTPUT_ROW)) action(operation, ModuleRedstone.OUTPUT_FACE, module.redstoneFaceCount(), "");
        else if (key.startsWith(OUTPUT_ROW)) action(operation, ModuleRedstone.OUTPUT_FACE, outputFaceIndex(key), "");
    }

    private static int outputFaceIndex(String key) { return Integer.parseInt(key.substring(OUTPUT_ROW.length())); }
    private void toggleNone(int index) {
        var m = selected(); int row = parameterPage * parameterSlots + index;
        if (m == null || row >= parameters.size()) return;
        var f = parameters.get(row);
        if (f.choices().equals(List.of("library"))) {
            String next = "";
            if (m.text(f.key()).isEmpty()) {
                next = m.text(f.key() + "Last");
                if (next.isEmpty()) next = dev.sablelife.sound.SoundLibrary.entries().stream().filter(e -> !e.id().isEmpty()).map(dev.sablelife.sound.SoundLibrary.Entry::id).findFirst().orElse("");
            }
            action("edit", f.key(), 0, next);
        } else {
            int none = f.choices().indexOf("none");
            if (none >= 0) action("edit", f.key(), m.value(f.key()) == none ? (none + 1) % f.choices().size() : none, "");
        }
    }
    private void toggleRgb(int index){
        int row=parameterPage*parameterSlots+index;var m=selected();if(m==null||row>=parameters.size())return;String key=parameters.get(row).key();if(!ModuleColors.color(m.type(),key))return;
        var current=ModuleColors.vector(m,key);int original=(Math.round(current.x*255)<<16)|(Math.round(current.y*255)<<8)|Math.round(current.z*255);
        int initial=m.value(key+"RgbSet")==1?((int)m.value(key+"Red")<<16)|((int)m.value(key+"Green")<<8)|(int)m.value(key+"Blue"):original;
        minecraft.setScreen(new ColorPickerScreen(this,tr(key),initial,original,(custom,color)->{
            pendingRgb=key;pendingRgbMode=custom?1:0;action("edit",key+"Rgb",pendingRgbMode,((color>>16)&255)+","+((color>>8)&255)+","+(color&255));
        }));
    }

    private void openVanillaSound(int index) {
        int fieldIndex = parameterPage * parameterSlots + index;
        if (selected() == null || fieldIndex >= parameters.size()) return;
        String key = parameters.get(fieldIndex).key(); UUID module = selected;
        boolean editable = snapshot.getBoolean("Editable");
        minecraft.setScreen(new VanillaSoundBrowser(this, sound -> {
            if (editable && selected.equals(module)) action("edit", key, 0, sound);
        }));
    }
    @Override public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 1 && canGroup()) {
            for (int i = 0; i < rows.size(); i++) {
                var widget = rows.get(i);
                if (!widget.visible || !widget.isMouseOver(mouseX, mouseY)) continue;
                var row = visibleSidebarRow(i);
                if (row == null) continue;
                if (row.header()) {
                    if (groupDestination != null && i != 0) return true;
                    widget.playDownSound(minecraft.getSoundManager());
                    if (groupDestination == null) startGroupAssignment(row);
                    else {
                        endGroupAssignment();
                        sync();
                    }
                    return true;
                }
                if (groupDestination == null && groupSelection.isEmpty() && !row.group().isEmpty()) {
                    widget.playDownSound(minecraft.getSoundManager());
                    assignGroup(List.of(row.module().id()), "");
                    return true;
                }
            }
        }
        if (button == 1) for (int i = 0; i < choices.size(); i++) {
            var choice = choices.get(i);
            int field = parameterPage * parameterSlots + i;
            if (choice.visible && choice.active && choice.isMouseOver(mouseX, mouseY) && field < parameters.size()
                    && !List.of("effects", "particles", "projectile", MarkingSessions.NAVIGATION_POINT).contains(parameters.get(field).key())) {
                choice.playDownSound(minecraft.getSoundManager()); cycle(i, -1); return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }
    private int tickCount;
    private int datapackRevision = -1;
    @Override protected void containerTick() {
        super.containerTick();
        tickCount++;
        sync();
        if (menu.takeStepReturn() && selected() != null && selected().id().equals(snapshot.getUUID("StepModule"))) {
            minecraft.setScreen(new StepPartsScreen(this, selected(), snapshot.hasUUID("StepPart") ? snapshot.getUUID("StepPart") : null));
            return;
        }
        if (menu.takeConditionReturn() && resumeMoveConditions()) return;
        if (pendingJump != null && snapshot.hasUUID("Selected") && snapshot.getUUID("Selected").equals(pendingJump)) {
            var target = selected();
            int move = pendingMove;
            pendingJump = null;
            pendingMove = -1;
            if (move >= 0 && target != null && target.type().equals("move_set") && !target.moveSet().moves().isEmpty())
                minecraft.setScreen(new MoveSetScreen(menu, minecraft.player.getInventory(), title, target.id(), move));
        }
    }

    private boolean resumeMoveConditions() {
        if (!snapshot.hasUUID("ConditionMove") || minecraft.player == null) return false;
        var table = selected();
        if (table == null || !table.type().equals("move_set")) return false;
        var id = snapshot.getUUID("ConditionMove");
        var moves = table.moveSet().moves();
        for (int index = 0; index < moves.size(); index++) {
            if (!moves.get(index).config().id().equals(id)) continue;
            new MoveSetScreen(menu, minecraft.player.getInventory(), title, table.id(), index)
                    .openConditions(id, snapshot.getString("ConditionRow"));
            return true;
        }
        return false;
    }
    private void sync() {
        int previousRevision = snapshot.getInt("Revision");
        var data = menu.getSlot(0).getItem().getOrDefault(net.minecraft.core.component.DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.EMPTY);
        int currentDatapackRevision = dev.sablelife.module.DatapackModules.clientRevision();
        if (data != decodedData || datapackRevision != currentDatapackRevision) {
            datapackRevision = currentDatapackRevision;
            decodedData = data; snapshot = data.copyTag(); layout.load(snapshot); modules.clear(); statuses.clear(); var list = snapshot.getList("Modules", 10);
            for (int i = 0; i < list.size(); i++) { modules.add(VirtualModule.load(list.getCompound(i))); statuses.add(list.getCompound(i).getString("Status")); }
            if(!selectionRestored && snapshot.getBoolean("Ready") && snapshot.hasUUID("DashboardCore")) {
                view=DashboardPageMemory.view(snapshot.getUUID("DashboardCore"));
                collapsedGroups.addAll(view.collapsed);
                collapsedGroups.retainAll(groups());
                viewChosen=view.grouped!=null;
                if(viewChosen) grouped=view.grouped;
                view.modules.keySet().retainAll(modules.stream().map(VirtualModule::id).collect(java.util.stream.Collectors.toSet()));
            }
            if(!viewChosen)grouped=!groups().isEmpty();
            refreshSidebar();
            if(visualReorderRevision>=0 && snapshot.getInt("Revision")!=visualReorderRevision){
                int target=sidebarIndex(selected);
                if(!activeFolder.isEmpty())for(int i=0;i<folderRows.size();i++){
                    var row=folderRows.get(i);
                    if(row.header()&&row.group().equals(activeFolder)){target=i;break;}
                }
                if(target>=0)page=target/sidebarCapacity();
                visualReorderRevision=-1;
            }
            var ids = modules.stream().map(VirtualModule::id).toList();
            groupSelection.retainAll(ids);
            groupMembershipEdits.keySet().retainAll(ids);
            if (groupDestination != null) {
                for (var module : modules) groupMembershipEdits.remove(module.id(), isGroupMember(module));
            }
        }
        if (groupDestination != null && (!canGroup() || !groups().contains(groupDestination.group()))) endGroupAssignment();
        if (!canGroup()) clearGroupSelection();
        if (!selectionRestored && snapshot.getBoolean("Ready")) {
            if (snapshot.hasUUID("Selected")) selected = snapshot.getUUID("Selected");
            selectionRestored = true;
            if(selected.equals(view.selection) && view.sidebar!=null)
                page=view.sidebar.restore(sidebarKeys(),sidebarCapacity());
            else if(groupDestination==null&&sidebarIndex(selected)>=0)page=sidebarIndex(selected)/sidebarSlots;
        }

        if (selected() == null)
            selected = sidebarModules().isEmpty() ? NONE : sidebarModules().getFirst().id();
        if(beforeAdd!=null){var added=modules.stream().filter(m->m.type().equals(addingType)&&!beforeAdd.contains(m.id())&&snapshot.hasUUID("Selected")&&m.id().equals(snapshot.getUUID("Selected"))).findFirst();if(added.isPresent()){selected=added.get().id();if(!sidebarModules().contains(added.get())){moduleQuery="";moduleSearch.setValue("");}collapsedGroups.remove(added.get().group());refreshSidebar();page=Math.max(0,sidebarIndex(selected))/sidebarCapacity();beforeAdd=null;}else if(tickCount>addExpires)beforeAdd=null;}
        page = Math.min(page, lastSidebarPage());
        var m=selected();
        boolean blueprintSelected = m != null && m.type().equals("blueprint_spawn");
        boolean editable = snapshot.getBoolean("Editable");
        boolean usable=m!=null&&m.known()&&!List.of("server_disabled","unknown").contains(statuses.get(modules.indexOf(m)));
        if (m != null && snapshot.getBoolean("PartialAuthoring")
                && (!snapshot.hasUUID("Selected") || !selected.equals(snapshot.getUUID("Selected")))) editable = false;
        if (m != null && m.type().equals("message_display") && !HeartDashboardMenu.messageEditable(snapshot)) editable = false;
        // Selection, reordering and removing blueprints remain available without game master rights.
        boolean listEditable = editable;
        if (m != null && (blueprintSelected || m.type().equals("command")) && !snapshot.getBoolean("CommandEditable")) editable = false;
        boolean controlCore = snapshot.getBoolean("ControlCore");
        releaseLife.visible = !controlCore;
        releaseLife.active = snapshot.getBoolean("Ready");
        lootNav.visible = !controlCore;
        int rightAnchor = controlCore ? closeNav.getX() : releaseLife.getX();
        int languageX = rightAnchor - 2 * (HEADER_OPTION_WIDTH + HEADER_GAP);
        languageNav.setX(languageX);
        densityNav.setX(languageX + HEADER_OPTION_WIDTH + HEADER_GAP);
        settingsNav.setMessage(controlCore && !snapshot.getBoolean("OwnerSettings")
                ? Component.translatable("manual.sablelife.open") : tr("settings"));
        if(snapshot.getBoolean("SurvivalCore"))
            lootNav.setMessage(Component.translatable("survival_tokens.sablelife.balance_top_up",
                    Component.literal(Long.toString(snapshot.getLong("SurvivalTokens"))).withStyle(net.minecraft.ChatFormatting.YELLOW))
                    .withStyle(net.minecraft.ChatFormatting.GOLD));
        tokenHelp.visible=snapshot.getBoolean("SurvivalCore")&&m!=null;
        if(tokenHelp.visible){
            var tokenRow=snapshot.getList("Modules",10).getCompound(modules.indexOf(m));
            tokenHelp.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("survival_tokens.sablelife.formula_"+tokenRow.getString("TokenFormula"),tokenRow.getInt("TokenRate"))));
        }
        boolean selectionChanged = !last.equals(selected);
        boolean editableParameters = editable && usable;
        if(selectionChanged) {
            rememberProperties();
            restoreProperties=true;
            parameterPage=0;
        }
        detailReady=m!=null && !snapshot.getBoolean("AuthoringOversized") && (!snapshot.getBoolean("PartialAuthoring")
                || snapshot.hasUUID("Selected") && selected.equals(snapshot.getUUID("Selected")));
        if (selectionChanged || previousRevision != snapshot.getInt("Revision")
                || parameterEditorsEnabled && !editableParameters) {
            clearParameterFocus();
            if (getFocused() == name || getFocused() == channel) setFocused(null);
            name.setFocused(false);
            channel.setFocused(false);
        }
        parameterEditorsEnabled = editableParameters;
        var nextFields = m == null ? List.<ModuleFields.Field>of() : ModuleFields.forType(m.type());
        if (m != null && m.type().equals("message_display"))
            nextFields = nextFields.stream().filter(field -> field.key().equals("messageEditor")).toList();
        if (m != null && ModuleFields.find(m.type(),"flybySound") != null && !m.hasSound("flybySound"))
            nextFields = nextFields.stream().filter(f -> !f.key().equals("flybyDistance") && !f.key().equals("flybySpeed")).toList();
        if(m!=null){var soundKeys=ModuleFields.forType(m.type()).stream().filter(f->f.choices().equals(List.of("library"))).map(ModuleFields.Field::key).toList();
            nextFields=nextFields.stream().filter(f->!soundKeys.stream().anyMatch(key->f.key().equals(key+"Volume")||f.key().equals(key+"Radius"))
                && !(List.of("sound","trigger_sound").contains(m.type())&&List.of("volume","pitch").contains(f.key()))&&!f.key().equals("bgmVolume")).toList();}
        if (m != null && m.type().equals("melee") && m.value(ModuleFields.MELEE_DISABLE_SHIELD) != 1)
            nextFields = nextFields.stream().filter(field -> !field.key().equals(ModuleFields.MELEE_SHIELD_BREAK_SOUND)).toList();
        if (m != null && m.type().equals("armor")) {
            boolean face = ArmorWeakPoint.selected(m);
            boolean singleFace = face && m.value(ArmorWeakPoint.SHAPE) == ArmorWeakPoint.SINGLE;
            boolean offsets = singleFace && m.value(ArmorWeakPoint.RADIUS) > 0;
            nextFields = nextFields.stream().filter(field -> switch (field.key()) {
                case ArmorWeakPoint.SHAPE -> face;
                case ArmorWeakPoint.RADIUS -> singleFace;
                case ArmorWeakPoint.OFFSET_U, ArmorWeakPoint.OFFSET_V -> offsets;
                default -> true;
            }).toList();
        }
        if (m != null && m.type().equals("block_interaction")) {
            boolean useItem = m.value(ModuleFields.INTERACTION_USE_ITEM) == 1;
            nextFields = nextFields.stream().filter(field -> !field.key().equals("interactionSize")
                    && (useItem || !field.key().equals(ModuleFields.INTERACTION_ITEM))).toList();
        }
        if(m!=null&&m.type().equals("propulsion"))nextFields=nextFields.stream().filter(f->ModulePropulsion.visible(m,f.key())).toList();
        if (m != null && m.type().equals("distortion_trail"))
            nextFields = nextFields.stream().filter(field -> ModuleDistortionTrail.visible(m, field.key())).toList();
        if (m != null && m.type().equals(VirtualModule.LIGHT_SOURCE)) {
            int mode = (int) m.value("lightMode");
            var lightFields = new ArrayList<>(nextFields.stream().filter(field -> switch (field.key()) {
                case "lightColor" -> mode != 2;
                case "lightBlinkPeriod" -> mode == 1;
                case "lightLoop" -> mode == 2;
                default -> true;
            }).toList());
            if (mode == 2) lightFields.add(LIGHT_TIMELINE_FIELD);
            if (mode != 0) lightFields.sort(Comparator.comparingInt(field -> switch (field.key()) {
                case "displayAlways" -> -1;
                case "lightMode" -> 0;
                case "lightBlinkPeriod", "lightTimeline" -> 1;
                case "lightColor", "lightLoop" -> 2;
                case "lightBrightness" -> 3;
                case "lightRadius" -> 4;
                default -> 5;
            }));
            nextFields = lightFields;
        }
        if(m!=null&&m.type().equals(VirtualModule.ALTITUDE))
            nextFields=nextFields.stream().filter(f->dev.sablelife.module.ModuleAltitude.visible(m,f.key())).toList();
        if(m!=null&&m.type().equals("motion_damping"))nextFields=nextFields.stream().filter(f->!PhysicsModuleFields.directionField(f.key())&&(!f.key().equals("dampDuration")||m.value("dampMode")==1)).toList();
        if (m != null && m.type().equals("particles")) nextFields = nextFields.stream().filter(f -> dev.sablelife.module.ParticlePattern.visibleField(m, f.key())).toList();
        if (m != null && m.type().equals("sensor")) {
            boolean distance = ModuleFields.sensorDistanceOutput(m);
            nextFields = nextFields.stream().filter(f -> m.value("shape") == 1 || !f.key().equals("frontWidth"))
                    .filter(f -> distance ? !f.key().equals("sensorPower") && !f.key().equals("sensorInvert")
                            : !ModuleFields.sensorDistanceField(f.key())).toList();
        }
        if (m != null && m.type().equals("laser")) nextFields = nextFields.stream().filter(f -> dev.sablelife.module.LaserSweep.visible(m, f.key())).toList();
        if (m != null && m.type().equals("signal_turn"))
            nextFields = nextFields.stream().filter(f -> ModuleSignalTurn.visible(m, f.key())).toList();
        if(m!=null&&snapshot.getBoolean("SurvivalCore"))
            nextFields=nextFields.stream().filter(f->dev.sablelife.heart.SurvivalLifeCorePolicy.visibleField(m,f.key())).toList();
        if(m!=null)nextFields=ModuleColors.display(m,nextFields,parameterSlots);
        if(m!=null&&m.type().equals("health_bar")&&m.value("healthBarName")==0)nextFields=nextFields.stream().filter(f->!List.of("healthBarNameSize","healthBarNameGap").contains(f.key())).toList();
        if (m != null) {
            if (m.usesSound()) nextFields=nextFields.stream().filter(f -> !Set.of("target","targetLock","priorityOnly",
                    "radius","innerRadius","lineOfSight","facingRange","facingCreative",SightMemory.FIELD).contains(f.key())).toList();
            else nextFields=nextFields.stream().filter(f -> !f.key().equals("soundLink")).toList();
            if (m.type().equals("sound_sensor"))
                nextFields=nextFields.stream().filter(f -> !SoundCategories.LEGACY.contains(f.key())).toList();
            if (m.type().equals("sound_sensor") && m.value("hearOutput")==0)
                nextFields=nextFields.stream().filter(f -> !f.key().equals("hearPulse")).toList();
            boolean sensor = m.type().equals("linear_movement") ? m.value("moveAim") == 4 : m.value("facingSource") == 1;
            if (m.type().equals("relative_follow") || m.type().equals("target_state_sensor")) {
                boolean position = m.value("followMode") != 1;
                nextFields = nextFields.stream().filter(f -> switch (f.key()) {
                    case "target","facingRange","lineOfSight" -> !sensor;
                    case "followHeight","followForward","followRight","followSpeed","followTolerance","followSlide" -> position;
                    case "followUp" -> position && m.value("followHeight") != 0;
                    case "facingHorizontal","facingVertical","facingSpeed","facingCollision" -> m.value("followMode") != 0;
                    case "watchStrength" -> m.value("watchPower") == 0;
                    case "watchCooldown" -> m.value("watchOutput") != 0;
                    default -> true;
                }).toList();
            }
            if (m.type().equals(VirtualModule.MOB_MODEL)) {
                boolean control = snapshot.getBoolean("ControlCore");
                nextFields = nextFields.stream().filter(f -> MobModels.visible(m, f.key(), control)).toList();
            }
            if (m.type().equals("chat_sensor") || m.type().equals("change_owner"))
                nextFields = nextFields.stream().filter(f -> ChatControl.visible(m, f.key())).toList();
            boolean worldPoint = TargetNavigation.worldPoint(m);
            boolean navigation = m.type().equals("navigation");
            boolean moveSetTargets = ModuleMoveSet.ignoresTarget(m);
            nextFields = nextFields.stream().filter(f -> !f.key().equals(SightMemory.FIELD) || SightMemory.configurable(m))
                    .filter(f -> !moveSetTargets || !Set.of("facingSource", "facingSensor").contains(f.key())
                            || navigation && f.key().equals("facingSource"))
                    .filter(f -> !f.key().equals("facingSensor") || sensor)
                    .filter(f -> !sensor || !m.type().equals("auto_facing") || !List.of("target", "facingRange").contains(f.key()))
                    .filter(f -> !sensor || !m.type().equals("navigation") || !List.of("target", "targetLock").contains(f.key())).toList();
            if (worldPoint) {
                var fields = new ArrayList<ModuleFields.Field>();
                for (var field : nextFields) {
                    if (List.of("target", "priorityOnly", "radius", "innerRadius", "targetLock", SightMemory.FIELD).contains(field.key())) continue;
                    fields.add(field);
                    if (field.key().equals("facingSource")) fields.add(NAVIGATION_POINT_FIELD);
                }
                nextFields = fields;
            }
        }
        if(m!=null&&m.type().equals("health_bar")&&m.value("healthBarVisibility")==0)nextFields=nextFields.stream().filter(f->!f.key().equals("healthBarHideDelay")).toList();
        if(m!=null&&m.type().equals("armor")&&m.value("armorProjectileOnly")==0)
            nextFields=nextFields.stream().filter(f->!f.key().equals("armorProjectileOnly")).toList();
        if (m != null && (m.type().equals("flame") || m.type().equals("particles"))) {
            boolean moving = m.type().equals("flame") || dev.sablelife.module.ParticlePattern.travels(m);
            nextFields = nextFields.stream().filter(f -> switch (f.key()) {
                case "surfaceSpread" -> moving;
                case "spreadDamage" -> m.value("surfaceSpread") != 0;
                case "spreadMultiplier", "spreadFalloff" -> m.value("surfaceSpread") != 0 && m.value("spreadDamage") != 0;
                case "spreadDistance", "spreadSpeed", "spreadAmount", "surfaceLift", "spreadSlowdown", "spreadFade" ->
                        moving && m.value("surfaceSpread") != 0;
                default -> true;
            }).toList();
        }
        if (m != null && m.type().equals("flame") && m.value("flameShape") == 0)
            nextFields = nextFields.stream().filter(f -> !f.key().equals("flameFanAngle")).toList();
        if(m!=null&&m.type().equals("pull")){boolean directional=m.value("pullShape")==1&&!TargetCastOrigin.targeted(m);nextFields=nextFields.stream().filter(f->!(directional?f.key().equals("pullRadius"):List.of("direction","startDistance","shotHorizontal","shotVertical","pullLength","pullStartRadius","pullEndRadius").contains(f.key()))).toList();}
        if(m!=null&&(List.of("arrow","gun").contains(m.type())&&m.value("shotAim")!=0||m.type().equals("laser")&&m.value("laserAim")!=0))nextFields=nextFields.stream().filter(f->!List.of("shotHorizontal","shotVertical").contains(f.key())).toList();
        if(m!=null&&List.of("arrow","gun","slash").contains(m.type())&&m.value("shotAim")==0)nextFields=nextFields.stream().filter(f->!List.of("targetMultiple","targetRange").contains(f.key())&&(!f.key().equals("target")||m.type().equals("slash"))).toList();
        // Compare the final visible fields so mode-dependent filtering does not clear editor focus each tick.
        if (m != null && m.type().equals("linear_movement"))
            nextFields = nextFields.stream().filter(f -> ModuleLinearMovement.visible(m, f.key())
                    && (!snapshot.getBoolean("ControlCore") || !dev.sablelife.heart.RedstoneCorePolicy.disabledField(m, f.key()))).toList();
        if(m!=null)nextFields=nextFields.stream().filter(f->dev.sablelife.module.SurfaceFieldSettings.visible(m,f.key())).toList();
        if(m!=null)nextFields=nextFields.stream().filter(f->ProjectileTracer.visible(m,f.key())).toList();
        if (m != null && (m.type().equals("arrow") || m.type().equals("gun") || m.type().equals("energy_orb")) && m.value("pierceEnabled")==0)
            nextFields=nextFields.stream().filter(f->!f.key().equals("pierceCount") && !f.key().equals("pierceRetention")).toList();
        if (m != null && m.type().equals("energy_orb"))
            nextFields = nextFields.stream().filter(f -> OrbSection.of(f.key())!=OrbSection.APPEARANCE && OrbPreviewScreen.visible(m,f.key())).toList();
        if (m != null && m.type().equals(VirtualModule.SENSOR_MINE))
            nextFields = nextFields.stream().filter(field -> ModuleFields.mineFieldVisible(m, field.key())).toList();
        if (m != null && m.type().equals("ender_dodge")) {
            nextFields = nextFields.stream().filter(f -> switch (f.key()) {
                case "dodgeLeft","dodgeRight","dodgeForward","dodgeBack","dodgeExtra" -> false;
                case "dodgeSource","dodgeOffset","dodgeFace" -> dev.sablelife.module.DodgeDirections.hasTarget(m);
                case "dodgeDistance" -> dev.sablelife.module.DodgeDirections.hasSelf(m);
                default -> true;
            }).toList();
        }
        if (m != null && m.type().equals("velocity_sensor")) {
            boolean displacement = m.value("velDisplacement") == 1;
            boolean speed = m.value("velEnabled") == 1;
            nextFields = nextFields.stream().filter(f -> switch (f.key()) {
                case "dispAxis", "dispTime", "dispCompare", "dispLimit", "dispOutput", "dispChannel" -> displacement;
                case "dispFull" -> displacement && m.value("dispOutput") == 1;
                case "dispPower" -> displacement && m.value("dispOutput") == 0;
                case "velAxis", "velCompare", "velLimit", "velOutput", "sensorChannel" -> speed;
                case "velDirection" -> speed && m.value("velAxis") >= 1 && m.value("velAxis") <= 6;
                case "velFull" -> speed && m.value("velOutput") == 1;
                case "sensorPower" -> speed && m.value("velOutput") == 0;
                default -> true;
            }).toList();
        }
        if(m!=null&&m.type().equals("contact_sensor"))nextFields=nextFields.stream().filter(f->ContactSensorQuery.visible(m,f.key())).toList();
        if(m!=null&&m.type().equals("blueprint_spawn"))nextFields=nextFields.stream().filter(f->!f.key().equals("spawnEvent")).toList();
        if(m!=null&&m.type().equals("arena")) {
            boolean showPlayerCountdown = m.value("arenaDeath") != 0;
            boolean autoRespawn = m.value("arenaRespawnEnabled") != 0;
            boolean battleTimer = autoRespawn && m.value("arenaRespawnBattleTimer") != 0;
            boolean battleReminders = battleTimer && m.value(ArenaBattleTitle.ENABLED_KEY) != 0;
            nextFields = nextFields.stream()
                    .filter(field -> battleTimer || !field.key().equals(ArenaBattleTitle.ENABLED_KEY))
                    .filter(field -> battleReminders || !(field.key().equals(ArenaBattleTitle.DISPLAY_KEY) || ArenaBattleTitle.isTemplate(field.key())))
                    .filter(field -> showPlayerCountdown || !field.key().equals("arenaPlayerDeathCountdown"))
                    .filter(field -> !field.key().equals("arenaRespawnClear"))
                    .filter(field -> autoRespawn || !field.key().equals("arenaRespawnBattleTimer"))
                    .filter(field -> battleTimer || !field.key().equals("arenaRespawnBattleLimit"))
                    .toList();
        }
        if(m!=null&&m.type().equals("blueprint_spawn")&&m.value("spawnPosition")==0)nextFields=nextFields.stream().filter(f->!List.of("direction","startDistance").contains(f.key())).toList();
        if (m != null && m.type().equals("wireless_redstone")) {
            var wirelessFields = new ArrayList<>(nextFields.stream().filter(f -> !f.key().equals("redstoneRampEnd")
                    && !(m.value("redstoneStrengthMode") == 2 ? f.key().equals("redstonePower")
                        : List.of("redstoneRampStart", "redstoneRampTime", ModuleFields.REDSTONE_RAMP_RELEASE_TIME).contains(f.key()))).toList());
            // The bottom Mark and Preview buttons own face 1.
            for (int i = 1; i < m.redstoneFaceCount(); i++)
                wirelessFields.add(new ModuleFields.Field(OUTPUT_ROW + i, 0, 0, 0, 1, List.of("mark")));
            var snapshot = menu.snapshot();
            int faceLimit = snapshot.contains("OutputFaceLimit", 99)
                    ? Math.clamp(snapshot.getInt("OutputFaceLimit"), 1, ModuleRedstone.MAX_OUTPUT_FACES) : ModuleRedstone.MAX_OUTPUT_FACES;
            if (m.redstoneFaceCount() < faceLimit)
                wirelessFields.add(new ModuleFields.Field(ADD_OUTPUT_ROW, 0, 0, 0, 1, List.of("mark")));
            nextFields = List.copyOf(wirelessFields);
        }
        if (m != null && m.type().equals("sensor") && (m.targetSequence().mode() == TargetSequence.TIME
                || m.value(ModuleFields.SENSOR_PRIORITY) != dev.sablelife.heart.CoreRelations.RANDOM_SORT))
            nextFields = nextFields.stream().filter(f -> !f.key().equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS)).toList();
        if (m != null && !ModuleFields.selfTargeting(m))
            nextFields = nextFields.stream().filter(f -> !f.key().equals(ModuleFields.SENSOR_PRIORITY)).toList();
        visibleTabs=m==null ? List.of() : PropertyLayout.tabs(m.type(),nextFields);
        var memory=m==null ? null : view.modules.computeIfAbsent(m.id(),id->new DashboardPageMemory.Properties());
        PropertyLayout.Section tab=null;
        if(!visibleTabs.isEmpty()) {
            tab=visibleTabs.getFirst();
            for(var candidate:visibleTabs) if(candidate.orb()!=OrbSection.APPEARANCE && candidate.id().equals(memory.active)) {tab=candidate;break;}
        }
        layoutPropertyTabs(m,tab);
        String section=tab==null?"":tab.id();
        if(!section.equals(currentSection)) restoreProperties=true;
        currentSection=section;
        if(m!=null) nextFields=PropertyLayout.rows(m,nextFields,tab);
        if (!nextFields.equals(parameters)) clearParameterFocus();
        parameters = nextFields;
        if(detailReady && restoreProperties) {
            memory.active=section;
            var position=memory.positions.get(section);
            parameterPage=position==null?0:position.restore(parameters.stream().map(ModuleFields.Field::key).toList(),parameterSlots);
            restoreProperties=false;
        }
        if(!pendingRgb.isEmpty()&&m!=null&&m.value(pendingRgb+"Rgb")==pendingRgbMode){for(int i=0;i<parameters.size();i++)if(parameters.get(i).key().equals(pendingRgb))parameterPage=i/parameterSlots;pendingRgb="";}
        parameterPage = Math.min(parameterPage, Math.max(0, (parameters.size() - 1) / parameterSlots));
        boolean assigningGroup = groupDestination != null;
        boolean selectingGroups = !groupSelection.isEmpty();
        confirmGroupMembers.visible = assigningGroup;
        confirmGroupMembers.active = assigningGroup && !groupMembershipEdits.isEmpty();
        rows.getFirst().setWidth(detailX - 27 - (assigningGroup ? confirmGroupMembers.getWidth() + 3 : 0));
        for (int i = 0; i < sidebarSlots; i++) {
            var folder = visibleSidebarRow(i);
            var button = rows.get(i);
            button.visible = folder != null;
            button.active = true;
            if(folder != null){
                if(folder.header()){
                    button.setMessage(Component.literal((activeFolder.equals(folder.group())?"› ":"")+(collapsedGroups.contains(folder.group())&&moduleQuery.isBlank()?"+ ":"- ")+folder.group()+" ("+folder.count()+")"));
                    LifeUiStyle.bookmark(button,FolderLayout.COLORS[layout.color(folder.group())]);
                    var hint = Component.literal(folder.group());
                    if (assigningGroup && i == 0) hint.append("\n").append(tr("group_cancel_help"));
                    else if (!assigningGroup && canGroup()) hint.append("\n").append(tr("group_add_help"));
                    button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(hint));continue;
                }
                var entry=folder.module();Component label=entry.name().isEmpty()?ModuleText.name(entry.type()):Component.literal(entry.name());
                boolean lockedMember = assigningGroup && isGroupMember(entry) && !canRemoveGroupMembers();
                button.active = !lockedMember;
                String prefix = assigningGroup || selectingGroups
                        ? ((assigningGroup ? groupMemberChecked(entry) : groupSelection.contains(entry.id())) ? "[✓] " : "[ ] ")
                        : entry.id().equals(selected) ? "▶ " : "";
                button.setMessage(Component.literal(prefix).append(label).append(" #"+(modules.indexOf(entry)+1)));
                LifeUiStyle.bookmark(button,ModuleCategory.of(entry.type()).color);
                var hint = ModuleText.name(entry.type()).copy().append("\n").append(ModuleText.description(entry.type()));
                if (canGroup()) {
                    if (lockedMember) hint.append("\n").append(tr("group_already_member"));
                    else if (assigningGroup) hint.append("\n").append(tr("group_check_help"));
                    else {
                        hint.append("\n").append(tr("group_select_help"));
                        if (!entry.group().isEmpty() && !selectingGroups) hint.append("\n").append(tr("group_remove_help"));
                    }
                }
                button.setTooltip(net.minecraft.client.gui.components.Tooltip.create(hint));
            }
        }
        boolean messageSelected = m != null && m.type().equals("message_display");
        boolean addEditable = messageSelected ? snapshot.getBoolean("Editable") : listEditable;
        int limit = moduleLimit(snapshot);
        add.active = addEditable && modules.size() < limit;
        add.setTooltip(addEditable && !add.active
                ? Tooltip.create(Component.translatable("dashboard.sablelife.module_limit_reached", limit)) : null);
        add.setMessage(tr("add_short"));
        copyModule.active=editable&&add.active&&usable&&m!=null&&sidebarModules().contains(m);

        int selectedIndex=modules.indexOf(m);
        boolean visual=grouped;
        moveModuleUp.active=listEditable && (visual?canMoveRow(-1):selectedIndex>0);
        moveModuleDown.active=listEditable && (visual?canMoveRow(1):selectedIndex>=0&&selectedIndex<modules.size()-1);
        add.visible = copyModule.visible = moveModuleUp.visible = moveModuleDown.visible = !assigningGroup && !selectingGroups;
        moveToGroup.visible = ungroupSelection.visible = cancelGroupSelection.visible = !assigningGroup && selectingGroups;
        ungroupSelection.active = modules.stream().anyMatch(entry -> groupSelection.contains(entry.id()) && !entry.group().isEmpty());
        moveToGroup.setMessage(Component.translatable("dashboard.sablelife.group_move", groupSelection.size()));
        if(reorderDestination>=0){if(selectedIndex==reorderDestination){page=Math.max(0,sidebarIndex(m.id()))/sidebarSlots;reorderDestination=-1;}else if(tickCount>reorderExpires)reorderDestination=-1;}
        int categoryColor = m == null ? 0 : ModuleCategory.of(m.type()).color;
        for (Button b : edits) { b.active = editable && usable; LifeUiStyle.bookmark(b, b.getWidth() >= 60 ? categoryColor : 0); }
        boolean omittedDisplay = displayModelOmitted(m);
        savePreset.active = usable && !omittedDisplay;
        savePreset.setTooltip(net.minecraft.client.gui.components.Tooltip.create(omittedDisplay ? ProjectileItemMenu.oversizedModelLabel()
                : Component.translatable("module_picker.sablelife.portable")));
        LifeUiStyle.bookmark(savePreset,categoryColor);
        LifeUiStyle.bookmark(preview, categoryColor);
        boolean loot = usable && m.type().equals("loot"), wireless = usable && !loot && ((int) m.value("trigger") == 2 || (int) m.value("trigger") == 3);
        name.visible = m != null; name.active = editable && usable; name.setEditable(name.active); channel.setEditable(editable && wireless);
        channel.active = editable && wireless; channel.setTextColor(editable && wireless ? 0xE0E0E0 : 0x666666);
        channelApply.active = editable && wireless;
        channel.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("channel_unbound_help")));
        if (!wireless) channel.setFocused(false);
        rampEnd.visible=false;rampRow=-1;
        outputPreviews.forEach(b -> b.visible = false);
        outputRemovals.forEach(b -> b.visible = false);
        if (m != null) {
            if (!name.isFocused() || !last.equals(selected)) name.setValue(m.name());
            if (!channel.isFocused() || !last.equals(selected)) channel.setValue(Integer.toString((int) m.value("channel") + 1));
            for (int i = 0; i < fields.size(); i++) {
                var box = fields.get(i); box.setEditable(editable && usable);
                int index = parameterPage * parameterSlots + i; boolean exists = i < parameterSlots && index < parameters.size()&&!parameters.get(index).key().startsWith("__rgb_pad_");
                var field = exists ? parameters.get(index) : null;
                box.visible = exists && !field.choice(); applyButtons.get(i).visible = box.visible;
                choices.get(i).visible = exists && field.choice();
                boolean arenaRecord=exists&&field.key().equals("arenaRespawnRecord");
                var apply=applyButtons.get(i);
                apply.setMessage(arenaRecord?tr("choice_arena_respawn_clear"):Component.literal("✓"));
                apply.visible|=arenaRecord;
                boolean soundField = exists && field.choices().equals(List.of("library"));
                boolean hasNone = exists && field.choices().contains("none");
                boolean isNone = hasNone && (soundField ? m.text(field.key()).isEmpty() : field.choices().indexOf("none") == (int) m.value(field.key()));
                noneButtons.get(i).visible = hasNone; noneButtons.get(i).active = editable && usable;
                noneButtons.get(i).setMessage(Component.literal(isNone ? "✓" : ""));
                choices.get(i).setX(leftPos + inputX + (hasNone ? 20 : 0));
                if(exists&&field.key().equals("redstoneFrequency"))choices.get(i).setX(leftPos+frequencyButtonX());
                soundFolders.get(i).visible = false; soundFolders.get(i).active = true;
                vanillaFolders.get(i).visible = false; vanillaFolders.get(i).active = true;
                boolean announcement = exists && ModuleFields.textInput(field.key());
                box.setWidth(announcement ? applyX - inputX - 4 : exists && field.key().equals("phaseChannel") ? 40 : applyX - inputX - 32);
                boolean checkbox = exists && (ContactSensorQuery.checkbox(field.key())
                        || field.key().equals("displayAlways") && VirtualModule.LIGHT_SOURCE.equals(m.type())
                        || field.key().equals("targetMultiple") && !m.type().equals("homing") || List.of(
                        "hitboxProvokeMobs", "hitboxRetaliateAgainstWhitelisted", "shockReverse",
                        "fieldBurn", "slashIgnite", "slashBlockable", "arrowFaceCamera", ModuleFields.MELEE_DISABLE_SHIELD,
                        ModuleFields.MELEE_VANILLA_KNOCKBACK, ModuleFields.LASER_BLOCKABLE,
                        ModuleFields.INTERACTION_USE_ITEM).contains(field.key()));
                choices.get(i).setWidth(exists && field.key().equals("redstoneFrequency") ? frequencyButtonWidth() : checkbox ? 18 : exists && List.of("lineOfSight", "arenaDeath", "arenaForceReturn", "trail").contains(field.key()) ? 36 : (imageWidth - inputX - 11) - (hasNone ? 20 : 0));
                var rgbButton=rgbButtons.get(i);boolean colorField=exists&&ModuleColors.color(m.type(),field.key());rgbButton.visible=colorField;rgbButton.active=colorField&&editable&&usable;
                if(colorField){rgbButton.setX(leftPos+inputX);LifeUiStyle.bookmark(rgbButton,m.value(field.key()+"Rgb")==1?0xB079E0:0);choices.get(i).setX(leftPos+inputX+40);choices.get(i).setWidth(imageWidth-inputX-51);}
                if (exists && (field.key().startsWith(OUTPUT_ROW) || field.key().equals(ADD_OUTPUT_ROW))) {
                    boolean adding = field.key().equals(ADD_OUTPUT_ROW);
                    var choice = choices.get(i);
                    choice.active = editable && usable && (!adding || m.redstoneFaceCount() > 0);
                    choice.setMessage(tr(adding ? "add_output_face" : "remark_output_face"));
                    choice.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr(
                            adding && m.redstoneFaceCount() == 0 ? "output_face_first_help" : "output_face_help")));
                    if (!adding) {
                        int width = (imageWidth - inputX - 11 - 18 - 8) / 2;
                        choice.setWidth(width);
                        var facePreview = outputPreviews.get(i);
                        facePreview.setX(leftPos + inputX + width + 4);
                        facePreview.setWidth(imageWidth - inputX - 11 - 18 - 8 - width);
                        facePreview.visible = true;
                        facePreview.active = usable && !m.redstoneFaceInvalid(outputFaceIndex(field.key()));
                        var faceRemoval = outputRemovals.get(i);
                        faceRemoval.visible = true;
                        faceRemoval.active = editable && usable;
                    }
                    continue;
                }
                if(exists&&rangeField(field.key())){
                    rampRow=i;box.setWidth(rampHalf());rampEnd.setX(leftPos+inputX+rampHalf()+14);rampEnd.setY(box.getY());rampEnd.setWidth(applyX-inputX-rampHalf()-20);
                    rampEnd.visible=true;rampEnd.active=editable&&usable;rampEnd.setEditable(editable&&usable);
                    randomRange = field.key().equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS);
                    rampEnd.setMaxLength(randomRange ? 6 : 2);
                    rampEnd.setFilter(randomRange ? s -> s.matches("[0-9]*[.]?[0-9]{0,2}") : s -> TWO_DIGIT_NUMBER.matcher(s).matches());
                    rampEnd.setTooltip(ModulePropertyHelp.tooltip(m,randomRange ? field : new ModuleFields.Field("redstoneRampEnd",0,15,15,1,List.of())));
                    if(!rampEnd.isFocused()&&!box.isFocused()||selectionChanged)
                        rampEnd.setValue(randomRange ? RandomInterval.seconds(m.randomMax()) : Integer.toString((int)m.value("redstoneRampEnd")));
                }
                if (exists) {
                    boolean automaticAim = m.type().equals("wireless_redstone")&&m.value("redstoneStrengthMode")==2&&List.of("redstoneInvert","redstoneMode","redstonePulse").contains(field.key()) || field.key().equals("targetMultiple") && (m.type().equals("mortar") ? m.value("aimMode") != 1 : m.type().equals("laser") ? m.value("laserAim") != 1 : m.type().equals("quake") ? m.value("quakeOrigin") != 1 : m.type().equals("homing") ? false : List.of("sphere_blast","pull","freeze","pulse").contains(m.type()) ? !TargetCastOrigin.targeted(m) : List.of("arrow","gun","slash").contains(m.type()) ? m.value("shotAim")!=1 : m.value("strikeMode") != 2)
                            || m.type().equals("ground_strike") && (field.key().equals("strikeRandomCount") && m.value("strikeMode") != 3 || field.key().equals("strikeRays") && m.value("strikeMode") != 1)
                            || m.type().equals("quake") && (field.key().equals("quakeDetectRange") && m.value("quakeOrigin") != 1 || List.of("quakeWidth", "quakeSpeed", ModuleFields.QUAKE_REVERSE).contains(field.key()) && m.value("quakeMode") == 2)
                            || m.type().equals("mortar") && m.value("aimMode") == 1 && List.of("launchAngle", "direction").contains(field.key())
                            || m.type().equals("laser") && m.value("laserAim") != 1 && List.of("laserTracking", "laserFollow").contains(field.key())
                            || m.type().equals("laser") && m.value("laserAim") == 1 && List.of("direction", "sweepAngle", "verticalSweepAngle").contains(field.key())
                            || m.type().equals("wireless_redstone") && field.key().equals("redstonePower") && ModuleRedstone.followsInput(m)
                            || m.type().equals("wireless_redstone") && field.key().equals("redstonePulse") && m.value("redstoneMode") == 0
                            || m.type().equals("visual_shockwave")&&(field.key().equals("shockInterval")&&(m.value("shockMode")==0||m.value("shockContact")==1)||List.of("contactDistance","contactCooldown").contains(field.key())&&m.value("shockContact")==0)
                            || m.type().equals("health_adjustment")&&field.key().equals("healthInterval")&&m.value("healthMode")==0
                            || m.type().equals("hover_anchor")&&List.of("hoverStrength","hoverOffset").contains(field.key())&&m.value("hoverMode")==0
                            || m.type().equals("hover_anchor") && field.key().equals("hoverAngle")
                                && (m.value("hoverMode")==0 || m.value("hoverYaw")==0 && m.value("hoverPitch")==0 && m.value("hoverRoll")==0)
                            || m.type().equals("hover_anchor")&&field.key().equals("hoverDamping")&&m.value("hoverMode")==0&&m.value("hoverRotation")==1
                            || m.type().equals("pulse") && field.key().equals("pulseExpandTime") && m.value("pulseVisual") == 0
                            || m.type().equals("health_phase") && field.key().equals("phasePulse") && m.value("phaseMode") == 0
                            || ModuleColors.color(m.type(),field.key())&&m.value(field.key()+"Rgb")==1
                            || m.type().equals("laser")&&(field.key().equals("laserBreakMode")&&m.value("laserBreakBlocks")==0||field.key().equals("laserBreakSpeed")&&(m.value("laserBreakBlocks")==0||m.value("laserBreakMode")==0))
                            || field.key().equals("castTargetRange")&&!m.type().equals(VirtualModule.SENSOR_MINE)&&!TargetCastOrigin.targeted(m)
                            || TargetCastOrigin.targeted(m)&&List.of("startDistance","sphereDistance","direction").contains(field.key());
                    boolean releaseRampOverridesBuffer = releaseRampLocksBuffer(m, field.key());
                    if (releaseRampOverridesBuffer && box.isFocused()) {
                        if (getFocused() == box) setFocused(null);
                        box.setFocused(false);
                    }
                    boolean unavailable = automaticAim || releaseRampOverridesBuffer;
                    box.setEditable(editable && usable && !unavailable); box.active = editable && usable && !unavailable && !isNone;
                    applyButtons.get(i).active = box.active; choices.get(i).active = (editable || soundField || field.key().equals("effects") || field.key().equals("particles") || field.key().endsWith("Particles") || field.key().equals("sequenceSteps") || field.key().equals("moveSetEditor") || field.key().equals("commandEditor") || field.key().equals("arenaBuffGroups") || field.key().equals("armorRules") || field.key().equals("healthPhaseRules") || field.key().equals("signalRules")) && usable && !automaticAim && !isNone;
                    box.setTextColor(unavailable ? 0x777777 : 0xE0E0E0);
                    var tooltip = ModulePropertyHelp.tooltip(m, field);
                    box.setTooltip(tooltip);
                    applyButtons.get(i).setTooltip(tooltip);
                    boolean addonOption = field.key().startsWith("addon_");
                    boolean precise=preciseNumber(m, field.key());
                    boolean wholeNumber = threeDigitInteger(m, field.key());
                    boolean smallInteger = twoDigitInteger(field.key());
                    boolean channelNumber = channelInteger(field.key());
                    var number = addonOption ? ADDON_NUMBER : precise ? PRECISE_NUMBER
                            : smallInteger ? TWO_DIGIT_NUMBER : wholeNumber ? SENSOR_DISTANCE_NUMBER
                            : channelNumber ? CHANNEL_NUMBER : BUILTIN_NUMBER;
                    box.setFilter(value -> announcement || number.matcher(value).matches());
                    boolean chatLabel = field.key().equals("chatLabel");
                    boolean playerName = field.key().equals("ownerPlayer");
                    box.setMaxLength(field.key().equals("spriteId") ? SpriteVisual.MAX_ID : chatLabel ? 40 : playerName ? 16 : field.key().equals("modelSkinName") ? ModelAppearance.NAME_LIMIT : ModelAppearance.text(field.key()) ? MobModels.ID_LIMIT : announcement ? ModuleFields.ARENA_ANNOUNCEMENT_LENGTH : addonOption ? 32
                            : precise ? 12 : smallInteger ? 2 : wholeNumber ? 3 : channelNumber ? 5 : 8);
                    if ((!box.isFocused() && !(rangeField(field.key())&&rampEnd.isFocused())) || !last.equals(selected)) {
                        double value = m.value(field.key()) / field.scale();
                        box.setValue(field.key().equals(dev.sablelife.heart.CoreRelations.RANDOM_TICKS) ? RandomInterval.seconds((int)m.value(field.key()))
                                : field.key().equals("spriteId") ? SpriteVisual.selectedTexture(m) : chatLabel || playerName || ModelAppearance.text(field.key()) ? m.text(field.key()) : announcement ? ArenaBattleTitle.input(m, field.key()) : addonOption ? Double.toString(value)
                                : formatParameterNumber(m, field.key(), value, precise));
                        if (ArenaBattleTitle.isTemplate(field.key())) box.moveCursorToStart(false);
                    }
                    if (ModuleFields.arenaText(field.key()) || field.key().equals("spawnArenaRole")) {
                        boolean allowed = snapshot.getBoolean("RespawnAllowed");
                        box.active &= allowed;
                        applyButtons.get(i).active &= allowed;
                        choices.get(i).active &= allowed;
                    }
                    if (m.type().equals("health_phase") && field.key().equals("phaseChannel")) {
                        String state = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getString("PhaseChannelStatus");
                        box.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.empty().append(tr("phase_channel_" + state)).append("\n").append(tr("phase_channel_note"))));
                        if (!state.equals("ready")) box.setTextColor(0xFF7777);
                    }
                    if(field.key().startsWith("arenaRespawn")){
                        var state=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("RespawnRuntime");
                        boolean recordButton=field.key().equals("arenaRespawnRecord");
                        choices.get(i).active=usable&&state.getBoolean("Available")&&snapshot.getBoolean("RespawnAllowed")&&(editable||recordButton);
                        if(recordButton){
                            choices.get(i).setWidth(applyX-inputX-4);
                            apply.active=choices.get(i).active&&state.getBoolean("Recorded");
                            apply.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("choice_arena_respawn_clear")));
                        }
                        if(!state.getBoolean("Available")||!snapshot.getBoolean("RespawnAllowed")){box.active=false;applyButtons.get(i).active=false;choices.get(i).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("arena_respawn.sablelife.requires")));}
                    }
                    if (field.key().equals("spriteId")) {
                        var browse = choices.get(i);
                        int size = Math.min(56, (applyX-inputX)/3);
                        box.setWidth(applyX-inputX-size-8);
                        browse.setX(leftPos+applyX-size-4);
                        browse.setWidth(size);
                        browse.setMessage(tr("spriteBrowse"));
                        browse.setTooltip(Tooltip.create(tr("spriteLibrary")));
                        browse.visible = box.visible;
                        browse.active = box.active;
                    }
                    if (field.choice()) {
                        boolean forcedVanillaKnockback = vanillaKnockbackLocked(m, field.key());
                        if (forcedVanillaKnockback) choices.get(i).active = false;
                        Component label = ChatSetupScreen.handles(field.key()) ? ChatSetupScreen.label(field.key(),m,snapshot)
                                : field.key().equals("signalRules")?Component.translatable(StateConditions.supports(m.type())?"signal_rules.sablelife.state_count":"signal_rules.sablelife.count",m.signalRules().rows().size()):field.key().equals("healthPhaseRules")?Component.translatable("phase_rules.sablelife.count",m.healthPhaseRules().rows().size()):field.key().equals("armorRules")?Component.translatable("armor_rules.sablelife.count",m.armorRules().rows().size()):field.key().equals("gyroCalibrate")?tr(snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getBoolean("GyroCalibrated")?"gyro_recalibrate":"gyro_record"):field.key().equals("arenaRespawnRecord")?Component.translatable("arena_respawn.sablelife.record"+(snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("RespawnRuntime").getBoolean("Recorded")?"ed":"")):field.key().equals("arenaBuffGroups")?Component.translatable("arena_buffs.sablelife.count",m.arenaBuffs().groups().size()):checkbox ? Component.literal(m.value(field.key()) == 1 || forcedVanillaKnockback ? "✓" : "") : VirtualModule.particleStage(field.key())!=null ? Component.translatable("particles.sablelife.count",m.movementParticles(VirtualModule.particleStage(field.key())).particles().size()) : field.key().equals("particles") ? Component.translatable("particles.sablelife.count", m.particles().size()) : field.key().equals("effects") ? Component.translatable("effects.sablelife.count", m.effects().size())
                                : field.key().equals("shockMode") && dev.sablelife.module.SphericalShield.held(m) ? tr("choice_signal_hold")
                                : field.key().equals("ignoreConditions") && controlCore && m.value("ignoreConditions") == 2
                                        ? tr("choice_move_ignore")
                                : field.choices().equals(List.of("item")) ? projectileAppearance(m)
                                : field.key().equals(ModuleFields.INTERACTION_ITEM) ? interactionItemLabel(m)
                                : field.choices().equals(List.of("library")) ? Component.translatable("sound_timeline.sablelife.count",m.soundTimeline(field.key()).rows().size())
                                : tr("choice_" + field.choiceKey((int) m.value(field.key())));
                        if (field.key().equals(ModuleFields.SENSOR_PRIORITY) && m.targetSequence().mode() != TargetSequence.OFF)
                            label = tr(TargetSequence.KEY);
                        if (field.key().equals("spriteTexture") && m.value("spriteTexture")==SpriteVisual.CUSTOM && !m.text("spriteId").isEmpty())
                            label=Component.literal(m.text("spriteId"));
                        if (field.key().equals("dodgeDirections")) label=Component.translatable("dashboard.sablelife.dodgeCount", Integer.bitCount(dev.sablelife.module.DodgeDirections.active(m)));
                        if (field.key().equals(SoundCategories.KEY)) label=SoundCategoriesScreen.summary(m);
                        if (omittedDisplay && List.of("displayItem", "projectile").contains(field.key()))
                            label = ProjectileItemMenu.oversizedModelLabel();
                        if(m.type().equals("visual_shockwave")&&(field.key().equals("contactDirection")&&m.value("shockContact")==0||field.key().equals("shockMode")&&m.value("shockContact")==1))choices.get(i).active=false;
                        if(colorField&&m.value(field.key()+"Rgb")==1){var rgb=ModuleColors.vector(m,field.key());label=Component.literal(String.format(Locale.ROOT,"#%02X%02X%02X",Math.round(rgb.x*255),Math.round(rgb.y*255),Math.round(rgb.z*255)));}
                        if(field.key().equals("summonAttack")){var ref=modules.stream().filter(x->x.id().equals(m.summonAttackId())).findFirst().orElse(null);label=ref==null?tr(m.summonAttackId()==null?"field_none":"field_missing"):Component.literal((ref.name().isEmpty()?tr("type_"+ref.type()).getString():ref.name())+" #"+(modules.indexOf(ref)+1));}
                        if(field.key().equals("impactArea")){var ref=modules.stream().filter(x->x.id().equals(m.impactFieldId())).findFirst().orElse(null);label=ref==null?tr(m.impactFieldId()==null?"field_none":"field_missing"):Component.literal((ref.name().isEmpty()?tr("type_surface_field").getString():ref.name())+" #"+(modules.indexOf(ref)+1));}
                        if (field.key().equals("soundLink")) {
                            var sensor = modules.stream().filter(x -> x.id().equals(m.soundLinkId()) && x.type().equals("sound_sensor")).findFirst().orElse(null);
                            label = sensor == null ? tr(m.soundLinkId() == null ? "choice_select_sensor" : "field_missing")
                                    : Component.literal((sensor.name().isBlank() ? tr("type_sound_sensor").getString() : sensor.name())
                                            + " #" + (modules.indexOf(sensor) + 1));
                        }
                        if (field.key().equals("facingSensor")) {
                            var sensor = modules.stream().filter(x -> x.id().equals(m.facingSensorId()) && x.type().equals("sensor")).findFirst().orElse(null);
                            label = sensor == null ? tr(m.facingSensorId() == null ? "choice_select_sensor" : "field_missing")
                                    : Component.literal((sensor.name().isBlank() ? tr("type_sensor").getString() : sensor.name())
                                            + " #" + (modules.indexOf(sensor) + 1));
                        }
                        if (field.key().equals(MarkingSessions.NAVIGATION_POINT)) {
                            var point = navigationPointInCurrentWorld(m);
                            label = point == null ? tr("navigation_mark_world")
                                    : Component.literal(MarkingSessions.coordinates(point));
                        }
                        if(m.type().equals("surface_field")&&field.key().equals("fieldRelease"))choices.get(i).active=false;
                        if(m.type().equals("damage_accumulation")&&field.key().equals("accumInvert")&&m.value("accumMode")==1)label=tr(m.value("accumInvert")==1?"accum_timed_met":"accum_timed_unmet");
                        if(field.key().equals("watchedPart")&&m.watchedPart()!=null)label=tr("choice_part_remark");
                        if(field.key().equals("blueprintEditor")){
                            String blueprint=snapshot.getList("Modules",10).getCompound(modules.indexOf(m))
                                    .getCompound("BlueprintSpawn").getString("Name");
                            if(!blueprint.isBlank())label=Component.translatable("blueprint_spawn.sablelife.button_selected",blueprint);
                        }
                        if (field.key().equals("shockPattern")) label = Component.empty().append(label).append(" …");
                        if (field.equals(LIGHT_TIMELINE_FIELD)) {
                            label = Component.translatable("light_timeline.sablelife.edit_count",
                                    LightTimeline.decode(m.text(field.key())).stops().size());
                        }
                        choices.get(i).setMessage(field.key().equals("redstoneFrequency") ? tr("frequency_item") : label);
                        if (controlCore && field.key().equals("ignoreConditions")) {
                            choices.get(i).setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("control_move_conditions_help")));
                        } else if (controlCore && field.key().equals("priorityOnly")) {
                            var help = ModulePropertyHelp.text(m, field).copy().append("\n").append(tr("redstone_priority_targets_help"));
                            var priorityTargets = snapshot.getCompound("PriorityTargets").getCompound("Relations").getList("PriorityMobs", 8);
                            if (m.value("priorityOnly") == 1 && snapshot.contains("PriorityTargets", 10) && priorityTargets.isEmpty())
                                help.append("\n").append(tr("redstone_priority_targets_empty").copy().withStyle(net.minecraft.ChatFormatting.GOLD));
                            choices.get(i).setTooltip(Tooltip.create(help));
                        } else choices.get(i).setTooltip(ModulePropertyHelp.tooltip(m,field));
                        if(field.key().startsWith("arenaRespawn")&&(!snapshot.getBoolean("RespawnAllowed")||!snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("RespawnRuntime").getBoolean("Available")))choices.get(i).setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("arena_respawn.sablelife.requires")));
                    }
                    if(field.key().equals("accumReset"))choices.get(i).active=usable&&snapshot.getBoolean("Ready");
                    if(snapshot.getBoolean("ControlCore")&&dev.sablelife.heart.RedstoneCorePolicy.disabledField(m,field.key())){
                        box.active=false;box.setEditable(false);applyButtons.get(i).active=false;choices.get(i).active=false;noneButtons.get(i).active=false;
                        choices.get(i).setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("control_audio_help")));
                        if(field.key().equals("bgmStart"))choices.get(i).setMessage(tr("choice_on_approach"));
                    }
                }
            }
            trigger.setMessage(tr("trigger_" + (int) m.value("trigger")));
            trigger.setTooltip(m.value("trigger") == 2 ? net.minecraft.client.gui.components.Tooltip.create(tr("trigger_internal_help")) : null); toggle.setMessage(tr(m.enabled() ? "disable" : "enable"));
        } else { rgbButtons.forEach(b->b.visible=false);name.setValue(""); channel.setValue(""); fields.forEach(b -> { b.setValue(""); b.visible = false; }); applyButtons.forEach(b -> b.visible = false); choices.forEach(b -> b.visible = false); soundFolders.forEach(b -> b.visible = false); vanillaFolders.forEach(b -> b.visible = false); noneButtons.forEach(b -> b.visible = false); }
        remove.active=m!=null && (editable || blueprintSelected && listEditable);
        edits.forEach(b -> { if (m == null) b.visible = false; });
        if (m != null) { toggle.visible = remove.visible = mark.visible = trigger.visible = channelApply.visible = true; edits.getFirst().visible = true; }
        samples.visible = loot; samples.active = loot;
        if (loot) trigger.visible = channelApply.visible = false;
        channel.visible = m != null && !loot; preview.visible = m != null;
        previousParameters.visible = nextParameters.visible = parameters.size() > parameterSlots;
        previousParameters.active = parameterPage > 0; nextParameters.active = (parameterPage + 1) * parameterSlots < parameters.size();
        boolean bgm = usable && m.type().equals("bgm");
        mark.visible = m != null && !m.coreModule();
        preview.visible = m != null && !m.type().equals("sequence") && !m.type().equals("health_phase") && !m.type().equals("hit_counter") && !m.type().equals("health_adjustment");
        if(m!=null&&m.type().equals("blueprint_spawn")){for(int i=0;i<parameters.size();i++){int at=i-parameterPage*parameterSlots;if(at>=0&&at<choices.size()&&parameters.get(i).key().equals("spawnActivate")&&!snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("BlueprintSpawn").getBoolean("CanActivate"))choices.get(at).active=false;}}
        if (m != null && (m.type().equals("signal_logic") || m.type().equals("combat_event") || m.type().equals("move_set") || m.type().equals("command") || m.type().equals("surface_field"))) preview.visible = false;
        if (m != null && (m.type().equals("message_display")
                || m.type().equals(VirtualModule.ENTITY_PASS_THROUGH) && m.coreModule())) preview.visible = false;
        if (m != null && m.value("trigger") >= 4) channel.visible = channelApply.visible = false;
        hurtSettings.visible = !snapshot.getBoolean("ControlCore") && m != null && !loot && m.value("trigger") == 5; hurtSettings.active = editable && usable;
        if(hurtSettings.visible) hurtSettings.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("hurt.sablelife.summary", Component.translatable("hurt.sablelife.mode_"+(int)m.value("hurtMode")), String.format(Locale.ROOT,"%.2f",m.value("hurtCooldown")/20))));
        if(m!=null&&m.type().equals("surface_field")){trigger.visible=channel.visible=channelApply.visible=hurtSettings.visible=mark.visible=preview.visible=false;}
        if(m!=null&&m.type().equals("part_break")&&m.listensToPart())trigger.visible=channel.visible=channelApply.visible=hurtSettings.visible=false;
        boolean power = trigger.visible && usable && m.value("trigger") == 1;
        powerMark.visible = powerPreview.visible = power;
        trigger.setWidth(power ? powerMark.getX() - trigger.getX() - 5 : detailWidth - 89);
        if (power) {
            channel.visible = channelApply.visible = false;
            var row = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            boolean valid = row.contains("PowerSource");
            var pos = net.minecraft.core.BlockPos.of(row.getLong("PowerOffset"));
            var info = valid ? Component.translatable("dashboard.sablelife.power_info",
                    tr("power_" + row.getString("PowerSource")), pos.toShortString(), row.getInt("PowerLevel"))
                    : tr("power_mark_invalid");
            powerMark.active = editable && trigger.active;
            powerPreview.active = valid && (!blueprintSelected || snapshot.getBoolean("CommandEditable"));
            LifeUiStyle.fill(powerMark, !m.customPower() ? 0 : valid ? 0xFF24583D : 0xFF803535);
            powerMark.setTooltip(Tooltip.create(info.copy().append("\n").append(tr("power_help"))));
            powerPreview.setTooltip(Tooltip.create(info));
        }
        preview.setMessage(tr("preview")); preview.active = usable && (bgm || TargetCastOrigin.targeted(m) || m.type().equals("arena") && m.arenaCenter() != null || !m.anchors().isEmpty());
        preview.setTooltip(null);
        if (m != null && m.type().equals(VirtualModule.SENSOR_MINE))
            preview.setTooltip(Tooltip.create(tr("mine_preview_legend")));
        if (m != null && m.type().equals("wireless_redstone"))
            preview.active = usable && m.redstoneFaceCount() > 0 && !m.redstoneFaceInvalid(0);
        if (m != null && m.type().equals("damage_accumulation")) {
            preview.visible = m.listensToPart();
            String status = statuses.get(modules.indexOf(m));
            preview.active = usable && preview.visible && (status.equals("valid") || status.equals("disabled"));
        }
        if (m != null && m.type().equals("part_break")) {
            preview.active = usable && (m.listensToPart() && m.watchedPart() != null || !m.invalidated() && !m.anchors().isEmpty());
            if (m.listensToPart()) preview.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("part_break_preview_help")));
        }
        if(m!=null&&m.type().equals("blueprint_spawn")){var spawnState=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("BlueprintSpawn");preview.visible=true;preview.active=usable&&snapshot.getBoolean("RespawnAllowed")&&spawnState.getBoolean("CanPreview");preview.setTooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("blueprint_spawn.sablelife.preview_help")));}
        mark.setMessage(tr(m != null && m.area() ? "mark_particle_area" : m != null && m.type().equals("particles") ? "mark_particle_point" : m != null && m.type().equals("arena") ? "mark_arena_center" : loot ? "mark_limb" : m != null && List.of("navigation","auto_facing","signal_turn","propulsion","motion_damping").contains(m.type()) ? "mark_front"
                : m != null && m.type().equals(VirtualModule.ENTITY_PASS_THROUGH) ? "mark_substructure"
                : m != null && (m.type().equals("trigger_sound") && m.value("contactMode") == 1 || m.type().equals("visual_shockwave") && m.value("shockContact") == 1 && SurfaceFieldSettings.visible(m, "shockContact")) ? "mark_contact" : "mark"));
        if (m != null && m.type().equals(VirtualModule.STEP_ASSIST)) {
            mark.visible = m.value("stepScope") == 1;
            mark.setMessage(Component.translatable("dashboard.sablelife.step_parts", m.anchors().size(), StepParts.LIMIT));
            preview.visible = false;
        }
        if(m!=null&&m.type().equals("part_break"))mark.setMessage(tr("mark_part_break"));
        if (m != null && m.type().equals(VirtualModule.SENSOR_MINE)) mark.setMessage(tr("mark_mine_origin"));
        mark.setTooltip(m!=null&&List.of("propulsion","motion_damping").contains(m.type())?net.minecraft.client.gui.components.Tooltip.create(tr(m.type()+"_help")):m!=null&&m.type().equals("entity_hitbox")?net.minecraft.client.gui.components.Tooltip.create(tr("hitbox_help")):m!=null&&m.type().equals("distortion_trail")?net.minecraft.client.gui.components.Tooltip.create(tr(ModuleDistortionTrail.wingtip(m) ? "distortion_trail_wingtip_help" : "distortion_trail_help")):m!=null&&m.type().equals("visual_shockwave")?net.minecraft.client.gui.components.Tooltip.create(tr("shock_help")):m!=null&&m.type().equals("hover_anchor")?net.minecraft.client.gui.components.Tooltip.create(tr("hover_help")):m!=null&&m.type().equals("gyroscope")?net.minecraft.client.gui.components.Tooltip.create(tr("gyro_help")):m!=null&&m.type().equals("sensor")?net.minecraft.client.gui.components.Tooltip.create(tr("sensor_output_help")):m!=null&&m.type().equals("signal_turn")?net.minecraft.client.gui.components.Tooltip.create(tr(m.value("turnMode") == 1 ? "signal_turn_random_help" : "signal_turn_help")):m != null && m.type().equals("auto_facing") ? net.minecraft.client.gui.components.Tooltip.create(tr("auto_facing_help")) : null);
        if (m != null && m.type().equals(VirtualModule.SENSOR_MINE)) mark.setTooltip(Tooltip.create(tr("mark_mine_origin_help")));
        if (m != null && ArmorWeakPoint.selected(m)) {
            boolean rectangle = ArmorWeakPoint.rectangle(m);
            boolean wholeBlock = ArmorWeakPoint.wholeBlock(m);
            mark.setMessage(tr(rectangle ? "mark_armor_rectangle" : wholeBlock ? "mark_armor_block" : "mark_armor_face"));
            mark.setTooltip(Tooltip.create(tr(rectangle ? "mark_armor_rectangle_first"
                    : wholeBlock ? "mark_armor_block_point" : "mark_armor_face_point")));
            preview.active = usable && List.of("valid", "disabled").contains(statuses.get(modules.indexOf(m)));
            preview.setTooltip(Tooltip.create(tr(wholeBlock ? "armor_block_preview_help" : "armor_face_preview_help")));
        }
        if (m != null && ModuleLinearMovement.worldDestination(m)) {
            var destination = m.arenaCenter();
            mark.setMessage(destination == null ? tr("mark_move_world")
                    : Component.translatable("dashboard.sablelife.move_world_position", MarkingSessions.coordinates(destination)));
            mark.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("mark_move_world_point")));
            preview.active = usable && statuses.get(modules.indexOf(m)).equals("valid");
        }
        if (m != null && TargetNavigation.worldPoint(m)) {
            mark.setTooltip(Tooltip.create(tr("mark_navigation_point")));
            preview.active = usable && (navigationPointInCurrentWorld(m) != null || !m.invalidated() && !m.anchors().isEmpty());
            preview.setTooltip(Tooltip.create(tr("navigation_world_preview_help")));
        }
        if (m != null && m.type().equals("particles")) {
            String status = statuses.get(modules.indexOf(m));
            preview.active = usable && (status.equals("valid") || status.equals("disabled"));
            mark.setTooltip(net.minecraft.client.gui.components.Tooltip.create(tr("particle_mark_help")));
        }
        if (!last.equals(selected)) deleteUntil = 0;
        remove.setMessage(tr(deleteUntil > tickCount ? "confirm_remove" : "remove"));
        var referenceInfo=snapshot.getCompound("References");int references=referenceInfo.hasUUID("Selected")&&referenceInfo.getUUID("Selected").equals(selected)?referenceInfo.getInt("Incoming"):0;if(references>0){var warning=Component.translatable("inspector.sablelife.delete_warning",references);remove.setTooltip(net.minecraft.client.gui.components.Tooltip.create(warning));if(deleteUntil>tickCount)remove.setMessage(Component.translatable("inspector.sablelife.confirm_delete",references));}else remove.setTooltip(null);
        last = selected;
    }
    private net.minecraft.world.phys.Vec3 navigationPointInCurrentWorld(VirtualModule module) {
        return minecraft.level != null && module.arenaDimension().equals(minecraft.level.dimension().location().toString())
                ? module.arenaCenter() : null;
    }
    @Override public boolean keyPressed(int key, int scan, int modifiers) {
        if (key == 256 && (groupDestination != null || !groupSelection.isEmpty())) {
            if (groupDestination != null) endGroupAssignment();
            else clearGroupSelection();
            sync();
            return true;
        }
        if (key == 257 || key == 335) {
            if (name.visible && name.active && name.isFocused()) { action("edit", "name", 0, name.getValue()); name.setFocused(false); return true; }
            if (channel.visible && channel.active && channel.isFocused()) { applyChannel(); return true; }
            if (rampEnd.visible && rampEnd.active && rampEnd.isFocused()) { applyRange(rampRow); return true; }
            for (int i = 0; i < fields.size(); i++) {
                var field = fields.get(i);
                if (field.visible && field.active && field.isFocused()) { apply(i); return true; }
            }
        }
        // AbstractContainerScreen handles the inventory binding before dispatching to EditBox.
        // Keep all non-Escape keys in the focused editor; charTyped then inserts letters normally.
        if (key != 256) {
            for (EditBox input : allInputs()) if (input.visible && input.active && input.isFocused()) {
                input.keyPressed(key, scan, modifiers); return true;
            }
        }
        return super.keyPressed(key, scan, modifiers);
    }
    private List<EditBox> allInputs() { var result = new ArrayList<>(fields); result.add(name); result.add(channel);if(rampEnd!=null)result.add(rampEnd); if(moduleSearch!=null)result.add(moduleSearch); return result; }
    @Override public boolean mouseScrolled(double mouseX, double mouseY, double horizontal, double vertical) {
        if (vertical == 0 || !snapshot.getBoolean("Editable") || selected() == null) return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
        if(rampEnd.visible&&rampEnd.active&&rampEnd.isMouseOver(mouseX,mouseY)){
            if (randomRange) {
                int tick = RandomInterval.ticks(rampEnd.getValue());
                rampEnd.setValue(RandomInterval.seconds(Math.clamp(tick+(int)Math.signum(vertical),1,dev.sablelife.heart.CoreRelations.MAX_RANDOM_TICKS)));
                applyRange(rampRow);
                rampEnd.setFocused(true);
                return true;
            }
            int value;try{value=Integer.parseInt(rampEnd.getValue());}catch(NumberFormatException invalid){value=(int)selected().value("redstoneRampEnd");}
            rampEnd.setValue(Integer.toString(Math.clamp(value+(int)Math.signum(vertical),0,15)));applyRange(rampRow);rampEnd.setFocused(true);return true;
        }
        if(channel.visible&&channel.active&&channel.isMouseOver(mouseX,mouseY)){
            int value;try{value=Integer.parseInt(channel.getValue());}catch(NumberFormatException ignored){value=(int)selected().value("channel")+1;}
            channel.setValue(Integer.toString(Math.clamp(value+(int)Math.signum(vertical),1,dev.sablelife.heart.HeartWireless.CHANNELS)));applyChannel();channel.setFocused(true);return true;
        }
        for (int i = 0; i < fields.size(); i++) {
            var box = fields.get(i); int index = parameterPage * parameterSlots + i;
            if (!box.visible || !box.active || !box.isMouseOver(mouseX, mouseY) || index >= parameters.size()) continue;
            var field = parameters.get(index); if (field.choice() || ModuleFields.textInput(field.key())) continue;
            double value;
            try { value = Double.parseDouble(box.getValue()); } catch (NumberFormatException ignored) {
                value = selected().value(field.key()) / field.scale();
                if (twoDigitInteger(field.key())) value = (int) value;
            }
            double step = twoDigitInteger(field.key()) ? 1
                    : NumericWheelSteps.module(selected().type(), field.key(), field.scale(), field.min());
            boolean precise=preciseNumber(selected(), field.key());
            double precision=precise?1_000_000:100;
            double next = Math.clamp(Math.round((value + Math.signum(vertical) * step) * precision) / precision,
                    field.min() / field.scale(), displayedMaximum(selected(), field));
            if ((channelInteger(field.key()) || ChatControl.supports(selected().type())) && next == value) return true;
            box.setValue(formatParameterNumber(selected(), field.key(), next, precise));
            apply(i); box.setFocused(true); return true;
        }
        return super.mouseScrolled(mouseX, mouseY, horizontal, vertical);
    }
    @Override protected void renderBg(GuiGraphics g, float partialTick, int mouseX, int mouseY) {
        int bottom = topPos + imageHeight + 3;
        g.fill(leftPos - 2, topPos - 2, leftPos + imageWidth + 2, bottom + 2, 0xFF19151D);
        g.fill(leftPos, topPos, leftPos + imageWidth, bottom, 0xFF9B614E);
        g.fill(leftPos + 3, topPos + 3, leftPos + imageWidth - 3, bottom - 3, 0xFF242632);
        g.fill(leftPos + 9, topPos + 29, leftPos + detailX - 13, topPos + imageHeight - 22, 0xFF363140);
        g.fill(leftPos + detailX-9, topPos + 30, leftPos + detailX-7, bottom - 3, 0xFF9770B5);
    }
    @Override protected void renderLabels(GuiGraphics g, int mouseX, int mouseY) {
        if(sidebarModules().isEmpty()&&!moduleQuery.isBlank())g.drawString(font,font.plainSubstrByWidth(tr("module_search_empty").getString(),detailX-29),13,49,0xBDC5D4,false);
        LifeUiStyle.drawPageNumber(g,font,Component.literal((page+1)+" / "+(lastSidebarPage()+1)),
                previousModules,nextModules,leftPos,topPos);
        var m = selected(); if (m == null) { g.drawWordWrap(font, tr("empty"), detailX, 74, detailWidth, 0xD9C4ED); return; }
        Component current = Component.translatable("dashboard.sablelife.current", tr(m.enabled() ? "enabled" : "disabled"))
                .append(" | ").append(tr((m.coreModule()) && statuses.get(modules.indexOf(m)).equals("valid") ? "status_core" : "status_" + statuses.get(modules.indexOf(m))));
        g.pose().pushPose(); g.pose().translate(detailX, 53, 0); g.pose().scale(textScale(), textScale(), 1);
        int statusWidth=tokenHelp.visible?detailWidth/2:detailWidth;
        g.drawString(font,font.plainSubstrByWidth(current.getString(),(int)(statusWidth/textScale())),0,0,0xD9C4ED,false);
        g.pose().popPose();
        if(tokenHelp.visible){
            var tokenRow=menu.snapshot().getList("Modules",10).getCompound(modules.indexOf(m));
            Object value=tokenRow.getString("TokenFormula").equals("pending")?Component.translatable("survival_tokens.sablelife.pending"):tokenRow.getLong("TokenEstimate");
            if(tokenRow.getString("TokenFormula").equals("armor"))
                value=Component.translatable("survival_tokens.sablelife.per_second",
                        String.format(java.util.Locale.ROOT,"%.2f",tokenRow.getDouble("TokenEstimatePerSecond")));
            var cost=Component.translatable("survival_tokens.sablelife.estimate",Component.empty().append(value instanceof Component component?component:Component.literal(value.toString())).withStyle(net.minecraft.ChatFormatting.YELLOW));
            float scale=Math.min(textScale(),(detailWidth/2f-18)/Math.max(1,font.width(cost)));
            g.pose().pushPose();g.pose().translate(detailX+detailWidth/2f,53,0);g.pose().scale(scale,scale,1);
            g.drawString(font,cost,0,0,0xFFCA54,false);g.pose().popPose();
        }
        
        for (int i = 0; i < parameterSlots; i++) if (parameterPage * parameterSlots + i < parameters.size()) {
            String key = parameters.get(parameterPage * parameterSlots + i).key();if(key.startsWith("__rgb_pad_"))continue;
            var label = key.startsWith(OUTPUT_ROW)
                    ? Component.translatable("dashboard.sablelife.output_face_number", outputFaceIndex(key) + 1)
                    : key.equals(ADD_OUTPUT_ROW) ? tr("output_faces") : ModulePropertyHelp.label(m, key);
            if (ModuleFields.INTERACTION_USE_ITEM.equals(key))
                label = label.copy().append(" ").append(tr("interaction_use_item_note").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            int labelWidth = (int) ((inputX - detailX - 6) / textScale());
            if(key.equals("redstoneFrequency"))labelWidth=Math.max(1,font.width(label));
            if(m.type().equals("hit_counter")&&key.equals("hitSource")){var source=modules.stream().filter(x->x.id().equals(m.hitSourceId())).findFirst().orElse(null);label=label.copy().append("\n").append(m.hitSourceId()==null?tr("hit_all"):source==null?tr("hit_missing"):Component.literal(source.name().isEmpty()?tr("type_"+source.type()).getString():source.name()));}
            if(m.type().equals("pull")&&List.of("pullStrength","pullSpeed").contains(key))label=label.copy().append("\n").append(tr(key+"_note").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            if(m.type().equals("pull")&&key.equals("pullStop"))label=label.copy().append("\n").append(tr("pull_stop_note"));
            if(m.type().equals("gyroscope")&&key.equals("gyroCollision"))label=label.copy().append("\n").append(tr("gyro_collision_note").copy().withStyle(net.minecraft.ChatFormatting.GRAY));
            int lines = font.split(label, labelWidth).size();
            float scale = Math.min(textScale(), (rowPitch - 2f) / Math.max(font.lineHeight, lines * font.lineHeight));
            if(key.equals("redstoneFrequency"))scale=Math.min(scale,(frequencySlotsX()-detailX-4f)/Math.max(1,font.width(label)));
            g.pose().pushPose();
            g.pose().translate(detailX, propertyY + i * rowPitch + (rowPitch - 2 - lines * font.lineHeight * scale) / 2, 0);
            g.pose().scale(scale, scale, 1);
            boolean locked = vanillaKnockbackLocked(m, key) || releaseRampLocksBuffer(m, key);
            g.drawWordWrap(font, label, 0, 0, labelWidth, locked ? 0xA397AC : 0xE6D8EA);
            g.pose().popPose();
            var field = parameters.get(parameterPage * parameterSlots + i);
            if (List.of("lineOfSight", "arenaDeath", "arenaForceReturn", "trail").contains(key)) {
                var hint = tr(key.equals("trail") ? "particle_trail_note" : key.equals("arenaDeath") ? "arena_death_note" : key.equals("arenaForceReturn") ? "arena_force_return_note" : "line_of_sight_note");
                int noteX = inputX + 42;
                int available = imageWidth - noteX - 11;
                float hintScale = Math.min(textScale(), available / (float) Math.max(1, font.width(hint)));
                g.pose().pushPose();
                g.pose().translate(noteX, propertyY + i * rowPitch + (rowPitch - 2 - font.lineHeight * hintScale) / 2, 0);
                g.pose().scale(hintScale, hintScale, 1);
                g.drawString(font, hint, 0, 0, 0xBDC5D4, false); g.pose().popPose();
            }
            if (key.equals("redstoneFrequency")) {
                var frequencyModule=selected();
                int slotSize=Math.min(16,rowPitch-2), rowY=propertyY+i*rowPitch;
                if(frequencyModule!=null) for(int frequency=0;frequency<2;frequency++) {
                    int slotX=frequencySlotsX()+frequency*(slotSize+5);
                    g.fill(slotX,rowY,slotX+slotSize,rowY+slotSize,frequency==0?0xFFCC666E:0xFF6D9ACC);
                    g.fill(slotX+1,rowY+1,slotX+slotSize-1,rowY+slotSize-1,0xFF403B49);
                    g.pose().pushPose();g.pose().translate(slotX+1,rowY+1,0);g.pose().scale((slotSize-2)/16f,(slotSize-2)/16f,1);
                    g.renderItem(minecraft.level==null?net.minecraft.world.item.ItemStack.EMPTY:frequencyModule.redBlue(frequency==1,minecraft.level.registryAccess()),0,0);g.pose().popPose();
                }
                var hint = tr(m.type().equals("damage_accumulation")?"accum_link_note":"redstone_link_note");
                int noteX = frequencyButtonX()+frequencyButtonWidth()+4, available = Math.max(1,imageWidth-noteX-11);
                float hintScale = Math.min(textScale(), available / (float) Math.max(1, font.width(hint)));
                g.pose().pushPose();
                g.pose().translate(noteX, propertyY + i * rowPitch + (rowPitch - 2 - font.lineHeight * hintScale) / 2, 0);
                g.pose().scale(hintScale, hintScale, 1); g.drawString(font, hint, 0, 0, 0xBDC5D4, false); g.pose().popPose();
            }
            if (key.equals("phaseChannel")) {
                var internal = tr("phase_channel_internal_note"); var external = tr("phase_channel_external_note");
                int noteX = inputX + 44, available = applyX - noteX - 4;
                float hintScale = Math.min(textScale(), Math.min(available / (float) Math.max(1, Math.max(font.width(internal), font.width(external))), (rowPitch - 4f) / (2 * font.lineHeight)));
                g.pose().pushPose();
                g.pose().translate(noteX, propertyY + i * rowPitch + (rowPitch - 2 - 2 * font.lineHeight * hintScale) / 2, 0);
                g.pose().scale(hintScale, hintScale, 1);
                g.drawString(font, internal, 0, 0, 0xBDC5D4, false);
                g.drawString(font, external, 0, font.lineHeight, 0xBDC5D4, false); g.pose().popPose();
            }
            if (rangeField(key) && rampEnd.visible) {
                var start = fields.get(i);
                float centerX = (start.getX() + start.getWidth() + rampEnd.getX()) / 2f - leftPos;
                float centerY = start.getY() - topPos + start.getHeight() / 2f;
                int color = 0xFFBDC5D4;
                g.pose().pushPose();
                g.pose().translate(centerX - 3.5f, centerY - 2.5f, 0);
                g.fill(0, 2, 7, 3, color);
                if (!randomRange) {
                    g.fill(4, 0, 5, 5, color);
                    g.fill(5, 1, 6, 4, color);
                }
                g.pose().popPose();
            }
            if (!field.choice() && !key.equals("phaseChannel")&&!rangeField(key) && !ModuleFields.textInput(key)) {
                double minimum = field.min() / field.scale();
                double maximum = displayedMaximum(m, field);
                String upper = maximum == Math.rint(maximum) ? Integer.toString((int) maximum) : Double.toString(maximum);
                String lower = minimum == Math.rint(minimum) ? Integer.toString((int) minimum) : Double.toString(minimum);
                String hint = minimum < 0 ? lower + "…" + upper : "≤" + upper;
                float hintScale = Math.min(textScale(), 26f / Math.max(1, font.width(hint)));
                g.pose().pushPose(); g.pose().translate(applyX - 28, propertyY + 3 + i * rowPitch, 0); g.pose().scale(hintScale, hintScale, 1);
                g.drawString(font, hint, 0, 0, 0xBDC5D4, false); g.pose().popPose();
            }
        }
        if (parameters.size() > parameterSlots)
            LifeUiStyle.drawPageNumber(g,font,Component.literal((parameterPage+1)+" / "+((parameters.size()+parameterSlots-1)/parameterSlots)),
                    previousParameters,nextParameters,leftPos,topPos);
        var runtimeRow=snapshot.getList("Modules",10).getCompound(modules.indexOf(m));
        boolean running=runtimeRow.getBoolean("TriggerPowered");
        String runtime = m.type().equals("loot") ? "loot_detach" : running ? "runtime_running" : "runtime_waiting";
        if (running && m.type().equals("quake")) runtime = "runtime_quake_" + snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getString("QuakePhase");
        if (running && m.type().equals("pull")) runtime = "runtime_pull_" + snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getString("PullPhase");
        if (running && m.type().equals("laser")) runtime = "runtime_laser_" + snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getString("LaserPhase");
        if(m.type().equals("linear_movement"))runtime="move_runtime_"+snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getString("MovementPhase");
        if(m.type().equals("item_display"))runtime=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getBoolean("ItemDisplayVisible")?"display_visible":"display_hidden";
        if (m.type().equals("sequence")) runtime = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getCompound("SequenceRuntime").getBoolean("Running") ? "runtime_sequence_running" : "runtime_sequence_waiting";
        if (m.type().equals("health_phase")) runtime = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getBoolean("PhaseActive") ? "runtime_phase_active" : "runtime_phase_waiting";
        if (m.type().equals("arena")) {
            var arena = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            runtime = !snapshot.getString("LifeState").equals("ALIVE") ? "runtime_arena_dormant" : !running ? "runtime_arena_signal" : arena.getBoolean("ArenaWarning") ? "runtime_arena_warning" : arena.getDouble("ArenaDistance") > m.value("arenaRadius") ? "runtime_arena_no_players" : "runtime_arena_standby";
        }
        if(m.type().equals("entity_hitbox"))runtime=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getBoolean("ReceiverActive")?(snapshot.getBoolean("HybridDamage")?"runtime_hitbox_hybrid":"runtime_hitbox_active"):"runtime_hitbox_waiting";
        if (m.type().equals("armor")) runtime = running ? "runtime_armored" : "runtime_armor_waiting";
        if (running && m.type().equals("pulse") && m.value("pulseStart") == 1) runtime = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m)).getBoolean("PulseTargetPresent")
                ? "runtime_pulse_target" : "runtime_pulse_armed";
        if (running && m.type().equals("sound")) runtime = "runtime_listening";
        if (m.type().equals("trigger_sound")) runtime = running ? m.value("contactMode")==1 ? "runtime_trigger_sound_contact" : m.value("soundMode") == 0 ? "runtime_trigger_sound_once" : "runtime_trigger_sound_repeat" : "runtime_trigger_sound_waiting";
        if (m.type().equals("bgm")) runtime = running && (snapshot.getBoolean("ControlCore")||m.value("bgmStart") == 1) ? "runtime_bgm_range"
                : running && snapshot.getBoolean("BgmStarted") ? "runtime_bgm" : "runtime_bgm_waiting";
        if (running && m.type().equals("sensor")) {
            var state = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            runtime = state.getBoolean("SensorDetected") ? "runtime_detected" : "runtime_target_waiting";
            if (!ModuleFields.sensorDistanceOutput(m) && m.value("sensorInvert") == 1) {
                if (state.getBoolean("SensorDetected")) runtime = "runtime_sensor_detected_low";
                else if (state.getBoolean("SensorPowered")) runtime = "runtime_sensor_absent_high";
            }
        }
        if(m.type().equals("summoned_weapon")){var summon=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("SummonRuntime");runtime=m.save().getCompound("ProjectileItem").isEmpty()?"summon_no_item":m.summonAttackId()==null||modules.stream().noneMatch(x->x.id().equals(m.summonAttackId())&&ModuleSummonedWeapon.ATTACKS.contains(x.type()))?"summon_no_attack":summon.getBoolean("Finished")?"summon_finished":summon.getBoolean("Active")?"summon_active":summon.getBoolean("Pending")?"summon_deploying":"summon_waiting";}
        if(m.type().equals("surface_field"))runtime="runtime_field_template";
        if(m.type().equals("part_break")&&m.listensToPart())runtime="runtime_part_break_damage";
        Component runtimeLabel = displayModelOmitted(m) ? ProjectileItemMenu.oversizedModelLabel() : tr(runtime);
        if (m.type().equals(VirtualModule.MOB_MODEL)) {
            var row = snapshot.getList("Modules",10).getCompound(modules.indexOf(m));
            if (!row.getBoolean("ModelAvailable"))
                runtimeLabel = Component.translatable("dashboard.sablelife.model_missing",m.text("modelMob"));
            else if (!snapshot.getBoolean("ControlCore") && m.value("pilotBox") == 1) {
                runtimeLabel = Component.translatable("dashboard.sablelife.pilot_hp",
                        String.format(java.util.Locale.ROOT,"%.2f / %.2f",row.getFloat("PilotHP"),m.value("pilotHealth")));
                if (snapshot.getString("LifeState").equals("ALIVE") && row.getFloat("PilotHP") > 0
                        && !row.getBoolean("ReceiverActive"))
                    runtimeLabel = runtimeLabel.copy().append(" · ").append(tr("runtime_hitbox_waiting"));
            }
        }
        if (m.type().equals(VirtualModule.ALTITUDE)) {
            String state = snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getString("AltitudeState");
            if (!state.isEmpty() && !state.equals("idle")) runtimeLabel = tr("alt_state_"+state);
        }
        if(m.type().equals("contact_sensor")) {
            var data=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("ContactRuntime");
            var channelState=data.getString("ChannelStatus");
            runtimeLabel=tr(data.getBoolean("Error")?"contact_runtime_error":data.getBoolean("Limited")?"contact_runtime_limited":data.getBoolean("Active")?"contact_runtime_active":"contact_runtime_waiting");
            if(!channelState.isEmpty()&&!channelState.equals("ready"))runtimeLabel=runtimeLabel.copy().append(" | ").append(tr("phase_channel_"+channelState));
        }
        if(m.type().equals("summoned_weapon")&&runtime.equals("summon_active"))runtimeLabel=Component.translatable("dashboard.sablelife.summon_remaining",String.format(Locale.ROOT,"%.2f",snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("SummonRuntime").getInt("Remaining")/20.));
        if(m.type().equals("summoned_weapon")){var group=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("SummonRuntime");if(group.getInt("Total")>1&&(group.getBoolean("Active")||group.getBoolean("Pending")))runtimeLabel=Component.translatable("dashboard.sablelife.summon_group_progress",group.getInt("ActiveCount"),group.getInt("Total"),group.getInt("PendingCount"),String.format(Locale.ROOT,"%.2f",group.getInt("Remaining")/20.));}
        if(m.type().equals("damage_accumulation")){var data=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("AccumulationRuntime");
            if(m.value("accumMode")==1)runtimeLabel=Component.translatable("dashboard.sablelife.accum_timed_progress",String.format(Locale.ROOT,"%.1f",data.getDouble("Accumulated")),String.format(Locale.ROOT,"%.1f",m.value("accumRequired")),String.format(Locale.ROOT,"%.2f",data.getInt("Remaining")/20.)).append(" | ").append(tr(data.getBoolean("High")?"accum_emitting":data.getBoolean("Running")?"accum_counting":data.getBoolean("Completed")?"accum_timed_done":!running?"accum_paused":"accum_no_output"));
            else runtimeLabel=Component.translatable("dashboard.sablelife.accum_progress",String.format(Locale.ROOT,"%.1f",data.getDouble("Accumulated")),String.format(Locale.ROOT,"%.1f",m.value("accumThreshold")),data.getLong("Pending")).append(" | ").append(tr(data.getBoolean("High")?(m.value("accumInvert")==1?"accum_interrupted":"accum_emitting"):!running?"accum_paused":!data.getString("ChannelStatus").equals("ready")&&!m.hasRedBlue()?"accum_no_output":"accum_counting"));}

        if(SignalRules.supported(m.type()) && !StateConditions.supports(m.type())){var state=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("SignalRuntime");runtimeLabel=Component.translatable("signal_rules.sablelife."+(state.getBoolean("Active")||state.getInt("ActiveCount")>0?"active":"waiting"));}
        if (m.type().equals("health_phase")) {
            var data = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            String state = data.getString("PhaseChannelStatus");
            runtimeLabel=Component.translatable("phase_rules.sablelife.active_count",data.getCompound("PhaseRuntime").getInt("ActiveCount"),m.healthPhaseRules().rows().size());
        }

        if(m.type().equals("hit_counter"))runtimeLabel=Component.translatable("dashboard.sablelife.hit_progress",snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getCompound("HitRuntime").getInt("Count"),(int)m.value("hitThreshold"));
        if(m.type().equals("hover_anchor"))runtimeLabel=tr(snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getBoolean("HoverActive")?"hover_active":"hover_idle");
        if(m.type().equals("gyroscope")) { var data=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)); String state=!data.getBoolean("GyroCalibrated")?"uncalibrated":!running?"idle":data.getString("GyroState"); runtimeLabel=tr("gyro_state_"+(state.isBlank()?"idle":state)); if(data.contains("GyroTilt"))runtimeLabel=Component.translatable("dashboard.sablelife.gyro_angle",String.format(Locale.ROOT,"%.1f",data.getDouble("GyroTilt"))).append(" | ").append(runtimeLabel); }
        if(m.type().equals("signal_turn")){String turnState=snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getString("TurnState");runtimeLabel=tr("turn_state_"+(turnState.isBlank()?"idle":turnState));}
        if(m.type().equals("auto_facing")){runtimeLabel=tr("facing_state_"+snapshot.getList("Modules",10).getCompound(modules.indexOf(m)).getString("FacingState"));}
        if (m.type().equals("arena")) {
            var data = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            if (data.contains("ArenaDistance")) {
                String distance = ModuleArena.square(m) ? "arena_square_distance" : "arena_distance";
                runtimeLabel = Component.translatable("dashboard.sablelife." + distance,
                        String.format(Locale.ROOT, "%.1f", data.getDouble("ArenaDistance")),
                        String.format(Locale.ROOT, "%.1f", m.value("arenaRadius"))).append(" | ").append(runtimeLabel);
            }
        }
        if (running && m.type().equals("navigation")) {
            var data = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            runtimeLabel = data.getString("NavigationTarget").isEmpty() ? tr("runtime_target_waiting")
                    : Component.translatable("dashboard.sablelife.navigation_tracking", data.getString("NavigationTarget"), data.getInt("NavigationLeft"), data.getInt("NavigationRight"), data.getInt("NavigationUp"), data.getInt("NavigationDown"));
        }
        if(m.type().equals("move_set")) {
            var state=runtimeRow.getCompound("MoveSetRuntime");
            if(running) runtimeLabel=tr("runtime_move_wait");
            if(state.hasUUID("Current")) {
                var moves=m.moveSet().moves();
                for(int i=0;i<moves.size();i++) {
                    var config=moves.get(i).config();
                    if(!config.id().equals(state.getUUID("Current"))) continue;
                    var moveName=config.name().isBlank()?Component.translatable("moveset.sablelife.move_number",i+1):Component.literal(config.name());
                    runtimeLabel=Component.translatable("dashboard.sablelife.runtime_move_now",moveName,
                            String.format(Locale.ROOT,"%.2f",state.getInt("Elapsed")/20.0));
                    running=true;
                    break;
                }
            }
        }
        if(runtimeRow.contains("OrbPhase")) {
            runtimeLabel=tr("runtime_orb_"+runtimeRow.getString("OrbPhase"));
            running=true;
        } else if(running && runtimeRow.getBoolean("WaitingForAim")) runtimeLabel=tr("runtime_target_waiting");
        else if(running && runtimeRow.contains("ShotInterval"))
            runtimeLabel=Component.translatable("dashboard.sablelife.runtime_shot_interval",
                    String.format(Locale.ROOT,"%.2f",runtimeRow.getInt("ShotInterval")/20.0));
        if(snapshot.getBoolean("ControlCore") && !(m.type().equals("move_set") && running))
            runtimeLabel=Component.translatable("control.sablelife."+snapshot.getString("ControlStatus"));
        if (running && ModuleFields.sensorDistanceOutput(m)) {
            var state = snapshot.getList("Modules", 10).getCompound(modules.indexOf(m));
            if (state.contains("SensorSignal")) runtimeLabel = runtimeLabel.copy().append(" | ").append(
                    Component.translatable("dashboard.sablelife.runtime_sensor_distance_signal", state.getInt("SensorSignal")));
        }
        String validity = runtimeRow.getString("Status");
        if (!validity.isEmpty() && !validity.equals("valid"))
            runtimeLabel = tr("status_" + validity);
        int runtimeColor = ModuleStatusColor.classify(runtimeLabel, running).rgb;
        float runtimeScale = Math.min(textScale(), detailWidth / (float) Math.max(1, font.width(runtimeLabel)));
        g.pose().pushPose(); g.pose().translate(detailX, imageHeight - 31, 0); g.pose().scale(runtimeScale, runtimeScale, 1);
        g.drawString(font, runtimeLabel, 0, 0, runtimeColor, false); g.pose().popPose();
    }
    @Override public void removed() {
        rememberProperties();
        rememberSidebar();
        super.removed();
    }
    @Override public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        // Resource reload may dispose glyph textures before the menu is reinitialized.
        if (minecraft.getOverlay() instanceof net.minecraft.client.gui.screens.LoadingOverlay) return;
        sync(); renderBackground(graphics, mouseX, mouseY, partialTick); super.render(graphics, mouseX, mouseY, partialTick);
    }
    @SubscribeEvent public static void register(RegisterMenuScreensEvent event) { event.<HeartDashboardMenu, HeartDashboardScreen>register(SableLife.DASHBOARD_MENU.get(), HeartDashboardScreen::new); }
}
