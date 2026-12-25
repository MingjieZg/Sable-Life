package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.core.BlockPos;
import net.minecraft.world.BossEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Run twice on a copy of the 0.1.518 BossUpgradeServer fixture with a name-only owner. */
@EventBusSubscriber(modid="sablelife_tests")
public final class ChatUpgradeServer {
    private static int ticks;
    @SubscribeEvent public static void tick(ServerTickEvent.Post event) throws Exception {
        String mode=System.getProperty("sablelife.bossServer","");
        if (!mode.equals("chatUpgrade") && !mode.equals("chatReload")) return;
        var server=event.getServer();
        var world=server.overworld();
        if (++ticks==5) world.setChunkForced(0,0,true);
        if (ticks==150) {
            var pos=BlockPos.of(Long.parseLong(Files.readString(Path.of("boss-pos.txt"))));
            var heart=(HeartBlockEntity)world.getBlockEntity(pos);
            if (heart==null || !heart.showBossBar() || heart.bossBarColor()!=BossEvent.BossBarColor.BLUE
                    || !heart.relations().ownerName().equals("LegacyWolf")) throw new AssertionError("Legacy data mismatch");
            var modules=heart.modules();
            if (mode.equals("chatUpgrade")) {
                if (modules.all().stream().anyMatch(m->m.type().equals("chat_sensor") || m.type().equals("change_owner")))
                    throw new AssertionError("Unexpected new module");
                var sensor=modules.add("chat_sensor");
                var rule=sensor.chatRules().add();
                rule.edit("keyword",0,"请跟随");
                sensor.chatRules().addPlayer("PilotWolf",null);
                var change=modules.add("change_owner");
                change.chatRules().bind(sensor.id(),rule.id());
                change.markOwnershipUsed();
                modules.changed();
                heart.setChanged();
            }
            var sensor=modules.all().stream().filter(m->m.type().equals("chat_sensor")).findFirst().orElseThrow();
            var change=modules.all().stream().filter(m->m.type().equals("change_owner")).findFirst().orElseThrow();
            var rule=sensor.chatRules().rows().getFirst();
            if (!sensor.chatRules().players().getFirst().name().equals("PilotWolf") || !rule.keyword().equals("请跟随")
                    || !change.ownershipUsed() || !sensor.id().equals(change.chatRules().sensorId())
                    || !rule.id().equals(change.chatRules().ruleId())) throw new AssertionError("Stored rule/binding mismatch");
            System.out.println("CHAT_UPGRADE_PASS "+mode+" legacy owner + vanilla blue + roster + rule + binding + used");
        }
        if (ticks==170) server.halt(false);
    }
}
