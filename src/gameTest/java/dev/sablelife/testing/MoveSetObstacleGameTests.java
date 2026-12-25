package dev.sablelife.testing;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.MarkingSessions;
import dev.sablelife.module.ModuleMoveSet;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.MoveRules;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class MoveSetObstacleGameTests {
    private record Fixture(HeartBlockEntity heart, ServerPlayer editor, VirtualModule table, VirtualModule turn,
                           BlockPos faceBlock, BlockPos wall, BlockPos ledge) {}

    @GameTest(template = "combat", batch = "moveset_obstacle_geometry")
    public static void RaisedObstacleUsesTerrainAndRetainsItsMarkAfterDamageAndRotation(GameTestHelper h) {
        var f = fixture(h);
        var level = h.getLevel();
        var runtime = new ModuleMoveSet();
        var savedMark = f.table().moveSet().get(0).config().obstacleMark();
        var reloaded = VirtualModule.load(f.table().save()).moveSet().get(0).config();
        h.assertTrue(savedMark.equals(reloaded.obstacleMark()), "Saving the move changed its marked origin");
        level.setBlockAndUpdate(f.faceBlock(), Blocks.AIR.defaultBlockState());
        f.heart().tryActivate(f.editor());
        h.assertTrue(f.heart().operational(), "Core did not activate after removing the marked block");

        level.setBlockAndUpdate(f.ledge(), Blocks.STONE.defaultBlockState());
        var cow = EntityType.COW.create(level);
        cow.setNoAi(true);
        cow.setNoGravity(true);
        cow.setPos(f.wall().getCenter());
        level.addFreshEntity(cow);
        runtime.tick(f.heart());
        h.assertTrue(!runtime.powered(f.turn().id()), "Low ledge or a living entity counted as obstacle terrain");
        cow.discard();
        level.setBlockAndUpdate(f.ledge(), Blocks.AIR.defaultBlockState());

        var body = (ServerSubLevel) Sable.HELPER.getContaining(level, f.heart().getBlockPos());
        var core = f.heart().getBlockPos().getCenter();
        // Place the old-direction target toward the far end so it cannot clip the rotated box's width.
        var oldWall = BlockPos.containing(body.logicalPose().transformPosition(core.add(4.5, 2.25, 0)));
        RigidBodyHandle.of(body).teleport(new Vector3d(body.logicalPose().position()),
                new Quaterniond().rotationY(Math.PI / 2));
        h.runAfterDelay(3, () -> {
            var pivot = body.logicalPose().transformPosition(core);
            var east = body.logicalPose().transformPosition(core.add(1, 0, 0)).subtract(pivot);
            h.assertTrue(east.z < -.9, "Sable did not apply the fixture's quarter turn");
            runtime.tick(f.heart());
            h.assertTrue(!runtime.powered(f.turn().id()), "The rotated fixture began with terrain in the detection box");
            level.setBlockAndUpdate(oldWall, Blocks.STONE.defaultBlockState());
            runtime.tick(f.heart());
            h.assertTrue(!runtime.powered(f.turn().id()), "The mark stayed fixed in its old world direction");

            level.setBlockAndUpdate(oldWall, Blocks.AIR.defaultBlockState());
            var rotatedWall = BlockPos.containing(body.logicalPose().transformPosition(core.add(4.5, 2.25, 0)));
            level.setBlockAndUpdate(rotatedWall, Blocks.STONE.defaultBlockState());
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(f.turn().id()) && runtime.target(f.turn().id()) == null,
                    "The rotated obstacle required a target or lost its destroyed marker");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_obstacle_interrupt")
    public static void InterruptReplacesWalkingAndRearmsOnlyAfterTerrainClears(GameTestHelper h) {
        var f = fixture(h);
        var walk = addWalk(h, f, 5, 1);
        var runtime = new ModuleMoveSet();
        edit(h, f, "dispatchInterrupt", 1, "0");
        f.heart().tryActivate(f.editor());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(walk.id()), "Walking move did not start without an obstacle");
        h.getLevel().setBlockAndUpdate(f.wall(), Blocks.STONE.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(f.turn().id()) && !runtime.powered(walk.id()),
                "Obstacle move did not interrupt the current action");

        h.runAfterDelay(3, () -> {
            runtime.tick(f.heart());
            h.assertTrue(!runtime.powered(f.turn().id()), "Obstacle action outlived its timeline");
        });
        h.runAfterDelay(5, () -> {
            var level = h.getLevel();
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(walk.id()) && !runtime.powered(f.turn().id()),
                    "A continuous obstruction repeatedly interrupted walking");
            level.setBlockAndUpdate(f.wall(), Blocks.AIR.defaultBlockState());
            runtime.tick(f.heart());
            level.setBlockAndUpdate(f.wall(), Blocks.STONE.defaultBlockState());
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(f.turn().id()) && !runtime.powered(walk.id()),
                    "The obstacle move did not rearm when the detection region cleared");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_obstacle_interrupt")
    public static void OrdinaryObstaclePriorityWaitsForTheActionAndRest(GameTestHelper h) {
        var f = fixture(h);
        var walk = addWalk(h, f, .1, 3);
        var runtime = new ModuleMoveSet();
        f.heart().tryActivate(f.editor());
        runtime.tick(f.heart());
        h.getLevel().setBlockAndUpdate(f.wall(), Blocks.STONE.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(walk.id()) && !runtime.powered(f.turn().id()),
                "Priority alone interrupted walking");
        h.runAfterDelay(3, () -> {
            runtime.tick(f.heart());
            h.assertTrue(!runtime.powered(walk.id()) && !runtime.powered(f.turn().id()),
                    "Priority alone bypassed rest");
        });
        h.runAfterDelay(6, () -> {
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(f.turn().id()), "Obstacle move did not win after rest");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_obstacle_settings")
    public static void IgnoreClearsSpentObstacleWithoutChangingItsMark(GameTestHelper h) {
        var f = fixture(h);
        var mark = f.table().moveSet().get(0).config().obstacleMark();
        var runtime = new ModuleMoveSet();
        f.heart().tryActivate(f.editor());
        h.getLevel().setBlockAndUpdate(f.wall(), Blocks.STONE.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(f.turn().id()), "Fixture did not consume the obstacle");

        f.table().edit("ignoreConditions", 1, "");
        runtime.tick(f.heart());
        f.table().edit("ignoreConditions", 0, "");
        runtime.tick(f.heart());
        h.runAfterDelay(3, () -> {
            runtime.tick(f.heart());
            h.assertTrue(!runtime.powered(f.turn().id()), "Ignore shortened the obstacle move's timeline or rest");
        });
        h.runAfterDelay(5, () -> {
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(f.turn().id()) && mark.equals(f.table().moveSet().get(0).config().obstacleMark()),
                    "Restoring the condition kept its obsolete consumption or lost its saved geometry");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_obstacle_settings")
    public static void ObstacleSettingsValidateBoundsAndDiscardStaleEdits(GameTestHelper h) {
        var f = fixture(h);
        var revision = f.heart().modules().revision();
        h.assertTrue(request(h, f, f.editor(), revision, "dispatchObstacleDistance", 64, "0"),
                "The maximum detection distance was rejected");
        h.assertTrue(!request(h, f, f.editor(), revision, "obstacle_clear", 0, "0"),
                "A stale revision cleared a committed mark");
        h.assertTrue(!request(h, f, f.editor(), revision + 1, "dispatchObstacleDistance", 64.25, "0"),
                "An out-of-range detection distance was accepted");
        var denied = TestActors.creative(h.getLevel());
        denied.setPos(f.editor().position());
        denied.setGameMode(GameType.SPECTATOR);
        h.assertTrue(!request(h, f, denied, revision + 1, "obstacle_clear", 0, "0"),
                "Spectator could clear the obstacle mark");
        var rules = f.table().moveSet().get(0).config();
        h.assertTrue(rules.value("dispatchObstacleDistance") == 64 && rules.obstacleMark() != null,
                "A rejected edit changed obstacle settings");

        h.assertTrue(MoveRules.load(rules.save()).value("dispatchObstacleDistance") == 64, "Extended distance lost on reload");
        var legacy = rules.save();
        legacy.getCompound("Settings").putDouble("dispatchObstacleDistance",32);
        h.assertTrue(MoveRules.load(legacy).value("dispatchObstacleDistance") == 32, "Legacy distance changed");
        legacy.remove("ObstacleMark");
        legacy.getCompound("Settings").getAllKeys().stream().filter(MoveRules::obstacleField).toList()
                .forEach(key -> legacy.getCompound("Settings").remove(key));
        var loaded = MoveRules.load(legacy);
        h.assertTrue(!loaded.obstacleEnabled() && loaded.obstacleMark() == null && loaded.value("dispatchInterrupt") == 0,
                "A pre-obstacle move gained an active obstacle condition");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "moveset_roaming")
    public static void RoamingCanInterruptOnTerrainWithoutTargetOrDamage(GameTestHelper h) {
        var f = fixture(h);
        var level = h.getLevel();
        var walk = f.heart().modules().add("wireless_redstone");
        edit(h, f, "add", 0, "");
        edit(h, f, "action_add", 0, "1|" + walk.id());
        edit(h, f, "action_duration", 3, "1|0");
        edit(h, f, "dispatchCooldown", 0, "1");
        edit(h, f, "phaseUpper", 1, "0");
        edit(h, f, "dispatchStageLimit", 1, "0");
        edit(h, f, "dispatchTargetGate", 1, "0");
        h.assertTrue(property(h,f,"ignoreConditions",2),
                "Could not allow terrain while ignoring other conditions");
        edit(h, f, "dispatchInterrupt", 1, "0");
        var runtime = new ModuleMoveSet();
        f.heart().tryActivate(f.editor());
        level.setBlockAndUpdate(f.ledge(), Blocks.STONE.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(walk.id()) && !runtime.powered(f.turn().id()),
                "Wandering needed a target or treated the low step as a wall");
        h.assertTrue(runtime.snapshot(f.table(),f.heart()).getList("Rows",10).getCompound(0)
                .getString("Status").equals("conditions"),"Unobstructed turn displayed as eligible");
        level.setBlockAndUpdate(f.wall(), Blocks.STONE.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(f.turn().id()) && !runtime.powered(walk.id()),
                "Obstacle did not interrupt walking independently of target and damage");
        h.runAfterDelay(3, () -> {
            runtime.tick(f.heart());
            h.assertTrue(!runtime.powered(f.turn().id()), "Turn ran past its timeline");
        });
        h.runAfterDelay(5, () -> {
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(walk.id()) && !runtime.powered(f.turn().id()),
                    "One continuous wall contact interrupted twice");
            level.setBlockAndUpdate(f.wall(), Blocks.AIR.defaultBlockState());
            runtime.tick(f.heart());
            level.setBlockAndUpdate(f.wall(), Blocks.STONE.defaultBlockState());
            runtime.tick(f.heart());
            h.assertTrue(runtime.powered(f.turn().id()), "Obstacle was not rearmed after clearance");
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "moveset_roaming_settings")
    public static void RoamingPreservesOldTablesAndUnlocksReactions(GameTestHelper h) {
        var f = fixture(h);
        var table = f.table();
        var mark = table.moveSet().get(0).config().obstacleMark();
        h.assertTrue(property(h,f,"ignoreConditions",1),"Could not enable Ignore");
        var legacy = table.save();
        var old = VirtualModule.load(legacy);
        h.assertTrue(ModuleMoveSet.ignoresConditions(old) && old.value("ignoreConditions")==1
                && ModuleMoveSet.ruleLocked(old,"dispatchObstacle",false)
                && mark.equals(old.moveSet().get(0).config().obstacleMark()),"Old table enabled dormant geometry");
        for (double value : new double[]{-1,.5,3,Double.NaN}) {
            h.assertTrue(!property(h,f,"ignoreConditions",value),"Invalid selection mode accepted");
        }
        h.assertTrue(property(h,f,"ignoreConditions",2),"Could not retain terrain");
        edit(h,f,"obstacle_clear",0,"0");
        edit(h,f,"dispatchObstacle",0,"0");
        h.assertTrue(property(h,f,"ignoreConditions",0),"Could not restore full checks");
        edit(h,f,"dispatchStageLimit",1,"0");
        h.assertTrue(property(h,f,"ignoreConditions",2),"Could not skip phases");
        h.assertTrue(ModuleMoveSet.ruleLocked(table,table.moveSet().get(0),"dispatchInterrupt",false)
                && !request(h,f,f.editor(),f.heart().modules().revision(),"dispatchInterrupt",1,"0"),
                "Ignored phase alone enabled interruption");
        edit(h,f,"dispatchObstacle",1,"0");
        edit(h,f,"dispatchObstacleDistance",6.25,"0");
        edit(h,f,"obstacle_mark",0,"0");
        h.assertTrue(MarkingSessions.select(f.editor(),f.faceBlock(),Direction.EAST),"Roaming mark rejected");
        edit(h,f,"obstacle_preview",0,"0");
        for (var key : List.of("dispatchTargetGate","target","dispatchFar","lineOfSight","inheritMoveTarget",
                "phaseLower","phaseUpper","dispatchStageLimit")) {
            h.assertTrue(!request(h,f,f.editor(),f.heart().modules().revision(),key,0,"0"),"Unlocked " + key);
        }
        var saved = table.save();
        var restored = VirtualModule.load(saved);
        h.assertTrue(restored.value("ignoreConditions")==2 && restored.save().equals(saved)
                && mark.equals(restored.moveSet().get(0).config().obstacleMark()),"Terrain settings lost on reload");
        h.assertTrue(property(h,f,"ignoreConditions",1) && ModuleMoveSet.ruleLocked(table,"obstacle_mark",false),
                "Switch did not lock the saved obstacle");
        f.heart().tryActivate(f.editor());
        var runtime = new ModuleMoveSet();
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(f.turn().id()), "Original Ignore mode still tests terrain");
        h.succeed();
    }

    @GameTest(template="combat",batch="moveset_roaming_reactions")
    public static void RoamingStillChecksChannelDamageMotionAndPreviousResult(GameTestHelper h) {
        var f = fixture(h);
        var core = f.heart();
        var channel = core.wireless().add();
        h.assertTrue(channel >= 0 && core.wireless().channel(channel).set(6,3),"Could not configure channel");
        h.assertTrue(property(h,f,"ignoreConditions",2),"Could not select target-free mode");
        edit(h,f,"dispatchObstacle",0,"0");
        edit(h,f,"dispatchDamage",1,"0");
        edit(h,f,"dispatchDamageThreshold",5,"0");
        edit(h,f,"dispatchMotion",2,"0");
        edit(h,f,"dispatchSignalChannel",channel+1,"0");
        edit(h,f,"dispatchResult",4,"0");
        var walk = core.modules().add("wireless_redstone");
        edit(h,f,"add",0,"");
        edit(h,f,"action_add",0,"1|" + walk.id());
        edit(h,f,"action_duration",.2,"1|0");
        edit(h,f,"dispatchBusy",1,"1");
        edit(h,f,"dispatchRest",1,"1");
        edit(h,f,"dispatchInterrupt",1,"0");
        for (var key : List.of("dispatchDamage","dispatchSignalChannel","dispatchMotion","dispatchResult",
                "damage_mark","ground_preview",MoveRules.ADDON_CONDITION))
            h.assertTrue(!ModuleMoveSet.ruleLocked(f.table(),key,false),"Locked reaction " + key);
        core.tryActivate(f.editor());
        var runtime = new ModuleMoveSet();
        runtime.tick(core);
        h.assertTrue(!runtime.powered(f.turn().id()),"No signal or damage but reaction fired");
        core.wireless().programOutputs("test",java.util.Map.of(channel,15));
        // Speed needs consecutive samples, including the ticks before the walk finishes.
        h.runAfterDelay(1, () -> runtime.tick(core));
        h.runAfterDelay(3, () -> runtime.tick(core));
        h.runAfterDelay(4, () -> runtime.tick(core));
        h.runAfterDelay(2,()->{
            runtime.recordDamage(core,h.getLevel().getGameTime(),5);
            runtime.tick(core);
            h.assertTrue(!runtime.powered(f.turn().id()),"No completed move but previous-result check passed");
            h.assertTrue(runtime.powered(walk.id()),"Fallback move stopped before completion");
        });
        h.runAfterDelay(5,()->{
            runtime.tick(core);
            h.assertTrue(runtime.powered(f.turn().id()),"Completed move with channel, motion and damage was skipped: "
                    + runtime.snapshot(f.table(),core).getList("Rows",10).getCompound(0));
            h.succeed();
        });
    }

    private static boolean property(GameTestHelper h, Fixture f, String key, double value) {
        return request(h,f,f.editor(),f.heart().modules().revision(),"edit",key,value,"");
    }

    @GameTest(template = "combat", batch = "moveset_condition_return")
    public static void DistantMarksRestoreOnlyTheOriginalConditionsOnce(GameTestHelper h) {
        var f = fixture(h);
        var player = f.editor();
        var home = player.position();
        var heart = f.heart();
        var move = f.table().moveSet().get(0).config().id();
        assertDestination(h, f, "obstacle_tools");
        edit(h, f, "dispatchDamage", 1, "0");
        edit(h, f, "dispatchDamageScope", 1, "0");
        edit(h, f, "dispatchMotion", 6, "0");
        for (String kind : List.of("ground","damage","obstacle")) {
            for (var face : List.of(Direction.NORTH, Direction.EAST)) {
                edit(h, f, kind + "_mark", 0, "0");
                player.setPos(home.add(18, 0, 0));
                h.assertTrue(MarkingSessions.select(player, f.faceBlock(), face), "Distant mark rejected " + kind);
                h.assertTrue(!(player.containerMenu instanceof HeartDashboardMenu) && !heart.reopenLastPreview(player),
                        "Opened editor while out of range");
                player.setPos(home);
                heart.openLastEditor(player);
                assertDestination(h, f, kind + "_tools");
                h.assertTrue(!heart.reopenLastPreview(player), "Destination reused " + move);
            }
        }
        h.succeed();
    }

    private static void assertDestination(GameTestHelper h, Fixture f, String row) {
        h.assertTrue(f.editor().containerMenu instanceof HeartDashboardMenu, "Missing return menu for " + row);
        var data = ((HeartDashboardMenu) f.editor().containerMenu).snapshot();
        h.assertTrue(row.equals(data.getString("ConditionRow")) && f.table().id().equals(data.getUUID("Selected"))
                && f.table().moveSet().get(0).config().id().equals(data.getUUID("ConditionMove")), "Lost destination " + row);
    }

    @GameTest(template = "combat", batch = "moveset_extended_obstacle")
    public static void ExtendedObstacleUsesTheLastBlockButNotTheNextOne(GameTestHelper h) {
        var f = fixture(h);
        var level = h.getLevel();
        var runtime = new ModuleMoveSet();
        var end = f.wall().east(63);
        // The two-block-wide probe is centred on a block, so it touches both adjacent
        // rows. A missing chunk anywhere in the sweep makes the query incomplete.
        for (int cx = f.wall().getX() >> 4; cx <= (end.east().getX() >> 4); cx++) {
            for (int cz = (f.wall().getZ() - 1) >> 4; cz <= ((f.wall().getZ() + 1) >> 4); cz++) {
                level.getChunk(cx, cz);
            }
        }
        level.setBlockAndUpdate(end.east(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(end, Blocks.STONE.defaultBlockState());
        edit(h, f, "dispatchObstacleDistance", 32, "0");
        f.heart().tryActivate(f.editor());
        runtime.tick(f.heart());
        h.assertTrue(!runtime.powered(f.turn().id()), "Legacy probe reached 64 blocks");
        f.table().moveSet().get(0).config().edit("dispatchObstacleDistance",64,"");
        f.heart().modules().changed();
        level.setBlockAndUpdate(end, Blocks.AIR.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(!runtime.powered(f.turn().id()), "Extended probe reached the next block");
        level.setBlockAndUpdate(end, Blocks.STONE.defaultBlockState());
        runtime.tick(f.heart());
        h.assertTrue(runtime.powered(f.turn().id()), "Missed wall at block 64");
        level.setBlockAndUpdate(end, Blocks.AIR.defaultBlockState());
        level.setBlockAndUpdate(end.east(), Blocks.AIR.defaultBlockState());
        h.succeed();
    }

    private static Fixture fixture(GameTestHelper h) {
        var level = h.getLevel();
        var base = h.absolutePos(new BlockPos(4, 20, 4));
        var tower = base.east();
        var marked = tower.above(2);
        level.setBlockAndUpdate(base, SableLife.HEART.get().defaultBlockState());
        for (var pos : List.of(tower, tower.above(), marked, base.below(), tower.below()))
            level.setBlockAndUpdate(pos, Blocks.IRON_BLOCK.defaultBlockState());
        var bounds = new BoundingBox3i(base.getX(), base.getY(), base.getZ(), marked.getX(), marked.getY(), marked.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, base, List.of(base, tower, tower.above(), marked), bounds);
        var heart = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        var editor = new CorePreviewGameTests.MenuPlayer(level);
        editor.setPos(base.getCenter().add(-1, 0, 0));
        var turn = heart.modules().add("wireless_redstone");
        var table = heart.modules().add("move_set");
        var f = new Fixture(heart, editor, table, turn, heart.getBlockPos().east().above(2), base.east(2).above(2),
                base.east(2).above());
        edit(h, f, "add", 0, "");
        edit(h, f, "action_add", 0, "0|" + turn.id());
        edit(h, f, "action_duration", .1, "0|0");
        edit(h, f, "dispatchBusy", 1, "0");
        edit(h, f, "dispatchRest", 1, "0");
        edit(h, f, "dispatchCooldown", 0, "0");
        edit(h, f, "selection_mode", 1, "0");
        edit(h, f, "dispatchObstacle", 1, "0");
        edit(h, f, "obstacle_mark", 0, "0");
        h.assertTrue(MarkingSessions.select(editor, f.faceBlock(), Direction.EAST),
                "The authorized obstacle session rejected the tower face");
        return f;
    }

    private static VirtualModule addWalk(GameTestHelper h, Fixture f, double duration, int rest) {
        var heart = f.heart();
        var walk = heart.modules().add("wireless_redstone");
        var target = EntityType.COW.create(h.getLevel());
        target.setNoAi(true);
        target.setNoGravity(true);
        target.setPos(SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter()).add(0, 0, -3));
        h.getLevel().addFreshEntity(target);
        edit(h, f, "add", 0, "");
        edit(h, f, "action_add", 0, "1|" + walk.id());
        edit(h, f, "action_duration", duration, "1|0");
        edit(h, f, "dispatchBusy", 1, "1");
        edit(h, f, "dispatchRest", rest, "1");
        edit(h, f, "dispatchCooldown", 0, "1");
        edit(h, f, "target", 1, "1");
        edit(h, f, "dispatchFar", 8, "1");
        return walk;
    }

    private static void edit(GameTestHelper h, Fixture f, String key, double value, String args) {
        h.assertTrue(request(h, f, f.editor(), f.heart().modules().revision(), key, value, args),
                "Move Set editor rejected " + key);
    }

    private static boolean request(GameTestHelper h, Fixture f, ServerPlayer editor, int revision, String key, double value,
                                   String args) {
        return request(h,f,editor,revision,"move_set",key,value,args);
    }

    private static boolean request(GameTestHelper h, Fixture f, ServerPlayer editor, int revision, String operation,
                                   String key, double value, String args) {
        var menu = new HeartDashboardMenu(1, editor.getInventory(), f.heart());
        var action = new ModuleNetworking.Action(1, revision, f.table().id(), operation, key, value, args);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, action);
            var received = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(received.equals(action), "Move Set command changed in network serialization");
            return menu.action(editor, received.revision(), received.module(), received.operation(), received.key(),
                    received.value(), received.text());
        } finally {
            buffer.release();
        }
    }

    private MoveSetObstacleGameTests() {}
}
