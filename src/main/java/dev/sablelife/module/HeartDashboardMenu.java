package dev.sablelife.module;

import dev.sablelife.SableLife;
import dev.sablelife.api.moveset.MoveSetConditionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import java.util.List;
import java.util.UUID;

/** One invisible, non-extractable snapshot slot synchronizes bounded module data to this viewer only. */
public final class HeartDashboardMenu extends AbstractContainerMenu {
    private static final int COMPACT_MODULE_THRESHOLD = 256;
    private static final int SNAPSHOT_BYTE_BUDGET = 1_600_000;
    private final HeartBlockEntity heart;
    private final Player viewer;
    private final ConditionReturn conditionReturn;
    public record ConditionReturn(UUID tableId, UUID moveId, String row) {}
    private boolean conditionReturnRead;
    public record StepReturn(UUID module, UUID part) {}
    private StepReturn stepReturn;
    private boolean stepReturnRead;
    void revealStepPart(StepReturn destination) {
        stepReturn = destination;
        refresh();
    }
    public boolean takeStepReturn() {
        if (stepReturnRead || !snapshotData().getUnsafe().hasUUID("StepModule")) return false;
        stepReturnRead = true;
        return true;
    }
    private net.minecraft.nbt.ListTag blueprintFiles=new net.minecraft.nbt.ListTag();
    private int inspectedChannel,connectionsRevision=Integer.MIN_VALUE;
    private long nextGraphTick;
    public int graphRevision() { return snapshotData().getUnsafe().getInt("Revision"); }
    private String priorityStatus = "";
    private UUID inspectedChatSensor;
    private java.util.List<ModuleConnections.Link> connections=java.util.List.of();
    private java.util.List<ModuleConnections.Endpoint> endpoints=java.util.List.of();
    private final SimpleContainer snapshot = new SimpleContainer(1);
    public HeartDashboardMenu(int id, Inventory inventory) { this(id, inventory, null); }
    public HeartDashboardMenu(int id, Inventory inventory, HeartBlockEntity heart) {
        this(id, inventory, heart, null);
    }
    public HeartDashboardMenu(int id, Inventory inventory, HeartBlockEntity heart, ConditionReturn conditionReturn) {
        super(SableLife.DASHBOARD_MENU.get(), id); this.heart = heart; viewer = inventory.player;
        this.conditionReturn = conditionReturn;
        addSlot(new Slot(snapshot, 0, -10000, -10000) {
            @Override public boolean mayPlace(ItemStack stack) { return false; }
            @Override public boolean mayPickup(Player player) { return false; }
            @Override public boolean isActive() { return false; }
        }); refresh();
    }
    private CustomData snapshotData() {
        return snapshot.getItem(0).getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY);
    }
    public CompoundTag snapshot() { return snapshotData().copyTag(); }
    public boolean takeConditionReturn() {
        if (conditionReturnRead || !snapshotData().getUnsafe().hasUUID("ConditionMove")) return false;
        conditionReturnRead = true;
        return true;
    }
    public CompoundTag priorityTargetsSnapshot() {
        // Copy only the dedicated view. The dashboard can contain large unrelated module data.
        return snapshotData().getUnsafe().getCompound("PriorityTargets").copy();
    }
    // Additional type restrictions shared by the module picker and Move Set action picker.
    public static boolean canChooseModule(CompoundTag snapshot, String type) {
        return switch (type) {
            case "command" -> snapshot.getBoolean("CommandEditable");
            case "message_display" -> messageEditable(snapshot);
            default -> true;
        };
    }
    public static boolean messageEditable(CompoundTag snapshot) {
        return snapshot.contains("MessageEditable") ? snapshot.getBoolean("MessageEditable") : snapshot.getBoolean("RespawnAllowed");
    }
    private void refresh() {
        if (heart == null) return;
        var modules = heart.modules().all();
        var selected = DashboardSelection.get(heart, viewer.getUUID());
        if (!modules.isEmpty() && heart.modules().find(selected) == null) selected = modules.getFirst().id();
        var tag = heart.modules().snapshot(heart, heart.canEdit(viewer), selected, modules.size() > COMPACT_MODULE_THRESHOLD
                || modules.stream().filter(m->m.type().equals("move_set")).mapToInt(m->m.moveSet().actionCount()).sum()>2048);
        tag.putBoolean("Ready", true); tag.putBoolean("CommandEditable", viewer.canUseGameMasterBlocks()); tag.putBoolean("CommandAllowed", heart.getLevel().getServer().isCommandBlockEnabled());tag.putBoolean("RespawnAllowed",viewer.isCreative()&&viewer.canUseGameMasterBlocks());
        tag.putBoolean("MessageEditable", canConfigureMessages(viewer));
        if (heart.isControlCore() || heart.isSurvivalCore()) MessageLimits.of(heart).write(tag);
        tag.putBoolean("GroupTools", true);
        tag.putInt("OutputFaceLimit",dev.sablelife.SableLifeServerConfig.maximumRedstoneOutputFaces());
        tag.putBoolean("GroupMemberEditing", true);
        var selectedModule = heart.modules().find(selected);
        if (tag.getBoolean("Editable")) ChatAuthoring.snapshot(tag, heart, selectedModule, inspectedChatSensor);
        if (selectedModule != null && selectedModule.type().equals("move_set")) {
            var ids = new ListTag();
            for (var condition : MoveSetConditionRegistry.conditions(ModuleMoveSet.conditionCoreType(heart)))
                ids.add(StringTag.valueOf(condition.id().toString()));
            if (!ids.isEmpty()) tag.put("MoveConditionIds", ids);
        }
        if (heart.isControlCore()) {
            tag.putBoolean("OwnerSettings", true);
            var priority = new CompoundTag();
            var relations = new CompoundTag();
            relations.put("PriorityMobs", heart.relations().savePriorityMobs());
            priority.put("Relations", relations);
            priority.putBoolean("LiveControls", tag.getBoolean("Editable"));
            priority.putString("RelationStatus", priorityStatus);
            tag.put("PriorityTargets", priority);
        }
        tag.putUUID("DashboardCore",DashboardSelection.editorKey(heart));
        if (selected != null) tag.putUUID("Selected", selected);
        if (stepReturn != null && stepReturn.module().equals(selected)) {
            tag.putUUID("StepModule", selected);
            if (stepReturn.part() != null) tag.putUUID("StepPart", stepReturn.part());
        }
        if (conditionReturn != null && conditionReturn.tableId().equals(selected)) {
            tag.putUUID("ConditionMove", conditionReturn.moveId());
            tag.putString("ConditionRow", conditionReturn.row());
        }
        if(connectionsRevision!=heart.modules().revision()){connections=ModuleConnections.links(modules);endpoints=ModuleConnections.endpoints(modules);connectionsRevision=heart.modules().revision();}
        tag.put("References",ModuleConnections.references(connections,selected));
        inspectedChannel=Math.clamp(inspectedChannel,0,Math.max(0,heart.wireless().size()-1));tag.put("ChannelDiagnostics",ChannelDiagnostics.snapshot(heart,inspectedChannel,endpoints));
        tag.put("BlueprintFiles", blueprintFiles.copy());
        for(var value:tag.getList("Modules",10)){
            var row=(CompoundTag)value;
            if(row.getString("Type").equals("move_set"))MoveSet.compactDashboard(row);
        }
        // Leave room in the slot packet for the selected module and diagnostics.
        if(tag.sizeInBytes()>SNAPSHOT_BYTE_BUDGET){
            var list=tag.getList("Modules",10);var detailed=selected;
            for(var value:list){var module=(CompoundTag)value;if(detailed==null||!module.hasUUID("Id")||!module.getUUID("Id").equals(detailed))compactHeader(module);}
            tag.putBoolean("PartialAuthoring",true);
            if(tag.sizeInBytes()>SNAPSHOT_BYTE_BUDGET){
                // A broken move can contain one diagnostic per action. Keep every reason and
                // action number, recovering the UUID from the action already sent above.
                for(var value:list){
                    var runtime=((CompoundTag)value).getCompound("MoveSetRuntime");
                    for(var row:runtime.getList("Rows",10))
                        for(var issue:((CompoundTag)row).getList("Problems",10))((CompoundTag)issue).remove("Module");
                }
            }
            if(tag.sizeInBytes()>SNAPSHOT_BYTE_BUDGET){for(var value:list)compactHeader((CompoundTag)value);tag.putBoolean("Editable",false);tag.putBoolean("AuthoringOversized",true);}
        }
        var stack = new ItemStack(Items.PAPER); stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        snapshot.setItem(0, stack);
    }
    private static void compactHeader(CompoundTag module){
        var keep=java.util.Set.of("Version","Id","Type","Name","Group","FolderPos","Enabled","Status");
        for(var key:java.util.Set.copyOf(module.getAllKeys()))if(!keep.contains(key))module.remove(key);
    }
    @Override public void broadcastChanges() { if (heart != null && heart.getLevel().getGameTime() % 5 == 0) refresh(); super.broadcastChanges(); }
    @Override public boolean stillValid(Player player) {
        return heart == null || heart.canAccessEditor(player) && !heart.isRemoved() && player.level() == heart.getLevel()
                && heart.editorInRange(player, 64);
    }
    private boolean editPriorityTargets(Player player, String key, String text) {
        if (!heart.canEdit(player)) return false;
        boolean added = key.equals("relation:prioritizeMob");
        boolean changed;
        if (added) changed = heart.relations().prioritizeMob(text);
        else if (key.equals("relation:removePriorityMob")) changed = heart.relations().removePriorityMob(text);
        else return false;
        priorityStatus = changed ? (added ? "priority_added" : "updated") : "invalid_mob";
        if (changed) heart.setChanged();
        refresh();
        super.broadcastChanges();
        return changed;
    }

    public boolean action(Player player, int revision, UUID id, String operation, String key, double value, String text) {
        if (heart == null || !stillValid(player)) return false;
        if (heart.isControlCore() && operation.equals("core")) return editPriorityTargets(player, key, text);
        if(operation.equals("blueprint_spawn")&&key.equals("list")){if(!(player instanceof net.minecraft.server.level.ServerPlayer sp)||!sp.canUseGameMasterBlocks())return false;blueprintFiles=new net.minecraft.nbt.ListTag();for(var name:dev.sablelife.ownership.BlueprintSpawns.files(sp))blueprintFiles.add(net.minecraft.nbt.StringTag.valueOf(name));refresh();sendAllDataToRemote();return true;}
        if(operation.equals("graph")){
            if(!(player instanceof net.minecraft.server.level.ServerPlayer viewer) || viewer.containerMenu!=this
                    || heart.getLevel().getGameTime()<nextGraphTick) return false;
            nextGraphTick=heart.getLevel().getGameTime()+10;
            if(revision!=heart.modules().revision() || connectionsRevision!=revision){
                refresh();
                super.broadcastChanges();
                return false;
            }
            var wireless=heart.wireless();
            var pages=ModuleGraphPacket.pages(containerId,revision,heart.modules().all(),connections,endpoints,
                    channel->channel>=0 && channel<wireless.size() && wireless.channel(channel).receiving());
            for(var packet:pages) net.neoforged.neoforge.network.PacketDistributor.sendToPlayer(viewer,packet);
            return true;
        }
        if(operation.equals("inspect")){
            if(!Double.isFinite(value)||value!=Math.rint(value)||value<0||value>=heart.wireless().size())return false;
            inspectedChannel=(int)value;refresh();broadcastChanges();return true;
        }
        if(operation.equals("folder")){
            if(!heart.canEdit(player) || revision!=heart.modules().revision() || !snapshotData().getUnsafe().getBoolean("Editable")){
                refresh();sendAllDataToRemote();return false;
            }
            if(!heart.modules().folderEdit(id,key,value,text))return false;
            heart.setChanged();refresh();broadcastChanges();return true;
        }
        if(operation.equals("group")){
            var target=heart.modules().find(id);if(!heart.canEdit(player)||revision!=heart.modules().revision()||target==null||!heart.modules().folders.accepts(heart.modules().all(),text)||!target.group(text))return false;
            heart.modules().changed();heart.setChanged();refresh();broadcastChanges();return true;
        }
        boolean replaceGroup = operation.equals(ModuleNetworking.Action.GROUP_MEMBERS);
        if (replaceGroup || operation.equals(ModuleNetworking.Action.GROUP_BATCH)) {
            if (!heart.canEdit(player) || revision != heart.modules().revision() || !snapshot().getBoolean("Editable")) {
                refresh(); sendAllDataToRemote(); return false;
            }
            if (!heart.modules().assignGroups(key, text, replaceGroup)) return false;
            heart.setChanged(); refresh(); broadcastChanges(); return true;
        }
        if(operation.equals("add")||operation.equals("add_preset")){
            if(!ModuleAvailability.enabled(heart,key))return false;
        }else if(!java.util.Set.of("select","remove","reorder","wireless","settings","loot","release").contains(operation)){
            var target=heart.modules().find(id);if(target!=null&&!ModuleAvailability.enabled(heart,target))return false;if(target!=null&&target.type().equals("blueprint_spawn")&&!player.canUseGameMasterBlocks())return false;
        }
        if(heart.isControlCore()&&!operation.equals("settings")){
            if(!java.util.Set.of("add","add_preset","select","wireless","sequence","frequency","preview","mark","step_parts","face_remove","edit","remove","reorder","copy","signal_rules","msg_row",ChatAuthoring.ACTION,"move_set","effects","projectile","sound_editor",BlockInteractionItemMenu.OPEN).contains(operation))return false;
            if((operation.equals("add")||operation.equals("add_preset"))&&!dev.sablelife.heart.RedstoneCorePolicy.supports(key))return false;
            var existing=heart.modules().find(id);if(!java.util.Set.of("add","add_preset","wireless","select","remove","reorder").contains(operation)&&(existing==null||!dev.sablelife.heart.RedstoneCorePolicy.supports(existing.type())))return false;
            if(operation.equals("edit")&&(key.startsWith("hurt")||existing!=null&&dev.sablelife.heart.RedstoneCorePolicy.disabledField(existing,key)||key.equals("trigger")&&(value<0||value>dev.sablelife.heart.RedstoneCorePolicy.maxTrigger(existing.type()))))return false;
        }
        if(heart.isControlCore()&&operation.equals("sound_editor")&&!dev.sablelife.heart.RedstoneCorePolicy.audioKeyAllowed(heart.modules().find(id),key))return false;
        if(heart.isControlCore()&&operation.equals("move_set")){
            if(key.equals("action_add")){
                try {var parts=text.split("\\|",3);var target=heart.modules().find(UUID.fromString(parts[1]));if(target==null||!dev.sablelife.heart.RedstoneCorePolicy.allowed(target))return false;}catch(IllegalArgumentException|IndexOutOfBoundsException e){return false;}
            }
        }
        if(operation.equals("release"))return dev.sablelife.heart.CoreRelease.release(heart,player);
        if (operation.equals(BlockInteractionItemMenu.OPEN)) {
            return revision == heart.modules().revision() && key.isEmpty() && value == 0 && text.isEmpty()
                    && BlockInteractionItemMenu.open(player, heart, heart.modules().find(id));
        }
        DashboardSelection.set(heart, player.getUUID(), id);
        if (operation.equals("select")) { refresh(); broadcastChanges(); return heart.modules().find(id) != null; }
        if (operation.equals("settings")) { heart.openSettings(player); return true; }
        if (operation.equals("wireless")) { heart.openWireless(player); return true; }
        if (operation.equals("loot")) { heart.openDeathLootMenu(player); return true; }
        if(operation.equals("signal_rules")){var module=heart.modules().find(id);if(module==null||!SignalRules.supported(module.type()))return false;SignalRuleMenu.open(player,heart,module,null);return true;}
        if(operation.equals("phase_rules")){var module=heart.modules().find(id);if(module==null||!module.type().equals("health_phase"))return false;HealthPhaseRuleMenu.open(player,heart,module,null);return true;}
        if(operation.equals("armor_rules")){var module=heart.modules().find(id);if(module==null||!module.type().equals("armor"))return false;ArmorRuleMenu.open(player,heart,module,null);return true;}
        if(operation.equals("arena_buffs")){var module=heart.modules().find(id);if(module==null||!module.type().equals("arena"))return false;ArenaBuffMenu.open(player,heart,module,null);return true;}
        if (operation.equals("sequence")) {
            var module = heart.modules().find(id); if (module == null || !module.type().equals("sequence")) return false;
            player.openMenu(new SableLifeMenuProvider((container, inventory, ignored) -> new SequenceMenu(container, inventory, heart, module),
                    net.minecraft.network.chat.Component.translatable("sequence.sablelife.title"))); return true;
        }
        if (operation.equals("effects")) {
            if(heart.isSurvivalCore()&&key.equals("effects"))return false;
            var module = heart.modules().find(id);
            if(module!=null&&VirtualModule.particleStage(key)!=null&&ModuleFields.find(module.type(),key)!=null){
                String stage=VirtualModule.particleStage(key);if(module.movementParticles(stage)==null)return false;
                player.openMenu(new SableLifeMenuProvider((container,inventory,ignored)->EffectSelectionMenu.movement(container,inventory,heart,module,stage),net.minecraft.network.chat.Component.translatable("effects.sablelife.title")));return true;
            }
            if (module == null || !module.known() || !(key.equals("particles") ? VirtualModule.supportsParticles(module.type()) : key.equals("effects") && ModuleEffects.TYPES.contains(module.type()))) return false;
            player.openMenu(new SableLifeMenuProvider((container, inventory, ignored) -> new EffectSelectionMenu(container, inventory, heart, module, key.equals("particles")),
                    net.minecraft.network.chat.Component.translatable("effects.sablelife.title"))); return true;
        }
        if (operation.equals("projectile")) {
            var module = heart.modules().find(id);
            if (module == null || !module.known() || !java.util.List.of("arrow", "gun", "mortar", "ground_strike", "homing", "item_display", "summoned_weapon", VirtualModule.SENSOR_MINE).contains(module.type())) return false;
            player.openMenu(new SableLifeMenuProvider((container, inventory, ignored) -> new ProjectileItemMenu(container, inventory, heart, module),
                    net.minecraft.network.chat.Component.translatable("projectile.sablelife.title"))); return true;
        }
        if(operation.equals("frequency")) {
            var module=heart.modules().find(id);if(module==null||!java.util.List.of("wireless_redstone","damage_accumulation","sensor","hit_counter").contains(module.type()))return false;
            player.openMenu(new SableLifeMenuProvider((container,inventory,ignored)->new ModuleFrequencyMenu(container,inventory,heart,module),net.minecraft.network.chat.Component.translatable("frequency.sablelife.title")));return true;
        }
        if (operation.equals("samples")) {
            var module = heart.modules().find(id); if (module == null || !module.type().equals("loot") || !module.known()) return false;
            if (module.importData().getBoolean("TableMode")) player.displayClientMessage(net.minecraft.network.chat.Component.translatable("message.sablelife.template_table", module.importData().getString("Loot")), false);
            player.openMenu(new SableLifeMenuProvider((container, inventory, ignored) -> new VirtualLootMenu(container, inventory, heart, module),
                    net.minecraft.network.chat.Component.translatable("menu.sablelife.loot_templates"))); return true;
        }
        if(operation.equals("sound_editor"))return dev.sablelife.sound.SoundTimelineMenu.open(player,heart,id,key,"module");
        if (operation.equals("preview") && player instanceof net.minecraft.server.level.ServerPlayer server) {
            var module = heart.modules().find(id);
            if (module == null||module.type().equals("surface_field")) return false;
            if (key.equals(VirtualModule.POWER_INPUT)) {
                return revision == heart.modules().revision() && value == 0 && text.isEmpty()
                        && AnchorPower.available(module) && AnchorPower.preview(server, heart, module, revision);
            }
            if (key.equals(ModuleRedstone.OUTPUT_FACE)) {
                return revision == heart.modules().revision() && ModuleRedstone.validIndex(module, value, false)
                        && MarkingSessions.showOutputFace(server, heart, module, (int) value);
            }
            if (TargetNavigation.worldPoint(module)) {
                if (!MarkingSessions.canPreviewNavigationPoint(heart, module)) return false;
            } else if (ModuleLinearMovement.worldDestination(module)) {
                if (!HeartModules.status(module, heart).equals("valid")) return false;
            } else if (module.type().equals("damage_accumulation")) {
                if (!module.listensToPart() || !List.of("valid", "disabled").contains(HeartModules.status(module, heart))) return false;
            } else if (module.type().equals("part_break")) {
                boolean watch = module.listensToPart() && module.watchedPart() != null;
                if (!watch && (module.invalidated() || module.anchors().isEmpty())) return false;
            } else if (module.invalidated() || !module.type().equals("bgm") && !TargetCastOrigin.targeted(module)
                    && module.arenaCenter() == null && module.anchors().isEmpty()) return false;
            return MarkingSessions.tryShowPreview(server, heart, module);
        }
        if(operation.equals("accum_reset")){var target=heart.modules().find(id);if(!heart.canAccessEditor(player)||target==null||!target.type().equals("damage_accumulation"))return false;heart.modules().damageAccumulation.reset(id);refresh();broadcastChanges();return true;}
        if(operation.equals("hurt_reset")) { if(!heart.canAccessEditor(player) || heart.modules().find(id)==null) return false; heart.modules().hurtTriggers.reset(id); refresh(); broadcastChanges(); return true; }
        if(operation.equals("arena_record")||operation.equals("arena_clear")){
            if(revision!=heart.modules().revision()||!(player instanceof net.minecraft.server.level.ServerPlayer server))return false;
            var target=heart.modules().find(id);boolean ok=operation.equals("arena_record")?dev.sablelife.ownership.ArenaRespawns.record(server,heart,target):dev.sablelife.ownership.ArenaRespawns.clear(server,heart,target);refresh();broadcastChanges();return ok;
        }
        if(operation.equals("edit")&&key.startsWith("arenaRespawn")&&(!dev.sablelife.ownership.ArenaRespawns.available()||!player.canUseGameMasterBlocks()))return false;
        if (operation.equals("edit") && (ModuleFields.arenaText(key) || key.equals("spawnArenaRole"))
                && (!player.isCreative() || !player.canUseGameMasterBlocks())) return false;
        if (!heart.canEdit(player) || revision != heart.modules().revision()) { refresh(); sendAllDataToRemote(); return false; }
        var module = heart.modules().find(id); boolean result;
        if (operation.equals(ChatAuthoring.ACTION)) {
            if (value != 0 || module == null || !snapshotData().getUnsafe().getBoolean("Editable")) return false;
            if (key.equals("pick")) {
                var target = ChatAuthoring.id(text);
                if (!module.type().equals("change_owner") || !ChatControl.visible(module, "chatBinding")
                        || ChatAuthoring.sensor(heart, target) == null) return false;
                inspectedChatSensor = target;
            } else {
                if (!ChatAuthoring.apply(heart, module, key, text)) return false;
                heart.modules().changed();
                heart.setChanged();
            }
            refresh();
            broadcastChanges();
            return true;
        }
        if (operation.equals("step_parts")) {
            if (!snapshot().getBoolean("Editable") || !StepParts.edit(heart, player, module, key, value, text)) return false;
            if (player.containerMenu == this) { refresh(); broadcastChanges(); }
            return true;
        }
        if(operation.equals("melee_protect")){
            if(module!=null&&module.type().equals("melee")&&key.equals("crushInvAdd")){
                if(!Double.isFinite(value)||value!=0||text.isEmpty()||text.length()>80)return false;
                var slots=text.split(",",-1);if(slots.length>27)return false;
                var chosen=new java.util.LinkedHashSet<Integer>();
                for(String slot:slots){if(!slot.matches("[0-9]{1,2}"))return false;int index=Integer.parseInt(slot);if(index>=36||!chosen.add(index))return false;}
                boolean changed=false;var protection=module.meleeProtection(heart);
                for(int slot:chosen){var item=player.getInventory().getItem(slot);if(!item.isEmpty()&&item.getItem() instanceof net.minecraft.world.item.BlockItem block)
                    changed|=protection.edit("crushProtectAdd",0,net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block.getBlock()).toString());}
                if(changed){heart.modules().changed();heart.setChanged();}refresh();broadcastChanges();return changed;
            }
            if(module==null||!module.type().equals("melee")||!java.util.Set.of("crushProtectAdd","crushProtectRemove","crushProtectPreset").contains(key))return false;
            boolean changed=module.meleeProtection(heart).edit(key,value,text);
            if(changed){heart.modules().changed();heart.setChanged();}refresh();broadcastChanges();return changed;
        }
        if (operation.equals("edit") && key.equals("soundLink")) {
            if (module == null || !module.usesSound() || !Double.isFinite(value) || value != Math.rint(value)
                    || value < 0 || value > heart.modules().all().size() || !text.isEmpty()) return false;
            var sensor = value == 0 ? null : heart.modules().all().get((int)value - 1);
            if (sensor != null && !SoundSensor.TYPE.equals(sensor.type())) return false;
            module.soundLink(sensor == null ? null : sensor.id());
            heart.modules().changed(); heart.setChanged(); refresh(); broadcastChanges();
            return true;
        }
        if (operation.equals("edit") && key.equals("facingSensor")) {
            if (module == null || !SightMemory.sensorSource(module.type()) || !Double.isFinite(value)
                    || value != Math.rint(value) || value < 0 || value > heart.modules().all().size() || !text.isEmpty()) return false;
            var sensor = value == 0 ? null : heart.modules().all().get((int) value - 1);
            if (sensor != null && !sensor.type().equals("sensor")) return false;
            module.facingSensor(sensor == null ? null : sensor.id());
            heart.modules().changed(); heart.setChanged(); refresh(); broadcastChanges();
            return true;
        }
        boolean adding = operation.equals("add") || operation.equals("add_preset");
        String editedType = adding ? key : module == null ? "" : module.type();
        if (editedType.equals("message_display") && !canConfigureMessages(player)) return false;
        if (editedType.equals("message_display") && !MessageLimits.of(heart).accepts(operation, key, value, text)) return false;
        if (operation.equals("edit") && key.equals("spawnActivate") && module != null && module.type().equals("blueprint_spawn")) {
            if (!dev.sablelife.ownership.BlueprintSpawns.available() || (value != 0 && value != 1)
                    || value == 1 && !dev.sablelife.ownership.BlueprintSpawns.canEnableCoreActivation(heart, module)) return false;
        }
        switch (operation) {
            case "add_preset" -> {
                if(!AuthoringLimits.presetText(text)||!ModuleAvailability.authorable(key)||key.equals("command")&&!player.canUseGameMasterBlocks())return false;
                try {
                    var tag=net.minecraft.nbt.TagParser.parseTag(text);if(!AuthoringLimits.compound(tag,AuthoringLimits.MAX_PRESET_BYTES)||!tag.getString("Type").equals(key)||tag.getInt("Version")>1)return false;
                    if(heart.isControlCore()&&tag.getInt("Trigger")>dev.sablelife.heart.RedstoneCorePolicy.maxTrigger(key))tag.putInt("Trigger",0);
                    if(!heart.modules().folders.accepts(heart.modules().all(),tag.getString("Group")))return false;
                    var added=heart.modules().addPreset(tag);result=added!=null;if(added!=null){if(heart.isSurvivalCore())dev.sablelife.heart.SurvivalLifeCorePolicy.constrain(added);if(heart.isControlCore())dev.sablelife.heart.RedstoneCorePolicy.constrainMovement(added);DashboardSelection.set(heart,player.getUUID(),added.id());}
                    if (added != null && AuthoringLimits.requiresOperator(added.type())) added.approveCommands();
                }catch(com.mojang.brigadier.exceptions.CommandSyntaxException|IllegalArgumentException e){return false;}
            }
            case "add" -> {
                if(!text.isEmpty() && (!ModuleFolders.valid(text) || !heart.modules().folders.names(heart.modules().all()).contains(text)))return false;
                if(key.equals("command")&&!player.canUseGameMasterBlocks()||!ModuleAvailability.authorable(key))return false;
                var added=heart.modules().add(key);if(added!=null)added.group(text);result=added!=null;if(added!=null){if(heart.isControlCore())dev.sablelife.heart.RedstoneCorePolicy.constrainMovement(added);DashboardSelection.set(heart,player.getUUID(),added.id());}
            }
            case "copy" -> {
                if(module==null||module.type().equals("command")&&!player.canUseGameMasterBlocks())return false;
                var added=heart.modules().copy(id);result=added!=null;if(added!=null){if(heart.isControlCore())dev.sablelife.heart.RedstoneCorePolicy.constrainMovement(added);DashboardSelection.set(heart,player.getUUID(),added.id());}
            }
            case "blueprint_spawn" -> {
                if(!(player instanceof net.minecraft.server.level.ServerPlayer sp)||module==null||!module.type().equals("blueprint_spawn"))return false;
                result=key.equals("load")?dev.sablelife.ownership.BlueprintSpawns.select(sp,heart,module,text):key.equals("clear")&&dev.sablelife.ownership.BlueprintSpawns.clear(sp,heart,module);
            }
            case "commands" -> {
                if (!player.canUseGameMasterBlocks() || module == null || !module.type().equals("command")) return false;
                try { int split=text.indexOf('|'); int index=Integer.parseInt(split<0?text:text.substring(0,split)); result=module.commands().edit(key,index,value,split<0?"":text.substring(split+1)); } catch (IllegalArgumentException e) { return false; }
                if(result){module.approveCommands();heart.modules().changed();}
            }
            case "msg_row" -> {
                if (module == null || !module.type().equals("message_display") || !module.known()
                        || !Double.isFinite(value) || value != Math.rint(value) || value < 0 || value >= MessageProgram.MAX_ROWS) return false;
                result = module.messages().edit(key, (int) value, text);
                if (result) {
                    module.approveCommands();
                    heart.modules().changed();
                }
            }
            case "move_set" -> {
                if(ModuleMoveSet.ruleLocked(module,key,heart.isControlCore()))return false;
                if (key.equals(MoveRules.INTERRUPT) && value == 1 && (heart.isControlCore() || ModuleMoveSet.ignoresTarget(module))) {
                    if (!text.matches("[0-9]{1,2}")) return false;
                    var move = module.moveSet().get(Integer.parseInt(text));
                    if (ModuleMoveSet.ruleLocked(module, move, key, heart.isControlCore())) return false;
                }
                if (key.equals("obstacle_mark") || key.equals("obstacle_preview"))
                    return moveObstacleAction(player, module, key, value, text);
                if (key.equals("damage_mark") || key.equals("damage_preview") || key.equals("ground_mark") || key.equals("ground_preview"))
                    return moveAnchorAction(player, module, key, value, text);
                if (key.equals(MoveRules.CHANNEL) && value != 0 && (value < 1 || value > heart.wireless().size()))
                    return false;
                if(key.equals("action_add")){
                    try{var target=heart.modules().find(UUID.fromString(text.split("\\|",3)[1]));if(!ModuleAvailability.enabled(heart,target)
                            || target.type().equals("message_display")&&!canConfigureMessages(player))return false;}
                    catch(IllegalArgumentException|IndexOutOfBoundsException e){return false;}
                }
                if (key.equals("action_add") && !player.canUseGameMasterBlocks()) {
                    try { var target = heart.modules().find(UUID.fromString(text.split("\\|", 3)[1])); if (target != null && target.type().equals("command")) return false; }
                    catch (IllegalArgumentException | IndexOutOfBoundsException e) { return false; }
                }
                result = module != null && module.type().equals("move_set") && (key.equals(MoveRules.ADDON_CONDITION)
                        ? editAddonCondition(module, value, text) : module.moveSet().edit(key, value, text, heart.modules(), heart.isControlCore()));
                if (result) heart.modules().changed();
            }
            case "gyro_calibrate" -> { result=ModuleGyroscope.calibrate(heart,module); if(result)heart.modules().changed(); }
            case "reorder" -> result=Double.isFinite(value)&&(value==-1||value==1)&&heart.modules().reorder(id,(int)value);
            case "remove" -> { if(module!=null&&module.type().equals("command")&&!player.canUseGameMasterBlocks())return false;result=heart.modules().remove(id, player); }
            case "mark" -> {
                if (key.equals(VirtualModule.POWER_INPUT)) {
                    if (!AnchorPower.available(module) || !text.isEmpty()
                            || module.type().equals("command") && !player.canUseGameMasterBlocks()) return false;
                    if (value == 0) return AnchorPower.start(player, heart, module, revision);
                    if (value != -1 || !module.customPower()) return false;
                    module.resetPowerInput();
                    heart.modules().changed();
                    result = true;
                    break;
                }
                if (module != null && module.type().equals(VirtualModule.STEP_ASSIST)) return false;
                if (key.equals(ModuleRedstone.OUTPUT_FACE)) {
                    return ModuleRedstone.validIndex(module, value, true)
                            && MarkingSessions.startOutputFace(player, heart, module, (int) value);
                }
                if (key.equals(MarkingSessions.NAVIGATION_POINT)) {
                    return value == 0 && text.isEmpty() && MarkingSessions.startNavigationPoint(player, heart, module);
                }
                boolean watchedPart = key.equals(ModuleNetworking.Action.WATCHED_PART);
                return (key.isEmpty() || watchedPart) && module != null && module.known()
                        && MarkingSessions.start(player, heart, module, watchedPart);
            }
            case "face_remove" -> {
                result = key.equals(ModuleRedstone.OUTPUT_FACE) && ModuleRedstone.validIndex(module, value, false)
                        && module.removeRedstoneFace((int) value);
                if (result) heart.modules().changed();
            }
            case "edit" -> { if(heart.isSurvivalCore()&&module!=null&&!dev.sablelife.heart.SurvivalLifeCorePolicy.targetModeAllowed(module,key,value))return false; if (module != null && module.type().equals("command") && !player.canUseGameMasterBlocks()) return false; if(module!=null&&ModuleSurfaceField.impactAttack(module)&&key.equals("impactArea")){if(!Double.isFinite(value)||value!=Math.rint(value)||value<0||value>heart.modules().all().size())return false;var config=value==0?null:heart.modules().all().get((int)value-1);if(config!=null&&!config.type().equals("surface_field"))return false;module.impactField(config==null?null:config.id());result=true;}else if(module!=null&&module.type().equals("summoned_weapon")&&key.equals("summonAttack")){if(!Double.isFinite(value)||value!=Math.rint(value)||value<0||value>heart.modules().all().size())return false;var source=value==0?null:heart.modules().all().get((int)value-1);if(source!=null&&!ModuleSummonedWeapon.ATTACKS.contains(source.type()))return false;module.summonAttack(source==null?null:source.id());result=true;}else if(module!=null&&module.type().equals("hit_counter")&&key.equals("hitSource")){if(!Double.isFinite(value)||value!=Math.rint(value)||value<0||value>heart.modules().all().size())return false;var source=value==0?null:heart.modules().all().get((int)value-1);if(source!=null&&!ModuleHitCounter.ATTACKS.contains(source.type()))return false;module.hitSource(source==null?null:source.id(),(int)value);result=true;}else result = module != null && module.edit(key, value, text); if (result) { if (module.type().equals("command")) module.approveCommands(); if(key.equals("trigger") || key.startsWith("hurt") || key.equals("enabled")) heart.modules().hurtTriggers.reset(id); heart.modules().changed(); } }
            default -> { return false; }
        }
        if (result) {
            if (operation.equals("edit") && key.equals("ignoreConditions") && ModuleMoveSet.ignoresConditions(module))
                heart.modules().clearMoveReactions(id);
            if (module != null && module.type().equals("message_display") && operation.equals("edit")) {
                if (key.equals("enabled") || key.equals("trigger") || key.equals("channel") || key.startsWith("hurt"))
                    heart.modules().resetMessages(id);
            }
            heart.setChanged(); refresh(); broadcastChanges();
        }
        return result;
    }

    private boolean moveObstacleAction(Player player, VirtualModule table, String key, double value, String text) {
        if (value != 0 || table == null || !table.type().equals("move_set") || !text.matches("[0-9]{1,2}")) return false;
        var move = table.moveSet().get(Integer.parseInt(text));
        if (move == null || !move.config().obstacleEnabled()) return false;
        if (key.equals("obstacle_preview")) {
            return player instanceof net.minecraft.server.level.ServerPlayer server
                    && move.config().obstacleMark() != null
                    && previewMoveCondition(server, table, move, "obstacle_tools", viewer -> {
                        var region = move.config().obstacleRegion();
                        return heart.modules().find(table.id()) == table && table.moveSet().moves().contains(move)
                                && !ModuleMoveSet.ignoresConditions(table) && region != null && region.preview(viewer, heart);
                    });
        }
        int expectedRevision = heart.modules().revision();
        return MarkingSessions.startGeometry(player, heart, 1, "dashboard.sablelife.mark_obstacle_face",
                editor -> heart.canEdit(editor) && heart.modules().revision() == expectedRevision,
                (editor, anchors) -> {
                    var mark = MoveObstacle.Mark.from(heart, anchors.getFirst());
                    if (mark == null) return false;
                    move.config().obstacleMark(mark);
                    commitConditionMark(editor, table, move, "obstacle_tools");
                    return true;
                }, editor -> reopenMoveConditions(editor, table, move, "obstacle_tools"));
    }

    private boolean moveAnchorAction(Player player, VirtualModule table, String key, double value, String text) {
        if (value != 0 || table == null || !table.type().equals("move_set") || !text.matches("[0-9]{1,2}")) return false;
        var move = table.moveSet().get(Integer.parseInt(text));
        if (move == null) return false;
        boolean damage = key.startsWith("damage_");
        var rules = move.config();
        if (damage ? !rules.watchesDamagePart() : rules.motion() < 6) return false;
        if (key.endsWith("_preview")) {
            if (!(player instanceof net.minecraft.server.level.ServerPlayer viewer)) return false;
            var mark = damage ? rules.damageMark() : rules.groundMark();
            return mark != null && previewMoveCondition(viewer, table, move, damage ? "damage_tools" : "ground_tools", editor -> {
                if (heart.modules().find(table.id()) != table || !table.moveSet().moves().contains(move)
                        || ModuleMoveSet.ignoresConditions(table) || !(damage ? rules.watchesDamagePart() : rules.motion() >= 6)
                        || !mark.equals(damage ? rules.damageMark() : rules.groundMark())) return false;
                return previewMoveAnchor(editor, mark, damage);
            });
        }
        int expectedRevision = heart.modules().revision();
        return MarkingSessions.startGeometry(player, heart, 1,
                damage ? "dashboard.sablelife.mark_move_damage" : "dashboard.sablelife.mark_move_ground",
                editor -> heart.canEdit(editor) && heart.modules().revision() == expectedRevision,
                (editor, anchors) -> {
                    if (damage) rules.damageMark(anchors.getFirst());
                    else rules.groundMark(anchors.getFirst());
                    commitConditionMark(editor, table, move, damage ? "damage_tools" : "ground_tools");
                    return true;
                }, editor -> reopenMoveConditions(editor, table, move, damage ? "damage_tools" : "ground_tools"));
    }

    private boolean editAddonCondition(VirtualModule table, double value, String text) {
        if (value != 0 && value != 1) return false;
        int separator = text.indexOf('|');
        if (separator < 1 || separator > 2 || !text.substring(0, separator).matches("[0-9]{1,2}")) return false;
        var move = table.moveSet().get(Integer.parseInt(text.substring(0, separator)));
        var id = MoveRules.parseAddonCondition(text.substring(separator + 1));
        if (move == null || id == null) return false;
        if (value == 1) {
            var definition = MoveSetConditionRegistry.find(id);
            if (definition == null || !definition.cores().contains(ModuleMoveSet.conditionCoreType(heart))) return false;
        }
        return move.config().setAddonCondition(id, value == 1);
    }

    private void commitConditionMark(Player editor, VirtualModule table, MoveSet.Move move, String row) {
        heart.modules().changed();
        heart.setChanged();
        // Geometry sessions reopen immediately only within editor range. An immediate open
        // consumes this destination, otherwise the next authorized core visit resumes here.
        rememberMoveCondition(editor, table, move, row);
    }

    private void reopenMoveConditions(Player player, VirtualModule table, MoveSet.Move move, String row) {
        DashboardSelection.set(heart, player.getUUID(), table.id());
        heart.openDashboard(player, new ConditionReturn(table.id(), move.config().id(), row));
    }

    private boolean previewMoveCondition(net.minecraft.server.level.ServerPlayer player, VirtualModule table,
                                         MoveSet.Move move, String row,
                                         java.util.function.Predicate<net.minecraft.server.level.ServerPlayer> draw) {
        if (!MarkingSessions.showGeometryPreview(player, heart, draw)) return false;
        rememberMoveCondition(player, table, move, row);
        return true;
    }

    private void rememberMoveCondition(Player player, VirtualModule table, MoveSet.Move move, String row) {
        var destination = new ConditionReturn(table.id(), move.config().id(), row);
        CoreEditorPosition.rememberPreview(heart, player.getUUID(), new CoreEditorPosition.PreviewReturn(destination, null));
    }

    private boolean previewMoveAnchor(net.minecraft.server.level.ServerPlayer player, ModuleAnchor mark, boolean wholeBody) {
        var body = mark.body(heart);
        if (body == null || body.isRemoved() || !dev.sablelife.compat.sable.SableBodyProbe.connected(heart.getLevel(), heart.getBlockPos(), mark.bodyId()))
            return false;
        var position = mark.position(body);
        var pose = body.logicalPose();
        var eye = dev.sablelife.compat.sable.SableBodyProbe.toWorld(player.level(), player.getEyePosition());
        var bounds = body.getPlot().getBoundingBox();
        if (wholeBody && bounds == null) return false;
        var min = wholeBody ? new net.minecraft.world.phys.Vec3(bounds.minX(), bounds.minY(), bounds.minZ())
                : net.minecraft.world.phys.Vec3.atLowerCornerOf(position);
        var max = wholeBody ? new net.minecraft.world.phys.Vec3(bounds.maxX() + 1., bounds.maxY() + 1., bounds.maxZ() + 1.)
                : min.add(1, 1, 1);
        var localEye = pose.transformPositionInverse(eye);
        var closest = new net.minecraft.world.phys.Vec3(Math.clamp(localEye.x, min.x, max.x),
                Math.clamp(localEye.y, min.y, max.y), Math.clamp(localEye.z, min.z, max.z));
        if (eye.distanceToSqr(pose.transformPosition(closest)) > MarkingSessions.PREVIEW_RANGE * MarkingSessions.PREVIEW_RANGE)
            return false;
        MarkOutline.send(player, MarkOutline.Kind.VOLUME, MarkOutline.MARK_COLOR, MarkOutline.box(min, max, pose::transformPosition));
        return true;
    }

    private boolean canConfigureMessages(Player player) {
        return heart.isControlCore() || heart.isSurvivalCore() || player.isCreative() && player.canUseGameMasterBlocks();
    }
    @Override public void clicked(int slot, int button, ClickType type, Player player) {}
    @Override public ItemStack quickMoveStack(Player player, int slot) { return ItemStack.EMPTY; }
}
