package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.sablelife.SableLife;
import dev.sablelife.heart.*;
import dev.sablelife.module.*;
import dev.sablelife.ownership.LoadedCoreIndex;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import io.netty.buffer.Unpooled;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.core.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import java.util.*;
import java.util.function.Consumer;

@GameTestHolder("sablelife_redstone_core_tests")
@PrefixGameTestTemplate(false)
public final class RedstoneCoreGameTests {
    @GameTest(template="combat",batch="module_order")
    public static void ModuleReorderingKeepsIdentityAndPersistsOrder(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        var first=core.modules().add("sequence");var second=core.modules().add("auto_facing");var controller=core.modules().add("sensor");
        h.assertTrue(menu.action(author,core.modules().revision(),second.id(),"reorder","",-1,""),"Reorder refused");
        h.assertTrue(core.modules().all().getFirst()==second&&core.modules().find(first.id())==first,"Reorder replaced module objects or identities");
        h.assertTrue(!menu.action(author,core.modules().revision(),second.id(),"reorder","",-1,"")&&!menu.action(author,core.modules().revision(),second.id(),"reorder","",.5,""),"Invalid or out-of-range reorder accepted");
        var restored=new HeartModules();restored.load(core.modules().save());h.assertTrue(restored.all().getFirst().id().equals(second.id())&&restored.all().get(1).id().equals(first.id())&&restored.all().get(2).id().equals(controller.id()),"Saved ordering lost");
        h.succeed();
    }
    @GameTest(template="combat",batch="module_presets")
    public static void PresetsPreserveConfigurationButNotMarksAndRespectCorePolicy(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        var source=new VirtualModule("auto_facing");source.edit("facingSpeed",250,"");source.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        var preset=ModulePreset.portable(source.save());
        h.assertTrue(menu.action(author,core.modules().revision(),new UUID(0,0),"add_preset","auto_facing",0,preset.toString()),"Valid control preset refused");
        var added=core.modules().all().getFirst();h.assertTrue(!added.id().equals(source.id())&&added.anchors().isEmpty()&&added.value("facingSpeed")==250,"Preset lost settings or retained source marks/identity");
        h.assertTrue(!menu.action(author,core.modules().revision()-1,new UUID(0,0),"add_preset","auto_facing",0,preset.toString()),"Stale preset revision accepted");
        h.assertTrue(!menu.action(author,core.modules().revision(),new UUID(0,0),"add_preset","flame",0,new VirtualModule("flame").save().toString()),"Attack bypassed redstone whitelist");
        h.assertTrue(!menu.action(author,core.modules().revision(),new UUID(0,0),"add_preset","auto_facing",0,new VirtualModule("flame").save().toString()),"Forged type bypassed whitelist");
        h.succeed();
    }
    @GameTest(template="combat",batch="redstone_restricted_catalog")
    public static void RestrictedCatalogRejectsPresentationAndLifeModules(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        for(String type:VirtualModule.AVAILABLE_TYPES){
            boolean accepted=menu.action(author,core.modules().revision(),new UUID(0,0),"add",type,0,"");
            h.assertTrue(accepted==ModuleAvailability.enabled(true,type),"Unexpected survival capability: "+type);
        }
        var module=core.modules().all().getFirst();
        for(int trigger:List.of(4,5))h.assertTrue(!menu.action(author,core.modules().revision(),module.id(),"edit","trigger",trigger,""),"Life-only trigger accepted");
        h.succeed();
    }
    @GameTest(template="combat",batch="redstone_legacy_retention")
    public static void LegacyModulesRemainStoredWithoutRunning(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        var legacy=core.modules().add("melee");legacy.edit("name",0,"Legacy melee");legacy.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        var before=legacy.text("name");RedstoneCorePolicy.sanitize(core);
        h.assertTrue(core.modules().find(legacy.id())==legacy&&!legacy.enabled()&&legacy.text("name").equals(before),"Legacy configuration lost");
        legacy.edit("enabled",1,"");core.modules().tick(core);
        h.assertTrue(!HeartModules.triggered(legacy,core)&&core.modules().events().emittedSounds()==0,"Legacy module bypassed runtime restriction");
        h.assertTrue(!menu.action(author,core.modules().revision(),legacy.id(),"copy","",0,""),"Forbidden legacy module copied");
        h.assertTrue(menu.action(author,core.modules().revision(),legacy.id(),"remove","",0,""),"Legacy module could not be removed");h.succeed();
    }
    @GameTest(template="combat",batch="redstone_move_import")
    public static void importedLifeRulesDoNotBlockRedstoneMoves(GameTestHelper h) {
        var core = fixture(h,false);
        var player = player(h,core);
        var source = new HeartBlockEntity(core.getBlockPos(), SableLife.HEART.get().defaultBlockState());
        source.setLevel(h.getLevel());
        var relay = source.modules().add("wireless_redstone");
        var table = source.modules().add("move_set");
        var set = table.moveSet();
        h.assertTrue(set.edit("add",0,"",source.modules()) && set.edit("action_add",0,"0|"+relay.id(),source.modules()), "Source setup");
        var rules = set.get(0).config();
        rules.edit("dispatchDamage",1,"");
        rules.edit("dispatchDamageScope",1,"");
        rules.edit("phaseLower",80,"");
        rules.edit("dispatchStageLimit",1,"");
        rules.edit("target",1,"");
        h.assertTrue(core.pasteConfiguration(player, source.copyConfiguration()), "Life to redstone import failed");
        var output = core.modules().all().getFirst();
        output.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.UP)));
        var imported = core.modules().all().getLast();
        var menu = new HeartDashboardMenu(1,player.getInventory(),core);
        var move = imported.moveSet().get(0);
        h.assertTrue(move.config().damageEnabled() && move.config().value("dispatchStageLimit")==1
                && move.config().value("phaseLower")==80, "Import discarded original settings");
        for (String key : List.of("phaseUpper","phaseLower","dispatchStageLimit","dispatchDamage","dispatchDamageScope","damage_clear"))
            h.assertTrue(!menu.action(player,core.modules().revision(),imported.id(),"move_set",key,0,"0"),"Life-only edit "+key);
        h.assertTrue(menu.action(player,core.modules().revision(),imported.id(),"move_set","dispatchFar",6,"0"), "Stale damage locked Auto targeting");
        var runtime = new ModuleMoveSet();
        runtime.tick(core);
        h.assertTrue(!runtime.powered(output.id()),"Auto found a target with only life conditions");
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true); cow.setNoGravity(true);
        cow.setPos(ModuleArena.corePosition(core).add(0,0,3));
        h.getLevel().addFreshEntity(cow);
        runtime.tick(core);
        h.assertTrue(runtime.powered(output.id()),"Imported damage blocked target selection: "+runtime.snapshot(imported,core));
        var row = runtime.snapshot(imported,core).getList("Rows",10).getCompound(0);
        h.assertTrue(!row.contains("DamageProgress") && row.getString("Status").equals("ready"),"Life-only diagnostics blocked move");
        h.assertTrue(menu.action(player,core.modules().revision(),imported.id(),"move_set","dispatchTargetGate",3,"0"),"Absence edit refused");
        runtime = new ModuleMoveSet();
        runtime.tick(core);
        h.assertTrue(!runtime.powered(output.id()), "No-target move ran with cow present");
        cow.discard();
        runtime.tick(core);
        h.assertTrue(runtime.powered(output.id()), "No-target move failed after cow left");
        for (int mode : List.of(2,1,0)) {
            h.assertTrue(menu.action(player,core.modules().revision(),imported.id(),"edit","ignoreConditions",mode,""), "Mode rejected "+mode);
            h.assertTrue(ModuleMoveSet.ruleLocked(imported,"dispatchNear",true)==(mode!=0)
                    && ModuleMoveSet.ruleLocked(imported,"dispatchDamage",true)
                    && ModuleMoveSet.ruleLocked(imported,"dispatchStageLimit",true), "Mode permissions "+mode);
        }
        h.assertTrue(menu.action(player,core.modules().revision(),imported.id(),"move_set","selection_mode",1,"0")
                && menu.action(player,core.modules().revision(),imported.id(),"move_set","dispatchTargetGate",2,"0"),
                "Cannot configure target-free priority move");
        h.assertTrue(ModuleMoveSet.ruleLocked(imported,move,"dispatchInterrupt",true)
                && !menu.action(player,core.modules().revision(),imported.id(),"move_set","dispatchInterrupt",1,"0"),
                "Imported damage or phase limit enabled an unconditional interrupt");
        h.assertTrue(menu.action(player,core.modules().revision(),imported.id(),"move_set","dispatchTargetGate",1,"0")
                && menu.action(player,core.modules().revision(),imported.id(),"move_set","dispatchInterrupt",1,"0"),
                "Explicit target condition could not interrupt");
        h.assertTrue(!menu.action(player,core.modules().revision(),imported.id(),"edit","ignoreConditions",3,""),
                "Invalid condition mode accepted");
        for (int mode : List.of(0,2,1,0)) {
            if (imported.value("ignoreConditions") != mode)
                h.assertTrue(menu.action(player,core.modules().revision(),imported.id(),"edit","ignoreConditions",mode,""), "Mode switch");
            var selection = new ModuleMoveSet();
            selection.tick(core);
            h.assertTrue(selection.powered(output.id()) == (mode!=0), "Wrong target requirement in mode "+mode);
            h.assertTrue(ModuleMoveSet.ruleLocked(imported,move,"dispatchInterrupt",true) == (mode!=0),
                    "Hidden conditions allowed interrupt in mode "+mode);
        }
        var saved = core.saveWithoutMetadata(h.getLevel().registryAccess());
        var restored = new HeartBlockEntity(core.getBlockPos(),core.getBlockState());
        restored.loadWithComponents(saved,h.getLevel().registryAccess());
        h.assertTrue(restored.modules().all().getLast().value("ignoreConditions")==0,"Explicit Check all was migrated");
        saved.remove("RedstoneMoveConditions");
        restored.loadWithComponents(saved,h.getLevel().registryAccess());
        h.assertTrue(restored.modules().all().getLast().value("ignoreConditions")==2,"Legacy target-free selection lost");
        h.succeed();
    }

    @GameTest(template="combat",batch="redstone_move_set")
    public static void MoveSetSupportsTargetFreeSelection(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        var relay=core.modules().add("wireless_redstone");
        relay.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.UP)));
        relay.edit("redstonePower",11,"");
        h.assertTrue(menu.action(author,core.modules().revision(),relay.id(),"add","move_set",0,""),"Move set missing from catalog");
        var table=core.modules().all().getLast();
        h.assertTrue(menu.action(author,core.modules().revision(),table.id(),"move_set","add",0,""),"Move editor rejected");
        h.assertTrue(menu.action(author,core.modules().revision(),table.id(),"move_set","action_add",0,"0|"+relay.id()),"Relay could not be scheduled");
        table.moveSet().get(0).config().edit("phaseUpper",1,"");
        h.assertTrue(menu.action(author,core.modules().revision(),table.id(),"edit","ignoreConditions",2,""),"Target-free mode rejected");
        h.assertTrue(!menu.action(author,core.modules().revision(),table.id(),"move_set","dispatchNear",5,"0"),"Target condition was editable");
        h.assertTrue(menu.action(author,core.modules().revision(),table.id(),"move_set","dispatchCooldown",40,"0"),"Timing was locked");
        RedstoneCorePolicy.sanitize(core);
        core.modules().tick(core);
        var anchor=relay.anchors().getFirst();var output=anchor.position(anchor.body(core)).above();
        h.assertTrue(ModuleSignals.signal(h.getLevel(),output,Direction.UP)==11&&core.health().state()==HeartState.DORMANT,"Move did not drive relay without life or a target");
        core.wireless().master(false);
        core.modules().tick(core);
        h.assertTrue(ModuleSignals.signal(h.getLevel(),output,Direction.UP)==0,"Master off retained scheduled output");
        h.succeed();
    }
    @GameTest(template="combat",batch="redstone_signal_logic")
    public static void SurvivalSignalLogicRunsAndClearsWithMaster(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        int input=core.wireless().add();int output=core.wireless().add();
        for(int channel:List.of(input,output)){core.wireless().channel(channel).set(0,1);core.wireless().channel(channel).set(6,3);}
        h.assertTrue(menu.action(author,core.modules().revision(),new UUID(0,0),"add","signal_logic",0,""),"Signal logic add rejected");
        var logic=core.modules().all().getFirst();logic.edit("logicChannel",output+1,"");logic.edit("logicPower",9,"");
        h.assertTrue(menu.action(author,core.modules().revision(),logic.id(),"signal_rules","",0,""),"Signal rule editor rejected");
        var editor=new SignalRuleMenu(1,author.getInventory(),core,logic,null);
        h.assertTrue(editor.action(author,core.modules().revision(),new UUID(0,0),"add",0),"Survival signal rule add rejected");
        for(var row:logic.signalRules().rows())row.edit("signalInput",input+1);
        core.wireless().programOutputs("test",Map.of(input,15));core.modules().tick(core);
        h.assertTrue(core.wireless().output(output)==9&&core.health().state()==HeartState.DORMANT,"Signal logic required life activation");
        h.runAfterDelay(2,()->core.wireless().programOutputs("test",Map.of()));
        h.runAfterDelay(3,()->{core.modules().tick(core);h.assertTrue(core.wireless().output(output)==0,"Logic retained output after input ended");core.wireless().programOutputs("test",Map.of(input,15));});
        h.runAfterDelay(4,()->{core.modules().tick(core);h.assertTrue(core.wireless().output(output)==9,"Logic did not rearm");core.wireless().master(false);});
        h.runAfterDelay(6,()->{core.modules().tick(core);h.assertTrue(core.wireless().output(output)==0,"Master off retained logic output");h.succeed();});
    }
    @GameTest(template="combat",batch="redstone_sensorandalignmentpublishsignalswithoutlife")
    public static void SensorAndAlignmentPublishSignalsWithoutLife(GameTestHelper h){
        var core=fixture(h,false);var sensor=core.modules().add("sensor");var nav=core.modules().add("navigation");
        sensor.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.NORTH)));nav.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));sensor.edit("target",1,"");nav.edit("target",1,"");sensor.edit("lineOfSight",1,"");nav.edit("lineOfSight",1,"");
        var center=SableBodyProbe.toWorld(h.getLevel(),core.getBlockPos().getCenter());var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(center.add(-4,0,-6));h.getLevel().addFreshEntity(cow);
        core.modules().tick(core);var a=sensor.anchors().getFirst();h.assertTrue(h.getLevel().getBestNeighborSignal(a.position(a.body(core)))==15,"Dormant sensor output missing");
        h.assertTrue(core.modules().events().navigation().left(nav.id())>0,"Dormant target alignment output missing");
        core.wireless().master(false);core.modules().tick(core);h.assertTrue(h.getLevel().getBestNeighborSignal(a.position(a.body(core)))==0,"Master off retained sensing output");cow.discard();h.succeed();
    }
    @GameTest(template="combat",timeoutTicks=30,batch="redstone_redstonecorefacestargetwithoutlifeactivation")
    public static void RedstoneCoreFacesTargetWithoutLifeActivation(GameTestHelper h){
        var core=fixture(h,false);var facing=core.modules().add("auto_facing");facing.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));facing.edit("target",1,"");facing.edit("facingSpeed",720,"");
        var center=SableBodyProbe.toWorld(h.getLevel(),core.getBlockPos().getCenter());var cow=net.minecraft.world.entity.EntityType.COW.create(h.getLevel());cow.setNoAi(true);cow.setNoGravity(true);cow.setPos(center.add(6,0,0));h.getLevel().addFreshEntity(cow);
        h.runAfterDelay(15,()->{var a=facing.anchors().getFirst();var front=dev.sablelife.attack.ContactBox.rotate(new org.joml.Quaterniond(a.body(core).logicalPose().orientation()),new net.minecraft.world.phys.Vec3(0,0,-1));var pivot=SableBodyProbe.toWorld(h.getLevel(),core.getBlockPos().getCenter());var delta=cow.getBoundingBox().getCenter().subtract(pivot);delta=new net.minecraft.world.phys.Vec3(delta.x,0,delta.z).normalize();h.assertTrue(front.dot(delta)>.98&&core.health().state()==HeartState.DORMANT,"Control facing failed or activated life");cow.discard();h.succeed();});
    }
    @GameTest(template="combat",batch="redstone_specifiedrecipeproducesoneredstonecore")
    public static void SpecifiedRecipeProducesOneRedstoneCore(GameTestHelper h){
        var recipe=(net.minecraft.world.item.crafting.CraftingRecipe)h.getLevel().getRecipeManager().byKey(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sablelife","redstone_core")).orElseThrow().value();
        var items=List.of(net.minecraft.world.item.Items.REDSTONE_BLOCK,net.minecraft.world.item.Items.REDSTONE_TORCH,net.minecraft.world.item.Items.REDSTONE_BLOCK,net.minecraft.world.item.Items.REPEATER,net.minecraft.world.item.Items.AMETHYST_SHARD,net.minecraft.world.item.Items.COMPARATOR,net.minecraft.world.item.Items.REDSTONE_BLOCK,net.minecraft.world.item.Items.LEVER,net.minecraft.world.item.Items.REDSTONE_BLOCK);
        var input=net.minecraft.world.item.crafting.CraftingInput.of(3,3,items.stream().map(net.minecraft.world.item.ItemStack::new).toList());
        var result=recipe.assemble(input,h.getLevel().registryAccess());h.assertTrue(recipe.matches(input,h.getLevel())&&result.is(SableLife.REDSTONE_CORE_ITEM.get())&&result.getCount()==1,"Specified recipe mismatch");h.succeed();
    }
    static HeartBlockEntity fixture(GameTestHelper h,boolean duplicate){
        var level=h.getLevel();var pos=h.absolutePos(new BlockPos(3,6,3));level.setBlockAndUpdate(pos,SableLife.REDSTONE_CORE.get().defaultBlockState());level.setBlockAndUpdate(pos.east(),duplicate?SableLife.HEART.get().defaultBlockState():Blocks.IRON_BLOCK.defaultBlockState());
        var body=SubLevelAssemblyHelper.assembleBlocks(level,pos,List.of(pos,pos.east()),new BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY(),pos.getZ()));return (HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
    }
    private static net.neoforged.neoforge.common.util.FakePlayer player(GameTestHelper h,HeartBlockEntity core){var p=net.neoforged.neoforge.common.util.FakePlayerFactory.get(h.getLevel(),new com.mojang.authlib.GameProfile(UUID.randomUUID(),"RedstoneAuthor"));p.setGameMode(GameType.SURVIVAL);var w=SableBodyProbe.toWorld(h.getLevel(),core.getBlockPos().getCenter());p.setPos(w.x,w.y,w.z);return p;}
    @GameTest(template="combat", batch="redstone_priority_targets")
    public static void PriorityTargetsUseControlSettingsAndExistingPermissions(GameTestHelper h) {
        var core = fixture(h, false);
        withConnectedSurvivalEditor(h, core, "RedstonePriority", author -> {
            var module = new UUID(0, 0);
            var zombie = net.minecraft.world.entity.EntityType.ZOMBIE;
            core.openDashboard(author);
            h.assertTrue(author.containerMenu instanceof HeartDashboardMenu dashboard
                    && dashboard.action(author, 0, module, "settings", "", 0, "")
                    && author.containerMenu instanceof HeartSettingsMenu, "Dashboard did not open core settings");
            var menu = (HeartSettingsMenu) author.containerMenu;
            h.assertTrue(menu.stillValid(author) && menu.snapshot().getBoolean("TargetRelations")
                    && menu.snapshot().getBoolean("LiveControls")
                    && !core.relations().hasPriorityMobs(), "Survival editor did not see the empty priority list");

            var action = new ModuleNetworking.Action(menu.containerId, 0, module, "core", "relation:prioritizeMob", 0, "minecraft:zombie");
            var buffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                ModuleNetworking.Action.CODEC.encode(buffer, action);
                var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
                h.assertTrue(decoded.equals(action) && menu.action(author, decoded.key(), decoded.value(), decoded.text()),
                        "Settings priority action was lost or refused");
                h.assertTrue(menu.action(author, decoded.key(), decoded.value(), decoded.text()), "Duplicate add was rejected");
            } finally {
                buffer.release();
            }
            var entries = menu.snapshot().getCompound("Relations").getList("PriorityMobs", 8);
            h.assertTrue(entries.size() == 1 && entries.getString(0).equals("minecraft:zombie")
                    && core.relations().prioritizesMob(zombie), "List update did not sync or duplicated the entry");
            h.assertTrue(!menu.action(author, "relation:create", 0, "Unrelated Faction"),
                    "Control settings accepted world faction management");
            h.assertTrue(menu.action(author, "relation:prioritizeMob", 0, "minecraft:*")
                    && core.relations().prioritizesMob(net.minecraft.world.entity.EntityType.SKELETON), "Namespace was not added");
            var saved = new CoreRelations();
            saved.load(core.relations().save());
            h.assertTrue(saved.prioritizesMob(zombie) && saved.prioritizesMob(net.minecraft.world.entity.EntityType.SKELETON),
                    "Priority entries failed the existing relations save round trip");

            var near = author.position();
            author.setPos(near.x + 32, near.y, near.z);
            h.assertTrue(!menu.stillValid(author)
                    && !menu.action(author, "relation:removePriorityMob", 0, "minecraft:zombie")
                    && core.relations().prioritizesMob(zombie), "Out-of-range editor changed the list");
            author.setPos(near.x, near.y, near.z);
            var spectator = TestActors.creative(h.getLevel());
            spectator.setGameMode(GameType.SPECTATOR);
            spectator.setPos(near.x, near.y, near.z);
            h.assertTrue(!menu.stillValid(spectator)
                    && !menu.action(spectator, "relation:removePriorityMob", 0, "minecraft:*"),
                    "Spectator could edit the priority list");
            var remove = new ModuleNetworking.Action(menu.containerId, 0, module, "core", "relation:removePriorityMob", 0, "minecraft:*");
            var removeBuffer = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(), h.getLevel().registryAccess());
            try {
                ModuleNetworking.Action.CODEC.encode(removeBuffer, remove);
                var decoded = ModuleNetworking.Action.CODEC.decode(removeBuffer);
                h.assertTrue(decoded.equals(remove) && menu.action(author, decoded.key(), decoded.value(), decoded.text()),
                        "Settings priority removal was lost or refused");
            } finally {
                removeBuffer.release();
            }
            h.assertTrue(menu.action(author, "relation:removePriorityMob", 0, "minecraft:zombie")
                    && !core.relations().hasPriorityMobs()
                    && menu.snapshot().getCompound("Relations").getList("PriorityMobs", 8).isEmpty(),
                    "Authorized removal did not sync the empty list");
            author.closeContainer();
            h.succeed();
        });
    }

    @GameTest(template="combat", batch="redstone_owner_settings")
    public static void SurvivalOwnerSettingsValidateSyncAndPersist(GameTestHelper h) {
        var core = fixture(h, false);
        var level = h.getLevel();
        var noModule = new UUID(0, 0);
        withConnectedSurvivalEditor(h, core, "RedstoneOwner", author -> {
            var near = author.position();
            core.openDashboard(author);
            h.assertTrue(author.containerMenu instanceof HeartDashboardMenu, "Survival dashboard did not open");
            var dashboard = (HeartDashboardMenu) author.containerMenu;
            h.assertTrue(core.modules().all().isEmpty() && core.canEdit(author)
                    && dashboard.action(author, 0, noModule, "settings", "", 0, ""),
                    "Control settings required a selected module or Creative");
            h.assertTrue(author.containerMenu instanceof HeartSettingsMenu, "Dashboard did not open the settings menu");
            var settings = (HeartSettingsMenu) author.containerMenu;
            var initial = settings.snapshot();
            h.assertTrue(initial.getBoolean("ControlCore") && initial.getBoolean("LiveControls")
                    && initial.contains("InitialPage", Tag.TAG_INT) && initial.getInt("InitialPage") == 0
                    && initial.contains("ownerName", Tag.TAG_STRING) && initial.getString("ownerName").isEmpty(),
                    "Owner settings snapshot lacked the control layout or editable empty Owner");

            var owner = "rEdStOnEoWnEr";
            var request = new ModuleNetworking.Action(settings.containerId, 0, noModule, "core", "ownerName", 0, "  " + owner + "  ");
            var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), level.registryAccess());
            try {
                ModuleNetworking.Action.CODEC.encode(buffer, request);
                var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
                h.assertTrue(decoded.equals(request) && settings.action(author, decoded.key(), decoded.value(), decoded.text())
                        && settings.action(author, decoded.key(), decoded.value(), decoded.text()),
                        "Encoded Owner update or its repeated request was refused");
            } finally {
                buffer.release();
            }
            h.assertTrue(settings.snapshot().getString("ownerName").equals(owner) && core.relations().isOwner(author),
                    "Owner did not sync after trimming or match the player name case-insensitively");

            h.assertTrue(!settings.action(author, "ownerName", 0, "x".repeat(17))
                    && !settings.action(author, "ownerName", 0, "Bad Name")
                    && !settings.action(author, "ownerName", 0, "Owñer")
                    && !settings.action(author, "name", 0, "Forged")
                    && !settings.action(author, "health", 200, "")
                    && !settings.action(author, "relation:create", 0, "Unrelated Faction")
                    && !settings.clickMenuButton(author, 1),
                    "Control settings accepted an invalid Owner or another life-core action");

            author.setPos(near.add(32, 0, 0));
            h.assertTrue(!settings.stillValid(author) && !settings.action(author, "ownerName", 0, "FarAway")
                    && !dashboard.action(author, 0, noModule, "settings", "", 0, ""),
                    "An out-of-range editor could open or change Owner settings");
            author.setPos(near);
            author.setGameMode(GameType.SPECTATOR);
            h.assertTrue(!settings.stillValid(author) && !settings.action(author, "ownerName", 0, "Spectator")
                    && !dashboard.action(author, 0, noModule, "settings", "", 0, ""),
                    "A spectator could open or change Owner settings");
            author.setGameMode(GameType.SURVIVAL);
            h.assertTrue(settings.snapshot().getString("ownerName").equals(owner)
                    && core.relations().ownerName().equals(owner) && !core.relations().hasPriorityMobs(),
                    "A rejected request changed the stored settings");

            var saved = core.saveWithoutMetadata(level.registryAccess());
            var restored = new HeartBlockEntity(core.getBlockPos(), SableLife.REDSTONE_CORE.get().defaultBlockState());
            restored.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(restored.relations().ownerName().equals(owner) && restored.relations().isOwner(author),
                    "Saved Redstone Core lost the Owner");
            saved.getCompound("Relations").remove("OwnerName");
            restored.loadWithComponents(saved, level.registryAccess());
            h.assertTrue(restored.relations().ownerName().isEmpty(), "Old core data did not default to an empty Owner");

            var sensor = core.modules().add("sensor");
            sensor.anchors(List.of(ModuleAnchor.create(core, core.getBlockPos().east(), Direction.NORTH)));
            sensor.edit("target", 4, "");
            sensor.edit("lineOfSight", 1, "");
            var target = core.modules().events().sensorAim(core, sensor.id());
            h.assertTrue(target != null && target.id().equals(author.getUUID()), "Target Sensor did not select the saved Owner");
            h.assertTrue(settings.action(author, "ownerName", 0, "  ") && !core.relations().isOwner(author)
                    && settings.snapshot().getString("ownerName").isEmpty(), "Blank Owner did not clear the setting");
            h.assertTrue(settings.clickMenuButton(author, 0) && author.containerMenu instanceof HeartDashboardMenu,
                    "Owner settings did not return to the dashboard");
        });
        h.succeed();
    }

    @GameTest(template="combat", batch="redstone_target_relations")
    public static void TargetRelationsRemainLocalAndFilterTargets(GameTestHelper h) {
        var level = h.getLevel();
        var control = fixture(h, false);
        LoadedCoreIndex.observe(control);
        withConnectedSurvivalEditor(h, control, "ControlEditor", author -> {
            var registry = FactionRegistry.get(author.server);
            var manager = TestActors.creative(level);
            var privateManager = TestActors.creative(level);
            var suffix = UUID.randomUUID().toString().substring(0, 8);
            var publicFaction = registry.create(manager, "Public " + suffix);
            var privateFaction = registry.create(privateManager, "Private " + suffix);
            var ownedFaction = registry.create(author, "Owned " + suffix);
            var zombie = h.spawn(EntityType.ZOMBIE, new BlockPos(3, 6, 7));
            try {
                h.assertTrue(publicFaction != null && privateFaction != null && ownedFaction != null
                        && registry.privacy(privateManager, privateFaction) && registry.privacy(author, ownedFaction)
                        && !author.hasPermissions(2),
                        "Expected public, private and player-owned faction fixtures for a non-OP");
                var life = ordinaryLifeCore(h, manager, publicFaction);
                var ordinaryRelations = life.relations().save();
                control.openDashboard(author);
                h.assertTrue(author.containerMenu instanceof HeartDashboardMenu dashboard
                        && dashboard.action(author, 0, new UUID(0, 0), "settings", "", 0, "")
                        && author.containerMenu instanceof HeartSettingsMenu, "Could not open Control settings through the dashboard");
                var settings = (HeartSettingsMenu) author.containerMenu;
                var initial = settings.snapshot();
                h.assertTrue(initial.getBoolean("ControlCore") && initial.getBoolean("TargetRelations")
                        && initial.contains("Relations", Tag.TAG_COMPOUND)
                        && showsFaction(initial, publicFaction) && showsFaction(initial, ownedFaction)
                        && !showsFaction(initial, privateFaction), "Settings exposed an unavailable private faction or hid a valid choice");

                control.relations().faction(privateFaction);
                h.assertTrue(!settings.action(author, "relation:join", 0, privateFaction.toString())
                        && showsFaction(settings.snapshot(), privateFaction),
                        "An existing private selection should be visible without granting assignment");
                h.assertTrue(settings.action(author, "relation:leave", 0, "")
                        && !showsFaction(settings.snapshot(), privateFaction),
                        "Clearing the private selection did not remove it from the available rows");

                var registryBefore = registry.save(new CompoundTag(), level.registryAccess());
                var pending = new BlueprintFaction(UUID.randomUUID(), UUID.randomUUID(), "Foreign",
                        true, false, false, false, List.of());
                control.relations().blueprintFaction(pending);
                h.assertTrue(!settings.action(author, "relation:bp_bind:1", 0, publicFaction.toString())
                        && registry.resolveBlueprintFaction(author, pending) == null
                        && pending.equals(control.relations().blueprintFaction()),
                        "Control settings accepted a blueprint mapping action");
                h.assertTrue(sendSettingsAction(h, settings, author, "relation:join", ownedFaction.toString())
                        && ownedFaction.equals(control.relations().faction())
                        && pending.equals(control.relations().blueprintFaction())
                        && registry.resolveBlueprintFaction(author, pending) == null,
                        "An authorized private binding lost the source or changed the remembered mapping");
                h.assertTrue(settings.action(author, "relation:leave", 0, "")
                        && control.relations().faction() == null && control.relations().blueprintFaction() == null,
                        "Clearing a local faction did not discard the pending blueprint descriptor");
                h.assertTrue(!settings.action(author, "relation:join", 0, UUID.randomUUID().toString())
                        && !settings.action(author, "relation:join", 0, FactionRegistry.WILDS.toString())
                        && !settings.action(author, "relation:join", 0, "forged")
                        && !settings.action(author, "relation:joinPlayer", 0, publicFaction.toString())
                        && !settings.action(author, "relation:create", 0, "Forged " + suffix)
                        && !settings.action(author, "relation:privacy", 0, ownedFaction.toString())
                        && !settings.action(author, "relation:friendlyFire", 0, ownedFaction.toString())
                        && !settings.action(author, "relation:delete", 0, ownedFaction.toString())
                        && control.relations().faction() == null, "Control settings accepted a forged choice or a world faction mutation");

                var candidates = author.getBoundingBox().minmax(zombie.getBoundingBox()).inflate(1);
                var nearby = ModuleTargets.query(level, control.creatureId(), candidates, mob -> mob == author || mob == zombie);
                h.assertTrue(nearby.contains(author) && nearby.contains(zombie), "Acquisition witnesses were outside the scan");
                h.assertTrue(!settings.action(author, "relation:excludeName", 0, "Bad Name")
                        && !settings.action(author, "relation:excludeMob", 0, "minecraft:player"),
                        "Control accepted malformed whitelist entries");
                h.assertTrue(sendSettingsAction(h, settings, author, "relation:excludeName", "  cOnTrOlEdItOr  ")
                        && sendSettingsAction(h, settings, author, "relation:excludeMob", "minecraft:zombie")
                        && ModuleTargets.query(level, control.creatureId(), candidates, mob -> mob == author || mob == zombie).isEmpty(),
                        "Local whitelist did not filter the registered player and native zombie");
                h.assertTrue(ModuleTargets.resolve(level, life.creatureId(), control.creatureId()) != null,
                        "The unbound Control Core could not acquire the ordinary Life Core");
                h.assertTrue(sendSettingsAction(h, settings, author, "relation:join", publicFaction.toString())
                        && publicFaction.equals(control.relations().faction())
                        && !registry.detail(author, publicFaction).getBoolean("Member")
                        && ModuleTargets.resolve(level, life.creatureId(), control.creatureId()) == null,
                        "Assigning the Control Core did not filter its ally, or changed player membership");

                var save = control.saveWithoutMetadata(level.registryAccess());
                var restored = new HeartBlockEntity(control.getBlockPos(), SableLife.REDSTONE_CORE.get().defaultBlockState());
                restored.loadWithComponents(save, level.registryAccess());
                h.assertTrue(restored.relations().save().equals(control.relations().save())
                        && settings.snapshot().getCompound("Relations").equals(control.relations().save()),
                        "Faction or whitelist settings did not survive native save or synchronize");
                h.assertTrue(settings.action(author, "relation:removeName", 0, "CONTROLEDITOR")
                        && settings.action(author, "relation:removeMob", 0, "minecraft:zombie")
                        && settings.action(author, "relation:leave", 0, "")
                        && ModuleTargets.query(level, control.creatureId(), candidates, mob -> mob == author || mob == zombie).size() == 2
                        && ModuleTargets.resolve(level, life.creatureId(), control.creatureId()) != null,
                        "Removing exclusions and the local faction did not restore target acquisition");
                h.assertTrue(ordinaryRelations.equals(life.relations().save())
                        && registryBefore.equals(registry.save(new CompoundTag(), level.registryAccess())),
                        "Local Control edits changed the ordinary Life Core or the world faction registry");
            } finally {
                zombie.discard();
                if (publicFaction != null) registry.delete(manager, publicFaction);
                if (privateFaction != null) registry.delete(privateManager, privateFaction);
                if (ownedFaction != null) registry.delete(author, ownedFaction);
            }
        });
        h.succeed();
    }

    private static boolean showsFaction(CompoundTag settings, UUID id) {
        return settings.getList("Factions", Tag.TAG_COMPOUND).stream()
                .map(CompoundTag.class::cast).anyMatch(row -> row.hasUUID("Id") && id.equals(row.getUUID("Id")));
    }

    private static boolean sendSettingsAction(GameTestHelper h, HeartSettingsMenu menu, ServerPlayer editor,
                                              String key, String value) {
        var action = new ModuleNetworking.Action(menu.containerId, 0, new UUID(0, 0), "core", key, 0, value);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            return decoded.equals(action) && menu.action(editor, decoded.key(), decoded.value(), decoded.text());
        } finally {
            buffer.release();
        }
    }

    private static HeartBlockEntity ordinaryLifeCore(GameTestHelper h, ServerPlayer creator, UUID faction) {
        var level = h.getLevel();
        var pos = h.absolutePos(new BlockPos(7, 6, 3));
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()),
                new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX()+1, pos.getY(), pos.getZ()));
        var life = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        life.relations().faction(faction);
        life.tryActivate(creator);
        h.assertTrue(life.health().state() == HeartState.ALIVE, "Ordinary Life Core fixture did not activate");
        LoadedCoreIndex.observe(life);
        return life;
    }

    private static void withConnectedSurvivalEditor(GameTestHelper h, HeartBlockEntity core, String name,
                                                      Consumer<ServerPlayer> action) {
        var level = h.getLevel();
        var server = level.getServer();
        var players = server.getPlayerList();
        var profile = new GameProfile(UUID.randomUUID(), name);
        var author = new ServerPlayer(server, level, profile, ClientInformation.createDefault()) {
            @Override protected int getPermissionLevel() { return 0; }
        };
        var connection = new Connection(PacketFlow.SERVERBOUND);
        var channel = new EmbeddedChannel(connection);
        NetworkRegistry.configureMockConnection(connection);
        try {
            players.placeNewPlayer(connection, author, CommonListenerCookie.createInitial(profile, false));
            author.setGameMode(GameType.SURVIVAL);
            author.setPos(SableBodyProbe.toWorld(level, core.getBlockPos().getCenter()).add(0, 0, -3));
            action.accept(author);
        } finally {
            if (players.getPlayer(profile.getId()) == author) players.remove(author);
            channel.finishAndReleaseAll();
        }
    }

    @GameTest(template="combat",batch="redstone_survivaleditsandsignalsrunwithoutactivatinglife")
    public static void SurvivalEditsAndSignalsRunWithoutActivatingLife(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);h.assertTrue(core.isControlCore()&&core.canEdit(author)&&core.operational()&&core.health().state()==HeartState.DORMANT,"Controller required creative or life activation: edit="+core.canEdit(author)+", ready="+core.operational()+", graph="+SableBodyProbe.inspect(h.getLevel(),core.getBlockPos()));
        var menu=new HeartDashboardMenu(1,author.getInventory(),core);h.assertTrue(menu.stillValid(author),"Survival dashboard inaccessible");
        h.assertTrue(menu.action(author,core.modules().revision(),new UUID(0,0),"add","wireless_redstone",0,""),"Survival module add failed");var module=core.modules().all().getFirst();module.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.UP)));module.edit("redstonePower",11,"");module.edit("trigger",0,"");
        h.assertTrue(HeartModules.triggered(module,core),"Controller trigger not powered: "+HeartModules.status(module,core));core.modules().tick(core);var anchor=module.anchors().getFirst();var pos=anchor.position(anchor.body(core));h.assertTrue(ModuleSignals.signal(h.getLevel(),pos.above(),Direction.UP)==11,"Marked output did not work without life, actual="+ModuleSignals.signal(h.getLevel(),pos.above(),Direction.UP)+", ready="+core.operational());
        h.assertTrue(module.value("redstoneFaces")==1,"Survival relay did not default to selected surface");
        h.assertTrue(menu.action(author,core.modules().revision(),module.id(),"edit","redstoneRampRange",0,"12|2"),"Survival endpoint pair editing failed");
        module.edit("redstoneStrengthMode",2,"");core.modules().tick(core);h.assertTrue(ModuleSignals.signal(h.getLevel(),pos.above(),Direction.UP)==12,"Survival ramp required life activation");
        core.wireless().master(false);core.modules().tick(core);h.assertTrue(ModuleSignals.signal(h.getLevel(),pos.above(),Direction.UP)==0,"Master off kept output");h.assertTrue(core.health().state()==HeartState.DORMANT,"Signal output activated life");h.succeed();
    }
    @GameTest(template="combat",batch="redstone_whitelistrejectsforgedrequestsandpoisonedimports")
    public static void WhitelistRejectsForgedRequestsAndPoisonedImports(GameTestHelper h){
        var core=fixture(h,false);var author=player(h,core);var menu=new HeartDashboardMenu(1,author.getInventory(),core);
        for(String type:List.of("command","flame","health_phase","blueprint_spawn"))h.assertTrue(!menu.action(author,core.modules().revision(),new UUID(0,0),"add",type,0,""),"Unsafe type accepted: "+type);
        var m=core.modules().add("wireless_redstone");h.assertTrue(!menu.action(author,core.modules().revision(),m.id(),"edit","trigger",5,""),"Hurt trigger accepted");
        h.assertTrue(!core.editCore(author,"health",500,"")&&!core.editCore(author,"deathPreview",0,""),"Life settings exposed");
        core.modules().add("flame");m.edit("trigger",5,"");var tag=core.saveWithoutMetadata(h.getLevel().registryAccess());tag.putString("LifeState","ALIVE");tag.putFloat("Health",100);
        var restored=new HeartBlockEntity(core.getBlockPos(),SableLife.REDSTONE_CORE.get().defaultBlockState());restored.loadWithComponents(tag,h.getLevel().registryAccess());
        h.assertTrue(restored.health().state()==HeartState.DORMANT&&restored.modules().all().size()==2&&restored.modules().all().stream().noneMatch(VirtualModule::enabled),"NBT reactivated life or bypassed whitelist");h.succeed();
    }
    @GameTest(template="combat",batch="redstone_mixedduplicatecoressuspendbothcontrollers")
    public static void MixedDuplicateCoresSuspendBothControllers(GameTestHelper h){
        var core=fixture(h,true);h.assertTrue(SableBodyProbe.findConnectedHearts(h.getLevel(),core.getBlockPos()).size()==2&&!core.operational(),"Duplicate body accepted controller");
        var full=SableBodyProbe.findConnectedHearts(h.getLevel(),core.getBlockPos()).stream().filter(c->!c.isControlCore()).findFirst().orElseThrow();full.health().activate();h.assertTrue(!full.operational(),"Full life core bypassed mixed-core limit");h.succeed();
    }
    @GameTest(template="combat",batch="redstone_sequenceproducesinternalsignalwithoutlife")
    public static void SequenceProducesInternalSignalWithoutLife(GameTestHelper h){
        var core=fixture(h,false);int channel=core.wireless().add();core.wireless().channel(channel).set(0,1);core.wireless().channel(channel).set(6,3);
        var sequence=core.modules().add("sequence");sequence.editSequence("add",0,0);sequence.editSequence("channel",0,channel+1);sequence.editSequence("power",0,9);
        core.modules().tick(core);h.assertTrue(core.wireless().output(channel)==9,"Sequence did not drive internal program channel");h.succeed();
    }
    @GameTest(template="combat",timeoutTicks=30,batch="redstone_externalfrequencysurvivaleditorandconfigurationcopy")
    public static void ExternalFrequencySurvivalEditorAndConfigurationCopy(GameTestHelper h){
        var core=fixture(h,false);var level=h.getLevel();var author=player(h,core);var m=core.modules().add("wireless_redstone");m.edit("trigger",0,"");m.edit("redstonePower",12,"");
        var menu=new ModuleFrequencyMenu(1,author.getInventory(),core,m);
        menu.setCarried(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND,4));menu.clicked(0,0,net.minecraft.world.inventory.ClickType.PICKUP,author);
        menu.setCarried(new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD,3));menu.clicked(1,0,net.minecraft.world.inventory.ClickType.PICKUP,author);
        h.assertTrue(menu.getCarried().getCount()==3&&m.hasRedBlue(),"Survival frequency editor consumed or refused samples");
        var p=h.absolutePos(new BlockPos(4,6,7));level.setBlockAndUpdate(p.below(),Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(p,com.simibubi.create.AllBlocks.REDSTONE_LINK.getDefaultState().setValue(com.simibubi.create.content.redstone.link.RedstoneLinkBlock.RECEIVER,true).setValue(com.simibubi.create.content.redstone.link.RedstoneLinkBlock.FACING,Direction.UP));
        var receiver=(com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity)level.getBlockEntity(p);receiver.loadWithComponents(new net.minecraft.nbt.CompoundTag(),level.registryAccess());receiver.tick();
        var link=receiver.getBehaviour(com.simibubi.create.content.redstone.link.LinkBehaviour.TYPE);link.setFrequency(true,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.DIAMOND));link.setFrequency(false,new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.EMERALD));
        core.modules().tick(core);
        h.runAfterDelay(5,()->{
            h.assertTrue(receiver.getReceivedSignal()==12,"Dormant redstone core failed external output");
            var config=core.copyConfiguration();h.assertTrue(core.pasteConfiguration(author,config)&&core.modules().all().getFirst().hasRedBlue()&&core.health().state()==HeartState.DORMANT,"Copy lost frequency or activated life");
            core.modules().tick(core);core.wireless().master(false);h.assertTrue(receiver.getReceivedSignal()==0,"Master off kept external output");h.succeed();
        });
    }
    @GameTest(template="combat",timeoutTicks=10,batch="redstone_placementrejectsmixedsecondcoreandremovalresumesoutput")
    public static void PlacementRejectsMixedSecondCoreAndRemovalResumesOutput(GameTestHelper h){
        var core=fixture(h,false);var level=h.getLevel();var p=core.getBlockPos().east();var previous=net.neoforged.neoforge.common.util.BlockSnapshot.create(level.dimension(),level,p);
        level.setBlockAndUpdate(p,SableLife.HEART.get().defaultBlockState());
        var event=new net.neoforged.neoforge.event.level.BlockEvent.EntityPlaceEvent(previous,core.getBlockState(),player(h,core));CorePlacementRules.placed(event);
        h.assertTrue(event.isCanceled(),"Mixed duplicate placement accepted");
        h.runAfterDelay(1,()->{h.assertTrue(!core.operational(),"Duplicate did not suspend output");level.setBlockAndUpdate(p,Blocks.IRON_BLOCK.defaultBlockState());});
        h.runAfterDelay(2,()->{h.assertTrue(core.operational(),"Removing duplicate did not resume output");h.succeed();});
    }
}

