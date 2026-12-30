package dev.sablelife.client;

import dev.sablelife.module.*;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.*;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.neoforged.neoforge.network.PacketDistributor;
import java.util.*;

/** Compact move library and parallel action schedule, using the dashboard revision lock. */
public final class MoveSetScreen extends AbstractContainerScreen<HeartDashboardMenu> {
    private enum Tab { ACTIONS, TIMING }

    private static final int RULES_START_Y = 78, RULES_ROW_HEIGHT = 18;
    private static final int ACTION_ROW_HEIGHT = 15, ACTION_ROW_SPACING = ACTION_ROW_HEIGHT + 2;
    private static final List<String> TIMING_RULES = List.of("dispatchWeight", "dispatchRepeat", "dispatchInterrupt",
            "dispatchCooldown", "dispatchBusy", "dispatchRest");
    private final UUID tableId;
    private UUID selected;
    private int initialMove=-1;
    private final Map<UUID, MoveSetConditionsScreen> conditionPanels = new HashMap<>();
    private CompoundTag snapshot=new CompoundTag(), runtime=new CompoundTag();
    private VirtualModule table;
    private List<VirtualModule> modules=List.of();
    private List<MoveSet.Move> moves=List.of();
    private int movePage, actionPage, rulePage, pickerPage, ticks, deleteUntil, actionDelete=-1;
    private int leftWidth, rightX, rightWidth, moveSlots, actionSlots, ruleSlots, timelineY;
    private Tab tab = Tab.ACTIONS;
    private boolean picking;
    private String searchText="", pickerText="";
    private EditBox search, name, pickerSearch;
    private Button moveEnabled, addMove, copyMove, deleteMove, movePrev, moveNext, up, down, tabActions, tabRules, actionAdd, actionPrev, actionNext, statusHelp;
    private Button conditions;
    private final List<Button> moveButtons=new ArrayList<>(), actionButtons=new ArrayList<>(), deletes=new ArrayList<>(), actionUps=new ArrayList<>(), actionDowns=new ArrayList<>(), pickerButtons=new ArrayList<>();
    private final List<EditBox> starts=new ArrayList<>(), durations=new ArrayList<>(), ruleInputs=new ArrayList<>();
    private final List<Button> ruleChoices=new ArrayList<>(), applyButtons=new ArrayList<>();
    private List<ModuleFields.Field> ruleFields = List.of();
    public MoveSetScreen(HeartDashboardMenu menu,Inventory inventory,Component title,UUID tableId){super(menu,inventory,title);this.tableId=tableId;}
    public MoveSetScreen(HeartDashboardMenu menu,Inventory inventory,Component title,UUID tableId,int move){this(menu,inventory,title,tableId);initialMove=move;}
    private Component tr(String key){return Component.translatable("moveset.sablelife."+key);}
    private Component moduleName(VirtualModule m){return m.name().isBlank()?ModuleText.name(m.type()):Component.literal(m.name());}
    private Component moveName(MoveSet.Move m){return m.config().name().isBlank()?Component.translatable("moveset.sablelife.move_number",moves.indexOf(m)+1):Component.literal(m.config().name());}
    private MoveSet.Move current(){return moves.stream().filter(m->m.config().id().equals(selected)).findFirst().orElse(null);}
    private record MoveRow(String folder,MoveSet.Move move,int count) {}
    private final Set<String> collapsed=new HashSet<>();
    private String activeFolder="";
    private boolean grouped=true;
    private Button foldersButton;
    private List<MoveRow> visibleMoves=List.of();

    private final Set<UUID> picked=new HashSet<>();
    private UUID anchor;
    private boolean chosen(MoveSet.Move move){
        return picked.isEmpty()?move.config().id().equals(selected):picked.contains(move.config().id());
    }
    boolean canAssign(String folder){
        return moves.stream().anyMatch(move->chosen(move) && !move.folder().equals(folder));
    }
    boolean grouped(){return grouped;}
    int folderPanelX(){return leftPos+rightX;}
    int folderPanelWidth(){return rightWidth;}
    int folderPanelY(){return topPos+(imageHeight-208)/2;}
    EditBox folderSearchBox(){
        var box=new EditBox(font,leftPos+9,topPos+33,leftWidth-8,16,tr("search"));
        box.setMaxLength(40);
        box.setHint(tr("search"));
        box.setValue(searchText);
        box.setResponder(value->{search.setValue(value);updateMoveList();});
        return box;
    }
    void drawFolderSidebar(GuiGraphics g,int x,int y,float partial){
        g.fill(leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xff252532);
        g.fill(leftPos+rightX-10,topPos+8,leftPos+rightX-8,topPos+imageHeight-8,0xff9573b1);
        text(g,tr("title"),leftPos+9,topPos+12,leftWidth-8,0xE5D5F1);
        text(g,tr("list_header"),leftPos+9,topPos+59,leftWidth-8,0xC8BAD5);
        for(var b:moveButtons)if(b.visible)b.render(g,x,y,partial);
        movePrev.render(g,x,y,partial);
        moveNext.render(g,x,y,partial);
        LifeUiStyle.drawPageNumber(g,font,Component.literal((movePage+1)+" / "+Math.max(1,(visibleMoves.size()+moveSlots-1)/moveSlots)),movePrev,moveNext,0,0);
    }
    void showFolder(String folder,boolean focus){
        activeFolder=folder;
        updateMoveList();
        if(focus && !folder.isEmpty())for(int i=0;i<visibleMoves.size();i++){
            var row=visibleMoves.get(i);
            if(row.move()==null && folder.equals(row.folder())){
                movePage=i/moveSlots;
                updateMoveList();
                break;
            }
        }
    }
    void scrollFolderList(int delta){movePage+=delta;updateMoveList();}
    String folderClick(double x,double y){
        if(movePrev.isMouseOver(x,y))scrollFolderList(-1);
        if(moveNext.isMouseOver(x,y))scrollFolderList(1);
        for(int i=0;i<moveButtons.size();i++)if(moveButtons.get(i).visible && moveButtons.get(i).isMouseOver(x,y)){
            int position=movePage*moveSlots+i;
            var row=visibleMoves.get(position);
            if(row.move()==null){
                if(!hasControlDown())return row.folder();
                pickFolder(row.folder());
            }else if(hasControlDown() || hasShiftDown())pick(position,hasShiftDown());
            else{
                clearPicked();
                selected=row.move().config().id();
                actionPage=0;
                deleteUntil=0;
                actionDelete=-1;
            }
            updateMoveList();
            break;
        }
        return "";
    }
    void clearPicked(){picked.clear();anchor=null;}
    private void pickFolder(String folder){
        for(var move:moves)if(move.folder().equals(folder))picked.add(move.config().id());
    }
    private void pick(int position,boolean shift){
        UUID id=visibleMoves.get(position).move().config().id();
        int start=-1;
        if(shift)for(int i=0;i<visibleMoves.size();i++){
            var move=visibleMoves.get(i).move();
            if(move!=null && move.config().id().equals(anchor==null?selected:anchor)){start=i;break;}
        }
        if(start>=0){
            for(var row:visibleMoves.subList(Math.min(start,position),Math.max(start,position)+1))
                if(row.move()!=null)picked.add(row.move().config().id());
        }else if(!picked.add(id))picked.remove(id);
        anchor=id;
    }
    private boolean folderViewActive(){return grouped && table!=null && !table.moveSet().folderNames().isEmpty();}
    void folderView(boolean enabled,Boolean collapse){
        grouped=enabled;
        activeFolder="";
        movePage=0;
        if(collapse!=null){
            collapsed.clear();
            if(collapse)collapsed.addAll(table.moveSet().folderNames());
        }
    }
    private void folderRequest(String key,int index,String text){
        if(table==null || !snapshot.getBoolean("Editable"))return;
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,snapshot.getInt("Revision"),
                tableId,"move_set",key,index,text));
    }
    MoveSet refreshedFolders(){
        sync();
        return table==null || !snapshot.getBoolean("Editable")?null:table.moveSet();
    }
    int folderRevision(){return snapshot.getInt("Revision");}
    void folderChange(String op,int index,String text){
        if(op.equals("assign") && !picked.isEmpty()){
            var mask=new StringBuilder();
            for(var move:moves)mask.append(chosen(move)?'1':'0');
            folderRequest("folder_batch",text.isEmpty()?0:index+1,mask.toString());
        }else folderRequest("folder_"+op,op.equals("assign")?moves.indexOf(current()):index,text);
        if(op.equals("color"))return;
        grouped=true;
        if(op.equals("create") || op.equals("rename") || op.equals("assign"))activeFolder=text;
        if(op.equals("delete"))activeFolder="";
        collapsed.remove(activeFolder);
        movePage=0;
    }
    private void openFolders(){
        if(table!=null && snapshot.getBoolean("Editable"))
            minecraft.setScreen(new FolderManagerScreen(this,table.moveSet(),activeFolder,grouped));
    }
    private void reorderMove(String op){
        if(folderViewActive())folderRequest("folder_item",moves.indexOf(current()),op);
        else send(op,0,"");
    }
    private void addToFolder(){
        if(folderViewActive() && table.moveSet().folderNames().contains(activeFolder)){
            collapsed.remove(activeFolder);
            folderRequest("add_in",0,activeFolder);
        }else send("add",0,"");
    }
    private List<MoveRow> moveRows(){
        var rows=new ArrayList<MoveRow>();
        var groups=new LinkedHashMap<String,List<MoveSet.Move>>();
        boolean folders=folderViewActive();
        if(folders)for(String folder:table.moveSet().folderNames())groups.put(folder,new ArrayList<>());
        groups.put("",new ArrayList<>());
        String query=searchText.strip().toLowerCase(Locale.ROOT);
        for(var m:moves){
            if(!query.isEmpty() && !moveName(m).getString().toLowerCase(Locale.ROOT).contains(query)
                    && !m.folder().toLowerCase(Locale.ROOT).contains(query))continue;
            groups.getOrDefault(m.folder(),groups.get("")).add(m);
        }
        groups.forEach((folder,items)->{
            if(!query.isEmpty() && items.isEmpty())return;
            if(!folder.isEmpty())rows.add(new MoveRow(folder,null,items.size()));
            if(query.isEmpty() && collapsed.contains(folder))return;
            if(folders)items.sort(Comparator.comparingInt(MoveSet.Move::displayOrder));
            for(var m:items)rows.add(new MoveRow(folder,m,0));
        });
        return rows;
    }
    private void clickRow(int slot,boolean manage){
        clickRow(slot,manage,hasControlDown(),hasShiftDown());
    }
    private void clickRow(int slot,boolean manage,boolean control,boolean shift){
        int index=movePage*moveSlots+slot;
        if(index>=visibleMoves.size())return;
        var row=visibleMoves.get(index);
        if(!manage && snapshot.getBoolean("Editable") && (control || shift && row.move()!=null)){
            if(row.move()==null)pickFolder(row.folder());else pick(index,shift);
            updateMoveList();
            return;
        }
        activeFolder=row.folder();
        if(row.move()!=null && (!manage || picked.isEmpty())){
            clearPicked();
            select(row.move());
        }
        else if(!manage && !collapsed.add(activeFolder))collapsed.remove(activeFolder);
        if(manage)openFolders();
    }
    private void updateMoveList(){
        visibleMoves=moveRows();
        movePage=Math.clamp(movePage,0,Math.max(0,(visibleMoves.size()-1)/moveSlots));
        movePrev.active=movePage>0;
        moveNext.active=(movePage+1)*moveSlots<visibleMoves.size();
        for(int i=0;i<moveButtons.size();i++){
            var b=moveButtons.get(i);
            int n=movePage*moveSlots+i;
            b.visible=n<visibleMoves.size();
            if(!b.visible)continue;
            var row=visibleMoves.get(n);
            var m=row.move();
            if(m==null){
                String prefix=activeFolder.equals(row.folder())?"› ":"";
                boolean closed=searchText.isBlank() && collapsed.contains(row.folder());
                b.setMessage(Component.literal(prefix+(closed?"+ ":"− ")+row.folder()+" ("+row.count()+")"));
                b.setTooltip(Tooltip.create(tr("folder_help")));
                LifeUiStyle.bookmark(b,FolderLayout.COLORS[table.moveSet().folderColor(row.folder())]);
            }else{
                var label=Component.literal(!picked.isEmpty()?(chosen(m)?"[✓] ":"[ ] "):m.config().id().equals(selected)?"▶ ":"");
                if (m.config().enabled()) {
                    label.append(moveName(m)).append(" · ")
                            .append(m.priority()?tr("priority_short"):Component.literal("W"+(int)m.config().value("dispatchWeight")))
                            .append(" / "+seconds(m.config().value("dispatchCooldown"))+"s");
                } else {
                    label.append(tr("off_tag").copy().withColor(0xFF9999)).append(" ")
                            .append(moveName(m).copy().withColor(0xBBBBBE));
                }
                b.setMessage(label);
                b.setTooltip(Tooltip.create(moveStatus(m)));
                LifeUiStyle.bookmark(b,m.config().enabled()?ModuleCategory.SIGNAL.color:0xFFC54B54);
            }
        }
    }
    private List<VirtualModule> candidates() {
        String query = pickerText.toLowerCase(Locale.ROOT);
        return modules.stream().filter(module -> MoveSet.supportsModule(module.type())
                && HeartDashboardMenu.canChooseModule(snapshot, module.type())
                && (!snapshot.getBoolean("ControlCore") || dev.sablelife.heart.RedstoneCorePolicy.allowed(module))
                && (!module.type().equals("message_display") || snapshot.getList("AvailableTypes", 8).stream().anyMatch(type -> type.getAsString().equals("message_display")))
                && moduleName(module).getString().toLowerCase(Locale.ROOT).contains(query)).toList();
    }
    private VirtualModule target(UUID id){return modules.stream().filter(m->m.id().equals(id)).findFirst().orElse(null);}
    private Button button(Component label,int x,int y,int w,int h,Runnable run){return addRenderableWidget(LifeUiStyle.button(label,leftPos+x,topPos+y,w,h,run));}
    private EditBox input(int x,int y,int w,int max,Component label){var b=addRenderableWidget(new EditBox(font,leftPos+x,topPos+y,w,16,label));b.setMaxLength(max);return b;}
    private void send(String key,double value,String extra){
        if (table == null || !snapshot.getBoolean("Editable")) return;
        boolean adding = key.equals("add");
        var move = current();
        int index = move == null ? -1 : moves.indexOf(move);
        if (!adding && index < 0) return;
        String text = adding ? "" : index + (extra.isEmpty() ? "" : "|" + extra);
        PacketDistributor.sendToServer(new ModuleNetworking.Action(menu.containerId,snapshot.getInt("Revision"),tableId,"move_set",key,value,text));
    }
    private void select(MoveSet.Move m){selected=m.config().id();actionPage=0;deleteUntil=0;actionDelete=-1;rebuildWidgets();}

    private void selectTab(Tab next) {
        if (tab != next) rulePage = 0;
        tab = next;
        picking = false;
        rebuildWidgets();
    }

    private void openConditions() {
        if (current() != null) openConditions(selected, "");
    }

    void openConditions(UUID moveId, String initialRow) {
        var client = net.minecraft.client.Minecraft.getInstance();
        if (client.player == null) return;
        var panel = conditionPanels.computeIfAbsent(moveId, id ->
                new MoveSetConditionsScreen(this, menu, client.player.getInventory(), tableId, id));
        if (!initialRow.isEmpty()) panel.showRowOnOpen(initialRow);
        client.setScreen(panel);
    }

    @Override protected void init(){
        imageWidth=Math.min(540,width-12);imageHeight=Math.min(330,height-12);
        leftWidth=Math.max(110,imageWidth*26/100);rightX=leftWidth+18;rightWidth=imageWidth-rightX-10;
        moveSlots=Math.max(3,(imageHeight-119)/15);actionSlots=Math.max(2,Math.min(12,(imageHeight-150)/ACTION_ROW_SPACING));timelineY=88+actionSlots*ACTION_ROW_SPACING;
        ruleFields = ModuleFields.moveRules().stream().filter(field -> TIMING_RULES.contains(field.key()))
                .sorted(Comparator.comparingInt(field -> TIMING_RULES.indexOf(field.key()))).toList();
        int visibleRuleRows = (imageHeight - 24 - RULES_START_Y) / RULES_ROW_HEIGHT;
        ruleSlots = ruleFields.size() <= visibleRuleRows ? ruleFields.size()
                : Math.max(1, (imageHeight - 45 - RULES_START_Y) / RULES_ROW_HEIGHT);
        super.init();moveButtons.clear();actionButtons.clear();deletes.clear();actionUps.clear();actionDowns.clear();starts.clear();durations.clear();ruleInputs.clear();ruleChoices.clear();applyButtons.clear();pickerButtons.clear();
        int toggleWidth = Math.min(82, rightWidth / 3);
        int toggleX = rightX + rightWidth - toggleWidth;
        button(tr("back"),toggleX,7,toggleWidth,18,this::onClose);
        foldersButton=button(Component.literal("≡"),leftWidth-17,33,18,16,this::openFolders);
        foldersButton.setTooltip(Tooltip.create(tr("folder_help")));
        search=input(9,33,leftWidth-29,40,tr("search"));search.setValue(searchText);search.setHint(tr("search"));search.setResponder(s->{searchText=s;movePage=0;});
        for(int i=0;i<moveSlots;i++){
            final int slot=i;
            var b=button(Component.empty(),9,75+i*15,leftWidth-8,13,()->clickRow(slot,false));
            LifeUiStyle.reverse(b,()->clickRow(slot,true));
            moveButtons.add(b);
        }
        movePrev=button(Component.literal("‹"),9,imageHeight-43,21,17,()->movePage=Math.max(0,movePage-1));
        moveNext=button(Component.literal("›"),leftWidth-20,imageHeight-43,21,17,()->movePage++);
        int third=(leftWidth-12)/3;
        addMove=button(tr("add"),9,imageHeight-23,third,17,this::addToFolder);
        copyMove=button(tr("copy"),11+third,imageHeight-23,third,17,()->send("duplicate",0,""));
        deleteMove=button(tr("delete"),13+2*third,imageHeight-23,third,17,()->{if(deleteUntil>ticks){send("delete",0,"");deleteUntil=0;}else deleteUntil=ticks+60;});
        up=button(Component.literal("↑"),leftWidth-38,54,18,18,()->reorderMove("up"));
        down=button(Component.literal("↓"),leftWidth-17,54,18,18,()->reorderMove("down"));
        int confirmX = toggleX - 29;
        name=input(rightX,33,confirmX-rightX-5,40,tr("name"));
        applyButtons.add(button(Component.literal("✓"),confirmX,32,25,18,this::applyName));
        moveEnabled=button(Component.empty(),toggleX,32,toggleWidth,18,()->{
            var move=current();
            if(move!=null)send("enabled",move.config().enabled()?0:1,"");
        });
        moveEnabled.setTooltip(Tooltip.create(tr("toggle_move")));
        int tabWidth = (rightWidth - 8) / 3;
        tabActions = button(tr("actions"), rightX, 54, tabWidth, 18, () -> selectTab(Tab.ACTIONS));
        tabRules = button(tr("timing"), rightX + tabWidth + 4, 54, tabWidth, 18, () -> selectTab(Tab.TIMING));
        conditions = button(tr("conditions_open"), rightX + 2 * (tabWidth + 4), 54,
                rightWidth - 2 * (tabWidth + 4), 18, this::openConditions);
        statusHelp=button(Component.literal("?"),imageWidth-23,imageHeight-18,13,13,()->{});
        if (picking) initPicker();
        else if (tab == Tab.ACTIONS) initActions();
        else initRules();
        sync();
    }
    private void initActions(){
        int mw=rightWidth-168;
        for(int i=0;i<actionSlots;i++){final int n=i;int y=87+i*ACTION_ROW_SPACING;
            actionButtons.add(button(Component.empty(),rightX,y,mw,ACTION_ROW_HEIGHT,()->{}));
            var start=input(rightX+mw+3,y,36,6,tr("start"));start.setHeight(14);start.setFilter(s->s.matches("[0-9]{0,3}(\\.[0-9]{0,2})?"));starts.add(start);
            applyButtons.add(button(Component.literal("✓"),rightX+mw+41,y,13,15,()->applyAction(n,false)));
            var duration=input(rightX+mw+57,y,36,6,tr("duration"));duration.setHeight(14);duration.setFilter(s->s.matches("[0-9]{0,3}(\\.[0-9]{0,2})?"));durations.add(duration);
            applyButtons.add(button(Component.literal("✓"),rightX+mw+95,y,13,15,()->applyAction(n,true)));
            actionUps.add(button(Component.literal("↑"),rightX+mw+111,y,17,15,()->send("action_up",0,Integer.toString(actionPage*actionSlots+n))));
            actionDowns.add(button(Component.literal("↓"),rightX+mw+130,y,17,15,()->send("action_down",0,Integer.toString(actionPage*actionSlots+n))));
            deletes.add(button(Component.literal("×"),rightX+mw+150,y,18,15,()->{int index=actionPage*actionSlots+n;if(actionDelete==index){send("action_delete",0,Integer.toString(index));actionDelete=-1;}else actionDelete=index;}));
        }
        actionAdd=button(tr("add_action"),rightX,timelineY,Math.max(80,rightWidth-90),18,()->{picking=true;pickerPage=0;rebuildWidgets();});actionAdd.setTooltip(Tooltip.create(tr("bind_help")));
        actionPrev=button(Component.literal("‹"),imageWidth-91,timelineY,23,18,()->{actionPage=Math.max(0,actionPage-1);rebuildWidgets();});
        actionNext=button(Component.literal("›"),imageWidth-33,timelineY,23,18,()->{actionPage++;rebuildWidgets();});
    }
    private void initPicker(){
        pickerSearch=input(rightX,81,rightWidth-55,40,tr("find_module"));pickerSearch.setValue(pickerText);pickerSearch.setHint(tr("find_module"));pickerSearch.setResponder(s->{pickerText=s;pickerPage=0;});
        button(tr("cancel"),imageWidth-60,80,50,18,()->{picking=false;rebuildWidgets();});
        int count=Math.max(1,(imageHeight-145)/ACTION_ROW_SPACING);
        for(int i=0;i<count;i++){final int n=i;pickerButtons.add(button(Component.empty(),rightX,104+i*ACTION_ROW_SPACING,rightWidth,ACTION_ROW_HEIGHT,()->{var list=candidates();int at=pickerPage*count+n;if(at<list.size()){send("action_add",0,list.get(at).id().toString());picking=false;rebuildWidgets();}}));}
        button(Component.literal("‹"),rightX,imageHeight-37,25,17,()->pickerPage=Math.max(0,pickerPage-1));
        button(Component.literal("›"),imageWidth-35,imageHeight-37,25,17,()->pickerPage=Math.min(Math.max(0,(candidates().size()-1)/count),pickerPage+1));
    }
    private int ruleY(int row) {
        return RULES_START_Y + row * RULES_ROW_HEIGHT;
    }

    private boolean showRulePaging() {
        return ruleFields.size() > ruleSlots;
    }

    private void chooseRule(int slot,int direction) {
        var move=current();
        int at=rulePage*ruleSlots+slot;
        if(move==null || at>=ruleFields.size())return;
        var field=ruleFields.get(at);
        if(field.key().equals("dispatchWeight")){send("selection_mode",move.priority()?0:1,"");return;}
        VisualEffectPickerScreen.choose(this,tr("rule_label_"+field.key()),VisualEffectPickerScreen.range(field.choices().size()),
                (int)move.config().value(field.key()),direction,
                id->Component.translatable("dashboard.sablelife.choice_"+field.choiceKey(id)),id->send(field.key(),id,""));
    }

    private void initRules(){
        for(int i=0;i<ruleSlots;i++){final int n=i;int y=ruleY(i);var field=input(rightX+rightWidth/2,y,rightWidth/2-30,10,Component.empty());field.setFilter(s->s.matches("[0-9]{0,7}(\\.[0-9]{0,2})?"));ruleInputs.add(field);
            applyButtons.add(button(Component.literal("✓"),imageWidth-35,y-1,25,18,()->applyRule(n)));
            var choice=button(Component.empty(),rightX+rightWidth/2,y-1,rightWidth/2,18,()->chooseRule(n,1));
            LifeUiStyle.reverse(choice,()->chooseRule(n,-1));
            ruleChoices.add(choice);
        }
        if (showRulePaging()) {
            button(Component.literal("‹"),rightX,imageHeight-45,25,18,()->{rulePage=Math.max(0,rulePage-1);rebuildWidgets();});
            button(Component.literal("›"),imageWidth-35,imageHeight-45,25,18,()->{rulePage=Math.min((ruleFields.size()-1)/ruleSlots,rulePage+1);rebuildWidgets();});
        }
    }
    private void discardDraft(EditBox input) {
        if (getFocused() == input) setFocused(null);
        input.setFocused(false);
        input.setTextColor(0xFFFFFF);
    }

    private static boolean editable(EditBox input) {
        return input.visible && input.active;
    }

    private void applyName() {
        if (!editable(name)) return;
        send("name", 0, name.getValue());
        discardDraft(name);
    }

    private void applyAction(int row, boolean duration) {
        var input = duration ? durations.get(row) : starts.get(row);
        if (!editable(input)) return;
        try {
            double seconds = Double.parseDouble(input.getValue());
            if (!Double.isFinite(seconds) || seconds < (duration ? .05 : 0) || seconds > (duration ? 600 : 599.95))
                throw new NumberFormatException();
            send(duration ? "action_duration" : "action_start", seconds, Integer.toString(actionPage * actionSlots + row));
            discardDraft(input);
        } catch (NumberFormatException invalid) {
            input.setTextColor(0xFF7777);
        }
    }

    private ModuleFields.Field ruleAt(int row) {
        int index = rulePage * ruleSlots + row;
        return index < ruleFields.size() ? ruleFields.get(index) : null;
    }

    private void applyRule(int row) {
        var input = ruleInputs.get(row);
        var field = ruleAt(row);
        if (!editable(input) || field == null || field.choice()) return;
        try {
            double value = Double.parseDouble(input.getValue()) * field.scale();
            if (!Double.isFinite(value) || value < field.min() || value > field.max())
                throw new NumberFormatException();
            send(field.key(), value, "");
            discardDraft(input);
        } catch (NumberFormatException invalid) {
            input.setTextColor(0xFF7777);
        }
    }

    @Override protected void containerTick(){super.containerTick();ticks++;sync();}
    private void sync(){
        int previousRevision = snapshot.getInt("Revision");
        boolean previouslyEditable = snapshot.getBoolean("Editable") && table != null;
        UUID previousSelection = selected;
        snapshot=menu.snapshot();var list=snapshot.getList("Modules",10);var loaded=new ArrayList<VirtualModule>();table=null;
        for(int i=0;i<list.size();i++){var tag=list.getCompound(i);var m=VirtualModule.load(tag);loaded.add(m);if(m.id().equals(tableId)){table=m;runtime=tag.getCompound("MoveSetRuntime");}}
        modules=List.copyOf(loaded);moves=table==null?List.of():table.moveSet().moves();if(initialMove>=0&&!moves.isEmpty()){var move=moves.get(Math.min(initialMove,moves.size()-1));selected=move.config().id();collapsed.remove(move.folder());activeFolder=move.folder();
        var initialRows=moveRows();
        for(int i=0;i<initialRows.size();i++)if(initialRows.get(i).move()==move)movePage=i/Math.max(1,moveSlots);
        initialMove=-1;}if(current()==null)selected=moves.isEmpty()?null:moves.getFirst().config().id();
        boolean editable=snapshot.getBoolean("Editable")&&table!=null;var current=current();
        if(!editable)clearPicked();
        else if(previousRevision!=snapshot.getInt("Revision") && !picked.isEmpty())picked.removeIf(id->moves.stream().noneMatch(move->move.config().id().equals(id)));
        if (previousRevision != snapshot.getInt("Revision") || !Objects.equals(previousSelection, selected)
                || previouslyEditable && !editable) {
            // Action indices and visible rule rows can refer to a different field after a sync.
            if (getFocused() != search && getFocused() != pickerSearch) setFocused(null);
            discardDraft(name);
            starts.forEach(this::discardDraft);
            durations.forEach(this::discardDraft);
            ruleInputs.forEach(this::discardDraft);
            deleteUntil = 0;
            actionDelete = -1;
            conditionPanels.keySet().removeIf(id -> moves.stream().noneMatch(move -> move.config().id().equals(id)));
        }
        var details=current==null?null:problemDetails(current);
        statusHelp.visible=!picking&&details!=null;statusHelp.active=statusHelp.visible;
        if(details!=null){statusHelp.setTooltip(Tooltip.create(details));var label=moveStatus(current);float scale=Math.min(.8f,Math.max(.3f,(rightWidth-18)/(float)Math.max(1,font.width(label))));statusHelp.setX(leftPos+rightX+Math.min(rightWidth-13,(int)Math.ceil(font.width(label)*scale)+4));}
        addMove.active=editable&&moves.size()<MoveSet.LIMIT;copyMove.active=addMove.active&&current!=null;deleteMove.active=editable&&current!=null;deleteMove.setMessage(tr(deleteUntil>ticks?"confirm":"delete"));up.active=down.active=editable&&current!=null&&picked.isEmpty();
        if(!picked.isEmpty())copyMove.active=deleteMove.active=false;
        moveEnabled.active=editable&&current!=null;
        boolean on=current!=null&&current.config().enabled();
        moveEnabled.setMessage(current==null ? Component.literal("—") : tr(on?"enabled":"disabled"));
        LifeUiStyle.fill(moveEnabled,on ? 0 : 0xFF88383E);
        name.active=editable&&current!=null;if(!name.isFocused())name.setValue(current==null?"":current.config().name());name.setHint(current==null?tr("name"):moveName(current));for(var b:applyButtons)b.active=editable&&current!=null;
        foldersButton.active=editable;
        updateMoveList();
        tabActions.active=tabRules.active=conditions.active=current!=null;
        if(picking){var choices=candidates();for(int i=0;i<pickerButtons.size();i++){var b=pickerButtons.get(i);int n=pickerPage*pickerButtons.size()+i;b.visible=n<choices.size();b.active=editable&&current!=null;if(b.visible){var m=choices.get(n);b.setMessage(moduleName(m).copy().append(" #"+(modules.indexOf(m)+1)));LifeUiStyle.bookmark(b,ModuleCategory.of(m.type()).color);b.setTooltip(Tooltip.create(tr("bind_help")));}}return;}
        if (tab != Tab.ACTIONS) {
            syncRules(current, editable);
            return;
        }
        var actions=current==null?List.<MoveSet.Action>of():current.actions();actionPage=Math.clamp(actionPage,0,Math.max(0,(actions.size()-1)/actionSlots));actionAdd.active=editable&&current!=null&&actions.size()<MoveSet.ACTION_LIMIT;actionPrev.active=actionPage>0;actionNext.active=(actionPage+1)*actionSlots<actions.size();
        for(int i=0;i<actionSlots;i++){int n=actionPage*actionSlots+i;boolean show=n<actions.size();var b=actionButtons.get(i);b.visible=starts.get(i).visible=durations.get(i).visible=deletes.get(i).visible=actionUps.get(i).visible=actionDowns.get(i).visible=show;starts.get(i).active=durations.get(i).active=deletes.get(i).active=actionUps.get(i).active=actionDowns.get(i).active=editable&&show;actionUps.get(i).active=editable&&show&&n>0;actionDowns.get(i).active=editable&&show&&n+1<actions.size();applyButtons.get(1+i*2).visible=applyButtons.get(2+i*2).visible=show;deletes.get(i).setMessage(Component.literal(actionDelete==n?"?":"×"));
            if(show){var a=actions.get(n);var t=target(a.module());b.setMessage(t==null?tr("missing"):moduleName(t));LifeUiStyle.bookmark(b,t==null?0:ModuleCategory.of(t.type()).color);b.setTooltip(Tooltip.create(t==null?tr("missing"):moduleName(t).copy().append(" #"+(modules.indexOf(t)+1)).append(" — ").append(Component.translatable("dashboard.sablelife.trigger_"+(int)t.value("trigger")))));if(!starts.get(i).isFocused())starts.get(i).setValue(seconds(a.start()));if(!durations.get(i).isFocused())durations.get(i).setValue(seconds(a.duration()));}
        }
    }
    private void syncRules(MoveSet.Move move, boolean editable) {
        boolean controlCore = snapshot.getBoolean("ControlCore");
        rulePage = Math.clamp(rulePage, 0, Math.max(0, (ruleFields.size() - 1) / ruleSlots));
        for (int row = 0; row < ruleSlots; row++) {
            var field = move == null ? null : ruleAt(row);
            var input = ruleInputs.get(row);
            var choice = ruleChoices.get(row);
            var apply = applyButtons.get(row + 1);
            boolean weight = field != null && field.key().equals("dispatchWeight");
            boolean canEdit = editable && field != null && !ModuleMoveSet.ruleLocked(table, move, field.key(), controlCore);
            input.visible = field != null && !field.choice();
            input.active = input.visible && canEdit && (!weight || !move.priority());
            input.setEditable(input.active);
            if (!input.active) discardDraft(input);
            apply.visible = input.visible;
            apply.active = input.active;
            choice.visible = field != null && (field.choice() || weight);
            choice.active = choice.visible && canEdit;
            if (field == null) continue;

            var help = Tooltip.create(weight ? tr("probability_help") : tr("rule_help_" + field.key()));
            choice.setTooltip(help);
            input.setTooltip(help);
            int modeWidth = Math.clamp(rightWidth / 2 - 55, 22, 62);
            choice.setWidth(weight ? modeWidth : rightWidth / 2);
            input.setX(leftPos + rightX + rightWidth / 2 + (weight ? modeWidth + 3 : 0));
            input.setWidth(rightWidth / 2 - 30 - (weight ? modeWidth + 3 : 0));
            if (weight) choice.setMessage(tr(move.priority() ? "priority" : "weighted"));
            double value = move.config().value(field.key());
            if (field.choice()) choice.setMessage(Component.translatable("dashboard.sablelife.choice_" + field.choices().get((int) value)));
            else if (!input.isFocused()) input.setValue(String.format(Locale.ROOT, "%.2f", value / field.scale()));
        }
    }

    private String seconds(double ticks){return String.format(Locale.ROOT,"%.2f",ticks/20.);}
    private Component problemDetails(MoveSet.Move move){
        var details=Component.empty();boolean any=false;
        if(table!=null&&!table.enabled()){details.append(tr("table_disabled"));any=true;}
        if(!move.config().enabled()){if(any)details.append("\n");details.append(tr("move_disabled"));any=true;}
        if(move.actions().isEmpty()){if(any)details.append("\n");details.append(tr("empty"));any=true;}
        var rows=runtime.getList("Rows",10);
        for(int i=0;i<rows.size();i++){var row=rows.getCompound(i);if(!row.hasUUID("Id")||!row.getUUID("Id").equals(move.config().id()))continue;
            var problems=row.getList("Problems",10);
            for(int j=0;j<problems.size();j++){var issue=problems.getCompound(j);if(any)details.append("\n");any=true;
                int action=issue.getInt("Action")-1;
                var m=issue.hasUUID("Module")?target(issue.getUUID("Module")):
                        action>=0 && action<move.actions().size()?target(move.actions().get(action).module()):null;
                details.append(Component.translatable("moveset.sablelife.problem_action",issue.getInt("Action"))).append(" · ");
                if(m!=null)details.append(moduleName(m)).append(" #"+(modules.indexOf(m)+1));else details.append(tr("missing"));
                String reason=issue.getString("Reason");details.append(" — ").append(reason.equals("trigger")?tr("trigger"):reason.equals("missing")?tr("problem_missing"):reason.equals("unsupported")?tr("problem_unsupported"):Component.translatable("dashboard.sablelife.status_"+reason));
            }
        }
        return any?details:null;
    }
    private Component moveStatus(MoveSet.Move move){
        if(table==null||!table.enabled())return tr("table_disabled");
        if(!move.config().enabled())return tr("move_disabled");
        if(runtime.hasUUID("Current")&&runtime.getUUID("Current").equals(move.config().id()))return tr("running");
        var rows=runtime.getList("Rows",10);for(int i=0;i<rows.size();i++){var r=rows.getCompound(i);if(r.hasUUID("Id")&&r.getUUID("Id").equals(move.config().id())){if(!r.getString("Status").equals("ready"))return tr(r.getString("Status"));if(r.getInt("Cooldown")>0)return Component.translatable("moveset.sablelife.cooldown_left",seconds(r.getInt("Cooldown")));}}return tr("ready");
    }

    private void text(GuiGraphics g,Component t,int x,int y,int max,int color){float scale=Math.min(.8f,Math.max(.3f,max/(float)Math.max(1,font.width(t))));g.pose().pushPose();g.pose().translate(x,y,0);g.pose().scale(scale,scale,1);g.drawString(font,t,0,0,color,false);g.pose().popPose();}
    @Override protected void renderBg(GuiGraphics g,float partial,int mx,int my){
        g.fill(leftPos,topPos,leftPos+imageWidth,topPos+imageHeight,0xFF252530);g.fill(leftPos+leftWidth+8,topPos+31,leftPos+leftWidth+10,topPos+imageHeight-8,0xFF9A79B6);
        text(g,tr("title"),leftPos+9,topPos+12,imageWidth-170,0xE5D5F1);text(g,tr("list_header"),leftPos+9,topPos+59,leftWidth-51,0xC8BAD5);var current=current();
        if(current==null){text(g,tr("empty_help"),leftPos+rightX,topPos+100,rightWidth,0xC8BAD5);return;}
        if(picking){text(g,tr("bind_help"),leftPos+rightX,topPos+imageHeight-15,rightWidth,0xC8BAD5);return;}
        if(tab != Tab.ACTIONS){for(int i=0;i<ruleSlots;i++){int n=rulePage*ruleSlots+i;if(n<ruleFields.size()){
            var key=ruleFields.get(n).key();int y=topPos+ruleY(i)+4;
            int color = key.equals("dispatchInterrupt") && !ruleChoices.get(i).active ? 0x908994 : 0xE1D5E8;
            text(g,key.equals("dispatchWeight")?tr("probability"):Component.translatable("moveset.sablelife.rule_label_"+key),leftPos+rightX,y,rightWidth/2-5,color);
        }}if(showRulePaging())text(g,Component.literal((rulePage+1)+" / "+((ruleFields.size()+ruleSlots-1)/ruleSlots)),leftPos+rightX+38,topPos+imageHeight-40,rightWidth-80,0xC8BAD5);
        }else{
            int mw=rightWidth-168;text(g,tr("module"),leftPos+rightX,topPos+77,mw,0xC8BAD5);text(g,tr("start"),leftPos+rightX+mw+3,topPos+77,51,0xC8BAD5);text(g,tr("duration"),leftPos+rightX+mw+57,topPos+77,51,0xC8BAD5);text(g,Component.literal((actionPage+1)+""),leftPos+imageWidth-59,topPos+timelineY+5,23,0xC8BAD5);
            int cx=leftPos+rightX,cy=topPos+timelineY+33,cw=rightWidth,ch=Math.max(18,imageHeight-timelineY-64),length=Math.max(20,current.length());g.fill(cx,cy,cx+cw,cy+ch,0xFF191923);
            for(int t=0;t<=4;t++){int x=cx+t*cw/4;g.fill(x,cy,x+1,cy+ch,0xFF464151);text(g,Component.literal(seconds(length*t/4.)+"s"),Math.min(x,cx+cw-27),cy-10,30,0xB4A8C0);}
            for(int i=0;i<actionSlots;i++){int n=actionPage*actionSlots+i;if(n>=current.actions().size())break;var a=current.actions().get(n);var target=target(a.module());int pitch=Math.max(3,(ch-5)/actionSlots),y=cy+3+i*pitch,x=cx+(int)(cw*a.start()/(double)length),end=cx+(int)(cw*a.end()/(double)length);g.fill(x,y,Math.max(x+2,end),y+Math.max(2,pitch-2),target==null?0xFF777777:ModuleCategory.of(target.type()).color);}
            if(runtime.hasUUID("Current")&&runtime.getUUID("Current").equals(selected)){int x=cx+(int)(cw*Math.min(1,runtime.getInt("Elapsed")/(double)length));g.fill(x,cy,x+1,cy+ch,0xFFFFFFFF);}
        }
        text(g,moveStatus(current),leftPos+rightX,topPos+imageHeight-15,statusHelp.visible?rightWidth-18:rightWidth,
                table.enabled() && current.config().enabled() ? 0x81DDAE : 0xFF9999);
    }
    @Override protected void renderLabels(GuiGraphics g,int x,int y){}
    @Override public void render(GuiGraphics g,int x,int y,float partial){super.render(g,x,y,partial);renderTooltip(g,x,y);}
    @Override public boolean keyPressed(int key,int scan,int modifiers){
        if(key==256 && !picked.isEmpty()){clearPicked();sync();return true;}
        if (getFocused() instanceof EditBox input && editable(input) && input.isFocused() && key != 256) {
            if (key == 257 || key == 335) {
                if (input == name) { applyName(); return true; }
                int row = starts.indexOf(input);
                if (row >= 0) { applyAction(row, false); return true; }
                row = durations.indexOf(input);
                if (row >= 0) { applyAction(row, true); return true; }
                row = ruleInputs.indexOf(input);
                if (row >= 0) { applyRule(row); return true; }
            }
            return input.keyPressed(key, scan, modifiers);
        }
        return super.keyPressed(key, scan, modifiers);
    }
    @Override public boolean mouseScrolled(double x,double y,double horizontal,double vertical){
        if(vertical==0)return super.mouseScrolled(x,y,horizontal,vertical);
        for(int i=0;i<starts.size();i++)for(boolean duration:new boolean[]{false,true}){var box=duration?durations.get(i):starts.get(i);if(box.visible&&box.active&&box.isMouseOver(x,y)){try{box.setValue(String.format(Locale.ROOT,"%.2f",Math.clamp(Double.parseDouble(box.getValue())+Math.signum(vertical)*.05,duration?.05:0,duration?600:599.95)));applyAction(i,duration);}catch(NumberFormatException ignored){}return true;}}
        for (int row = 0; row < ruleInputs.size(); row++) {
            var box = ruleInputs.get(row);
            var field = ruleAt(row);
            if (field == null || !editable(box) || !box.isMouseOver(x, y)) continue;
            try {
                double step = NumericWheelSteps.module("move_set", field.key(), field.scale(), field.min());
                double value = Double.parseDouble(box.getValue()) + Math.signum(vertical) * step;
                box.setValue(String.format(Locale.ROOT, "%.2f", Math.clamp(value, field.min() / field.scale(), field.max() / field.scale())));
                applyRule(row);
            } catch (NumberFormatException ignored) {}
            return true;
        }
        if(x<leftPos+leftWidth){movePage=Math.clamp(movePage+(vertical>0?-1:1),0,Math.max(0,(visibleMoves.size()-1)/moveSlots));return true;}return super.mouseScrolled(x,y,horizontal,vertical);
    }
    @Override public void onClose(){minecraft.setScreen(new HeartDashboardScreen(menu,minecraft.player.getInventory(),title));}
}
