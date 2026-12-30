package dev.sablelife.testing;

import dev.sablelife.combat.EntityHitboxes;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.heart.HeartState;
import dev.sablelife.module.*;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.buffer.Unpooled;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.redstone.link.LinkBehaviour;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlock;
import com.simibubi.create.content.redstone.link.RedstoneLinkBlockEntity;
import dev.sablelife.api.core.CoreSignalApi;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.*;
import net.neoforged.neoforge.gametest.*;
import java.util.*;

@GameTestHolder("sablelife_hitbox_tests")
@PrefixGameTestTemplate(false)
public final class MobModelGameTests {
    private static HeartBlockEntity core(GameTestHelper h) {
        var core = KillHealCapacityGameTests.fixture(h,4);
        core.configure(1000,100);
        core.tryActivate(KillHealCapacityGameTests.author(h,core));
        LoadedCoreIndex.observe(core);
        return core;
    }

    private static VirtualModule model(HeartBlockEntity core) {
        var m = core.modules().add(VirtualModule.MOB_MODEL);
        m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().east(),Direction.UP)));
        return m;
    }

    private static void hit(GameTestHelper h, HeartBlockEntity core, float damage) {
        var boxes = core.modules().damageBoxes;
        boxes.tick(core);
        var arrow = new Arrow(h.getLevel(),0,0,0,new ItemStack(Items.ARROW),null);
        var source = h.getLevel().damageSources().arrow(arrow,null);
        for (var box : boxes.entities()) box.hurt(source,damage);
        boxes.flush(core);
        boxes.flush(core);
    }

    @GameTest(template="combat",batch="pilot_hp")
    public static void pilotHealthStaysIndependentAndSurvivesReload(GameTestHelper h) {
        var c = core(h);
        var a = model(c);
        var b = model(c);
        var boxes = c.modules().damageBoxes;
        boxes.tick(c);
        h.assertTrue(boxes.entities().isEmpty(),"Decorative models created receivers");
        a.edit("pilotBox",1,"");
        a.edit("pilotMultiplier",2,"");
        b.edit("pilotBox",1,"");
        hit(h,c,3);
        var pilots = c.modules().mobModels;
        h.assertTrue(pilots.hp(a)==14 && pilots.hp(b)==20 && c.health().current()==1000,"Overlapping pilots charged twice");
        h.assertTrue(!EntityHitboxes.blocksStructure(c) && c.damage(10),"Pilot disabled body damage");
        var registries = h.getLevel().registryAccess();
        var saved = c.saveWithoutMetadata(registries);
        c.modules().suspendRuntime();
        h.assertTrue(boxes.entities().isEmpty(),"Receiver survived unload");
        c.loadWithComponents(saved,registries);
        a = c.modules().find(a.id());
        b = c.modules().find(b.id());
        h.assertTrue(pilots.hp(a)==14 && pilots.hp(b)==20 && c.health().current()==990,"HP reload mismatch");
        var copy = c.modules().copy(a.id());
        h.assertTrue(pilots.hp(copy)==20 && copy.anchors().equals(a.anchors()),"Copy inherited injury or lost mark");
        copy.edit("enabled",0,"");
        hit(h,c,8);
        boxes.tick(c);
        h.assertTrue(pilots.hp(a)==0 && boxes.entities().size()==1 && c.health().current()==990,"Remove-only pilot killed core");
        b.edit("pilotDeath",1,"");
        hit(h,c,30);
        boxes.tick(c);
        h.assertTrue(c.health().state()!=HeartState.ALIVE && boxes.entities().isEmpty(),"Critical pilot did not end core");
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_missing")
    public static void missingMobRestoresWithoutLosingSettingsOrAffectingOtherBoxes(GameTestHelper h) {
        var c = core(h);
        var m = model(c);
        m.edit("modelMob",0,"absent:pilot");
        m.edit("pilotBox",1,"");
        m.edit("modelScaleZ",.75,"");
        var normal = c.modules().add("entity_hitbox");
        normal.anchors(m.anchors());
        normal.edit("hitboxDamageMode",0,"");
        var boxes = c.modules().damageBoxes;
        boxes.tick(c);
        h.assertTrue(boxes.entities().size()==1 && EntityHitboxes.blocksStructure(c),"Missing mob blocked existing receiver");
        var preset = ModulePreset.create(m.save());
        h.assertTrue(preset.text("modelMob").equals("absent:pilot") && preset.anchors().isEmpty()
                && preset.value("modelScaleZ")==.75,"Preset lost model");
        m.edit("modelMob",0,"minecraft:zombie");
        boxes.tick(c);
        h.assertTrue(boxes.entities().size()==2 && EntityHitboxes.blocksStructure(c),"Pilot broke entity-only policy");
        normal.edit("hitboxDamageMode",1,"");
        hit(h,c,7);
        h.assertTrue(c.health().current()==993 && c.modules().mobModels.hp(m)==20,"Hybrid hit applied twice");
        c.modules().remove(m.id());
        boxes.tick(c);
        h.assertTrue(boxes.entities().size()==1,"Deleted pilot left receiver behind");
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_signal",timeoutTicks=20)
    public static void pilotDeathPulseExpires(GameTestHelper h) {
        var c = core(h);
        var m = model(c);
        int channel = c.wireless().add();
        c.wireless().channel(channel).set(0,1);
        c.wireless().channel(channel).set(6,3);
        c.wireless().master(true);
        m.edit("pilotChannel",channel+1,"");
        m.edit("pilotDeath",2,"");
        m.edit("pilotBox",1,"");
        long start = c.wireless().elapsed();
        hit(h,c,25);
        h.assertTrue(c.modules().mobModels.hp(m)==0,"Pilot survived a lethal hit");
        h.assertTrue(c.wireless().output(channel)==0,"Pulse should start on the next tick");
        // An assembled core may start ticking after the GameTest clock starts.
        // Check every wireless tick, including both edges of the four-tick pulse.
        h.onEachTick(() -> {
            long tick = c.wireless().elapsed() - start;
            h.assertTrue(c.health().current()==1000 && c.modules().mobModels.hp(m)==0,
                    "Pilot death damaged the core or revived the pilot");
            int expected = tick >= 1 && tick <= 4 ? 15 : 0;
            h.assertTrue(c.wireless().output(channel)==expected,
                    "Wrong pilot signal at wireless tick "+tick+", expected "+expected);
            if (tick >= 8) h.succeed();
        });
    }

    @GameTest(template="combat",batch="pilot_external",timeoutTicks=150)
    public static void pilotDeathLightsExternalLampOnce(GameTestHelper h) {
        var level = h.getLevel();
        var c = core(h);
        var m = model(c);
        int index = c.wireless().add();
        var tx = c.wireless().channel(index);
        tx.set(0,1);
        tx.set(6,4);
        var red = new ItemStack(Items.COPPER_INGOT);
        var blue = new ItemStack(Items.QUARTZ);
        tx.frequency(false,red);
        tx.frequency(true,blue);
        c.wireless().master(true);
        m.edit("pilotChannel",index+1,"");
        m.edit("pilotDeath",2,"");
        m.edit("pilotBox",1,"");

        var p = h.absolutePos(new BlockPos(4,30,7));
        level.setBlockAndUpdate(p.below(),Blocks.IRON_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(p,AllBlocks.REDSTONE_LINK.getDefaultState()
                .setValue(RedstoneLinkBlock.RECEIVER,true).setValue(RedstoneLinkBlock.FACING,Direction.UP));
        var receiver = (RedstoneLinkBlockEntity)level.getBlockEntity(p);
        receiver.loadWithComponents(new net.minecraft.nbt.CompoundTag(), level.registryAccess());
        receiver.tick();
        var link = receiver.getBehaviour(LinkBehaviour.TYPE);
        link.setFrequency(true,red);
        link.setFrequency(false,blue);
        var lamp = p.east();
        level.setBlockAndUpdate(lamp,Blocks.REDSTONE_LAMP.defaultBlockState());
        var source = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("sablelife","pilot_death");
        h.assertTrue(!CoreSignalApi.pulse(level,c.creatureId(),source,index+1,15,10),
                "Addon pulse accepted external TX");
        h.onEachTick(() -> {
            long tick = h.getTick();
            if (tick == 30) hit(h,c,25);
            int expected = tick > 30 && tick <= 34 ? 15 : 0;
            h.assertTrue(c.wireless().output(index)==expected && receiver.getReceivedSignal()==expected,
                    "Wrong pilot TX or link strength at tick "+tick);
            h.assertTrue(CoreSignalApi.read(level,c.creatureId(),index+1)==0,"External signal leaked to addon");
            // Allow the lamp's own scheduled turn-off after the receiver goes low.
            boolean lit = level.getBlockState(lamp).getValue(RedstoneLampBlock.LIT);
            if (tick == 33) h.assertTrue(lit,"External pilot pulse never lit the lamp");
            if (tick < 30 || tick >= 42) h.assertTrue(!lit,"Unexpected lamp power at tick "+tick);
            if (tick == 125) h.succeed();
        });
    }

    @GameTest(template="combat",batch="pilot_blueprints")
    public static void pilotsRoundTripThroughSableAndReceiveNewIdentities(GameTestHelper h) throws Exception {
        var c = core(h);
        var level = h.getLevel();
        var m = model(c);
        var sensor = c.modules().add("sensor");
        sensor.anchors(m.anchors());
        m.facingSensor(sensor.id());
        m.edit("modelMob",0,"minecraft:skeleton");
        m.edit("modelSeated",1,"");
        m.edit("pilotBox",1,"");
        m.edit("modelX",.375,"");
        m.edit("displayRotY",45,"");
        m.edit("facingSource",1,"");
        hit(h,c,4);
        h.assertTrue(c.modules().mobModels.hp(m)==16,"Source pilot not injured");
        var mark = m.anchors().getFirst();
        var raw = dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter.exportSelected(
                level,ModuleArena.corePosition(c),List.of(mark.bodyId())).save();
        var file = java.nio.file.Path.of("mob-model-test.nbt");
        net.minecraft.nbt.NbtIo.writeCompressed(raw,file);
        var data = net.minecraft.nbt.NbtIo.readCompressed(file,net.minecraft.nbt.NbtAccounter.create(8*1024*1024));
        h.assertTrue(!data.toString().contains("PilotHealth"),"Runtime health leaked to blueprint");
        var template = dev.sablelife.compat.photomancy.SpawnTemplateBridge.inspect(data).template();
        var ids = new HashSet<UUID>();
        ids.add(m.id());
        for (int i=0;i<2;i++) {
            var center = h.absolutePos(new net.minecraft.core.BlockPos(4,40,8+i*8));
            level.getChunkAt(center);
            var spawn = dev.sablelife.compat.photomancy.PhotomancyRespawnBridge.createSpawn(
                    template,new net.minecraft.nbt.CompoundTag(),center.getCenter(),new org.joml.Quaterniond());
            h.assertTrue("DONE".equals(spawn.step(level)),"Blueprint spawn failed");
            var clone = spawn.heart(level);
            var p = clone.modules().all().getFirst();
            var link = clone.modules().all().getLast();
            h.assertTrue(ids.add(p.id()) && link.id().equals(p.facingSensorId()),"Sensor or module IDs not remapped");
            h.assertTrue(p.text("modelMob").equals("minecraft:skeleton") && p.value("modelSeated")==1
                    && p.value("modelX")==.375 && p.value("displayRotY")==45,"Blueprint lost appearance");
            h.assertTrue(!p.anchors().getFirst().bodyId().equals(mark.bodyId())
                    && p.anchors().getFirst().status(clone).equals("valid"),"Mark still refers to original");
            clone.tryActivate(TestActors.creative(level));
            hit(h,clone,5);
            h.assertTrue(clone.modules().mobModels.hp(p)==15 && c.modules().mobModels.hp(m)==16,"Runtime shared across clones");
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_cap")
    public static void pilotLimitOffsetsRemovalAndReactivation(GameTestHelper h) {
        var c = core(h);
        var pilot = model(c);
        pilot.edit("pilotBox",1,"");
        pilot.edit("modelX",1.5,"");
        pilot.edit("hitboxOffsetX",-.5,"");
        var mark = pilot.anchors().getFirst();
        var body = mark.body(c);
        var expected = body.logicalPose().transformPosition(mark.position(body).getCenter().add(1,1.4,0));
        h.assertTrue(expected.distanceTo(EntityHitboxes.center(c,pilot))<1e-5,"Hitbox offset mismatch");
        for (int i=1;i<=MobModels.LIMIT;i++) model(c).edit("pilotBox",1,"");
        var boxes = c.modules().damageBoxes;
        boxes.tick(c);
        h.assertTrue(boxes.entities().size()==Math.min(MobModels.LIMIT,
                dev.sablelife.SableLifeServerConfig.maximumEntityHitboxesPerCreature()),"Incorrect cap");
        hit(h,c,5);
        var player = KillHealCapacityGameTests.author(h,c);
        var menu = new HeartDashboardMenu(1,player.getInventory(),c);
        h.assertTrue(!menu.action(player,c.modules().revision(),pilot.id(),"edit","modelMob",0,"minecraft:cow"),
                "Edited live core");
        c.resetForCreative(player);
        h.assertTrue(boxes.entities().isEmpty(),"Release left receivers");
        var edit = new HeartDashboardMenu(2,player.getInventory(),c);
        var rev = c.modules().revision();
        h.assertTrue(edit.action(player,rev,pilot.id(),"edit","modelMob",0,"minecraft:cow"),"Dormant edit denied");
        h.assertTrue(!edit.action(player,rev,pilot.id(),"edit","modelMob",0,"minecraft:pig"),"Stale edit accepted");
        c.tryActivate(player);
        h.assertTrue(c.modules().mobModels.hp(pilot)==20 && pilot.text("modelMob").equals("minecraft:cow"),"New activation retained injury");
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_author")
    public static void modelMarkPermissionsAndDisabledRedstoneControls(GameTestHelper h) {
        var core = KillHealCapacityGameTests.fixture(h,4);
        var player = KillHealCapacityGameTests.author(h,core);
        var m = core.modules().add(VirtualModule.MOB_MODEL);
        var menu = new HeartDashboardMenu(1,player.getInventory(),core);
        int rev = core.modules().revision();
        h.assertTrue(menu.action(player,rev,m.id(),"mark","",0,"") &&
                MarkingSessions.select(player,core.getBlockPos().east(),Direction.UP),"Dashboard mark failed");
        h.assertTrue(!MarkingSessions.isMarking(player) && m.anchors().size()==1
                && "valid".equals(HeartModules.status(m,core)),"Mark did not finish");
        h.assertTrue(!MarkingSessions.select(player,core.getBlockPos(),Direction.NORTH),"Repeated mark accepted");
        player.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        h.assertTrue(!menu.action(player,core.modules().revision(),m.id(),"edit","modelMob",0,"minecraft:pig")
                && !MarkingSessions.start(player,core,m) && "minecraft:villager".equals(m.text("modelMob")),
                "Spectator changed model or started marking");
        h.assertTrue(dev.sablelife.heart.RedstoneCorePolicy.disabledField(m,"pilotBox")
                && dev.sablelife.heart.RedstoneCorePolicy.disabledField(m,"hitboxWidth")
                && !dev.sablelife.heart.RedstoneCorePolicy.disabledField(m,"modelMob"),"Redstone policy disagreement");
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_survival")
    public static void regularSurvivalPlayerCanConfigurePilot(GameTestHelper h) {
        var level=h.getLevel();
        var pos=h.absolutePos(new net.minecraft.core.BlockPos(4,30,3));
        level.setBlockAndUpdate(pos,dev.sablelife.SableLife.SURVIVAL_LIFE_CORE.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(),net.minecraft.world.level.block.Blocks.IRON_BLOCK.defaultBlockState());
        var body=dev.ryanhcode.sable.api.SubLevelAssemblyHelper.assembleBlocks(level,pos,List.of(pos,pos.east()),
                new dev.ryanhcode.sable.companion.math.BoundingBox3i(pos.getX(),pos.getY(),pos.getZ(),pos.getX()+1,pos.getY(),pos.getZ()));
        var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        var player=KillHealCapacityGameTests.author(h,core);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var m=model(core);
        var menu=new HeartDashboardMenu(1,player.getInventory(),core);
        int rev=core.modules().revision();
        h.assertTrue(menu.action(player,rev,m.id(),"edit","pilotBox",1,"") && m.value("pilotBox")==1,"Survival edit failed");
        h.assertTrue(!menu.action(player,rev,m.id(),"edit","pilotBox",0,"") && m.value("pilotBox")==1,"Stale edit accepted");
        player.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        h.assertTrue(core.depositSurvivalTokens(player,new ItemStack(Items.NETHERITE_BLOCK,64)),"Cannot fund survival test");
        core.tryActivate(player);
        LoadedCoreIndex.observe(core);
        float before=core.health().current();
        hit(h,core,6);
        h.assertTrue(core.modules().mobModels.hp(m)==14 && core.health().current()==before,"Survival pilot health mismatch");
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_looks")
    public static void appearanceAndSoundRoundTrip(GameTestHelper h) {
        var m=new VirtualModule(VirtualModule.MOB_MODEL);
        h.assertTrue(m.value("pilotBar")==0 && !m.hasSound("hitboxSound")
                && MobModels.visible(m,"modelRegion",false) && !MobModels.visible(m,"modelSkinName",false)
                && !MobModels.visible(m,"hitboxSound",false),"Unexpected legacy defaults");
        h.assertTrue(m.edit("modelRegion",2,"") && m.edit("modelProfession",5,"")
                && m.edit("modelMob",0,"minecraft:cat") && MobModels.visible(m,"modelCat",false)
                && !MobModels.visible(m,"modelRegion",false) && m.edit("modelCat",2,""),"Variant visibility");
        h.assertTrue(m.edit("modelKind",ModelAppearance.NAMED,"") && m.edit("modelSkinName",0,"Pilot_Name_12345")
                && !m.edit("modelSkinName",0,"Pilot_Name_123456") && !m.edit("modelSkinName",0,"bad/name")
                && !m.edit("modelKind",6,"") && !m.edit("modelKind",1.5,"")
                && !m.edit("modelSkinId",0,"https://example.org/skin") && !m.edit("modelSkinId",0,"pack:a/../bad")
                && !m.edit("modelSkinId",0,"pack:x.png") && m.edit("modelSkinId",0,"crew:team/one")
                && MobModels.visible(m,"modelSkinName",false) && !MobModels.visible(m,"modelMob",false)
                && !MobModels.visible(m,"modelCat",false),"Unsafe skin or mode accepted");
        h.assertTrue(m.edit("pilotBox",1,"") && m.edit("pilotBar",1,"")
                && MobModels.visible(m,"hitboxSound",false) && !MobModels.visible(m,"pilotBar",true)
                && !dev.sablelife.heart.RedstoneCorePolicy.audioKeyAllowed(m,"hitboxSound"),"Control core leaked pilot fields");
        for (var module : List.of(m,new VirtualModule("entity_hitbox"))) {
            h.assertTrue(module.edit("hitboxSound",0,"minecraft:entity.iron_golem.hurt")
                    && !module.edit("hitboxSound",0,"invalid:sound")
                    && VirtualModule.load(module.save()).hasSound("hitboxSound"),"Hitbox audio round trip");
        }
        var copy=VirtualModule.load(m.save());
        h.assertTrue(copy.text("modelSkinName").equals("Pilot_Name_12345") && copy.text("modelSkinId").equals("crew:team/one")
                && copy.value("pilotBar")==1 && copy.value("modelRegion")==2 && copy.value("modelProfession")==5
                && copy.value("modelKind")==ModelAppearance.NAMED && MobModels.available(copy),"Appearance lost");
        for(String key: List.of("modelSkinId","modelSkinName")) {
            var text=key.equals("modelSkinId")?"crew:"+"a".repeat(75):"Pilot_Name_12345";
            var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
            try {
                var a=new ModuleNetworking.Action(1,0,m.id(),"edit",key,0,text);
                ModuleNetworking.Action.CODEC.encode(buf,a);
                var decoded=ModuleNetworking.Action.CODEC.decode(buf);
                h.assertTrue(a.equals(decoded) && copy.edit(key,0,decoded.text()) && !copy.edit(key,0,text+"a"),"Network boundary");
            } finally { buf.release(); }
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="pilot_codec")
    public static void modelWireAndBounds(GameTestHelper h) {
        var m = new VirtualModule(VirtualModule.MOB_MODEL);
        for (String invalid : List.of("minecraft:player","minecraft:armor_stand","sablelife:entity_hitbox",
                "minecraft:item","absent:pilot"))
            h.assertTrue(MobModels.resolve(invalid)==null,"Unsafe or missing model "+invalid);
        String id = "test:" + "a".repeat(75);
        h.assertTrue(m.edit("modelMob",0,id) && !m.edit("modelMob",0,id+"a") && !m.edit("modelMob",0,"bad id")
                && !m.edit("modelScaleX",Double.NaN,"") && !m.edit("pilotChannel",1.5,"")
                && !m.edit("pilotDeath",3,"") && !m.edit("modelScaleZ",0,""),"Invalid model input accepted");
        h.assertTrue(VirtualModule.load(m.save()).text("modelMob").equals(id),"ID changed during save");
        var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            var action = new ModuleNetworking.Action(1,0,m.id(),"edit","modelMob",0,id);
            ModuleNetworking.Action.CODEC.encode(buf,action);
            h.assertTrue(ModuleNetworking.Action.CODEC.decode(buf).equals(action),"Action changed");
            boolean rejected = false;
            try { ModuleNetworking.Action.CODEC.encode(buf,new ModuleNetworking.Action(1,0,m.id(),"edit","modelMob",0,id+"a")); }
            catch (io.netty.handler.codec.EncoderException expected) { rejected = true; }
            h.assertTrue(rejected,"Oversize action encoded");
        } finally { buf.release(); }
        h.succeed();
    }
}
