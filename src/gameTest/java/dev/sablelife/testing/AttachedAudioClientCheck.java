package dev.sablelife.testing;
import dev.sablelife.client.*;
import dev.sablelife.module.*;
import dev.sablelife.heart.HeartBlockEntity;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.server.MinecraftServer;
import java.util.*;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import net.minecraft.client.*;
import net.minecraft.core.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.Difficulty;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.*;

@EventBusSubscriber(modid="sablelife_tests",value=Dist.CLIENT)
public final class AttachedAudioClientCheck {

    private static boolean started;
    private static int ticks, received;
    private static UUID bodyId, legacyId, delayedId;
    private static final UUID fixedId = UUID.randomUUID();
    private static volatile Vec3 original;
    private static final String SOUND = "minecraft:music_disc.13";

    // Optional local fixtures. Read only the sound settings, without requiring third-party blocks.
    private static void checkBlueprint(net.minecraft.nbt.Tag tag, int expectedLayers, int[] found) {
        if (tag instanceof net.minecraft.nbt.CompoundTag compound) {
            if ("sound".equals(compound.getString("Type")) && compound.contains("SoundTimelines")) {
                var raw = compound.getCompound("SoundTimelines").getCompound("approach");
                var rows = dev.sablelife.sound.SoundTimeline.load(raw).rows();
                var loaded = VirtualModule.load(compound);
                var saved = VirtualModule.load(loaded.save());
                if (rows.size() != expectedLayers || !loaded.soundTimeline("approach").rows().equals(rows)
                        || !saved.soundTimeline("approach").rows().equals(rows))
                    throw new AssertionError("Blueprint sound layer mismatch");
                System.out.println("AUDIO_LEGACY layers=" + rows.size() + " delays=" + rows.stream().map(r -> r.start()).toList());
                found[0]++;
            } else for (String key : compound.getAllKeys()) checkBlueprint(compound.get(key), expectedLayers, found);
        } else if (tag instanceof net.minecraft.nbt.ListTag list) {
            for (var item : list) checkBlueprint(item, expectedLayers, found);
        }
    }

    private static void readFixtures() throws java.io.IOException {
        for (int layers : List.of(2,5)) {
            var path = java.nio.file.Path.of("audio-fixture-" + layers + ".nbt");
            if (!java.nio.file.Files.exists(path)) continue;
            var data = net.minecraft.nbt.NbtIo.readCompressed(path,net.minecraft.nbt.NbtAccounter.create(32*1024*1024));
            int[] found = {0};
            checkBlueprint(data, layers, found);
            if (found[0] == 0) throw new AssertionError("Missing approach timeline");
        }
    }

    private static void build(MinecraftServer server) {
        var level = server.overworld();
        var player = server.getPlayerList().getPlayers().getFirst();
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, 2, 72, 5, 180, 0);
        var p = new BlockPos(0,70,0);
        for (int x=-5; x<=12; x++) for (int z=-6; z<=6; z++)
            level.setBlockAndUpdate(p.offset(x,-1,z), Blocks.STONE.defaultBlockState());
        var blocks = List.of(p, p.east(), p.east(2), p.east(3), p.east(4));
        for (var block : blocks) level.setBlockAndUpdate(block, (block.equals(p)
                ? dev.sablelife.SableLife.HEART.get() : Blocks.IRON_BLOCK).defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level,p,blocks,new BoundingBox3i(0,70,0,4,70,0));
        bodyId = body.getUniqueId();
        var core = (HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        var mark = ModuleAnchor.create(core, core.getBlockPos().east(4), Direction.EAST);
        var legacy = core.modules().add("sound");
        legacy.anchors(List.of(mark));
        legacy.edit("radius", 32, "");
        legacy.edit("volume", .1, "");
        legacy.edit("approach", 0, SOUND);
        legacyId = legacy.id();
        var delayed = core.modules().add("sound");
        delayed.anchors(List.of(mark));
        delayed.edit("radius", 32, "");
        var rows = dev.sablelife.sound.SoundTimeline.legacy("approach", SOUND, .1, 1, 32);
        rows.edit("start", rows.rows().getFirst().id(), 2, "");
        rows.edit("copy", rows.rows().getFirst().id(), 0, "");
        rows.edit("start", rows.rows().getLast().id(), 3, "");
        delayed.soundTimeline("approach", rows);
        delayedId = delayed.id();
        core.modules().load(core.modules().save());
        var initial = mark.world(core, false);
        core.tryActivate(player);
        core.modules().tick(core);
        ModuleAudio.play(level, fixedId, dev.sablelife.sound.SoundTimeline.legacy("blastSound", SOUND, .1, 1, 32), initial);
        System.out.println("AUDIO_TRIGGER emitted=" + core.modules().events().emittedSounds() + " origin=" + initial);
        original = initial;
    }

    private static SoundInstance voice(UUID id) throws Exception {
        var field = ModuleSoundClient.class.getDeclaredField("voices");
        field.setAccessible(true);
        var voices = (Map<?,?>)field.get(null);
        if (!(voices.get(id) instanceof List<?> list) || list.isEmpty()) return null;
        if (list.size() != 1) throw new AssertionError("Repeated playback");
        var first = list.getFirst();
        var sound = first.getClass().getDeclaredMethod("sound");
        sound.setAccessible(true);
        return (SoundInstance)sound.invoke(first);
    }

    private static void check(UUID id, Vec3 expected) throws Exception {
        var sound = voice(id);
        if (sound == null || sound.isLooping()) throw new AssertionError("Missing or looping cue " + id);
        var point = new Vec3(sound.getX(),sound.getY(),sound.getZ());
        if (point.distanceTo(expected) > .05) throw new AssertionError("Expected " + expected + " got " + point);
    }

    private static void move(MinecraftServer server, boolean turn) {
        var level = server.overworld();
        var part = (dev.ryanhcode.sable.sublevel.ServerSubLevel) SubLevelContainer.getContainer(level).getSubLevel(bodyId);
        var pose = part.logicalPose();
        SubLevelPhysicsSystem.get(level).getPipeline().teleport(part,
                new Vector3d(pose.position()).add(turn ? 0 : 4, 0, 0), new Quaterniond().rotateY(turn ? Math.PI/2 : 0));
    }

 @SubscribeEvent public static void tick(ClientTickEvent.Post event)throws Exception{
  if(!Boolean.getBoolean("sablelife.attachedAudioCheck"))return;var mc=Minecraft.getInstance();
  if(!started){if(mc.getOverlay()!=null||mc.screen==null)return;started=true;mc.options.pauseOnLostFocus=false;var rules=new GameRules();rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);mc.createWorldOpenFlows().createFreshLevel("audio-follow-"+System.currentTimeMillis(),new LevelSettings("Isolated audio test",GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT),new WorldOptions(1234,false,false),access->access.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions(),mc.screen);return;}
  if(mc.level==null||mc.player==null||mc.getSingleplayerServer()==null||mc.getOverlay()!=null)return;

        var server = mc.getSingleplayerServer();
        if (++ticks == 15) {
            readFixtures();
            server.execute(() -> build(server));
        }
        if (ticks > 240) throw new AssertionError("Timed out waiting for actual approach playback");
        if (original == null || mc.screen != null) return;
        if (received == 0) {
            if (voice(legacyId) == null) return;
            received = ticks;
            MovingSlashAudioCheck.run();
        }
        int age = ticks - received;
        if (age == 3) server.execute(() -> move(server, false));
        if (age == 20) server.execute(() -> move(server, true));
        if (age < 39 && voice(delayedId) != null) throw new AssertionError("Early delayed sound");
        if (age == 17 || age == 37 || age == 42 || age == 55) {
            var part = SubLevelContainer.getContainer(mc.level).getSubLevel(bodyId);
            var expected = part.logicalPose().transformPosition(part.getPlot().getCenterBlock().east(4).getCenter());
            if (age == 17 && expected.x - original.x < 3) throw new AssertionError("No translation");
            if (age > 20 && age < 55 && Math.abs(expected.z - original.z) < 1) throw new AssertionError("No rotation");
            check(legacyId, expected);
            check(fixedId, original);
            if (age >= 42) check(delayedId, expected);
            if (age == 55 && expected.x - original.x < 7) throw new AssertionError("No motion after delay");
            System.out.println("AUDIO_FOLLOW age=" + age + " marker=" + expected + " fixed=" + original);
        }
        if (age == 44) server.execute(() -> move(server, false));
        if (age == 57) server.execute(() -> {
            for (var id : List.of(legacyId,delayedId,fixedId)) ModuleAudio.stop(server.overworld(), id);
        });
        if (age == 68) {
            for (var id : List.of(legacyId,delayedId,fixedId))
                if (voice(id) != null) throw new AssertionError("Uncleared voice");
            System.out.println("AUDIO_FOLLOW_PASS legacy approach, translation, rotation, delayed layer, fixed point, stop");
            mc.stop();
        }
    }
}
