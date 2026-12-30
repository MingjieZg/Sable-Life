package dev.sablelife.testing;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.item.CommandWandItem;
import dev.sablelife.item.WandFleet;
import dev.sablelife.module.ModuleLinearMovement;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.item.CommandWandItem.Input;
import dev.sablelife.item.CommandWandItem.Operation;
import dev.sablelife.module.CommandTarget;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import java.util.List;

@GameTestHolder("sablelife_control_tests")
@PrefixGameTestTemplate(false)
public final class CommandWandLifeGameTests {
    @GameTest(template = "combat", batch = "command_wand_defaults")
    public static void weaponFollowDefaultsOnAndPreservesSavedOff(GameTestHelper h) {
        var wand = SableLife.COMMAND_WAND.get();
        var plainStack = new ItemStack(wand);
        h.assertTrue(CommandWandItem.enabledModulesMask(plainStack) == CommandTarget.SUPPORTED_MODULES
                        && CommandWandItem.enabledModulesMask(wand.getDefaultInstance()) == CommandTarget.SUPPORTED_MODULES,
                "Weapon follow was disabled on a fresh wand");
        CustomData.update(DataComponents.CUSTOM_DATA, plainStack,
                tag -> tag.putInt("SableLifeCommandModules", CommandTarget.ALL_MODULES));
        var reloaded = ItemStack.parseOptional(h.getLevel().registryAccess(),
                (net.minecraft.nbt.CompoundTag) plainStack.save(h.getLevel().registryAccess()));
        h.assertTrue(CommandWandItem.enabledModulesMask(reloaded) == CommandTarget.ALL_MODULES,
                "Reloading a saved wand re-enabled weapon follow");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "command_wand_life")
    public static void wandTargetsAttachedBlocksWithoutHitboxes(GameTestHelper h) {
        var level = h.getLevel();
        var sourcePos = h.absolutePos(new BlockPos(3, 40, 3));
        var targetPos = h.absolutePos(new BlockPos(8, 40, 3));
        placeCore(level, sourcePos);
        placeCore(level, targetPos);
        var player = TestActors.creative(level);
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(SableLife.COMMAND_WAND.get()));
        aim(player, sourcePos.getCenter());
        player.setShiftKeyDown(true);
        h.assertTrue(send(h, player, Operation.BIND), "Could not bind the source core");
        player.setShiftKeyDown(false);
        var source = assemble(h, sourcePos);
        var target = assemble(h, targetPos);
        h.assertTrue(source.activateForRespawn(), "Could not activate the source core");
        h.runAfterDelay(4, () -> verifyTarget(h, player, source, target));
    }

    private static void verifyTarget(GameTestHelper h, ServerPlayer player, HeartBlockEntity source, HeartBlockEntity target) {
        var level = h.getLevel();
        var targetBlock = target.getBlockPos().east();
        aim(player, SableBodyProbe.toWorld(level, targetBlock.getCenter()));
        var selection = CommandWandItem.pick(player);
        h.assertTrue(selection.block().getBlockPos().equals(targetBlock) && selection.entity() == null,
                "The test ray did not hit the non-core structure block");
        h.assertTrue(!send(h, player, Operation.ENTITY), "Accepted a dormant Life");
        h.assertTrue(target.activateForRespawn(), "Could not activate the target core");
        h.runAfterDelay(4, () -> verifyActivatedTarget(h, player, source, target));
    }

    private static void verifyActivatedTarget(GameTestHelper h, ServerPlayer player,
                                              HeartBlockEntity source, HeartBlockEntity target) {
        var level = h.getLevel();
        aim(player, SableBodyProbe.toWorld(level, target.getBlockPos().east().getCenter()));
        h.assertTrue(send(h, player, Operation.ENTITY), "Could not command a Life without entity hitboxes");

        var order = source.modules().commandTarget().current(level);
        h.assertTrue(target.creatureId().equals(order.lifeId()) && target.health().current() == target.health().maximum(),
                "Command stored the wrong Life or damaged it");
        h.assertTrue(target.creatureId().equals(source.modules().commandTarget().weaponTarget(level)),
                "A fresh wand's left-click order did not reach weapon targeting");
        h.runAfterDelay(4, () -> {
            aim(player, SableBodyProbe.toWorld(level, source.getBlockPos().east().getCenter()));
            h.assertTrue(!send(h, player, Operation.ENTITY) && source.modules().commandTarget().current(level) == order,
                    "Selecting the bound Life replaced the current order");

            var oldPosition = order.resolve(level, false).point();
            var body = (ServerSubLevel) Sable.HELPER.getContaining(level, target.getBlockPos());
            SubLevelPhysicsSystem.get(level).getPipeline().teleport(body,
                    new Vector3d(body.logicalPose().position()).add(5, 0, 0), new Quaterniond(body.logicalPose().orientation()));
            h.assertTrue(order.resolve(level, false).point().distanceTo(oldPosition.add(5, 0, 0)) < 1e-4,
                    "Life order did not follow the target's world position");
            h.assertTrue(target.resetForCreative(player) && source.modules().commandTarget().current(level) == null,
                    "Releasing the target retained the Life order");
            h.succeed();
        });
    }

    private static void placeCore(net.minecraft.server.level.ServerLevel level, BlockPos pos) {
        level.setBlockAndUpdate(pos.below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos.east().below(), Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(pos, SableLife.HEART.get().defaultBlockState());
        level.setBlockAndUpdate(pos.east(), Blocks.IRON_BLOCK.defaultBlockState());
    }

    private static HeartBlockEntity assemble(GameTestHelper h, BlockPos pos) {
        var level = h.getLevel();
        var bounds = new BoundingBox3i(pos.getX(), pos.getY(), pos.getZ(), pos.getX() + 1, pos.getY(), pos.getZ());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, pos, List.of(pos, pos.east()), bounds);
        return (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
    }

    private static void aim(ServerPlayer player, Vec3 point) {
        player.setPos(point.add(0, -player.getEyeHeight(), 3));
        player.setYRot(180);
        player.setXRot(0);
    }

    private static boolean send(GameTestHelper h, ServerPlayer player, Operation operation) {
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            var request = new Input(operation, 0);
            Input.CODEC.encode(buffer, request);
            var decoded = Input.CODEC.decode(buffer);
            h.assertTrue(request.equals(decoded) && buffer.readableBytes() == 0, "Command packet failed to round-trip");
            return CommandWandItem.handle(player, decoded);
        } finally {
            buffer.release();
        }
    }
    @GameTest(template="combat",batch="fleet_roundtrip")
    public static void fleetRoundTrip(GameTestHelper h) {
        var wand=new ItemStack(SableLife.COMMAND_WAND.get());
        var original=new net.minecraft.nbt.CompoundTag();
        original.putUUID("Core",java.util.UUID.randomUUID());
        original.putString("Dimension","minecraft:overworld");
        CustomData.update(DataComponents.CUSTOM_DATA,wand,t->t.put("SableLifeCommandCore",original));
        var rows=WandFleet.read(wand);
        h.assertTrue(rows.size()==1 && !rows.getFirst().getBoolean("Off") && CommandWandItem.enabledModulesMask(wand)==15,"legacy defaults");
        var buf=new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            var rename=new WandFleet.Rename(0,rows.hashCode(),8,"组".repeat(24));
            WandFleet.Rename.CODEC.encode(buf,rename);
            h.assertTrue(rename.equals(WandFleet.Rename.CODEC.decode(buf)),"Rename codec");
            boolean rejected=false;
            try { WandFleet.Rename.CODEC.encode(buf,new WandFleet.Rename(0,0,8,"z".repeat(25))); }
            catch(io.netty.handler.codec.EncoderException expected){ rejected=true; }
            buf.clear();
            h.assertTrue(rejected,"Oversized name");
            var set=new WandFleet.Request(0,rows.hashCode(),WandFleet.GROUP,0,2);
            WandFleet.Request.CODEC.encode(buf,set);
            h.assertTrue(WandFleet.edit(rows,WandFleet.Request.CODEC.decode(buf)) && !WandFleet.edit(rows,set),"replayed edit");
            h.assertTrue(!WandFleet.edit(rows,new WandFleet.Request(0,rows.hashCode(),WandFleet.GROUP,0,9)),"invalid group");
            h.assertTrue(!WandFleet.edit(rows,new WandFleet.Request(0,rows.hashCode(),WandFleet.REMOVE,8,0)),"invalid row");
            var max=new WandFleet.Snapshot(0,rows.hashCode(),java.util.Collections.nCopies(16,new WandFleet.Info("A".repeat(128),0,1,1)));
            WandFleet.Snapshot.CODEC.encode(buf,max);
            h.assertTrue(max.equals(WandFleet.Snapshot.CODEC.decode(buf)) && buf.readableBytes()==0,"status packet");
            buf.writeByte(0).writeInt(0).writeByte(17);
            try { WandFleet.Snapshot.CODEC.decode(buf); throw new AssertionError("oversized list"); }
            catch(IllegalArgumentException expected) {}
        } finally {buf.release();}
        h.succeed();
    }

    @GameTest(template="combat",batch="fleet_capacity",timeoutTicks=80)
    public static void fullFleetOrders(GameTestHelper h) {
        var level = h.getLevel();
        var player = TestActors.creative(level);
        var wand = SableLife.COMMAND_WAND.get().getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND,wand);
        var cores = new java.util.ArrayList<HeartBlockEntity>();
        player.setShiftKeyDown(true);
        for (int i=0; i<16; i++) {
            var pos = h.absolutePos(new BlockPos(1+i%4*4, 42, 1+i/4*4));
            placeCore(level, pos);
            aim(player, pos.getCenter());
            h.assertTrue(send(h,player,Operation.BIND), "binding " + i);
            var core = assemble(h,pos);
            h.assertTrue(core.activateForRespawn(), "activating " + i);
            cores.add(core);
        }
        var extra = h.absolutePos(new BlockPos(2, 50, 3));
        placeCore(level,extra);
        aim(player,extra.getCenter());
        h.assertTrue(!send(h,player,Operation.BIND) && WandFleet.read(wand).size()==16, "overflow");
        player.setShiftKeyDown(false);
        var ground = extra.south(6);
        level.setBlockAndUpdate(ground,Blocks.STONE.defaultBlockState());
        h.runAfterDelay(5,()->{
            aim(player,ground.getCenter());
            long before=System.nanoTime();
            boolean accepted=send(h,player,Operation.DESTINATION);
            System.out.println("FLEET_16_ORDER_NS " + (System.nanoTime()-before));
            h.assertTrue(accepted, "16 waypoints");
            for(var c:cores) {
                var order=c.modules().commandTarget().current(level,CommandTarget.LINEAR_MOVEMENT);
                h.assertTrue(order!=null && ground.above().equals(order.destination()), "missing waypoint");
            }
            var rows=WandFleet.read(wand);
            for (int i=0; i<rows.size(); i++) rows.get(i).putInt("Group",i%8+1);
            h.assertTrue(WandFleet.edit(rows,new WandFleet.Request(0,rows.hashCode(),WandFleet.PICK,0,8)), "G8");
            var list=new net.minecraft.nbt.ListTag();
            list.addAll(rows);
            CustomData.update(DataComponents.CUSTOM_DATA,wand,t->t.put("SableLifeCommandCores",list));
        });
        h.runAfterDelay(12,()->{
            var pig=net.minecraft.world.entity.EntityType.PIG.create(level);
            pig.setPos(ground.getCenter().add(0,3,0));
            level.addFreshEntity(pig);
            aim(player,pig.getBoundingBox().getCenter());
            h.assertTrue(send(h,player,Operation.ENTITY), "group command");
            for(int i=0;i<cores.size();i++){
                var orders=cores.get(i).modules().commandTarget();
                h.assertTrue(pig.getUUID().equals(orders.weaponTarget(level)) == (i%8==7), "wrong G8 recipient " + i);
                h.assertTrue(orders.current(level,CommandTarget.LINEAR_MOVEMENT).destination().equals(ground.above()), "lost destination");
            }
            pig.discard();
            h.succeed();
        });
    }

    @GameTest(template="combat",batch="fleet_focus",timeoutTicks=60)
    public static void twoUnitsShareFireAndMove(GameTestHelper h) {
        var level=h.getLevel();
        var player=TestActors.creative(level);
        var stack=SableLife.COMMAND_WAND.get().getDefaultInstance();
        player.setItemInHand(InteractionHand.MAIN_HAND,stack);
        var cores=new java.util.ArrayList<HeartBlockEntity>();
        for(int i=0;i<2;i++){
            var pos=h.absolutePos(new BlockPos(3+i*7,40,3));
            placeCore(level,pos);
            aim(player,pos.getCenter());
            player.setShiftKeyDown(true);
            h.assertTrue(send(h,player,Operation.BIND) && send(h,player,Operation.BIND),"bind");
            player.setShiftKeyDown(false);
            var core=assemble(h,pos);
            cores.add(core);
            for(String type:List.of("sensor","gun")){
                var m=core.modules().add(type);
                m.anchors(List.of(dev.sablelife.module.ModuleAnchor.create(core,core.getBlockPos(),net.minecraft.core.Direction.SOUTH)));
                m.edit("trigger",type.equals("sensor")?0:2,"");
                m.edit("target",1,"");m.edit("radius",20,"");m.edit("targetRange",20,"");
                m.edit("shotAim",1,"");m.edit("lineOfSight",0,"");
            }
            h.assertTrue(core.activateForRespawn(),"activate");
        }
        h.assertTrue(WandFleet.read(stack).size()==2,"duplicate binding");
        var reload=ItemStack.parseOptional(level.registryAccess(),(net.minecraft.nbt.CompoundTag)stack.save(level.registryAccess()));
        h.assertTrue(WandFleet.read(stack).equals(WandFleet.read(reload)),"reload");
        player.setItemInHand(InteractionHand.MAIN_HAND,reload);
        var base=h.absolutePos(new BlockPos(6,40,3)).getCenter();
        var closer=net.minecraft.world.entity.EntityType.PIG.create(level);
        var far=net.minecraft.world.entity.EntityType.PIG.create(level);
        for(var pig:List.of(closer,far)){
            pig.setNoAi(true);pig.setNoGravity(true);
            pig.setPos(base.add(0,-.45,pig==closer?3:9));level.addFreshEntity(pig);
        }
        // Keep the focus target alive through the volley for the subsequent movement check.
        far.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(200);
        far.setHealth(200);
        int[] masks={CommandTarget.TARGET_SENSOR,CommandTarget.WEAPON_TARGETING,CommandTarget.SUPPORTED_MODULES};
        for(int i=0;i<3;i++){
            int mask=masks[i];
            h.runAfterDelay(5+5*i,()->{
                aim(player,far.getBoundingBox().getCenter());
                h.assertTrue(CommandWandItem.handle(player,Input.settings(5,mask)) && send(h,player,Operation.ENTITY),"focus "+mask);
                for(var c:cores){
                    var sensor=c.modules().all().get(0);
                    var gun=c.modules().all().get(1);
                    var target=c.modules().events().sensorTarget(c,sensor.id());
                    h.assertTrue(target==((mask&CommandTarget.TARGET_SENSOR)!=0?far:closer),"sensor "+mask+" "+target);
                    if (mask == CommandTarget.TARGET_SENSOR) {
                        var move = new VirtualModule("linear_movement");
                        move.anchors(gun.anchors());
                        for (int mode=0; mode<=4; mode++) {
                            move.edit("moveAim", mode, "");
                            h.assertTrue(VirtualModule.load(move.save()).value("moveAim") == mode, "movement mode " + mode);
                        }
                        h.assertTrue(ModuleLinearMovement.plan(c, move) == null, "missing sensor acquired a target");
                        move.facingSensor(sensor.id());
                        move = VirtualModule.load(move.save());
                        var linked = ModuleLinearMovement.plan(c, move);
                        var point = far.getBoundingBox().getCenter();
                        h.assertTrue(linked != null && !linked.commanded()
                                && Math.abs(linked.goal().subtract(point).horizontalDistance()-2) < .01,
                                "linked sensor did not use commanded target + stop distance");
                    }
                    var from=dev.sablelife.module.ModuleCombat.nozzle(c,gun);
                    var dirs=dev.sablelife.module.ProjectileAim.directions(c,gun,from);
                    var expected=((mask&CommandTarget.WEAPON_TARGETING)!=0?far:closer).getBoundingBox().getCenter().subtract(from).normalize();
                    h.assertTrue(dirs.size()==1 && dirs.getFirst().dot(expected)>.99,"weapon "+mask+" "+dirs);
                    if (mask == CommandTarget.SUPPORTED_MODULES) {
                        gun.edit("trigger", 0, "");
                        gun.edit("arrows", 1, "");
                        new dev.sablelife.module.ModuleCombat().tick(c);
                        gun.edit("trigger", 2, "");
                        var shots = level.getEntitiesOfClass(dev.sablelife.attack.ModuleShot.class,
                                net.minecraft.world.phys.AABB.ofSize(from, 1, 1, 1));
                        h.assertTrue(shots.size() == 1 && shots.getFirst().getDeltaMovement().normalize().dot(expected) > .99,
                                "gun failed to fire at designated target");
                    }
                }
            });
        }
        var ground=BlockPos.containing(base.add(0,-1,7));
        var initial=new java.util.ArrayList<Vec3>();
        h.runAfterDelay(20,()->{
            level.setBlockAndUpdate(ground,Blocks.STONE.defaultBlockState());
            aim(player,ground.getCenter());
            h.assertTrue(send(h,player,Operation.DESTINATION),"move order");
            h.assertTrue(far.isAlive() && far.getHealth() < 200, "focus volley did not hit a surviving target");
            for(var c:cores){
                h.assertTrue(c.modules().events().sensorTarget(c,c.modules().all().getFirst().id())==far,"waypoint lost sensor order");
                h.assertTrue(far.getUUID().equals(c.modules().commandTarget().weaponTarget(level)), "waypoint lost weapon target");
                var move=TravelInterruptGameTests.movement(c,net.minecraft.core.Direction.NORTH,true);
                c.modules().changed();
                initial.add(dev.sablelife.module.ModuleArena.corePosition(c));
                var plan=dev.sablelife.module.ModuleLinearMovement.plan(c,move);
                h.assertTrue(plan!=null && plan.delta().z>0,"movement did not turn");
            }
        });
        h.runAfterDelay(25, () -> {
            aim(player, closer.getBoundingBox().getCenter());
            h.assertTrue(send(h,player,Operation.ENTITY), "ground then target");
            for (var c : cores) {
                var orders = c.modules().commandTarget();
                h.assertTrue(closer.getUUID().equals(orders.weaponTarget(level))
                        && closer.getUUID().equals(orders.sensorTarget(level)), "retarget did not update both");
                for (int bit : new int[]{CommandTarget.TARGET_ALIGNMENT, CommandTarget.LINEAR_MOVEMENT}) {
                    var waypoint = orders.current(level,bit);
                    h.assertTrue(waypoint != null && ground.above().equals(waypoint.destination())
                            && waypoint.expires() == level.getGameTime()+95, "retarget replaced or extended waypoint");
                }
            }
        });
        h.runAfterDelay(33,()->{
            for(int i=0;i<2;i++){
                var after=dev.sablelife.module.ModuleArena.corePosition(cores.get(i));
                h.assertTrue(after.z>initial.get(i).z+.2,"no movement "+after+" vs "+initial.get(i));
            }
            closer.discard();
            for (var c : cores) {
                var commands = c.modules().commandTarget();
                h.assertTrue(commands.sensorTarget(level) == null, "removed target retained");
                h.assertTrue(commands.current(level, CommandTarget.LINEAR_MOVEMENT) != null, "target death cancelled waypoint");
                commands.entity(far, level.getGameTime()+20, CommandTarget.SUPPORTED_MODULES);
                commands.destination(ground, level.getGameTime());
                h.assertTrue(commands.current(level, CommandTarget.LINEAR_MOVEMENT).entity()==far, "waypoint expiry lost target");
                commands.entity(far, level.getGameTime(), CommandTarget.SUPPORTED_MODULES);
                h.assertTrue(commands.sensorTarget(level) == null && commands.current(level) == null, "expired order retained");
            }
            h.succeed();
        });
    }
}
