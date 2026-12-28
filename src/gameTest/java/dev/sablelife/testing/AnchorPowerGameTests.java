package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.SubLevelHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprint;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintPlacer;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.SableLife;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.*;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.*;
import java.util.List;

@GameTestHolder("sablelife_power_input_tests")
@PrefixGameTestTemplate(false)
public final class AnchorPowerGameTests {
    @GameTest(template="combat",batch="power_legacy")
    public static void oldModuleData(GameTestHelper h) throws Exception {
        var modules = new HeartModules();
        try (var input = AnchorPowerGameTests.class.getResourceAsStream("/fixtures/contacts-500.nbt")) {
            modules.load(net.minecraft.nbt.NbtIo.readCompressed(input,net.minecraft.nbt.NbtAccounter.create(1<<20)));
        }
        var upgraded = modules.save();
        var file = java.nio.file.Path.of("power-input-upgrade.nbt");
        net.minecraft.nbt.NbtIo.writeCompressed(upgraded,file);
        var reopened = new HeartModules();
        reopened.load(net.minecraft.nbt.NbtIo.readCompressed(file,net.minecraft.nbt.NbtAccounter.create(1<<20)));
        h.assertTrue(reopened.all().size()==8 && reopened.all().stream().noneMatch(VirtualModule::customPower)
                && reopened.save().equals(upgraded),"Old modules acquired custom inputs or changed on reload");
        h.succeed();
    }

    @GameTest(template="combat",timeoutTicks=160)
    public static void separateInput(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(4,40,4));
        var joint = origin.east();
        var tip = joint.above();
        var bearing = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(
                net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("simulated","swivel_bearing"));
        h.assertTrue(bearing != Blocks.AIR,"Native swivel fixture dependency missing");
        level.setBlockAndUpdate(origin,SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(joint,bearing.defaultBlockState().setValue(
                net.minecraft.world.level.block.state.properties.BlockStateProperties.FACING,Direction.UP));
        level.setBlockAndUpdate(tip,Blocks.IRON_BLOCK.defaultBlockState());
        var root = SubLevelAssemblyHelper.assembleBlocks(level,origin,List.of(origin,joint,tip),
                new BoundingBox3i(origin.getX(),origin.getY(),origin.getZ(),tip.getX(),tip.getY(),tip.getZ()));
        var c = (HeartBlockEntity)level.getBlockEntity(root.getPlot().getCenterBlock());
        var controller = level.getBlockEntity(c.getBlockPos().east());
        // Leave the swivel free so an impulse on the child does not drive the whole chassis.
        var option = controller.getClass().getDeclaredField("lockedDefaultOption");
        option.setAccessible(true);
        var setting = option.get(controller);
        var mode = Class.forName(controller.getClass().getName()+"$LockingSetting");
        int unlocked = ((Enum<?>)mode.getField("UNLOCKED_ALWAYS").get(null)).ordinal();
        setting.getClass().getMethod("setValue",int.class).invoke(setting,unlocked);
        controller.getClass().getMethod("assemble").invoke(controller);
        h.assertTrue(dev.ryanhcode.sable.api.SubLevelHelper.getConnectedChain(root).size()>1,"Swivel did not create a logical child structure");
        var child = (ServerSubLevel)SubLevelHelper.getConnectedChain(root).stream().filter(part->part!=root).findFirst().orElseThrow();
        var part = child.getPlot().getCenterBlock();
        var rootMark = ModuleAnchor.create(c, c.getBlockPos(), Direction.NORTH);
        var module = c.modules().add(VirtualModule.LIGHT_SOURCE);
        module.anchors(List.of(rootMark));
        module.edit("trigger", 1, "");
        var legacy = VirtualModule.load(module.save());
        var source = c.getBlockPos().west();
        level.setBlockAndUpdate(source, Blocks.REDSTONE_BLOCK.defaultBlockState());
        h.assertTrue(!legacy.customPower() && HeartModules.controlPowered(legacy,c), "Legacy input lost");
        var editor = new net.neoforged.neoforge.common.util.FakePlayer(level,
                new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "PowerTest"));
        editor.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        editor.setPos(ModuleArena.corePosition(c));
        var menu = new HeartDashboardMenu(1,editor.getInventory(),c);
        editor.containerMenu = menu;
        var packet = new ModuleNetworking.Action(1,c.modules().revision(),module.id(),"mark",VirtualModule.POWER_INPUT,0,"");
        var buf = new net.minecraft.network.RegistryFriendlyByteBuf(io.netty.buffer.Unpooled.buffer(),level.registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buf,packet);
            h.assertTrue(packet.equals(ModuleNetworking.Action.CODEC.decode(buf)), "Power mark packet changed");
        } finally { buf.release(); }
        h.assertTrue(menu.action(editor,packet.revision(),module.id(),"mark",packet.key(),0,""), "Mark request rejected");
        h.assertTrue(MarkingSessions.select(editor,part,Direction.UP), "Child mark rejected");
        h.assertTrue(module.anchors().equals(List.of(rootMark)) && !HeartModules.controlPowered(module,c), "Root leaked into input");
        level.setBlockAndUpdate(source,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(part.above(),Blocks.REDSTONE_BLOCK.defaultBlockState());
        h.assertTrue(HeartModules.controlPowered(module,c) && !HeartModules.controlPowered(legacy,c), "Child did not independently power module");
        var copy = c.modules().copy(module.id());
        h.assertTrue(module.powerInput().equals(copy.powerInput()), "Copy lost input");
        copy.edit("trigger",0,"");
        copy.edit("trigger",1,"");
        h.assertTrue(HeartModules.controlPowered(VirtualModule.load(copy.save()),c), "Save/reload lost input");
        var preview = new HeartDashboardMenu(3,editor.getInventory(),c);
        editor.containerMenu = preview;
        var details = preview.snapshot().getList("Modules",10).getCompound(0);
        h.assertTrue(details.getString("PowerSource").equals("custom") && details.getInt("PowerLevel")==15,"Wrong input tooltip");
        h.assertTrue(preview.action(editor,c.modules().revision(),module.id(),"preview",packet.key(),0,"")
                && MarkingSessions.isPreviewing(editor,c),"Preview did not start");
        var portable = ModulePreset.create(module.save());
        h.assertTrue(portable.customPower() && portable.powerInput()==null && !HeartModules.controlPowered(portable,c),
                "Portable preset retained a body reference or read a fallback");
        var center = ModuleArena.corePosition(c);
        var raw = PhotomancyRespawnBridge.capture(c,center);
        var decoded = SableBlueprint.loadWithDiagnostics(raw);
        h.assertTrue(decoded.diagnostics().isEmpty(),"Decode: "+decoded.diagnostics());
        var placed = SableBlueprintPlacer.place(level,decoded.blueprint(),center.add(16,0,0));
        h.assertTrue(placed.placedSubLevels()==2 && placed.diagnostics().isEmpty(),"Place: "+placed.diagnostics());
        var newHeart = placed.subLevelUuidMap().values().stream()
                .map(id -> SubLevelContainer.getContainer(level).getSubLevel(id))
                .flatMap(body -> body.getPlot().getLoadedChunks().stream())
                .flatMap(chunk -> chunk.getChunk().getBlockEntities().values().stream())
                .filter(HeartBlockEntity.class::isInstance).map(HeartBlockEntity.class::cast).findFirst().orElseThrow();
        var restored = newHeart.modules().all().getFirst();
        h.assertTrue(restored.powerInput()!=null && !restored.powerInput().bodyId().equals(child.getUniqueId())
                && !restored.powerInput().bodyId().equals(restored.anchors().getFirst().bodyId()),"Blueprint remap failed");
        level.setBlockAndUpdate(part,Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(source,Blocks.REDSTONE_BLOCK.defaultBlockState());
        h.assertTrue(!HeartModules.controlPowered(module,c),"Missing input fell back to root");
        var reset = new HeartDashboardMenu(2,editor.getInventory(),c);
        editor.containerMenu = reset;
        int revision=c.modules().revision();
        h.assertTrue(!reset.action(editor,revision,module.id(),"mark",packet.key(),2,""),"Invalid action accepted");
        editor.setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
        h.assertTrue(!reset.action(editor,revision,module.id(),"mark",packet.key(),-1,"") && module.customPower(),
                "Unauthorized reset accepted");
        editor.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
        editor.containerMenu = reset;
        h.assertTrue(reset.action(editor,revision,module.id(),"mark",packet.key(),-1,"")
                && !module.customPower() && HeartModules.controlPowered(module,c),"Reset failed");
        h.assertTrue(!reset.action(editor,revision,module.id(),"mark",packet.key(),-1,""),"Repeated reset accepted");
        h.assertTrue(reset.action(editor,c.modules().revision(),module.id(),"preview",packet.key(),0,""),
                "Default input preview rejected");
        h.runAfterDelay(10,()->{
            h.assertTrue(HeartModules.controlPowered(restored,newHeart),"Placed input not powered: "+restored.powerInput().status(newHeart));
            h.succeed();
        });
    }
}
