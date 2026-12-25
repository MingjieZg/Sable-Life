package dev.sablelife.testing;

import dev.sablelife.module.ChatAuthoring;
import dev.sablelife.module.ChatRules;
import dev.sablelife.module.HeartDashboardMenu;
import dev.sablelife.module.ModuleNetworking;
import dev.sablelife.module.VirtualModule;
import io.netty.buffer.Unpooled;
import io.netty.handler.codec.EncoderException;
import java.util.Map;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder("sablelife_core_ui_tests")
@PrefixGameTestTemplate(false)
public final class ChatAuthoringGameTests {
    private static final String RULE = "Offer\tjoin me\t1\t1\t0\t0\t0\t15\t20\t20";

    @GameTest(template="combat",batch="chat_rule_wire")
    public static void wireAndAtomicEdits(GameTestHelper h) {
        var core = KillHealCapacityGameTests.fixture(h, 4);
        var author = KillHealCapacityGameTests.author(h, core);
        var sensor = core.modules().add("chat_sensor");
        var owner = core.modules().add("change_owner");
        var menu = new HeartDashboardMenu(1, author.getInventory(), core);
        var rev = core.modules().revision();
        var wire = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
        try {
            var max = new ModuleNetworking.Action(1, rev, sensor.id(), ChatAuthoring.ACTION, "add", 0,
                    "话".repeat(ChatAuthoring.TEXT_LIMIT));
            ModuleNetworking.Action.CODEC.encode(wire,max);
            h.assertTrue(max.equals(ModuleNetworking.Action.CODEC.decode(wire)),"UTF-8 wire boundary");
            boolean refused = false;
            try {
                ModuleNetworking.Action.CODEC.encode(wire,new ModuleNetworking.Action(1, rev,
                        sensor.id(), ChatAuthoring.ACTION, "add", 0,max.text()+"X"));
            } catch (EncoderException expected) { refused = true; }
            h.assertTrue(refused,"Oversized chat edit");
            wire.clear();
            ModuleNetworking.Action.CODEC.encode(wire,new ModuleNetworking.Action(1,rev,sensor.id(),
                    ChatAuthoring.ACTION,"add",0,RULE));
            var op = ModuleNetworking.Action.CODEC.decode(wire);
            h.assertTrue(menu.action(author,op.revision(),op.module(),op.operation(),op.key(),op.value(),op.text())
                    && !menu.action(author,rev,sensor.id(),ChatAuthoring.ACTION,"add",0,RULE),"Repeated edit");
        } finally { wire.release(); }

        var data = sensor.chatRules();
        var row = data.rows().getFirst();
        rev = core.modules().revision();
        h.assertTrue(data.rows().size()==1 && row.keyword().equals("join me"),"Chat row did not arrive");
        for (String invalid : new String[]{RULE.replace("join me"," "),RULE.replace("join me","a".repeat(81)),
                RULE.replace("15","16"),RULE.replace("20","12001"),RULE.replace("20","-1"),RULE+"\tignore"}) {
            h.assertTrue(!menu.action(author,rev,sensor.id(),ChatAuthoring.ACTION,row.id().toString(),0,invalid.replace("Offer","Changed"))
                    && row.name().equals("Offer") && core.modules().revision()==rev,"Partial/invalid rule edit");
        }
        h.assertTrue(menu.action(author,rev,sensor.id(),ChatAuthoring.ACTION,"copy",0,row.id().toString())
                && data.rows().size()==2 && !data.rows().get(1).id().equals(row.id()),"Duplicate rule identity");
        owner.edit("ownerSource",3,"");
        String reference = sensor.id()+"|"+row.id();
        h.assertTrue(!menu.action(author,core.modules().revision(),owner.id(),ChatAuthoring.ACTION,"bind",0,owner.id()+"|"+row.id())
                && menu.action(author,core.modules().revision(),owner.id(),ChatAuthoring.ACTION,"bind",0,reference),"Source validation");
        h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"down",0,row.id().toString())
                && menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,row.id().toString(),0,RULE.replace("Offer","New name"))
                && data.rows().get(1).id().equals(owner.chatRules().ruleId()) && data.find(owner.chatRules().ruleId()).name().equals("New name"),
                "Reorder or rename broke reference");
        var replacement = UUID.randomUUID();
        var copied = VirtualModule.load(owner.save());
        copied.chatRules().remap(Map.of(sensor.id(),replacement));
        h.assertTrue(replacement.equals(copied.chatRules().sensorId()) && row.id().equals(copied.chatRules().ruleId()),
                "Imported binding points to original source");
        h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"remove",0,row.id().toString())
                && data.find(owner.chatRules().ruleId())==null,"Removed rule rebound to a different one");
        h.succeed();
    }

    @GameTest(template="combat",batch="chat_private_settings")
    public static void privateDashboardAndFieldBounds(GameTestHelper h) {
        var core = KillHealCapacityGameTests.fixture(h,4);
        var author = KillHealCapacityGameTests.author(h,core);
        var sensor = core.modules().add("chat_sensor");
        var owner = core.modules().add("change_owner");
        var menu = new HeartDashboardMenu(1,author.getInventory(),core);
        class Wire {
            boolean send(VirtualModule target,String operation,String key,double value,String text) {
                var buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), h.getLevel().registryAccess());
                try {
                    var request = new ModuleNetworking.Action(1,core.modules().revision(),target.id(),operation,key,value,text);
                    ModuleNetworking.Action.CODEC.encode(buf,request);
                    var msg = ModuleNetworking.Action.CODEC.decode(buf);
                    return request.equals(msg) && menu.action(author,msg.revision(),msg.module(),msg.operation(),msg.key(),msg.value(),msg.text());
                } finally { buf.release(); }
            }
        }
        var wire = new Wire();
        var label = "狼".repeat(40);
        var account = "SixteenCharPilot";
        var keyword = "Д".repeat(80);
        var rule = label+"\t"+keyword+"\t1\t1\t2\t3\t65535\t15\t12000\t12000";
        h.assertTrue(wire.send(sensor,"edit","chatCall",2,"")
                && wire.send(sensor,"edit","chatLabel",0,label)
                && wire.send(owner,"edit","ownerSource",4,"")
                && wire.send(owner,"edit","ownerPlayer",0,account)
                && wire.send(sensor,"edit","chatAudience",1,"")
                && wire.send(sensor,ChatAuthoring.ACTION,"invite",0,account)
                && wire.send(sensor,ChatAuthoring.ACTION,"add",0,rule),"Maximum legal authoring values");
        for (String invalid : new String[]{label+"狼","§f","Bad\u202EText","a\nb"})
            h.assertTrue(!wire.send(sensor,"edit","chatLabel",0,invalid) && sensor.text("chatLabel").equals(label),
                    "Oversized or formatting/control characters in call sign");
        h.assertTrue(!wire.send(owner,"edit","ownerPlayer",0,account+"Z")
                && !wire.send(owner,"edit","ownerPlayer",0,"Bad Name")
                && owner.text("ownerPlayer").equals(account)
                && !wire.send(sensor,ChatAuthoring.ACTION,"add",0,"狼"+rule)
                && !wire.send(sensor,ChatAuthoring.ACTION,"add",0,rule.replace(keyword,keyword+"Д"))
                && !wire.send(sensor,ChatAuthoring.ACTION,"add",0,rule.replace("65535","65536"))
                && sensor.chatRules().rows().size()==1,"Invalid draft accepted");
        h.assertTrue(wire.send(sensor,"edit","chatRadius",256,"")
                && !wire.send(sensor,"edit","chatRadius",257,"")
                && !wire.send(sensor,"edit","chatRadius",2.5,"")
                && wire.send(owner,"edit","ownerRange",64,"")
                && !wire.send(owner,"edit","ownerRange",0,"")
                && wire.send(owner,"edit","ownerSuccess",65535,"")
                && !wire.send(owner,"edit","ownerSuccess",65536,"")
                && !wire.send(owner,"edit","ownerSuccess",0.5,"")
                && wire.send(owner,"edit","ownerPulse",1,"")
                && !wire.send(owner,"edit","ownerPulse",0,""),"Integer units or numeric bounds");
        var readonly = core.modules().snapshot(core,false).getList("Modules",10);
        var editable = core.modules().snapshot(core,true).getList("Modules",10);
        h.assertTrue(!readonly.getCompound(0).contains("ChatRules")
                && !readonly.getCompound(1).getCompound("Settings").contains("ownerPlayer")
                && editable.getCompound(0).getCompound("ChatRules").getList("Players",10).size()==1
                && editable.getCompound(1).getCompound("Settings").getString("ownerPlayer").equals(account),
                "Read-only dashboard leaked author data or invalidated an editor's roster");
        h.succeed();
    }

    private static net.minecraft.server.level.ServerPlayer login(GameTestHelper h, UUID id, String name) {
        return new net.minecraft.server.level.ServerPlayer(h.getLevel().getServer(), h.getLevel(),
                new com.mojang.authlib.GameProfile(id, name), net.minecraft.server.level.ClientInformation.createDefault());
    }

    @GameTest(template="combat",batch="chat_identity")
    public static void nameResolutionDoesNotTransferAuthority(GameTestHelper h) {
        var data = new ChatRules();
        UUID id = UUID.randomUUID();
        var first = login(h,id,"Pilot");
        h.assertTrue(!data.permits(first) && data.addPlayer("pilot",null) && data.permits(first)
                && data.identityChanged() && !data.identityChanged(),"First verified name binding");
        var copy = new ChatRules();
        copy.load(data.save());
        h.assertTrue(!copy.permits(login(h,UUID.randomUUID(),"Pilot")) && copy.permits(login(h,id,"NewPilot"))
                && copy.identityChanged() && copy.players().getFirst().name().equals("NewPilot"),"Pinned UUID changed after rename");
        var bad = copy.save();
        bad.getList("Players",10).getCompound(0).putString("UUID","bad");
        copy.load(bad);
        h.assertTrue(!copy.permits(login(h,UUID.randomUUID(),"NewPilot")), "Corrupt identity downgraded to name");
        h.succeed();
    }

    @GameTest(template="combat",batch="chat_roster")
    public static void rosterAndPermissions(GameTestHelper h) {
        var core = KillHealCapacityGameTests.fixture(h,4);
        var author = KillHealCapacityGameTests.author(h,core);
        var sensor = core.modules().add("chat_sensor");
        var data = sensor.chatRules();
        var menu = new HeartDashboardMenu(1,author.getInventory(),core);
        h.assertTrue(!menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"invite",0,"Test")
                && menu.action(author,core.modules().revision(),sensor.id(),"edit","chatAudience",2,""),
                "Hidden roster accepted edit or failed to enable");
        for (String name : new String[]{"Alpha","Beta","SixteenCharPilot"})
            h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,
                    "invite",0,name),"Valid author edit");
        for (String name : new String[]{"alpha","", "a b","a".repeat(17),"Bad/Name"})
            h.assertTrue(!menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,
                    "invite",0,name),"Bad roster entry");
        h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"drop",0,"Beta")
                && data.players().size()==2,"Roster removal");
        var id = UUID.randomUUID();
        h.assertTrue(data.addPlayer("Test",id) && !data.addPlayer("Test2",id)
                && VirtualModule.load(sensor.save()).chatRules().players().equals(data.players()),"Roster reload");
        var row = data.add();
        row.edit("channel",4,"");
        h.assertTrue(data.channelDeleted(1) && row.channel()==3 && data.channelDeleted(2) && row.channel()==0,"Channel remap");
        for (int i = 1; i < 63; i++) data.add();
        h.assertTrue(menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"add",0,RULE)
                && data.rows().size()==64,"64th message rule rejected");
        var last = data.rows().getLast().id();
        int revision = core.modules().revision();
        h.assertTrue(data.add()==null && data.copy(row.id())==null
                && !menu.action(author,revision,sensor.id(),ChatAuthoring.ACTION,"add",0,RULE)
                && core.modules().revision()==revision,"Rule cap");
        h.assertTrue(menu.action(author,revision,sensor.id(),ChatAuthoring.ACTION,last.toString(),0,
                RULE.replace("join me","recall")),"Editing at capacity");
        var restored = VirtualModule.load(sensor.save()).chatRules();
        h.assertTrue(restored.rows().size()==64 && restored.rows().getLast().id().equals(last)
                && restored.find(last).keyword().equals("recall"),"Last rule lost on reload");
        author.setGameMode(GameType.SPECTATOR);
        h.assertTrue(!menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"drop",0,"Alpha")
                && !menu.action(author,core.modules().revision(),sensor.id(),ChatAuthoring.ACTION,"remove",0,row.id().toString())
                && data.rows().size()==ChatRules.LIMIT && data.players().size()==3,"Spectator changed module");
        h.succeed();
    }
}
