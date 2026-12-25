package dev.sablelife.testing;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintExporter;
import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintRootFiles;
import dev.ryanhcode.sable.api.SubLevelAssemblyHelper;
import dev.ryanhcode.sable.companion.math.BoundingBox3i;
import dev.sablelife.SableLife;
import dev.sablelife.compat.photomancy.SpawnTemplateBridge;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.ChatControl;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.HeartModules;
import dev.sablelife.module.ModuleAnchor;
import dev.sablelife.module.ModuleArena;
import dev.sablelife.module.VirtualModule;
import dev.sablelife.ownership.CommandBlueprintSpawns;
import dev.sablelife.ownership.LoadedCoreIndex;
import io.netty.channel.embedded.EmbeddedChannel;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

/** Generates shareable examples from fresh structures and tests the actual files through the spawn command. */
@GameTestHolder("sablelife_chat_blueprints_tests")
@PrefixGameTestTemplate(false)
public final class ChatBlueprintGameTests {
    private static final Path EXPORT = Path.of("chat-blueprints", UUID.randomUUID().toString());

    // Mirrored half sections. +X is the right edge and each string advances one block south.
    private static void layer(Map<BlockPos,Block> blocks, Block trim, int y, int z, String... rows) {
        for (String row : rows) {
            for (int x=0; x<row.length(); x++) {
                Block block = switch(row.charAt(x)) {
                    case 'H' -> SableLife.HEART.get();
                    case 'W' -> Blocks.WHITE_CONCRETE;
                    case 'B' -> Blocks.BLACK_CONCRETE;
                    case 'D' -> Blocks.DEEPSLATE_TILES;
                    case 'I' -> Blocks.IRON_BLOCK;
                    case 'E' -> Blocks.SEA_LANTERN;
                    case 'G' -> Blocks.TINTED_GLASS;
                    case 'A' -> trim;
                    case '.' -> null;
                    default -> throw new IllegalArgumentException(row);
                };
                if (block != null) {
                    blocks.put(new BlockPos(x,y,z),block);
                    if (x!=0) blocks.put(new BlockPos(-x,y,z),block);
                }
            }
            z++;
        }
    }

    private static Map<BlockPos,Block> shape(String name) {
        var blocks = new LinkedHashMap<BlockPos,Block>();
        if (name.equals("Wolf")) {
            Block trim = Blocks.WAXED_CUT_COPPER;
            layer(blocks,trim,-2,-2,".D",".B",".",".D",".B");
            layer(blocks,trim,-1,-1,".I","D","D",".I");
            layer(blocks,trim, 0,-4,"W","WW","WW","AA","HI","II","II","D");
            layer(blocks,trim, 1,-4,"B","WE","II","II",".","A",".","D","W");
            layer(blocks,trim, 2,-3,"DD","II",".",".",".",".",".","W");
            layer(blocks,trim, 3,-2,".D");
        } else {
            Block trim = switch(name) {
                case "Alpha" -> Blocks.ORANGE_CONCRETE;
                case "Bravo" -> Blocks.LIGHT_BLUE_CONCRETE;
                case "Charlie" -> Blocks.LIME_CONCRETE;
                default -> throw new IllegalArgumentException(name);
            };
            layer(blocks,trim,-1,-1,".D",".B",".D");
            layer(blocks,trim, 0,-1,"GA","HI","DA");
            layer(blocks,trim, 1, 0,".A","A");
        }
        return blocks;
    }

    private static void require(boolean result, String detail) {
        if (!result) throw new IllegalStateException("Chat blueprint: " + detail);
    }

    private static void text(VirtualModule m, String key, String value) {
        require(m.edit(key,0,value),m.type()+"."+key);
    }

    private static void value(VirtualModule m, String key, double value) {
        require(m.edit(key,value,""),m.type()+"."+key+"="+value);
    }

    private static void channels(HeartBlockEntity core, String... names) {
        for (String name : names) {
            var channel=core.wireless().channel(core.wireless().add());
            channel.set(6,3);
            channel.set(0,1);
            require(channel.name(name) && channel.configured() && channel.programmed(),name);
        }
    }

    private static VirtualModule module(HeartBlockEntity core, String type, String name, int triggerChannel) {
        var m=core.modules().add(type);
        require(m!=null,type);
        text(m,"name",name);
        if (triggerChannel>0) {
            value(m,"trigger",2);
            value(m,"channel",triggerChannel);
        }
        if (!m.coreModule()) m.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos(),Direction.NORTH)));
        return m;
    }

    private static void message(HeartBlockEntity core, int channel, String message) {
        var m=module(core,"message_display","Reply " + channel,channel);
        value(m,"messageRadius",32);
        require(m.messages().edit("text",0,message),"message");
    }

    private static void sound(HeartBlockEntity core, int channel, double pitch) {
        var m=module(core,"trigger_sound","Sound " + channel,channel);
        text(m,"triggerSound","minecraft:block.note_block.bass");
        value(m,"pitch",pitch);
        value(m,"volume",.7);
    }

    private static void logic(HeartBlockEntity core, String name, int output, int... inputs) {
        var m=module(core,"signal_logic",name,0);
        value(m,"logicChannel",output);
        for (int i=0;i<inputs.length;i++) {
            int input=inputs[i];
            var row=i==0?m.signalRules().rows().getFirst():m.signalRules().add();
            require(row.edit("signalInput",Math.abs(input)) && row.edit("signalCondition",input<0?1:0),name);
        }
    }

    private static VirtualModule listener(HeartBlockEntity core, String name, int call, int audience, int radius) {
        var m=module(core,"chat_sensor",name,0);
        value(m,"chatCall",call);
        value(m,"chatAudience",audience);
        value(m,"chatRadius",radius);
        return m;
    }

    private static UUID rule(VirtualModule m, String keyword, int channel, int mode) {
        var row=m.chatRules().add();
        require(row.edit("name",0,keyword) && row.edit("keyword",0,keyword)
                && row.edit("channel",channel,"") && row.edit("output",mode,""),keyword);
        return row.id();
    }

    private static void scout(HeartBlockEntity core,String name) {
        boolean squadA=!name.equals("Charlie");
        channels(core,"Attack","Follow","Stay","Retreat","Roll call","Squad response","Lamp","Drive");
        // Follow latches until Stay resets it. A retreat briefly takes priority without losing the order.
        var follow=core.wireless().channel(1);
        require(follow.set(7,1) && follow.set(8,3),"follow latch");
        var individual=listener(core,"Individual + all",1,2,32);
        value(individual,"chatAll",squadA?1:0);
        rule(individual,"report",5,0);
        rule(individual,"light on",7,2);
        rule(individual,"light off",7,3);
        var squad=listener(core,"Squad",3,2,32);
        text(squad,"chatLabel",squadA?"Squad A":"Squad B");
        rule(squad,"report",6,0);
        rule(squad,"retreat",4,0);
        var direct=listener(core,"Orders",1,0,32);
        rule(direct,"attack",1,0);
        rule(direct,"follow me",2,0);
        rule(direct,"stay",3,0);
        var retreat=listener(core,"Recall",1,0,32);
        value(retreat,"chatAll",squadA?1:0);
        rule(retreat,"撤退",4,0);
        rule(retreat,"retreat",4,0);
        message(core,5,name+" online.");
        message(core,6,name+" ready for "+(squadA?"Squad A.":"Squad B."));
        sound(core,5,1.5);
        sound(core,6,1);
        var light=module(core,VirtualModule.LIGHT_SOURCE,"Headlamp",7);
        light.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().north(),Direction.NORTH)));
        value(light,"lightColor",name.equals("Alpha")?1:squadA?2:4);
        value(light,"lightBrightness",15);

        var hit=module(core,"melee","Front strike",1);
        hit.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().north().west(),Direction.NORTH),
                ModuleAnchor.create(core,core.getBlockPos().north().east(),Direction.NORTH)));
        value(hit,"damage",1);
        value(hit,"interval",25);
        value(hit,"meleeLength",2);
        value(hit,"meleeHeight",3);
        value(hit,"meleeWidth",3);
        sound(core,1,.7);

        var back=module(core,"linear_movement","Reverse",4);
        value(back,"linearMode",1);
        value(back,"moveAim",0);
        value(back,"moveHorizontal",180);
        value(back,"moveDistance",1.5);
        value(back,"travelSpeed",3);
        value(back,"moveGravity",1);
        value(back,"chargeTime",0);
        value(back,"interval",25);
        logic(core,"Follow unless reversing",8,2,-4);
        balancedFollow(core,8,32);
    }

    private static void balancedFollow(HeartBlockEntity core,int channel,int radius) {
        var facing=module(core,"auto_facing","Watch owner",channel);
        value(facing,"target",4);
        value(facing,"facingSpeed",100);
        value(facing,"facingRange",radius);
        var trim=module(core,"hover_anchor","Balance",0);
        for (String axis : List.of("hoverX","hoverY","hoverZ")) value(trim,axis,0);
        for (String axis : List.of("hoverPitch","hoverRoll")) value(trim,axis,1);
        var walk=module(core,"linear_movement","Follow owner",channel);
        value(walk,"linearMode",1);
        value(walk,"moveAim",1);
        value(walk,"target",4);
        value(walk,"moveTargetRange",radius);
        value(walk,"moveStopDistance",5);
        value(walk,"travelSpeed",3);
        value(walk,"moveGravity",1);
        value(walk,"moveStep",1);
        value(walk,"chargeTime",0);
        value(walk,"interval",5);
    }

    private static void wolf(HeartBlockEntity core) {
        // The source uses the reserved Wilds faction, never an author's private faction.
        core.relations().faction(FactionRegistry.WILDS);
        channels(core,"Low HP","Owner present","Recruit","Bite","Joined","Stay","Follow");
        var phase=module(core,"health_phase","Offer at low HP",0).healthPhaseRules().rows().getFirst();
        require(phase.edit("phaseUpper",19.99) && phase.edit("phaseLower",0)
                && phase.edit("phaseChannel",1),"HP gate");
        var owner=module(core,"sensor","Find owner",0);
        value(owner,"target",4);
        value(owner,"radius",48);
        value(owner,"lineOfSight",0);
        value(owner,"sensorChannel",2);
        logic(core,"Low HP without owner",3,1,-2);
        logic(core,"Defend when healthy and alone",4,-1,-2);
        logic(core,"Walk unless told to stay",7,2,-6);

        var listen=listener(core,"Recruitment",1,5,8);
        value(listen,"trigger",2);
        value(listen,"channel",3);
        var rule=rule(listen,"join me",0,0);
        var change=module(core,"change_owner","Accept speaker once",3);
        value(change,"ownerSource",3);
        value(change,"ownerFaction",1);
        value(change,"ownerRange",8);
        value(change,"ownerSuccess",5);
        change.chatRules().bind(listen.id(),rule);
        message(core,3,"Stay close and say: Wolf, join me");
        message(core,5,"I'm with you. Say Wolf stay or Wolf follow me.");
        sound(core,5,2);
        var heal=module(core,"health_adjustment","Recover on joining",5);
        value(heal,"healthAmount",100);
        value(heal,"healthUnits",1);

        var orders=listener(core,"Owner orders",1,0,48);
        rule(orders,"stay",6,2);
        rule(orders,"follow me",6,3);
        var bite=module(core,"melee","Short bite",0);
        bite.anchors(List.of(ModuleAnchor.create(core,core.getBlockPos().north(3).west(),Direction.NORTH),
                ModuleAnchor.create(core,core.getBlockPos().north(3).east().above(),Direction.NORTH)));
        value(bite,"damage",1);
        value(bite,"interval",40);
        value(bite,"meleeLength",2);
        value(bite,"meleeHeight",3);
        value(bite,"meleeWidth",3);
        var guard=module(core,"move_set","Guard until wounded",4);
        value(guard,"ignoreConditions",1);
        var move=guard.moveSet();
        require(move.edit("add",0,"",core.modules())
                && move.edit("name",0,"0|Bite",core.modules())
                && move.edit("action_add",0,"0|"+bite.id(),core.modules())
                && move.edit("action_duration",4,"0|0",core.modules()),"guard move");
        balancedFollow(core,7,48);
    }

    private static Path export(ServerLevel level, String name, BlockPos origin) throws IOException {
        var blocks=shape(name);
        var positions=new ArrayList<BlockPos>();
        blocks.forEach((offset,block)->{
            BlockPos pos=origin.offset(offset);
            level.getChunkAt(pos);
            level.setBlock(pos,block.defaultBlockState(),2);
            positions.add(pos);
        });
        var body=SubLevelAssemblyHelper.assembleBlocks(level,origin,positions,
                new BoundingBox3i(origin.getX()-1,origin.getY()-2,origin.getZ()-4,
                        origin.getX()+1,origin.getY()+3,origin.getZ()+4));
        var core=(HeartBlockEntity)level.getBlockEntity(body.getPlot().getCenterBlock());
        var author=TestActors.creative(level);
        require(core.editCore(author,"name",0,name) && core.editCore(author,"health",100,""),"core settings");
        if (name.equals("Wolf")) wolf(core); else scout(core,name);
        core.modules().changed();
        var raw=SableBlueprintExporter.exportSelected(level,ModuleArena.corePosition(core),List.of(body.getUniqueId())).save();
        Files.createDirectories(EXPORT);
        // Photomancy normalizes root filenames to lowercase, even on case-sensitive servers.
        Path path=EXPORT.resolve("sl-chat-"+name.toLowerCase(java.util.Locale.ROOT)+".nbt");
        NbtIo.writeCompressed(raw,path);
        var saved=NbtIo.readCompressed(path,NbtAccounter.create(8*1024*1024));
        var info=SpawnTemplateBridge.inspect(saved);
        require(info.canActivate() && info.blocks()==blocks.size() && info.parts()==1,"geometry "+name);
        require(!saved.toString().contains(author.getGameProfile().getName()) && !saved.toString().contains("ChatTest_"),"author leaked");
        System.out.println("CHAT_BLUEPRINT_EXPORTED "+path+" blocks="+info.blocks()+" modules="+core.modules().all().size());
        return path;
    }

    private static HeartBlockEntity place(ServerLevel level, Path template, BlockPos pos, String name)
            throws IOException,CommandSyntaxException {
        var server=level.getServer();
        var source=server.createCommandSourceStack().withLevel(level).withPosition(pos.getCenter()).withPermission(2);
        // Never overwrite a server blueprint, even if an example with the same name is installed.
        var label="sl-chat-"+name.toLowerCase(java.util.Locale.ROOT)+"-"+UUID.randomUUID();
        var imported=SableBlueprintRootFiles.path(server,label);
        Files.createDirectories(imported.getParent());
        Files.copy(template,imported);
        try {
            var result=server.getCommands().getDispatcher().execute("sablelife blueprint spawn "+label+" false",source);
            require(result==1,"spawn rejected "+name);
            CommandBlueprintSpawns.get(server).advance(server);
        } finally {
            Files.deleteIfExists(imported);
        }
        var core=LoadedCoreIndex.all(level).stream()
                .filter(h->ModuleArena.corePosition(h).distanceToSqr(pos.getCenter())<16).findFirst().orElse(null);
        require(core!=null && !core.operational(),"command placement "+name);
        require(core.creatureName().equals(name) && core.relations().ownerName().isEmpty(),"name or preset owner "+name);
        for (var m:core.modules().all()) {
            if (m.type().equals("chat_sensor")) require(m.chatRules().players().isEmpty(),"nonempty player list");
            if (m.type().equals("change_owner")) {
                var sensor=core.modules().find(m.chatRules().sensorId());
                require(sensor!=null && sensor.chatRules().find(m.chatRules().ruleId())!=null,"missing chat binding");
            }
        }
        return core;
    }

    private static void activate(ServerLevel level, HeartBlockEntity core) {
        // Imports intentionally lock chat replies. The operator reviews and confirms each row in the dashboard.
        var editor=new ServerPlayer(level.getServer(),level,new GameProfile(UUID.randomUUID(),"ChatTest_OP"),
                ClientInformation.createDefault()) {
            @Override protected int getPermissionLevel() { return 2; }
        };
        editor.connection=new net.minecraft.server.network.ServerGamePacketListenerImpl(level.getServer(),
                new Connection(PacketFlow.SERVERBOUND),editor,CommonListenerCookie.createInitial(editor.getGameProfile(),false)) {
            @Override public void send(net.minecraft.network.protocol.Packet<?> packet,net.minecraft.network.PacketSendListener callback) {}
        };
        editor.setGameMode(GameType.CREATIVE);
        editor.setPos(ModuleArena.corePosition(core));
        var menu=new HeartDashboardMenu(1,editor.getInventory(),core);
        for (var m:core.modules().all()) {
            if (!m.type().equals("message_display")) continue;
            require(m.commandApprovalRequired(),"unreviewed reply not locked");
            var reply=m.messages().rows().getFirst().text();
            require(menu.action(editor,core.modules().revision(),m.id(),"msg_row","text",0,reply),"confirm reply");
        }
        core.tryActivate(editor);
        require(core.operational(),"activation "+core.creatureName());
        for (var m:core.modules().all())
            require(HeartModules.status(m,core).equals("valid"),m.name()+" status "+HeartModules.status(m,core));
    }

    private static void verifySignal(HeartBlockEntity core, int channel, boolean powered) {
        int actual=core.wireless().output(channel-1);
        if (actual!=(powered?15:0)) {
            System.out.println("CHAT_BP_DIAG alive="+core.operational()+" removed="+core.isRemoved()+" pos="+ModuleArena.corePosition(core)
                    +" HP="+core.health().current()+" master="+core.wireless().master()+" ticks="+core.wireless().elapsed());
            for (int i=0;i<core.wireless().size();i++)
                System.out.println("CHAT_BP_DIAG "+i+" "+core.wireless().channel(i).name()+" "+core.wireless().output(i));
            for (var m:core.modules().all())
                System.out.println("CHAT_BP_DIAG "+m.name()+" "+HeartModules.status(m,core)+" trigger="+m.value("trigger")+" on="
                        +HeartModules.triggered(m,core)+" "+core.modules().signalLogic.snapshot(m.id()));
        }
        require(actual==(powered?15:0),core.creatureName()+" channel "+channel+" actual "+actual+" expected power "+powered);
    }

    // Register normal player profiles only in this disposable GameTest server. No real account or client is involved.
    private static final class Speaker implements GameTestListener {
        final ServerPlayer player;
        final EmbeddedChannel transport;
        final List<String> replies = new ArrayList<>();
        boolean closed;

        Speaker(GameTestHelper helper, String name, Vec3 location) {
            var level=helper.getLevel();
            var server=level.getServer();
            var profile=new GameProfile(UUID.randomUUID(),name);
            player=new ServerPlayer(server,level,profile,ClientInformation.createDefault()) {
                @Override public void displayClientMessage(net.minecraft.network.chat.Component text,boolean overlay) {
                    if (!overlay) replies.add(text.getString());
                }
            };
            var connection=new Connection(PacketFlow.SERVERBOUND);
            transport=new EmbeddedChannel(connection);
            NetworkRegistry.configureMockConnection(connection);
            helper.testInfo.addListener(this);
            server.getPlayerList().placeNewPlayer(connection,player,CommonListenerCookie.createInitial(profile,false));
            player.setGameMode(GameType.SURVIVAL);
            move(location);
        }

        void move(Vec3 point) {
            player.setNoGravity(true);
            player.setPos(point);
        }
        void say(String text) { ChatControl.chat(player,text); }
        void close() {
            if (closed) return;
            closed=true;
            var list=player.server.getPlayerList();
            if (list.getPlayer(player.getUUID())==player) list.remove(player);
            transport.finishAndReleaseAll();
        }
        @Override public void testStructureLoaded(GameTestInfo info) {}
        @Override public void testAddedForRerun(GameTestInfo old,GameTestInfo retry,GameTestRunner runner) { close(); }
        @Override public void testPassed(GameTestInfo info,GameTestRunner runner) { close(); }
        @Override public void testFailed(GameTestInfo info,GameTestRunner runner) { close(); }
    }

    private static void prepare(GameTestHelper helper, BlockPos center) {
        var level=helper.getLevel();
        // A following test may start in an overlapping chunk before our cleanup runs.
        var tickets = new GameTestChunkTickets(helper);
        for (int x=-24;x<=24;x+=8) for (int z=-24;z<=24;z+=8) {
            var pos=center.offset(x,0,z);
            tickets.load(pos.getX() >> 4, pos.getZ() >> 4);
        }
        for (int x=-21;x<=21;x++) for (int z=-15;z<=15;z++)
            level.setBlock(center.offset(x,-4,z),Blocks.STONE.defaultBlockState(),2);
    }

    @GameTest(template="combat",batch="chat_blueprints",timeoutTicks=300)
    public static void exportPlaceAndRecruit(GameTestHelper test) throws IOException,CommandSyntaxException {
        var level=test.getLevel();
        var center=test.absolutePos(new BlockPos(3,25,3));
        prepare(test,center);
        var source=center.south(64).above(12);
        var wolfTemplate=export(level,"Wolf",source);
        var main=place(level,wolfTemplate,center,"Wolf");
        var other=place(level,wolfTemplate,center.west(15),"Wolf");
        require(!main.creatureId().equals(other.creatureId()),"copies share core identity");
        // Mimic natural generation. A player import must keep the regular faction privacy rules.
        main.relations().faction(FactionRegistry.WILDS);
        var alpha=place(level,export(level,"Alpha",source.east(8)),center.north(12).west(6),"Alpha");
        var bravo=place(level,export(level,"Bravo",source.east(16)),center.north(12),"Bravo");
        var charlie=place(level,export(level,"Charlie",source.east(24)),center.north(12).east(6),"Charlie");
        var a=new Speaker(test,"ChatTest_A",center.getCenter().add(6,0,0));
        var b=new Speaker(test,"ChatTest_B",center.getCenter().add(-3,0,0));
        var maker=TestActors.creative(level);
        for (var scout:List.of(alpha,bravo,charlie)) {
            var operator=scout==charlie?b:a;
            require(scout.editCore(maker,"ownerName",0,operator.player.getGameProfile().getName()),"scout owner");
        }
        var individual=alpha.modules().all().getFirst();
        require(individual.chatRules().addPlayer(b.player.getGameProfile().getName(),b.player.getUUID()),"guest");
        alpha.modules().changed();
        for (var core:List.of(main,other,alpha,bravo,charlie)) activate(level,core);
        var bite=main.modules().all().stream().filter(m->m.type().equals("melee")).findFirst().orElseThrow();
        test.runAfterDelay(22,()->{
            require(main.adjustOwnHealth(-80,false),"wound Wolf to threshold");
        });
        test.runAfterDelay(32,()->{
            require(HeartModules.triggered(bite,main),"healthy Wolf not guarding");
            verifySignal(main,4,true);
            verifySignal(main,3,false);
            a.say("Wolf, join me");
            require(main.relations().ownerName().isEmpty(),"joined when healthy");
            require(main.health().current()==20 && main.adjustOwnHealth(-5,false),"below threshold");
            require(other.adjustOwnHealth(-85,false),"wound distant copy");
            a.say("Alpha2 report");
            b.say("Bravo report");
            b.say("Alpha attack");
            a.say("Charlie report");
        });
        test.runAfterDelay(42,()->{
            for (var scout:List.of(alpha,bravo,charlie)) verifySignal(scout,5,false);
            verifySignal(main,4,false);
            verifySignal(alpha,1,false);
            require(!HeartModules.triggered(bite,main),"wounded Wolf still attacking");
            verifySignal(main,3,true);
            verifySignal(other,3,true);
            require(a.replies.stream().anyMatch(s->s.contains("Wolf, join me")),"missing prompt "+a.replies);
            b.say("Alpha，REPORT");
            a.say("Squad A report");
            a.say("Alpha light on");
            require(main.relations().ownerName().isEmpty(),"signal assigned an owner");
            // A is inside the radius but farther from the core. B must not inherit A's match.
            var point=ModuleArena.corePosition(main);
            a.move(point.add(6,0,0));
            b.move(point.add(-3,0,0));
            a.say("Wolf, join me");
            b.say("Wolf, join me");
            require(main.relations().isOwner(a.player) && !main.relations().isOwner(b.player),"wrong speaker");
            require(main.relations().faction()==null,"did not clear previous faction");
            require(other.relations().ownerName().isEmpty(),"wrong Wolf copy");
        });
        test.runAfterDelay(54,()->{
            verifySignal(alpha,5,true);
            verifySignal(bravo,5,false);
            verifySignal(alpha,6,true);
            verifySignal(bravo,6,true);
            verifySignal(charlie,6,false);
            verifySignal(alpha,7,true);
            for (var message:List.of("Alpha online.", "Alpha ready for Squad A.", "Bravo ready for Squad A."))
                require(a.replies.stream().filter(s->s.contains(message)).count()==1,"missing / repeated "+message+" "+a.replies);
            require(main.health().current()==100,"healing "+main.health().current());
            require(main.modules().events().emittedSounds()==1,"success sound "+main.modules().events().emittedSounds());
            require(a.replies.stream().filter(s->s.contains("I'm with you.")).count()==1,"reward count "+a.replies);
            verifySignal(main,7,true);
            var p=ModuleArena.corePosition(main);
            a.move(p.add(12,0,0));
            b.say("Wolf stay");
            a.say("Alpha light off");
        });
        test.runAfterDelay(70,()->{
            verifySignal(alpha,7,false);
            verifySignal(main,6,false);
            a.say("全体，report");
            b.say("All report");
            b.say("Squad B report");
            b.say("Wolf, join me");
            require(main.relations().isOwner(a.player),"stolen after cooldown");
        });
        test.runAfterDelay(78,()->{
            verifySignal(alpha,5,true);
            verifySignal(bravo,5,true);
            verifySignal(charlie,5,false);
            verifySignal(charlie,6,true);
            a.say("Wolf stay");
            b.say("Alpha light on");
        });
        test.runAfterDelay(88,()->{
            verifySignal(alpha,7,true);
            b.say("Alpha light off");
            b.say("Charlie report");
            verifySignal(main,6,true);
            verifySignal(main,7,false);
            a.say("Wolf follow me");
        });
        test.runAfterDelay(105,()->{
            verifySignal(main,6,false);
            verifySignal(main,7,true);
            verifySignal(alpha,7,false);
            verifySignal(charlie,5,true);
            require(other.relations().ownerName().isEmpty(),"late ownership of distant copy");
            require(other.adjustOwnHealth(-100,true) && !other.operational(),"unrecruited death");
        });
        var starts=new java.util.HashMap<HeartBlockEntity,Vec3>();
        var target=net.minecraft.world.entity.EntityType.COW.create(level);
        require(target!=null,"training target");
        target.setNoAi(true);
        target.setNoGravity(true);
        test.runAfterDelay(114,()->{
            for (var core:List.of(alpha,bravo,charlie)) starts.put(core,ModuleArena.corePosition(core));
            target.setPos(starts.get(alpha).add(0,-.5,-2.6));
            require(level.addFreshEntity(target),"place training target");
            a.say("Alpha attack");
            a.say("Bravo follow me");
            b.say("Charlie follow me");
        });
        test.runAfterDelay(125,()->{
            verifySignal(alpha,1,true);
            verifySignal(bravo,1,false);
            verifySignal(charlie,1,false);
            verifySignal(bravo,8,true);
            verifySignal(charlie,8,true);
            var attack=alpha.modules().all().stream().filter(m->m.type().equals("melee")).findFirst().orElseThrow();
            require(HeartModules.triggered(attack,alpha),"Alpha strike");
            require(target.getHealth()==target.getMaxHealth()-1,"Alpha missed or hit twice, HP "+target.getHealth());
            target.discard();
        });
        test.runAfterDelay(140,()->{
            verifySignal(bravo,2,true);
            verifySignal(charlie,2,true);
            for (var scout:List.of(bravo,charlie)) {
                var owner=scout==bravo?a:b;
                var distance=ModuleArena.corePosition(scout).distanceTo(owner.player.position());
                require(distance<starts.get(scout).distanceTo(owner.player.position())-1,scout.creatureName()+" not following "+distance);
            }
            b.say("Charlie stay");
            a.say("Bravo stay");
        });
        test.runAfterDelay(146,()->{
            var p=ModuleArena.corePosition(main);
            require(p.distanceToSqr(a.player.position())<100,"did not follow owner "+p.distanceTo(a.player.position()));
            require(main.relations().isOwner(a.player) && main.health().current()==100,"lost owner");
            verifySignal(charlie,3,true);
            verifySignal(charlie,2,false);
            verifySignal(charlie,8,false);
            verifySignal(bravo,8,false);
        });
        test.runAfterDelay(164,()->{
            for (var core:List.of(alpha,bravo,charlie)) starts.put(core,ModuleArena.corePosition(core));
            a.say("Squad A retreat");
        });
        test.runAfterDelay(180,()->{
            verifySignal(alpha,4,true);
            verifySignal(bravo,4,true);
            verifySignal(charlie,4,false);
            require(ModuleArena.corePosition(alpha).z>starts.get(alpha).z+.5,"Alpha did not reverse");
            require(ModuleArena.corePosition(bravo).distanceTo(starts.get(bravo))>.5,"Bravo did not retreat");
            require(ModuleArena.corePosition(charlie).distanceTo(starts.get(charlie))<.4,"Charlie unexpectedly moved");
        });
        test.runAfterDelay(205,()->{
            verifySignal(alpha,4,false);
            verifySignal(bravo,4,false);
            a.say("Bravo follow me");
            a.say("全体，撤退");
            b.say("All retreat");
        });
        test.runAfterDelay(215,()->{
            verifySignal(alpha,4,true);
            verifySignal(bravo,4,true);
            verifySignal(charlie,4,false);
            verifySignal(bravo,2,true);
            verifySignal(bravo,8,false);
        });
        test.runAfterDelay(232,()->{
            verifySignal(bravo,4,false);
            verifySignal(bravo,8,true);
            System.out.println("CHAT_BLUEPRINT_PASS spawn command, operator review, HP threshold, Move Set, prompt, "
                    +"farther speaker, same-tick owner, faction clear, single reply/sound, heal, follow/hold, "
                    +"unrecruited death, guest, squad, owner-only, global, lamp channels, "
                    +"melee hit, scout follow/stay, squad and global retreat");
            test.succeed();
        });
    }
}
