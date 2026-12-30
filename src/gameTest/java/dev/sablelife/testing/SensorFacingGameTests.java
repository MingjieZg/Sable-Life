package dev.sablelife.testing;

import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.sable.SableBodyProbe;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.Cow;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("sablelife_sensor_facing_tests")
@PrefixGameTestTemplate(false)
public final class SensorFacingGameTests {
    @GameTest(template = "combat", batch = "sensor_radius_defaults")
    public static void RadiusDefaultOnlyAppliesToNewTargetSensors(GameTestHelper h) {
        var sensor = new HeartModules().add("sensor");
        h.assertTrue(sensor.value("radius") == 64 && VirtualModule.load(sensor.save()).value("radius") == 64,
                "New sensor should start and reload at 64 blocks");
        for (int radius : new int[]{1, 12, 37, 256}) {
            h.assertTrue(sensor.edit("radius", radius, "") && VirtualModule.load(sensor.save()).value("radius") == radius,
                    "Stored radius changed: " + radius);
        }
        var legacy = sensor.save();
        legacy.getCompound("Settings").remove("radius");
        h.assertTrue(VirtualModule.load(legacy).value("radius") == 12, "Missing legacy radius changed");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_facing_life")
    public static void OrdinaryCoreFollowsFarSensorTargetInsteadOfNearRearMob(GameTestHelper h) {
        sensorFollow(h, SableLife.HEART.get());
    }

    @GameTest(template = "combat", batch = "sensor_facing_control")
    public static void RedstoneCoreFollowsFarSensorTargetInsteadOfNearRearMob(GameTestHelper h) {
        sensorFollow(h, SableLife.REDSTONE_CORE.get());
    }

    @GameTest(template = "combat", batch = "sensor_facing_survival")
    public static void SurvivalCoreFollowsFarSensorTargetInsteadOfNearRearMob(GameTestHelper h) {
        sensorFollow(h, SableLife.SURVIVAL_LIFE_CORE.get());
    }

    private static void sensorFollow(GameTestHelper h, Block block) {
        var heart = fixture(h, block);
        var facing = heart.modules().add("auto_facing");
        facing.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos(), Direction.NORTH)));
        facing.edit("trigger", 0, "");
        facing.edit("facingSource", 1, "");
        facing.edit("facingRange", 1, "");
        var front = sensor(heart, Direction.NORTH);
        var rear = sensor(heart, Direction.SOUTH);
        facing.facingSensor(front.id());
        var author = TestActors.creative(h.getLevel());
        author.setPos(SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter()));
        if (heart.isSurvivalCore()) heart.depositSurvivalTokens(author,
                new net.minecraft.world.item.ItemStack(net.minecraft.world.item.Items.COPPER_INGOT, 10));
        heart.tryActivate(author);
        h.assertTrue(heart.operational(), "Core did not activate");
        var pivot = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var far = EntityType.COW.create(h.getLevel());
        far.setNoAi(true); far.setNoGravity(true); far.setPos(pivot.add(0, -far.getBbHeight() / 2, -20)); h.getLevel().addFreshEntity(far);
        var near = EntityType.COW.create(h.getLevel());
        near.setNoAi(true); near.setNoGravity(true); near.setPos(pivot.add(0, -near.getBbHeight() / 2, 3)); h.getLevel().addFreshEntity(near);
        try {
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == far,
                    "Auto facing ignored its sensor or applied its independent type/range");
            facing.facingSensor(rear.id());
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == near, "Wrong sensor was followed");
            facing.facingSensor(front.id());
            front.edit("sensorInvert", 1, ""); heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == far, "Inversion discarded a detected target");
            front.edit("enabled", 0, "");
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Disabled sensor gave a target");
            front.edit("enabled", 1, ""); front.edit("trigger", 2, ""); heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Untriggered sensor gave a target");
            front.edit("trigger", 0, ""); far.discard(); heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Lost target fell back to the rear mob");
            heart.modules().remove(front.id());
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Deleted sensor redirected the binding");
            facing.facingSensor(UUID.randomUUID());
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Foreign sensor ID was accepted");
            h.succeed();
        } finally { far.discard(); near.discard(); }
    }

    @GameTest(template = "combat", batch = "sensor_facing_binding")
    public static void BindingUsesCodecAndSurvivesRenameReorderSaveCopyAndPreset(GameTestHelper h) {
        var heart = fixture(h, SableLife.SURVIVAL_LIFE_CORE.get());
        var player = TestActors.creative(h.getLevel());
        player.setPos(SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter()));
        var facing = heart.modules().add("auto_facing");
        var sensor = sensor(heart, Direction.NORTH);
        facing.anchors(sensor.anchors());
        var unrelated = heart.modules().add("auto_facing");
        var menu = new HeartDashboardMenu(1, player.getInventory(), heart);
        var request = new ModuleNetworking.Action(1, heart.modules().revision(), facing.id(), "edit", "facingSensor", 2, "");
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, request);
            var decoded = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(decoded.equals(request) && menu.action(player, decoded.revision(), decoded.module(), decoded.operation(), decoded.key(),
                    decoded.value(), decoded.text()), "Encoded binding request failed");
            var priority = new ModuleNetworking.Action(1, heart.modules().revision(), sensor.id(), "edit", ModuleFields.SENSOR_PRIORITY, 7, "");
            ModuleNetworking.Action.CODEC.encode(buffer, priority);
            var edit = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(priority.equals(edit) && menu.action(player, edit.revision(), edit.module(), edit.operation(), edit.key(),
                    edit.value(), edit.text()) && sensor.value(ModuleFields.SENSOR_PRIORITY) == 7, "Priority packet failed");
        } finally { buffer.release(); }
        h.assertTrue(sensor.id().equals(facing.facingSensorId()), "Binding used a different sensor");
        h.assertTrue(!menu.action(player, request.revision(), facing.id(), "edit", "facingSensor", 0, ""), "Repeated stale request changed binding");
        for (double value : new double[]{-1, .5, 4, Double.NaN, Double.POSITIVE_INFINITY})
            h.assertTrue(!menu.action(player, heart.modules().revision(), facing.id(), "edit", "facingSensor", value, ""), "Invalid index accepted");
        h.assertTrue(!menu.action(player, heart.modules().revision(), facing.id(), "edit", "facingSensor", 3, ""), "Non-sensor was accepted");
        h.assertTrue(!menu.action(player, heart.modules().revision(), unrelated.id(), "edit", "facingSensor", 2, "unexpected"), "Unexpected text accepted");
        sensor.edit("name", 0, "Front lookout"); heart.modules().reorder(sensor.id(), -1);
        facing.edit("facingSource", 1, "");
        var saved = VirtualModule.load(facing.save());
        h.assertTrue(sensor.id().equals(saved.facingSensorId()) && saved.value("facingSource") == 1, "Binding changed on reload/reorder");
        var preview = InspectionSnapshot.capture(UUID.randomUUID(), heart, false).rows().stream()
                .filter(row -> row.id().equals(facing.id())).findFirst().orElseThrow();
        h.assertTrue(preview.pieces().stream().noneMatch(piece -> piece.shape() == InspectionSnapshot.Shape.RING),
                "Sensor mode preview retained the unused self-targeting range");
        h.assertTrue(sensor.id().equals(heart.modules().copy(facing.id()).facingSensorId()), "Local duplication lost sensor binding");
        var preset = ModulePreset.create(facing.save());
        h.assertTrue(preset.facingSensorId() == null && preset.value("facingSource") == 1, "Portable preset retained foreign sensor ID");
        var old = facing.save(); old.getCompound("Settings").remove("facingSource"); old.getCompound("Settings").remove("FacingSensorId");
        var legacy = VirtualModule.load(old);
        h.assertTrue(legacy.value("facingSource") == 0 && legacy.facingSensorId() == null, "Old modules changed targeting defaults");
        var configuration = heart.copyConfiguration();
        h.assertTrue(heart.pasteConfiguration(player, configuration), "Configuration paste failed");
        var copiedSensor = heart.modules().all().stream().filter(m -> m.type().equals("sensor")).findFirst().orElseThrow();
        h.assertTrue(!copiedSensor.id().equals(sensor.id()) && heart.modules().all().stream().filter(m -> m.type().equals("auto_facing")
                && m.value("facingSource") == 1).allMatch(m -> copiedSensor.id().equals(m.facingSensorId())), "Configuration copy did not remap sensor binding");
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var permitted = new HeartDashboardMenu(2, player.getInventory(), heart);
        var copiedFacing = heart.modules().all().stream().filter(m -> m.type().equals("auto_facing")).findFirst().orElseThrow();
        h.assertTrue(permitted.action(player, heart.modules().revision(), copiedFacing.id(), "edit", "facingSensor", 1, ""), "Survival player could not bind a Survival Core sensor");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_hp_priority")
    public static void SensorRanksHealthAndSharesOneTarget(GameTestHelper h) {
        // Keep the 64-block search clear of full-health mobs from other test arenas.
        var heart = fixture(h, SableLife.HEART.get(), 180);
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        var other = sensor(heart, Direction.EAST);
        other.edit("shape", 0, "");
        var alignment = alignment(heart, 0);
        var consumers = List.of(heart.modules().add("auto_facing"), heart.modules().add("relative_follow"),
                heart.modules().add("target_state_sensor"));
        for (var consumer : consumers) {
            h.assertTrue(consumer.edit("facingSource", 1, ""), "Cannot select sensor on " + consumer.type());
            consumer.facingSensor(sensor.id());
        }
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        var center = sensor.anchors().getFirst().world(heart, false);
        var near = namedCow(h, "Near", center.add(0, 0, 4));
        var far = namedCow(h, "Far", center.add(0, 0, 6));
        var highMax = namedCow(h, "HighMax", center.add(5, 0, 0));
        var lowMax = namedCow(h, "LowMax", center.add(-5, 0, 0));
        var lowHp = namedCow(h, "LowHp", center.add(0, 0, -5));
        var lowPct = namedCow(h, "LowPct", center.add(3, 0, 4));
        try {
            setHp(near, 9, 10);
            setHp(far, 20, 40);
            setHp(highMax, 15, 60);
            setHp(lowMax, 4, 6);
            setHp(lowHp, 3, 15);
            setHp(lowPct, 5, 50);
            heart.tryActivate(TestActors.creative(h.getLevel()));
            var events = heart.modules().events();
            var key = ModuleFields.SENSOR_PRIORITY;
            h.assertTrue(sensor.value(key) == 0, "Default must inherit core");
            for (double invalid : new double[]{-1, 9, 1.5, Double.NaN, Double.POSITIVE_INFINITY})
                h.assertTrue(!sensor.edit(key, invalid, ""), "Accepted invalid priority");
            var targets = List.of(near, near, far, lowHp, near, lowPct, highMax, lowMax);
            for (int mode = 0; mode < targets.size(); mode++) {
                var expected = targets.get(mode);
                h.assertTrue(sensor.edit(key, mode, "") && VirtualModule.load(sensor.save()).value(key) == mode,
                        "Priority did not round trip " + mode);
                heart.modules().changed();
                var aim = events.sensorAim(heart, sensor.id());
                h.assertTrue(aim != null && aim.id().equals(expected.getUUID()), "Wrong priority " + mode
                        + " expected " + expected.getName().getString() + " got " + (aim == null ? "none" : h.getLevel().getEntity(aim.id())));
                h.assertTrue(events.sensorAim(heart, other.id()).id().equals(near.getUUID()), "Priority leaked");
                for (var consumer : consumers)
                    h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, consumer, center) == expected,
                            consumer.type() + " diverged in mode " + mode);
                events.tick(heart);
                h.assertTrue(events.navigation().name(alignment.id()).equals(expected.getName().getString()),
                        "Alignment diverged in mode " + mode);
            }
            h.assertTrue(sensor.edit(key, 8, "") && VirtualModule.load(sensor.save()).value(key) == 8, "Random sensor reload");
            heart.modules().changed();
            var randomAim = events.sensorAim(heart, sensor.id());
            h.assertTrue(randomAim != null && targets.stream().anyMatch(t -> t.getUUID().equals(randomAim.id())), "Invalid random target");
            h.assertTrue(sensor.edit(TargetSequence.KEY, 0, "1:0:8,100;1,100"), "Random step rejected");
            heart.modules().changed();
            events.tick(heart);
            var shared = h.getLevel().getEntity(randomAim.id());
            for (var consumer : consumers)
                h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, consumer, center) == shared, "Random target diverged");
            h.assertTrue(events.navigation().name(alignment.id()).equals(shared.getName().getString()), "Random alignment diverged");
            sensor.edit(key, 0, "");
            for (int mode = 1; mode < targets.size(); mode++) {
                heart.relations().targetSort(mode);
                heart.modules().changed();
                h.assertTrue(events.sensorAim(heart, sensor.id()).id().equals(targets.get(mode).getUUID()), "Inherited " + mode);
            }
            heart.relations().targetSort(1);
            alignment.edit("facingSource", 0, "");
            alignment.edit("targetLock", 1, "");
            alignment.edit(key, 2, "");
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(events.navigation().name(alignment.id()).equals("Far"), "Independent alignment ignored HP");
            sensor.edit(key, 5, "");
            near.setHealth(1);
            heart.modules().changed();
            h.assertTrue(events.sensorAim(heart, sensor.id()).id().equals(near.getUUID()), "Equal ratios must favor nearest");
            heart.relations().targetDamagePriority(true);
            h.assertTrue(heart.damageAt(heart.getBlockPos(), 4, far), "Failed to record attacker");
            heart.modules().changed();
            h.assertTrue(events.sensorAim(heart, other.id()).id().equals(far.getUUID()), "Default ignored core damage priority");
            h.assertTrue(events.sensorAim(heart, sensor.id()).id().equals(near.getUUID()), "Core overrode explicit priority");
            sensor.edit("priorityOnly", 1, "");
            heart.modules().changed();
            h.assertTrue(events.sensorAim(heart, sensor.id()) == null, "Explicit priority bypassed an empty allowlist");
            h.succeed();
        } finally {
            for (var cow : List.of(near, far, highMax, lowMax, lowHp, lowPct)) cow.discard();
        }
    }

    @GameTest(template = "combat", batch = "mixed_target_life", timeoutTicks = 160)
    public static void MixedTargetLife(GameTestHelper h) { mixedTargetLoad(h, SableLife.HEART.get()); }

    @GameTest(template = "combat", batch = "mixed_target_survival", timeoutTicks = 160)
    public static void MixedTargetSurvival(GameTestHelper h) { mixedTargetLoad(h, SableLife.SURVIVAL_LIFE_CORE.get()); }

    @GameTest(template = "combat", batch = "mixed_target_control", timeoutTicks = 160)
    public static void MixedTargetControl(GameTestHelper h) { mixedTargetLoad(h, SableLife.REDSTONE_CORE.get()); }

    private static void mixedTargetLoad(GameTestHelper h, Block block) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(3,40,3));
        for (var p : BlockPos.betweenClosed(origin.offset(-1,-1,-2),origin.offset(1,-1,1)))
            level.setBlockAndUpdate(p,Blocks.STONE.defaultBlockState());
        var heart = fixture(h,block);
        var radio = heart.wireless();
        int first = radio.addInternalSequence(), second = radio.addInternalSequence();
        var timed = sensor(heart,Direction.EAST);
        var signal = sensor(heart,Direction.EAST);
        var random = sensor(heart,Direction.EAST);
        for (var m : List.of(timed,signal,random)) {
            m.edit("radius",8,"");
            m.edit("shape",0,"");
            m.edit("lineOfSight",0,"");
        }
        var steps = List.of(new TargetSequence.Step(2,3,first+1),new TargetSequence.Step(3,2,second+1));
        h.assertTrue(timed.edit(TargetSequence.KEY,0,new TargetSequence(1,first+1,steps).encode())
                && signal.edit(TargetSequence.KEY,0,new TargetSequence(2,first+1,steps).encode())
                && random.edit(ModuleFields.SENSOR_PRIORITY,8,"") && random.edit("targetRandomTicks",1,""),"Mixed config");
        var readers = List.of(heart.modules().add("auto_facing"),heart.modules().add("relative_follow"),
                heart.modules().add("target_state_sensor"));
        for (var reader : readers) {
            reader.edit("facingSource",1,"");
            reader.facingSensor(random.id());
        }
        ContactSensorGameTests.activate(h,heart);
        var center = timed.anchors().getFirst().world(heart,false);
        var mobs = new java.util.ArrayList<Cow>();
        var events = heart.modules().events();
        UUID[] last = {null};
        Runnable repopulate = () -> {
            for(int i=0;i<6;i++) {
                var cow = namedCow(h,"Mixed"+i,center.add(i-3,0,4));
                setHp(cow,2+i*3,20);
                mobs.add(cow);
            }
        };
        java.util.function.IntConsumer sample = tick -> {
            int t = tick%40;
            if (t==0) {repopulate.run();radio.programOutputs("mixedTest",java.util.Map.of(first,15));}
            if (t==16 || t==20) {
                while(mobs.size()>(t==16?1:0)) mobs.removeLast().discard();
            }
            if (t==36 || t==0 && tick>0) {
                for (var m : List.of(timed,signal,random)) m.edit("enabled",t==36?0:1,"");
                heart.modules().changed();
            }
            events.tick(heart);
            var a = events.sensorAim(heart,timed.id());
            var b = events.sensorAim(heart,signal.id());
            var c = events.sensorAim(heart,random.id());
            if (t>=36 || mobs.isEmpty()) {
                h.assertTrue(a==null && b==null && c==null,"Stale selection at "+tick);
                last[0]=null;
            } else {
                var low=mobs.getFirst();
                var high=mobs.getLast();
                h.assertTrue(a!=null && a.id().equals((t%5<3?high:low).getUUID()),"Timed drift at "+tick+" got "+a);
                h.assertTrue(b!=null && b.id().equals((t%8<4?high:low).getUUID()),"Signal drift at "+tick+" got "+b);
                h.assertTrue(c!=null && mobs.stream().anyMatch(m->m.getUUID().equals(c.id())),"Invalid random target at "+tick);
                h.assertTrue(mobs.size()==1 || !c.id().equals(last[0]),"Repeated random at "+tick);
                last[0]=c.id();
                for (int i=0;i<readers.size();i++) {
                    var reader=readers.get((i+tick)%readers.size());
                    h.assertTrue(ModuleAutoFacing.selectTarget(level,heart,reader,center)==level.getEntity(c.id()),
                            reader.type()+" disagrees at "+tick);
                }
                if(t==10 || t==30) {
                    mobs.removeIf(m->{if(!m.getUUID().equals(c.id()))return false;m.discard();return true;});
                    var replacement=events.sensorAim(heart,random.id());
                    h.assertTrue(replacement!=null && !replacement.id().equals(c.id()),"Removed target retained at "+tick);
                    last[0]=replacement.id();
                }
            }
            // Spawn after sampling. Consumers share a cached miss until the next tick.
            if (t==23) {
                repopulate.run();
                for (var m : List.of(timed,signal,random))
                    h.assertTrue(events.sensorAim(heart,m.id())==null,"Inconsistent same-tick empty sample");
            }
            if (t==36) { mobs.forEach(Cow::discard); mobs.clear(); }
            // Alternate held channels every four ticks.
            radio.programOutputs("mixedTest", t>=35 ? java.util.Map.of()
                    : java.util.Map.of((t+1)%8<4?first:second,15));
        };
        radio.programOutputs("mixedTest",java.util.Map.of(first,15));
        sample.accept(0);
        for(int i=1;i<120;i++){int tick=i;h.runAfterDelay(tick,()->sample.accept(tick));}
        h.runAfterDelay(120,h::succeed);
    }

    @GameTest(template = "combat", batch = "random_inheritance")
    public static void CoreAndSignalIntervalsAreIndependent(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var inherited = sensor(heart, Direction.EAST);
        var scripted = sensor(heart, Direction.EAST);
        inherited.edit("radius",8,"");
        inherited.edit("shape",0,"");
        scripted.edit("radius",8,"");
        scripted.edit("shape",0,"");
        var center = inherited.anchors().getFirst().world(heart,false);
        var a = namedCow(h,"A",center.add(0,0,4));
        var b = namedCow(h,"B",center.add(0,0,6));
        heart.relations().targetSort(8);
        heart.relations().randomTicks(1);
        int channel = heart.wireless().addInternalSequence();
        int other = heart.wireless().addInternalSequence();
        var program = new TargetSequence(2,channel+1,List.of(
                new TargetSequence.Step(8,100,channel+1,2),new TargetSequence.Step(8,100,other+1,3)));
        h.assertTrue(scripted.edit(TargetSequence.KEY,0,program.encode()),"Signal intervals");
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var events = heart.modules().events();
        heart.wireless().programOutputs("interval",java.util.Map.of(channel,15));
        java.util.UUID[] previous = new java.util.UUID[2];
        java.util.function.IntConsumer check = t -> {
            events.tick(heart);
            var coreAim = events.sensorAim(heart,inherited.id());
            var signalAim = events.sensorAim(heart,scripted.id());
            h.assertTrue(coreAim != null && signalAim != null, "Missing target");
            if(t>0) {
                h.assertTrue(!coreAim.id().equals(previous[0]), "Ignored inherited interval at "+t);
                h.assertTrue(signalAim.id().equals(previous[1]) == (t==1||t==3||t==5||t==6), "Signal interval at "+t);
            }
            previous[0]=coreAim.id();
            previous[1]=signalAim.id();
            if(t==3) heart.wireless().programOutputs("interval",java.util.Map.of(other,15));
        };
        check.accept(0);
        for(int i=1;i<=7;i++){int t=i; h.runAfterDelay(t,()->check.accept(t));}
        h.runAfterDelay(8,()->{a.discard(); b.discard(); h.succeed();});
    }

    @GameTest(template = "combat", batch = "sensor_players_first")
    public static void RandomPrefersPlayersOverCloserMob(GameTestHelper h) {
        var heart = fixture(h,SableLife.HEART.get());
        var sensor = sensor(heart,Direction.EAST);
        sensor.edit("target",2,""); // All types, including the closer mob.
        sensor.edit("shape",0,"");
        sensor.edit("radius",12,"");
        sensor.edit(ModuleFields.SENSOR_PRIORITY,8,"");
        sensor.edit(ModuleFields.SENSOR_TYPE,2,"");
        sensor.edit("targetRandomRange",dev.sablelife.heart.CoreRelations.packRange(1,1),"");
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = sensor.anchors().getFirst().world(heart,false);
        var mob = namedCow(h,"Closer",center.add(0,0,2));
        var a = new SlashGuardGameTests.Defender(h.getLevel());
        var b = new SlashGuardGameTests.Defender(h.getLevel());
        for (var p : List.of(a,b)) {
            p.setNoGravity(true);
            p.setPos(center.add(p==a?5:-5,0,0));
            h.getLevel().addNewPlayer(p);
        }
        var last = new java.util.concurrent.atomic.AtomicReference<java.util.UUID>();
        for(int i=1;i<=10;i++){
            int t=i;
            h.runAfterDelay(t,()->{
                if(t==8) b.discard();
                if(t==10) a.discard();
                var aim = heart.modules().events().sensorAim(heart,sensor.id());
                h.assertTrue(aim!=null,"No mixed target "+t);
                if(t<8) h.assertTrue((aim.id().equals(a.getUUID()) || aim.id().equals(b.getUUID()))
                        && !aim.id().equals(last.getAndSet(aim.id())),"Wrong player roll "+t);
                else h.assertTrue(aim.id().equals(t==10?mob.getUUID():a.getUUID()),"Wrong fallback "+t);
                if(t==10){mob.discard();h.succeed();}
            });
        }
    }

    @GameTest(template = "combat", batch = "sensor_range")
    public static void RandomRangeAndTypePriority(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius",8,"");
        sensor.edit("shape",0,"");
        var center = sensor.anchors().getFirst().world(heart,false);
        var a = namedCow(h,"A",center.add(0,0,4));
        var b = namedCow(h,"B",center.add(0,0,6));
        var player = TestActors.creative(h.getLevel());
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var rel = heart.relations();
        rel.priority(1);
        sensor.edit(ModuleFields.SENSOR_PRIORITY,8,"");
        for (int type : new int[]{0,2,4,0}) {
            h.assertTrue(sensor.edit(ModuleFields.SENSOR_TYPE,type,""),"type edit");
            var comparator = ModuleTargets.comparator(heart,sensor,e->0);
            h.assertTrue((comparator.compare(player,a)<0)==(type!=4),"Wrong player tier "+type);
        }
        var old = sensor.save();
        old.getCompound("Settings").remove(ModuleFields.SENSOR_TYPE);
        var upgraded = VirtualModule.load(old);
        h.assertTrue(VirtualModule.load(upgraded.save()).value(ModuleFields.SENSOR_TYPE)==5 && upgraded.randomMax()==100,"Legacy settings");
        int packed = dev.sablelife.heart.CoreRelations.packRange(2,4);
        h.assertTrue(!sensor.edit("targetRandomRange",0,"") && !sensor.edit("targetRandomRange",packed+.5,"")
            && sensor.edit("targetRandomRange",packed,"") && VirtualModule.load(sensor.save()).randomMax()==4,"sensor bounds");
        h.assertTrue(rel.randomRange(packed),"Core range");
        rel.load(rel.save());
        h.assertTrue(rel.randomTicks()==2 && rel.randomMax()==4,"Core reload");
        for (long tick=0;tick<1000;) {
            long end = rel.randomDeadline(tick);
            h.assertTrue(end-tick>=2 && end-tick<=4 && rel.randomDeadline(end-1)==end,"Core resampled early");
            tick=end;
        }
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var events = heart.modules().events();
        var last = new java.util.concurrent.atomic.AtomicReference<java.util.UUID>();
        var start = new int[]{0};
        for(int i=1;i<=48;i++){
            int t=i;
            h.runAfterDelay(t,()->{
                var origin = sensor.anchors().getFirst().world(heart,false);
                placeAtCenter(a,origin.add(0,0,4));
                placeAtCenter(b,origin.add(0,0,6));
                events.tick(heart);
                var aim = events.sensorAim(heart,sensor.id());
                h.assertTrue(aim!=null,"No fallback mob at "+t+" displacement="+origin.distanceTo(center));
                var oldId=last.getAndSet(aim.id());
                if(!aim.id().equals(oldId)){
                    h.assertTrue(oldId==null || t-start[0]>=2 && t-start[0]<=4,"Early or late roll "+t);
                    start[0]=t;
                }
                h.assertTrue(t-start[0]<4,"Stalled roll");
            });
        }
        h.runAfterDelay(49,()->{a.discard();b.discard();h.succeed();});
    }

    @GameTest(template = "combat", batch = "sensor_random_interval")
    public static void RandomIntervalsRespectSingleAndMultipleTargets(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius",8,"");
        sensor.edit("shape",0,"");
        var center = sensor.anchors().getFirst().world(heart,false);
        var a = namedCow(h,"A",center.add(0,0,4));
        var b = namedCow(h,"B",center.add(0,0,6));
        var key = dev.sablelife.heart.CoreRelations.RANDOM_TICKS;
        h.assertTrue(sensor.value(key)==100 && !sensor.edit(key,0,"") && !sensor.edit(key,12001,"")
                && !sensor.edit(key,1.5,"") && sensor.edit(key,2,"")
                && VirtualModule.load(sensor.save()).value(key)==2, "Fixed interval");
        sensor.edit(ModuleFields.SENSOR_PRIORITY,8,"");
        var program = new TargetSequence(1,1,List.of(new TargetSequence.Step(8,4,1,2),new TargetSequence.Step(8,8,2,3)));
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var events = heart.modules().events();
        var last = new java.util.concurrent.atomic.AtomicReference<java.util.UUID>();
        java.util.function.IntConsumer check = t -> {
            if (t==4) {
                events.tick(heart); // Reopen the settings after a roll in the same tick.
                h.assertTrue(sensor.edit(TargetSequence.KEY,0,program.encode()),"Sequence interval");
                heart.modules().changed();
            }
            if (t==12) b.discard();
            events.tick(heart);
            var aim = events.sensorAim(heart,sensor.id());
            h.assertTrue(aim != null && (aim.id().equals(a.getUUID()) || aim.id().equals(b.getUUID())), "Missing random target");
            var old = last.getAndSet(aim.id());
            if (t>=12) h.assertTrue(aim.id().equals(a.getUUID()),"Lost only target");
            else if (t>0) h.assertTrue(aim.id().equals(old)==(t==1||t==3||t==5||t==7||t==9||t==10),"Wrong interval tick "+t);
        };
        check.accept(0);
        for (int i=1;i<=16;i++) { int t=i; h.runAfterDelay(t,()->check.accept(t)); }
        h.runAfterDelay(17,()->{a.discard();h.succeed();});
    }

    @GameTest(template="combat",batch="sensor_phase_override")
    public static void HealthPhaseSwitchesRandomAndLowestBothWays(GameTestHelper h) {
        var heart=fixture(h,SableLife.HEART.get());
        var sensor=sensor(heart,Direction.EAST);
        sensor.edit("radius",8,"");
        sensor.edit("shape",0,"");
        sensor.edit("lineOfSight",0,"");
        int upper=heart.wireless().addInternalSequence()+1;
        int lower=heart.wireless().addInternalSequence()+1;
        var phase=heart.modules().add("health_phase");
        var top=phase.healthPhaseRules().rows().getFirst();
        top.edit("phaseLower",50);top.edit("phaseChannel",upper);
        var bottom=phase.healthPhaseRules().add();
        bottom.edit("phaseLower",0);bottom.edit("phaseUpper",50);bottom.edit("phaseChannel",lower);
        var sequence=new TargetSequence(2,upper,List.of(new TargetSequence.Step(8,100,upper,1),
                new TargetSequence.Step(3,100,lower)));
        h.assertTrue(sensor.edit(TargetSequence.KEY,0,sequence.encode()),"Health override config");
        var center=sensor.anchors().getFirst().world(heart,false);
        var high=namedCow(h,"High",center.add(0,0,4));
        var low=namedCow(h,"Low",center.add(0,0,6));
        low.setHealth(2); high.setHealth(9);
        ContactSensorGameTests.activate(h,heart);
        var hp=heart.health();
        UUID[] last={null};
        // Apply damage after reading the current tick. The live core updates phase outputs
        // and the sensor in normal order before the next observation.
        java.util.function.IntConsumer sample=t->{
            heart.modules().tick(heart);
            boolean wounded=t>=3 && t<=6;
            boolean upperOn=heart.wireless().resetStrength(upper-1)>0;
            boolean lowerOn=heart.wireless().resetStrength(lower-1)>0;
            h.assertTrue(upperOn!=wounded && lowerOn==wounded,"Phase at "+t+" hp="+hp.current());
            var aim=heart.modules().events().sensorAim(heart,sensor.id());
            h.assertTrue(aim!=null,"Missing phase target");
            if(wounded)h.assertTrue(aim.id().equals(low.getUUID()),"Lowest HP at "+t);
            if(t==2||t==8)h.assertTrue(!aim.id().equals(last[0]),"Random did not resume at "+t);
            last[0]=aim.id();
            if(t==2) hp.hurt(hp.maximum()/2);
            if(t==3) hp.hurt(1);
            if(t==5 || t==6) hp.heal(1);
        };
        for(int i=1;i<=8;i++){int t=i;h.runAfterDelay(t,()->sample.accept(t));}
        h.runAfterDelay(9,()->{low.discard();high.discard();h.succeed();});
    }

    @GameTest(template = "combat", batch = "sensor_sequence_time")
    public static void TimedPriorityLoopsAndResetsWhenDisabled(GameTestHelper h) {
        checkSequence(h, false, false);
    }

    @GameTest(template = "combat", batch = "sensor_sequence_signal")
    public static void SharedOverrideChannelUsesFirstRow(GameTestHelper h) {
        checkSequence(h, true, false);
    }

    @GameTest(template = "combat", batch = "sensor_sequence_independent")
    public static void FirstPoweredRowWinsAndAllOffRestoresPriority(GameTestHelper h) {
        checkSequence(h, true, true);
    }

    private static void checkSequence(GameTestHelper h, boolean signal, boolean independent) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius",8,"");
        sensor.edit("shape", 0, "");
        var wireless = heart.wireless();
        int channel = wireless.addInternalSequence();
        var alignment = alignment(heart, 0);
        var facing = heart.modules().add("auto_facing");
        var follow = heart.modules().add("relative_follow");
        var watch = heart.modules().add("target_state_sensor");
        for (var m : List.of(alignment, facing, follow, watch)) {
            m.edit("facingSource", 1, "");
            m.facingSensor(sensor.id());
        }
        if(signal) sensor.edit(ModuleFields.SENSOR_PRIORITY,independent?1:2,"");
        String config = (signal ? "2:" : "1:") + (channel+1) + ":3,3;2,4";
        int second = independent ? wireless.addInternalSequence() : channel;
        if (independent) config = new TargetSequence(2, channel+1, List.of(
                new TargetSequence.Step(3,3,channel+1), new TargetSequence.Step(2,4,second+1))).encode();
        h.assertTrue(sensor.edit(TargetSequence.KEY, 0, config), "Rejected sequence");
        h.assertTrue(VirtualModule.load(sensor.save()).targetSequence().encode().equals(config), "Sequence reload");
        h.assertTrue(dev.sablelife.module.ModuleConnections.endpoints(List.of(sensor)).stream()
                .filter(e -> e.detail().equals(TargetSequence.KEY)).count() == (independent ? 2 : signal ? 1 : 0), "Channel links");
        var center = sensor.anchors().getFirst().world(heart, false);
        var low = namedCow(h, "Low", center.add(0,0,4));
        var high = namedCow(h, "High", center.add(0,0,6));
        low.setHealth(3);
        high.setHealth(9);
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var events = heart.modules().events();
        long started = h.getLevel().getGameTime();
        java.util.function.Consumer<Cow> expect = expected -> {
            events.tick(heart);
            var aim = events.sensorAim(heart, sensor.id());
            h.assertTrue(aim != null && aim.id().equals(expected.getUUID()), "Expected " + expected.getName().getString() + " at elapsed " + (h.getLevel().getGameTime()-started) + " got " + aim);
            h.assertTrue(events.navigation().name(alignment.id()).equals(expected.getName().getString()), "Alignment desync");
            for (var consumer : List.of(facing, follow, watch))
                h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, consumer, center) == expected,
                        "Shared sequence diverged for " + consumer.type());
        };
        if (signal) {
            expect.accept(independent?low:high);
            wireless.programOutputs("testRank",java.util.Map.of(second,15));
            h.runAfterDelay(1,()->expect.accept(independent?high:low));
            h.runAfterDelay(2,()->{
                expect.accept(independent?high:low);
                if(independent)wireless.programOutputs("testRank",java.util.Map.of(channel,1,second,15));
            });
            h.runAfterDelay(3,()->expect.accept(low));
            h.runAfterDelay(4,()->{
                expect.accept(low);
                wireless.programOutputs("testRank",java.util.Map.of(second,15));
            });
            h.runAfterDelay(5,()->{
                expect.accept(independent?high:low);
                wireless.programOutputs("testRank",java.util.Map.of());
            });
            h.runAfterDelay(6,()->expect.accept(independent?low:high));
            h.runAfterDelay(9,()->wireless.programOutputs("testRank",java.util.Map.of(channel,15)));
        } else {
            expect.accept(low);
            for(int i=1;i<10;i++){
                int t=i;
                h.runAfterDelay(t,()->expect.accept(t>=3&&t<7?high:low));
            }
        }
        h.runAfterDelay(10, () -> {
            expect.accept(signal?low:high);
            sensor.edit("enabled", 0, "");
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(events.sensorAim(heart, sensor.id()) == null, "Disabled sensor retained a target");
        });
        h.runAfterDelay(12, () -> {
            sensor.edit("enabled", 1, "");
            heart.modules().changed();
            expect.accept(low);
            low.discard();
            high.discard();
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "sensor_sequence_matrix")
    public static void SequencePacketPresetAndChannelDeletionMatrix(GameTestHelper h) {
        var rng = new java.util.Random(600);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(),h.getLevel().registryAccess());
        try {
            for (int test=0; test<384; test++) {
                var sensor = new VirtualModule("sensor");
                int count = 1 + test%8;
                int mode = test%3;
                int common = test%2==0 ? 1 : 65535;
                var rows = new java.util.ArrayList<TargetSequence.Step>();
                for (int i=0; i<count; i++) {
                    int channel = test%4<2 ? common : rng.nextInt(1,65536);
                    int interval = test%5==0 ? 100 : rng.nextInt(1,12001);
                    rows.add(new TargetSequence.Step(rng.nextInt(9),rng.nextInt(1,12001),channel,interval,test%3==0 ? interval : rng.nextInt(interval,12001)));
                }
                var seq = new TargetSequence(mode,rows.getFirst().channel(),rows);
                var request = new ModuleNetworking.Action(1,test,sensor.id(),"edit",TargetSequence.KEY,0,seq.encode());
                buffer.clear();
                ModuleNetworking.Action.CODEC.encode(buffer,request);
                var read = ModuleNetworking.Action.CODEC.decode(buffer);
                h.assertTrue(request.equals(read) && buffer.readableBytes()==0 &&
                        sensor.edit(read.key(),read.value(),read.text()),"Wire round trip "+test);
                var copy = VirtualModule.load(ModulePreset.create(sensor.save()).save());
                h.assertTrue(copy.targetSequence().equals(seq),"Preset mismatch "+test);
                h.assertTrue(!copy.edit(TargetSequence.KEY,0,seq.encode()+"!") && copy.targetSequence().equals(seq),
                        "Corrupt edit mutated sequence "+test);
                int removed = test%2==0 ? rows.getLast().channel() : rng.nextInt(1,65536);
                copy.wirelessChannelDeleted(removed-1);
                var after = VirtualModule.load(copy.save()).targetSequence();
                int expectedMode = mode==2 && rows.stream().anyMatch(r->r.channel()==removed) ? 0 : mode;
                h.assertTrue(after.mode()==expectedMode && after.steps().size()==count,"Deletion mode "+test);
                for (int i=0;i<count;i++) {
                    var before=rows.get(i);
                    var row=after.steps().get(i);
                    int channel=before.channel()==removed ? 0 : before.channel()-(before.channel()>removed?1:0);
                    h.assertTrue(row.channel()==channel && row.priority()==before.priority()
                            && row.randomMax()==before.randomMax() && row.randomTicks()==before.randomTicks() && row.ticks()==before.ticks(),"Deleted channel data "+test);
                }
            }
        } finally { buffer.release(); }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_sequence_persistence")
    public static void TargetSequenceValidatesEditsAndSurvivesReload(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        var player = TestActors.creative(h.getLevel());
        player.setPos(ModuleArena.corePosition(heart));
        var menu = new HeartDashboardMenu(1, player.getInventory(), heart);
        String key = TargetSequence.KEY;
        h.assertTrue(sensor.targetSequence().mode() == 0 && !sensor.save().getCompound("Settings").contains(key), "Legacy sequence enabled");
        var max = "2:65535:" + String.join(";", java.util.Collections.nCopies(8, "8,12000"));
        h.assertTrue(TargetSequence.parse(max).steps().getFirst().randomTicks()==100, "Old step default");
        max = new TargetSequence(2,65535,java.util.stream.IntStream.range(0,8)
                .mapToObj(i -> new TargetSequence.Step(8,12000,65535,i==0?1:12000)).toList()).encode();
        h.assertTrue(max.length()==77 && TargetSequence.parse("1~ABC")==null,"Packed interval bounds");
        max = new TargetSequence(2,65535,java.util.Collections.nCopies(8,new TargetSequence.Step(8,12000,65535,1,12000))).encode();
        h.assertTrue(max.length()==TargetSequence.MAX_TEXT,"Range packet bound");
        var packet = new ModuleNetworking.Action(1, heart.modules().revision(), sensor.id(), "edit", key, 0, max);
        var buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            ModuleNetworking.Action.CODEC.encode(buffer, packet);
            var request = ModuleNetworking.Action.CODEC.decode(buffer);
            h.assertTrue(packet.equals(request) && menu.action(player, request.revision(), request.module(), request.operation(),
                    request.key(), request.value(), request.text()), "Sequence action rejected");
            h.assertTrue(!menu.action(player, request.revision(), request.module(), "edit", key, 0, max), "Accepted stale request");
            boolean rejected = false;
            try {
                ModuleNetworking.Action.CODEC.encode(buffer, new ModuleNetworking.Action(1, 1, sensor.id(), "edit", key, 0, "x".repeat(TargetSequence.MAX_TEXT+1)));
            } catch (io.netty.handler.codec.EncoderException expected) { rejected = true; }
            h.assertTrue(rejected, "Oversized sequence request encoded");
        } finally { buffer.release(); }
        h.assertTrue(VirtualModule.load(sensor.save()).targetSequence().encode().equals(max)
                && ModulePreset.create(sensor.save()).targetSequence().encode().equals(max), "Lost sequence configuration");
        for (String invalid : List.of("1:0:", "2:0:1,1", "1:0:1,0", "1:0:9,1", "3:0:1,1", "2:65536:1,1", "1:0:1,12001", max+";1,1"))
            h.assertTrue(!sensor.edit(key, 0, invalid) && sensor.targetSequence().encode().equals(max), "Accepted " + invalid);
        h.assertTrue(!new VirtualModule("auto_facing").edit(key, 0, max), "Non-sensor accepted sequence");
        var mixed = new TargetSequence(2, 65535, java.util.stream.IntStream.range(0,8)
                .mapToObj(i -> new TargetSequence.Step(8, 12000, 65535-i)).toList());
        h.assertTrue(mixed.encode().length() <= 80 && sensor.edit(key, 0, mixed.encode())
                && ModulePreset.create(sensor.save()).targetSequence().equals(mixed), "Mixed channel preset");
        sensor.wirelessChannelDeleted(65533);
        h.assertTrue(sensor.targetSequence().mode() == 0 && sensor.targetSequence().channel() == 65534
                && sensor.targetSequence().steps().get(1).channel() == 0 && sensor.targetSequence().steps().get(2).channel() == 65533,
                "Deleted row channel or shifted channels");
        sensor.edit(key, 0, max);
        sensor.wirelessChannelDeleted(1);
        h.assertTrue(sensor.targetSequence().channel() == 65534, "Channel index not updated");
        sensor.wirelessChannelDeleted(65533);
        h.assertTrue(sensor.targetSequence().mode() == 0 && sensor.targetSequence().steps().size() == 8, "Deleted channel remained active");
        sensor.edit(key, 0, max);
        sensor.edit(ModuleFields.SENSOR_PRIORITY, 1, "");
        h.assertTrue(sensor.targetSequence().mode() == 0 && sensor.targetSequence().steps().size() == 8, "Fixed choice lost steps");
        h.succeed();
    }

    private static void setHp(Cow cow, int current, int maximum) {
        cow.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH).setBaseValue(maximum);
        cow.setHealth(current);
    }

    private static VirtualModule sensor(HeartBlockEntity heart, Direction direction) {
        var sensor = heart.modules().add("sensor");
        sensor.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos(), direction)));
        sensor.edit("trigger", 0, ""); sensor.edit("target", 1, ""); sensor.edit("shape", 1, "");
        sensor.edit("radius", 64, ""); sensor.edit("frontWidth", 4, ""); sensor.edit("lineOfSight", 1, "");
        return sensor;
    }

    @GameTest(template = "combat", batch = "sensor_short_wide_edge")
    public static void ShortWideSensorDetectsTheSideBoundaryAndOmniStillUsesItsRadii(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius", 4, "");
        sensor.edit("frontWidth", 16, "");
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = sensor.anchors().getFirst().world(heart, false);
        var events = heart.modules().events();
        var target = namedCow(h, "Short wide cone edge", center.add(2, 0, 8.25));
        try {
            events.tick(heart);
            h.assertTrue(events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == target,
                    "The sensor missed a loaded target exactly on the short, wide cone's side");

            placeAtCenter(target, center.add(2, 0, 8.5));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(!events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == null,
                    "The larger candidate search included a target beyond the exact cone edge");

            sensor.edit("shape", 0, "");
            sensor.edit("innerRadius", 2, "");
            placeAtCenter(target, center.add(-3, 0, 0));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == target,
                    "Omnidirectional detection stopped finding targets behind the mark");

            placeAtCenter(target, center.add(-1, 0, 0));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(!events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == null,
                    "Omnidirectional detection stopped excluding its inner radius");
        } finally {
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_short_wide_rotated_links")
    public static void RotatedShortWideSensorSuppliesTheSameTargetToAlignmentAndMoveSet(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("radius", 4, "");
        sensor.edit("frontWidth", 16, "");
        var alignment = alignment(heart, 0);
        alignment.edit("radius", 16, "");
        alignment.edit("lineOfSight", 1, "");
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        var controller = heart.modules().add("move_set");
        controller.edit("facingSource", 1, "");
        controller.facingSensor(sensor.id());
        var moves = controller.moveSet();
        h.assertTrue(moves.edit("add", 0, "", heart.modules())
                        && moves.edit("action_add", 0, "0|" + alignment.id(), heart.modules()),
                "Could not bind the alignment to the Move Set action");
        moves.get(0).config().edit("inheritMoveTarget", 1, "");

        heart.tryActivate(TestActors.creative(h.getLevel()));
        var mark = sensor.anchors().getFirst();
        mark.body(heart).logicalPose().orientation().rotateZ(.4);
        var center = mark.world(heart, false);
        var forward = ModuleCombat.direction(heart, sensor);
        var upward = new Vec3(0, 0, 1).cross(forward).normalize();
        var edge = forward.scale(2.5).add(upward.scale(9.8));
        h.assertTrue(edge.y > 6 && ModuleEvents.withinShape(heart, sensor, edge),
                "The rotated cone fixture did not extend past the old world-axis query");
        var target = namedCow(h, "Rotated cone edge", center.add(edge));
        try {
            heart.modules().tick(heart);
            var events = heart.modules().events();
            h.assertTrue(events.sensorPowered(sensor.id()) && events.sensorTarget(heart, sensor.id()) == target,
                    "The rotated short cone did not acquire its off-axis candidate");
            h.assertTrue(target.getUUID().equals(heart.modules().moveTarget(alignment.id())),
                    "The Move Set did not inherit the sensor's off-axis candidate");
            h.assertTrue(events.navigation().name(alignment.id()).equals(target.getName().getString()),
                    "The linked alignment did not track the same candidate");
        } finally {
            target.discard();
        }
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_facing_blueprint")
    public static void BlueprintRemapsBoundSensorAndOrdinaryCoreRejectsSurvivalEdits(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        var facing = heart.modules().add("auto_facing");
        facing.anchors(sensor.anchors()); facing.edit("facingSource", 1, ""); facing.facingSensor(sensor.id());
        var player = TestActors.creative(h.getLevel());
        var center = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        player.setPos(center);
        var menu = new HeartDashboardMenu(1, player.getInventory(), heart);
        player.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        h.assertTrue(!menu.action(player, heart.modules().revision(), facing.id(), "edit", "facingSensor", 0, ""),
                "Survival player edited an ordinary creative core");
        h.assertTrue(sensor.id().equals(facing.facingSensorId()), "Rejected request changed the binding");
        var template = dev.sablelife.compat.photomancy.PhotomancyRespawnBridge.capture(heart, center);
        var build = dev.sablelife.compat.photomancy.PhotomancyRespawnBridge.createSpawn(template,
                new net.minecraft.nbt.CompoundTag(), center.add(0, 10, 40), new org.joml.Quaterniond());
        h.assertTrue(build.step(h.getLevel()).equals("DONE"), "Blueprint placement failed");
        var copy = build.heart(h.getLevel());
        h.assertTrue(copy != null, "Placed blueprint core missing");
        var copiedSensor = copy.modules().find(build.module(sensor.id()));
        var copiedFacing = copy.modules().find(build.module(facing.id()));
        h.assertTrue(copiedSensor != null && copiedFacing != null && !copiedSensor.id().equals(sensor.id())
                && copiedSensor.id().equals(copiedFacing.facingSensorId()), "Blueprint retained the original core's sensor ID");
        h.assertTrue(copiedFacing.anchors().getFirst().body(copy) != null, "Blueprint lost facing mark");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "sensor_facing_sight")
    public static void SensorSightBlocksHiddenTargetsAndRestoresAfterWallRemoval(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        sensor.edit("lineOfSight", 0, "");
        var facing = heart.modules().add("auto_facing");
        facing.anchors(sensor.anchors()); facing.edit("facingSource", 1, ""); facing.facingSensor(sensor.id());
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var pivot = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var cow = EntityType.COW.create(h.getLevel()); cow.setNoAi(true); cow.setNoGravity(true);
        cow.setPos(pivot.add(0, -cow.getBbHeight() / 2, -12)); h.getLevel().addFreshEntity(cow);
        var wall = BlockPos.containing(pivot).north(6);
        try {
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == cow, "Visible sensor target missing");
            for (var pos : BlockPos.betweenClosed(wall.offset(-2, -1, 0), wall.offset(2, 2, 0)))
                h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == null, "Sensor selected target through wall");
            for (var pos : BlockPos.betweenClosed(wall.offset(-2, -1, 0), wall.offset(2, 2, 0)))
                h.getLevel().setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
            heart.modules().changed();
            h.assertTrue(ModuleAutoFacing.selectTarget(h.getLevel(), heart, facing, pivot) == cow, "Removing wall did not restore target");
            h.succeed();
        } finally { cow.discard(); }
    }

    @GameTest(template = "combat", batch = "sight_memory", timeoutTicks = 45)
    public static void SensorAndAlignmentRememberOnlyTheLastVisiblePoint(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        sensor.edit("radius", 12, "");
        sensor.edit("lineOfSight", 0, "");
        sensor.edit(SightMemory.FIELD, 6, "");
        var alignment = heart.modules().add("navigation");
        alignment.anchors(sensor.anchors());
        alignment.edit("trigger", 0, "");
        alignment.edit("target", 1, "");
        alignment.edit("lineOfSight", 0, "");
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var pivot = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var cow = EntityType.COW.create(h.getLevel());
        cow.setNoAi(true); cow.setNoGravity(true);
        cow.setPos(pivot.add(0, -cow.getBbHeight() / 2, -8)); h.getLevel().addFreshEntity(cow);
        var wall = BlockPos.containing(pivot).north(4);
        var initial = heart.modules().events().sensorAim(heart, sensor.id());
        h.assertTrue(initial != null && initial.visible(), "Initial visible target missing");
        // GameTest callbacks can install the wall before the first block-entity tick following assembly.
        heart.modules().events().tick(heart);
        h.assertTrue(!heart.modules().events().navigation().name(alignment.id()).isEmpty(),
                "Alignment did not observe the target before the wall was placed");
        h.runAfterDelay(1, () -> {
            for (var pos : BlockPos.betweenClosed(wall.offset(-3, -1, 0), wall.offset(3, 2, 0)))
                h.getLevel().setBlockAndUpdate(pos, Blocks.STONE.defaultBlockState());
            cow.setPos(cow.position().add(1, 0, -2));
        });
        h.runAfterDelay(3, () -> {
            var memory = heart.modules().events().sensorAim(heart, sensor.id());
            h.assertTrue(memory != null && !memory.visible() && memory.point().equals(initial.point()),
                    "Sensor followed live movement behind the wall");
            h.assertTrue(heart.modules().events().sensorDetected(sensor.id()), "Sensor lost its signal during the grace period");
            h.assertTrue(!heart.modules().events().navigation().name(alignment.id()).isEmpty(),
                    "Alignment did not use the sensor's memory when its own delay was zero");
        });
        h.runAfterDelay(10, () -> {
            h.assertTrue(heart.modules().events().sensorAim(heart, sensor.id()) == null, "Sensor memory failed to expire");
            h.assertTrue(heart.modules().events().navigation().name(alignment.id()).isEmpty(), "Alignment extended its source's timer");
            sensor.edit("lineOfSight", 1, ""); heart.modules().changed();
            var throughWall = heart.modules().events().sensorAim(heart, sensor.id());
            h.assertTrue(throughWall != null && throughWall.visible(), "LOS Off did not allow current detection");
            sensor.edit("lineOfSight", 0, ""); heart.modules().changed();
            h.assertTrue(sensor.value(SightMemory.FIELD) == 6 && heart.modules().events().sensorAim(heart, sensor.id()) == null,
                    "Re-enabling sight reused a lock acquired with it Off");
            cow.discard();
            h.succeed();
        });
    }

    @GameTest(template = "combat", batch = "sensor_player_height")
    public static void SensorSeesOverCoverAtPlayerChestHeight(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.NORTH);
        sensor.edit("shape", 0, "");
        sensor.edit("target", 0, "");
        sensor.edit("lineOfSight", 0, "");
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = SableBodyProbe.toWorld(h.getLevel(), heart.getBlockPos().getCenter());
        var player = new SlashGuardGameTests.Defender(h.getLevel());
        player.setNoGravity(true);
        player.setPos(center.x, Math.floor(center.y) - .02, center.z - 12);
        h.getLevel().addNewPlayer(player);
        var halfHeightCover = BlockPos.containing(center).north(10);
        try {
            for (int x = -1; x <= 1; x++)
                h.getLevel().setBlockAndUpdate(halfHeightCover.offset(x, 0, 0), Blocks.STONE.defaultBlockState());
            h.assertTrue(!ModuleTargets.visible(h.getLevel(), heart.creatureId(), center.add(0, 0, -.8), player),
                    "The test cover did not block the old center ray");
            var selected = heart.modules().events().sensorAim(heart, sensor.id());
            h.assertTrue(selected != null && selected.id().equals(player.getUUID()), "Sensor missed the player's exposed chest");
            var laser = heart.modules().add("laser");
            laser.anchors(sensor.anchors());
            laser.edit("laserAim", 1, "");
            laser.edit("target", 0, "");
            laser.edit("lineOfSight", 1, "");
            laser.edit("chargeTime", 0, "");
            var runtime = new ModuleLaser();
            runtime.tick(heart);
            h.assertTrue(runtime.aimPoint(laser.id()).distanceTo(ModuleTargets.upperChest(player)) < .0001,
                    "Tracking laser did not aim at the player's upper chest");
            h.assertTrue(player.getHealth() < player.getMaxHealth(), "The exposed chest was not hit");
            runtime.clear();
            laser.edit("enabled", 0, "");
            for (int x = -1; x <= 1; x++)
                h.getLevel().setBlockAndUpdate(halfHeightCover.offset(x, 1, 0), Blocks.STONE.defaultBlockState());
            heart.modules().changed();
            h.assertTrue(heart.modules().events().sensorAim(heart, sensor.id()) == null, "Sensor saw a fully covered player");
            h.succeed();
        } finally { player.discard(); }
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_settings")
    public static void AlignmentInnerRadiusDefaultsRoundsAndPersists(GameTestHelper h) {
        var alignment = new VirtualModule("navigation");
        alignment.edit("radius", 12, "");
        var oldTag = alignment.save();
        oldTag.getCompound("Settings").remove("innerRadius");
        alignment = VirtualModule.load(oldTag);
        h.assertTrue(alignment.value("innerRadius") == 0 && alignment.value("radius") == 12,
                "Legacy Target Alignment did not keep its original search radius with an empty exclusion zone");
        h.assertTrue(alignment.edit("innerRadius", 2.6, "") && alignment.value("innerRadius") == 3,
                "Target Alignment did not accept the new field in whole blocks");
        alignment.edit("innerRadius", -1, "");
        h.assertTrue(alignment.value("innerRadius") == 0, "The exclusion zone accepted a negative radius");
        alignment.edit("radius", 64, "");
        alignment.edit("innerRadius", 50, "");
        h.assertTrue(alignment.value("innerRadius") == 31, "The exclusion radius exceeded its upper limit");
        alignment.edit("radius", 5, "");
        h.assertTrue(alignment.value("innerRadius") == 4, "Reducing the outer radius did not clamp the inner radius");
        alignment.edit("innerRadius", 31, "");
        alignment = VirtualModule.load(alignment.save());
        h.assertTrue(alignment.value("innerRadius") == 4 && alignment.value("radius") == 5,
                "Saved Target Alignment lost its clamped detection ring");
        h.succeed();
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_edges")
    public static void AlignmentIncludesBothRadiusEdgesAndRejectsTheHole(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var alignment = alignment(heart, 0);
        var mark = alignment.anchors().getFirst();
        heart.tryActivate(TestActors.creative(h.getLevel()));
        h.assertTrue(HeartModules.triggered(alignment, heart), "Fixture alignment was not powered");
        var center = mark.world(heart, false);
        var inside = namedCow(h, "Inside hole", center.add(0, 0, 1.25));
        var target = namedCow(h, "On radial edge", center.add(0, 0, 3));
        var outside = namedCow(h, "Beyond exterior edge", center.add(0, 0, 9));
        try {
            var events = heart.modules().events();
            var navigation = events.navigation();
            double innerDistance = SableBodyProbe.toWorld(h.getLevel(), target.getBoundingBox().getCenter())
                    .distanceToSqr(mark.world(heart, false));
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(target.getName().getString()),
                    "Alignment missed the inclusive inner boundary: selected=" + navigation.name(alignment.id())
                            + ", boundaryDistanceSquared=" + innerDistance + ", innerRadius=" + alignment.value("innerRadius"));
            h.assertTrue(navigation.left(alignment.id()) + navigation.right(alignment.id()) > 0,
                    "Inner boundary target published no turn: left=" + navigation.left(alignment.id())
                            + ", right=" + navigation.right(alignment.id()) + ", boundaryDistanceSquared=" + innerDistance);
            placeAtCenter(target, mark.world(heart, false).add(0, 0, 8));
            var nearest = alignment(heart, 1);
            events.tick(heart);
            double outerDistance = SableBodyProbe.toWorld(h.getLevel(), target.getBoundingBox().getCenter())
                    .distanceToSqr(mark.world(heart, false));
            h.assertTrue(navigation.name(alignment.id()).equals(target.getName().getString())
                            && navigation.name(nearest.id()).equals(target.getName().getString()),
                    "Alignment missed the inclusive outer boundary: locked=" + navigation.name(alignment.id())
                            + ", nearest=" + navigation.name(nearest.id()) + ", boundaryDistanceSquared=" + outerDistance);
            placeAtCenter(target, mark.world(heart, false).add(0, 0, 8.25));
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty()
                            && navigation.left(alignment.id()) == 0 && navigation.right(alignment.id()) == 0
                            && navigation.name(nearest.id()).isEmpty(),
                    "Alignment retained a target or turn beyond the outer boundary");
            h.succeed();
        } finally {
            inside.discard();
            target.discard();
            outside.discard();
        }
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_lock", timeoutTicks = 24)
    public static void NearestSwitchesButLockSurvivesUntilItsTargetEntersTheHole(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var locked = alignment(heart, 0);
        var nearest = alignment(heart, 1);
        var mark = locked.anchors().getFirst();
        var center = mark.world(heart, false);
        var first = namedCow(h, "Original lock", center.add(0, 0, 5));
        var next = namedCow(h, "Closer in ring", center.add(0, 0, -6));
        var events = heart.modules().events();
        var navigation = events.navigation();
        try {
            heart.tryActivate(TestActors.creative(h.getLevel()));
            events.tick(heart);
            h.assertTrue(navigation.name(locked.id()).equals(first.getName().getString())
                            && navigation.name(nearest.id()).equals(first.getName().getString()),
                    "Both selections must begin with the same closest target in the ring");
            placeAtCenter(next, center.add(0, 0, -3.5));
            h.runAfterDelay(7, () -> {
                try {
                    events.tick(heart);
                    h.assertTrue(navigation.name(locked.id()).equals(first.getName().getString())
                                    && navigation.name(nearest.id()).equals(next.getName().getString()),
                            "Nearest did not reselect, or Locked abandoned an eligible target");
                    placeAtCenter(first, mark.world(heart, false).add(0, 0, 1.25));
                    events.tick(heart);
                    h.assertTrue(navigation.name(locked.id()).equals(next.getName().getString())
                                    && navigation.left(locked.id()) > 0 && navigation.right(locked.id()) == 0,
                            "Entering the inner radius did not revoke the lock and switch the turn output");
                    h.succeed();
                } finally {
                    first.discard();
                    next.discard();
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            first.discard();
            next.discard();
            throw failure;
        }
    }

    @GameTest(template = "combat", batch = "alignment_inner_radius_sources")
    public static void AlignmentRejectsSensorInsideTheHoleButKeepsWandOverride(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        sensor.edit("lineOfSight", 1, "");
        var alignment = alignment(heart, 0);
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        var center = alignment.anchors().getFirst().world(heart, false);
        var inside = namedCow(h, "Sensor lock", center.add(0, 0, 2));
        var other = namedCow(h, "Independent candidate", center.add(0, 0, 6));
        try {
            heart.tryActivate(TestActors.creative(h.getLevel()));
            var events = heart.modules().events();
            var navigation = events.navigation();
            var source = events.sensorAim(heart, sensor.id());
            h.assertTrue(source != null && source.id().equals(inside.getUUID()), "Sensor did not select the closer target");
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(),
                    "Sensor-linked alignment passed the inner limit or fell back to an independent target");
            placeAtCenter(inside, center.add(0, 0, 4));
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(inside.getName().getString()),
                    "Sensor-linked alignment did not reacquire when the source entered the detection ring");
            placeAtCenter(inside, center.add(0, 0, 2));
            heart.modules().commandTarget().entity(inside, h.getLevel().getGameTime() + 20, CommandTarget.TARGET_ALIGNMENT);
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(inside.getName().getString()),
                    "The local exclusion radius suppressed the explicit Command Wand order");
            heart.modules().commandTarget().clear();
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(), "Ending the wand order left the hole target selected");
            h.succeed();
        } finally {
            inside.discard();
            other.discard();
            heart.modules().commandTarget().clear();
        }
    }

    @GameTest(template = "combat", batch = "sensor_alignment_priority", timeoutTicks = 24)
    public static void SensorAndAlignmentPriorityOnlyTrackEligibleListedMobs(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        sensor.edit("radius", 8, "");
        var alignment = alignment(heart, 0);
        alignment.edit("innerRadius", 0, "");
        for (var module : List.of(sensor, alignment)) {
            var old = module.save();
            old.getCompound("Settings").remove("priorityOnly");
            h.assertTrue(VirtualModule.load(old).value("priorityOnly") == 0,
                    "Legacy " + module.type() + " enabled priority-only tracking");
        }
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = alignment.anchors().getFirst().world(heart, false);
        var cow = namedCow(h, "Close candidate", center.add(0, 0, 3));
        var pig = EntityType.PIG.create(h.getLevel());
        pig.setCustomName(Component.literal("Far preferred candidate"));
        pig.setNoAi(true);
        pig.setNoGravity(true);
        pig.setPos(center.add(0, -pig.getBbHeight() / 2, 6));
        h.getLevel().addFreshEntity(pig);
        var rules = heart.relations();
        var events = heart.modules().events();
        var navigation = events.navigation();
        try {
            rules.prioritizeMob("minecraft:pig");
            events.tick(heart);
            var first = events.sensorAim(heart, sensor.id());
            h.assertTrue(first != null && first.id().equals(pig.getUUID())
                            && navigation.name(alignment.id()).equals(pig.getName().getString()),
                    "Direct tracking ranked the closer unlisted mob ahead of the eligible preferred mob");
            for (var module : List.of(sensor, alignment))
                h.assertTrue(module.edit("priorityOnly", 1, "")
                                && VirtualModule.load(module.save()).value("priorityOnly") == 1,
                        "Priority-only setting did not round-trip for " + module.type());
            rules.removePriorityMob("minecraft:pig");
            heart.modules().changed();
            events.tick(heart);
            h.assertTrue(events.sensorAim(heart, sensor.id()) == null && navigation.name(alignment.id()).isEmpty(),
                    "Empty priority-only list retained a locked target or fell back to a nearby mob");

            rules.prioritizeMob("minecraft:cow");
            heart.modules().changed();
            h.runAfterDelay(6, () -> {
                try {
                    events.tick(heart);
                    var second = events.sensorAim(heart, sensor.id());
                    h.assertTrue(second != null && second.id().equals(cow.getUUID())
                                    && navigation.name(alignment.id()).equals(cow.getName().getString()),
                            "Adding an eligible type did not restore the sensor or the locked alignment");
                    rules.excludeMob("minecraft:cow");
                    events.tick(heart);
                    h.assertTrue(events.sensorAim(heart, sensor.id()) == null && navigation.name(alignment.id()).isEmpty(),
                            "A preferred mob kept a direct alignment lock or cached sensor selection after whitelisting");
                    h.succeed();
                } finally {
                    cow.discard();
                    pig.discard();
                }
            });
        } catch (RuntimeException | AssertionError failure) {
            cow.discard();
            pig.discard();
            throw failure;
        }
    }

    @GameTest(template = "combat", batch = "alignment_priority_sensor_link")
    public static void PriorityOnlyAlignmentFiltersItsSensorSourceButKeepsWandOverride(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var sensor = sensor(heart, Direction.EAST);
        sensor.edit("shape", 0, "");
        sensor.edit("radius", 8, "");
        var alignment = alignment(heart, 0);
        alignment.edit("priorityOnly", 1, "");
        alignment.edit("facingSource", 1, "");
        alignment.facingSensor(sensor.id());
        heart.tryActivate(TestActors.creative(h.getLevel()));
        var center = alignment.anchors().getFirst().world(heart, false);
        var cow = namedCow(h, "Linked candidate", center.add(0, 0, 5));
        var events = heart.modules().events();
        var navigation = events.navigation();
        var command = heart.modules().commandTarget();
        try {
            var source = events.sensorAim(heart, sensor.id());
            h.assertTrue(source != null && source.id().equals(cow.getUUID()),
                    "Unfiltered source sensor had no ordinary target");
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(),
                    "Alignment's own priority-only rule was ignored for a sensor source");
            heart.relations().prioritizeMob("minecraft:cow");
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(cow.getName().getString()),
                    "Alignment did not follow its preferred sensor target");
            heart.relations().removePriorityMob("minecraft:cow");
            command.entity(cow, h.getLevel().getGameTime() + 20, CommandTarget.TARGET_ALIGNMENT);
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).equals(cow.getName().getString()),
                    "The priority-only rule suppressed the explicit Command Wand order");
            command.clear();
            events.tick(heart);
            h.assertTrue(navigation.name(alignment.id()).isEmpty(),
                    "Ending the wand order left an unlisted sensor target selected");
            h.succeed();
        } finally {
            cow.discard();
            command.clear();
        }
    }

    @GameTest(template = "combat", batch = "alignment_world_point")
    public static void FixedWorldPointUsesMarkedAxesAndLoadedLineOfSight(GameTestHelper h) {
        var level = h.getLevel();
        var heart = fixture(h, SableLife.HEART.get());
        var module = alignment(heart, 0);
        h.assertTrue(module.edit("facingSource", 2, ""), "World-point source was rejected");
        h.assertTrue(new VirtualModule("navigation").value("lineOfSight") == 0, "Alignment no longer defaults to LOS On");
        module.edit("lineOfSight", 0, "");
        module.edit("priorityOnly", 1, "");
        module.edit("radius", 1, "");
        enableAlignmentChannels(heart, module);
        var anchor = module.anchors().getFirst();
        var center = anchor.world(heart, false);
        var point = center.add(8, 4, -4);
        var dimension = level.dimension().location().toString();
        h.assertTrue(HeartModules.status(module, heart).equals("unmarked"), "Missing point was marked ready");
        module.arenaCenter(point, dimension);
        var wall = BlockPos.containing(center.lerp(point, .5));
        var oldWall = level.getBlockState(wall);
        var cow = namedCow(h, "Wand target", center.add(-3, -2, 4));
        var command = heart.modules().commandTarget();
        var events = heart.modules().events();
        var navigation = events.navigation();
        try {
            heart.tryActivate(TestActors.creative(level));
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            command.entity(cow, level.getGameTime() + 20, CommandTarget.TARGET_ALIGNMENT);
            events.tick(heart);
            h.assertTrue(navigation.name(module.id()).equals(cow.getName().getString()), "Wand did not override the point");
            assertAlignmentChannels(h, heart, module, Set.of(1, 3, 5));

            module.arenaCenter(point, "minecraft:the_nether");
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(1, 3, 5));
            command.clear();
            events.tick(heart);
            h.assertTrue(HeartModules.status(module, heart).equals("unloaded"), "Wrong-dimension point was marked ready");
            assertAlignmentChannels(h, heart, module, Set.of());

            module.arenaCenter(point, dimension);
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            level.setBlockAndUpdate(wall, Blocks.STONE.defaultBlockState());
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of());
            module.edit("lineOfSight", 1, "");
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            var far = center.add(1000000, 0, 0);
            var farBlock = BlockPos.containing(far);
            h.assertTrue(!level.hasChunkAt(farBlock), "Distant test chunk was unexpectedly loaded");
            module.arenaCenter(far, dimension);
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of(4));
            module.edit("lineOfSight", 0, "");
            events.tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of());
            h.assertTrue(!level.hasChunkAt(farBlock), "Fixed world aiming loaded its target chunk");
            h.succeed();
        } finally {
            level.setBlockAndUpdate(wall, oldWall);
            cow.discard();
            command.clear();
        }
    }

    @GameTest(template = "combat", batch = "alignment_world_point_move")
    public static void MoveSetPowersFixedAlignmentWithoutChangingItsPoint(GameTestHelper h) {
        var heart = fixture(h, SableLife.HEART.get());
        var module = alignment(heart, 0);
        var center = module.anchors().getFirst().world(heart, false);
        h.assertTrue(module.edit("facingSource", 2, ""), "World-point source was rejected");
        module.arenaCenter(center.add(8, 4, -4), h.getLevel().dimension().location().toString());
        enableAlignmentChannels(heart, module);
        var sensor = sensor(heart, Direction.SOUTH);
        var controller = heart.modules().add("move_set");
        controller.edit("facingSource", 1, "");
        controller.facingSensor(sensor.id());
        var moves = controller.moveSet();
        h.assertTrue(moves.edit("add", 0, "", heart.modules())
                        && moves.edit("action_add", 0, "0|" + module.id(), heart.modules())
                        && moves.get(0).config().edit("inheritMoveTarget", 1, ""),
                "Could not attach alignment with target inheritance to the Move Set");
        var cow = namedCow(h, "Move target", center.add(0, 0, 4));
        try {
            heart.tryActivate(TestActors.creative(h.getLevel()));
            heart.modules().tick(heart);
            h.assertTrue(cow.getUUID().equals(heart.modules().moveTarget(module.id())),
                    "The Move Set did not dispatch its inherited target");
            assertAlignmentChannels(h, heart, module, Set.of(0, 2, 4));

            controller.edit("enabled", 0, "");
            heart.modules().changed();
            heart.modules().tick(heart);
            assertAlignmentChannels(h, heart, module, Set.of());
            h.succeed();
        } finally {
            cow.discard();
        }
    }

    private static void enableAlignmentChannels(HeartBlockEntity heart, VirtualModule module) {
        for (int i = 0; i < TargetNavigation.DIRECTIONS.size(); i++) {
            var channel = heart.wireless().channel(heart.wireless().add());
            channel.set(0, 1);
            channel.set(6, 3);
            module.edit("navigation" + TargetNavigation.DIRECTIONS.get(i) + "Channel", i + 1, "");
        }
    }

    private static void assertAlignmentChannels(GameTestHelper h, HeartBlockEntity heart, VirtualModule module,
                                                 Set<Integer> expectedChannels) {
        var anchor = module.anchors().getFirst();
        var pos = anchor.position(anchor.body(heart));
        var front = TargetNavigation.front(module);
        var faces = List.of(front.getCounterClockWise(), front.getClockWise(), Direction.UP, Direction.DOWN,
                front, front.getOpposite());
        for (int i = 0; i < faces.size(); i++) {
            int power = heart.wireless().output(i);
            h.assertTrue((power > 0) == expectedChannels.contains(i),
                    "Unexpected alignment channel " + i + ": " + power + ", expected active channels " + expectedChannels);
            h.assertTrue(h.getLevel().getSignal(pos, faces.get(i).getOpposite()) == power,
                    "Direction signal differs from its wireless channel: " + faces.get(i));
        }
    }

    private static VirtualModule alignment(HeartBlockEntity heart, int lockMode) {
        var module = heart.modules().add("navigation");
        module.anchors(List.of(ModuleAnchor.create(heart, heart.getBlockPos(), Direction.EAST)));
        module.edit("trigger", 0, "");
        module.edit("target", 1, "");
        module.edit("lineOfSight", 1, "");
        module.edit("radius", 8, "");
        module.edit("innerRadius", 3, "");
        module.edit("targetLock", lockMode, "");
        return module;
    }

    private static Cow namedCow(GameTestHelper h, String name, Vec3 center) {
        var cow = EntityType.COW.create(h.getLevel());
        cow.setCustomName(Component.literal(name));
        cow.setNoAi(true);
        cow.setNoGravity(true);
        placeAtCenter(cow, center);
        h.getLevel().addFreshEntity(cow);
        return cow;
    }

    private static void placeAtCenter(Cow cow, Vec3 center) {
        cow.setPos(center.add(0, -cow.getBbHeight() / 2, 0));
    }

    private static HeartBlockEntity fixture(GameTestHelper h, Block block) {
        return fixture(h, block, 40);
    }

    private static HeartBlockEntity fixture(GameTestHelper h, Block block, int height) {
        var level = h.getLevel();
        var origin = h.absolutePos(new BlockPos(3, height, 3));
        level.setBlockAndUpdate(origin, block.defaultBlockState());
        level.setBlockAndUpdate(origin.north(), Blocks.IRON_BLOCK.defaultBlockState());
        var body = SubLevelAssemblyHelper.assembleBlocks(level, origin, List.of(origin, origin.north()),
                new BoundingBox3i(origin.getX(), origin.getY(), origin.getZ() - 1, origin.getX(), origin.getY(), origin.getZ()));
        var heart = (HeartBlockEntity) level.getBlockEntity(body.getPlot().getCenterBlock());
        LoadedCoreIndex.observe(heart);
        return heart;
    }
}
