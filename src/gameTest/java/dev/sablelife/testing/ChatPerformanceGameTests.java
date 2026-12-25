package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import dev.sablelife.SableLife;
import dev.sablelife.compat.photomancy.PhotomancyRespawnBridge;
import dev.sablelife.compat.photomancy.SpawnTemplateBridge;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.VirtualModule;
import io.netty.channel.*;
import io.netty.channel.embedded.EmbeddedChannel;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSetTimePacket;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.*;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.gametest.*;
import net.neoforged.neoforge.network.registration.NetworkRegistry;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/**
 * Compile the same fixture on either side of the feature. The old build sees the same generated cores,
 * connected speakers and damage. Only the new build has the matching hook and authored modules.
 * Times omit vanilla delivery and signing. Wire observations are scoped to synchronous matching only.
 */
@GameTestHolder("sablelife_chat_perf_tests")
@PrefixGameTestTemplate(false)
@EventBusSubscriber(modid="sablelife_tests")
public final class ChatPerformanceGameTests {
    private static final int CORES = 24, USERS = 4, RULES = 8, WARM = 100, SAMPLES = 200;
    private static final int STAGE = WARM + SAMPLES;
    private static final String[] SCENES = {"empty", "idle", "ordinary", "burst", "damage"};
    private static final String[] WORDS = {"stop", "follow", "go", "hold", "jump", "turn", "stay", "join me"};
    private static Run current;
    private static long tickStart;

    private record Body(HeartBlockEntity core, ServerSubLevel body, Vector3d position) {}
    private record User(ServerPlayer player, EmbeddedChannel channel) {}

    @SubscribeEvent(priority=EventPriority.HIGHEST)
    public static void pre(ServerTickEvent.Pre event) {
        tickStart = System.nanoTime();
    }

    @SubscribeEvent(priority=EventPriority.LOWEST)
    public static void post(ServerTickEvent.Post event) {
        if (current == null) return;
        double elapsed = (System.nanoTime() - tickStart) / 1e6;
        if (current.generationTick == 0) current.generationTick = elapsed;
        if (current.slot >= 0) {
            current.ms[current.slot] = elapsed;
            current.slot = -1;
        }
    }

    @GameTest(template="combat",batch="chat_perf",timeoutTicks=1800)
    public static void compareMultipleCoresAndSpeakers(GameTestHelper h) {
        var run = new Run(h);
        current = run;
        h.testInfo.addListener(run);
        run.prepare();
        h.onEachTick(run::step);
    }

    private static final class Run implements GameTestListener {
        final GameTestHelper h;
        final List<Body> bodies = new ArrayList<>();
        final List<ChunkPos> tickets = new ArrayList<>();
        final List<User> users = new ArrayList<>();
        final List<VirtualModule> selectors = new ArrayList<>();
        final double[] ms = new double[SAMPLES];
        final boolean enabled = VirtualModule.supportsType("chat_sensor");
        final com.sun.management.ThreadMXBean allocation = ManagementFactory.getThreadMXBean()
                instanceof com.sun.management.ThreadMXBean bean && bean.isThreadAllocatedMemoryEnabled() ? bean : null;
        MethodHandle chat;
        boolean matching, closed;
        long packets, messages, chatNs, hits, hitNs, heapBefore, allocatedBefore;
        double generationTick, maxPlace, sumPlace;
        int age, scene, slot = -1;
        Run(GameTestHelper h) { this.h = h; }

        void prepare() {
            var level = h.getLevel();
            var p = h.absolutePos(new BlockPos(4,80,4));
            level.setBlockAndUpdate(p, SableLife.HEART.get().defaultBlockState());
            var seed = SubLevelAssemblyHelper.assembleBlocks(level,p,List.of(p),
                    new BoundingBox3i(p.getX(),p.getY(),p.getZ(),p.getX(),p.getY(),p.getZ()));
            var source = (HeartBlockEntity)level.getBlockEntity(seed.getPlot().getCenterBlock());
            var ch = source.wireless().channel(source.wireless().add());
            ch.set(6,3);
            ch.set(0,1);
            var template = SpawnTemplateBridge.inspect(SableBlueprintExporter.exportSelected(level,Vec3.ZERO,
                    List.of(seed.getUniqueId())).save()).template();
            for (int i=0; i<CORES; i++) {
                var pos = h.absoluteVec(new Vec3(8+i%6*6,80,12+i/6*6));
                var chunk = new ChunkPos(BlockPos.containing(pos));
                if (level.setChunkForced(chunk.x,chunk.z,true)) tickets.add(chunk);
                level.getChunkAt(BlockPos.containing(pos));
                long began = System.nanoTime();
                var build = PhotomancyRespawnBridge.createSpawn(template,new CompoundTag(),pos,new Quaterniond());
                h.assertTrue(build.step(level).equals("DONE"),"Native blueprint failed");
                double duration = (System.nanoTime()-began)/1e6;
                sumPlace += duration;
                maxPlace = Math.max(maxPlace,duration);
                var core = build.heart(level);
                core.tryActivate(TestActors.creative(level));
                h.assertTrue(core.operational(),"Perf core inactive");
                var body = (ServerSubLevel)Sable.HELPER.getContaining(level,core.getBlockPos());
                bodies.add(new Body(core,body,new Vector3d(body.logicalPose().position())));
            }
            for (int i=0; i<USERS; i++) connect(i);
            // Resolve feature capabilities once. Never silently benchmark an unsupported new build.
            if (enabled) try {
                chat = MethodHandles.publicLookup().findStatic(Class.forName("dev.sablelife.module.ChatControl"),
                        "chat", MethodType.methodType(void.class,ServerPlayer.class,String.class));
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
        }

        void connect(int index) {
            var level = h.getLevel();
            var server = level.getServer();
            var profile = new GameProfile(UUID.randomUUID(),"ChatPerf"+index);
            var user = new ServerPlayer(server,level,profile,ClientInformation.createDefault());
            var connection = new Connection(PacketFlow.SERVERBOUND);
            var channel = new EmbeddedChannel(new ChannelOutboundHandlerAdapter() {
                @Override public void write(ChannelHandlerContext ctx,Object msg,ChannelPromise promise) throws Exception {
                    if (matching) packets++;
                    super.write(ctx,msg,promise);
                }
            },connection);
            users.add(new User(user,channel));
            NetworkRegistry.configureMockConnection(connection);
            server.getPlayerList().placeNewPlayer(connection,user,CommonListenerCookie.createInitial(profile,false));
            user.setGameMode(GameType.CREATIVE);
            user.setNoGravity(true);
            user.setPos(h.absoluteVec(new Vec3(20+index,82,20)));
            matching = true;
            long before = packets;
            user.connection.send(new ClientboundSetTimePacket(1,1,true));
            matching = false;
            h.assertTrue(packets > before,"Network probe did not observe its positive control");
        }

        void configure(HeartBlockEntity core) {
            var sensor = core.modules().add("chat_sensor");
            var owner = core.modules().add("change_owner");
            h.assertTrue(sensor != null && sensor.edit("chatAudience",5,"") && sensor.edit("chatCall",0,"")
                    && sensor.edit("chatRadius",64,"") && owner != null && owner.edit("ownerSource",2,"")
                    && owner.edit("ownerRange",64,"") && owner.edit("trigger",1,""),"Performance module configuration");
            selectors.add(owner);
            try {
                var rules = sensor.getClass().getMethod("chatRules").invoke(sensor);
                var add = rules.getClass().getMethod("add");
                for (String keyword:WORDS) {
                    var row = add.invoke(rules);
                    var edit = row.getClass().getMethod("edit",String.class,double.class,String.class);
                    h.assertTrue((boolean)edit.invoke(row,"keyword",0d,keyword) && (boolean)edit.invoke(row,"cooldown",0d,"")
                            && (boolean)edit.invoke(row,"channel",1d,""),"Performance row configuration");
                }
            } catch (ReflectiveOperationException ex) { throw new IllegalStateException(ex); }
            core.modules().changed();
        }

        void step() {
            if (closed) return;
            if (age==STAGE) {
                report();
                if (++scene==SCENES.length) {
                    verifyDamage();
                    h.succeed();
                    return;
                }
                age = 0;
                if (enabled && scene==1) for (var item:bodies) configure(item.core);
            }
            var pipeline = SubLevelPhysicsSystem.get(h.getLevel()).getPipeline();
            for (var item:bodies) {
                pipeline.resetVelocity(item.body);
                pipeline.teleport(item.body,item.position,new Quaterniond());
            }
            for (var user:users) user.channel.releaseOutbound();
            if (age==WARM) {
                heapBefore = heap();
                allocatedBefore = allocated();
                packets = messages = chatNs = hits = hitNs = 0;
                Arrays.fill(ms,0);
            }
            if (age>=WARM) slot = age-WARM;
            if (scene==2 && age%5==0) speak((age/5)%USERS,age%10==0 ? "join me" : "hello there");
            if (scene==3) for (int i=0; i<8; i++) speak(i%USERS,i%2==0 ? "join me" : "hello there");
            if (scene==4) damage();
            age++;
        }

        void speak(int index,String text) {
            var player = users.get(index).player;
            matching = true;
            long begin = System.nanoTime();
            try {
                if (chat!=null) chat.invokeExact(player,text);
            } catch (Throwable ex) { throw new IllegalStateException(ex); }
            finally { matching = false; }
            chatNs += System.nanoTime()-begin;
            messages++;
        }

        void damage() {
            long begin = System.nanoTime();
            for (int i=0; i<CORES; i++) {
                int speaker = (age+i)%USERS;
                var player = users.get(speaker).player;
                h.assertTrue(bodies.get(i).core.damageFromHit(null,speaker==0 ? .04f : .02f,player,
                        h.getLevel().damageSources().playerAttack(player),null),"Rejected performance hit");
                hits++;
            }
            hitNs += System.nanoTime()-begin;
        }

        void verifyDamage() {
            if (!enabled) return;
            for (int i=0; i<CORES; i++) {
                var core = bodies.get(i).core;
                h.assertTrue(selectors.get(i).edit("trigger",0,""),"Damage selector rejected");
                core.modules().changed();
                core.modules().tick(core);
                h.assertTrue(core.relations().isOwner(users.getFirst().player),"Wrong top attacker on core "+i);
            }
            System.out.println("CHAT_PERF_OWNER_PASS cores="+CORES);
        }

        long allocated() { return allocation==null ? 0 : allocation.getCurrentThreadAllocatedBytes(); }
        static long heap() { return Runtime.getRuntime().totalMemory()-Runtime.getRuntime().freeMemory(); }

        void report() {
            long heapAfter = heap();
            double allocatedKiB = allocation==null ? -1 : (allocated()-allocatedBefore)/1024.0/SAMPLES;
            var sorted = ms.clone();
            Arrays.sort(sorted);
            h.assertTrue(sorted[0]>0,"Incomplete tick samples");
            for (var item:bodies) {
                h.assertTrue(item.core.operational(),"Lost a benchmark core");
                if (enabled && (scene==2 || scene==3))
                    h.assertTrue(item.core.wireless().output(0)==15,"Chat failed to reach all benchmark cores");
            }
            System.out.printf(Locale.ROOT,"CHAT_PERF scene=%s feature=%s cores=%d users=%d rules=%d warm=%d ticks=%d "
                    +"generationTickMs=%.3f meanPlaceMs=%.3f maxPlaceMs=%.3f mspt=%.4f p95=%.4f max=%.4f "
                    +"messages=%d chatUs=%.4f packets=%d hits=%d hitUs=%.4f heapStartMiB=%.2f heapEndMiB=%.2f allocatedKiBPerTick=%.2f%n",
                    SCENES[scene],enabled,CORES,USERS,scene>0 && enabled ? RULES : 0,WARM,SAMPLES,
                    generationTick,sumPlace/CORES,maxPlace,Arrays.stream(ms).average().orElseThrow(),sorted[189],sorted[199],
                    messages,chatNs/1000.0/Math.max(1,messages),packets,hits,hitNs/1000.0/Math.max(1,hits),
                    heapBefore/1048576.0,heapAfter/1048576.0,allocatedKiB);
        }

        void close() {
            if (closed) return;
            closed = true;
            current = null;
            var level = h.getLevel();
            var players = level.getServer().getPlayerList();
            for (var user:users) {
                if (players.getPlayer(user.player.getUUID())==user.player) players.remove(user.player);
                user.channel.finishAndReleaseAll();
            }
            for (var item:bodies) item.core.resetForCreative(TestActors.creative(level));
            for (var ticket:tickets) level.setChunkForced(ticket.x,ticket.z,false);
        }
        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testAddedForRerun(GameTestInfo old,GameTestInfo retry,GameTestRunner runner) { close(); }
        @Override public void testPassed(GameTestInfo info,GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info,GameTestRunner runner) { close(); }
    }
}
