package dev.sablelife.testing;

import dev.rew1nd.sableschematicapi.blueprint.SableBlueprintRootFiles;
import dev.sablelife.heart.FactionRegistry;
import dev.sablelife.ownership.WildEncounters;
import dev.sablelife.ownership.WildEncounters.SpawnTime;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.Set;
import java.util.UUID;

@GameTestHolder("sablelife_blueprint_spawn_tests")
@PrefixGameTestTemplate(false)
public final class WildListGameTests {
    @GameTest(template="combat",batch="wild_list")
    public static void TimeBoundariesAndLegacyDefaults(GameTestHelper h) {
        h.assertTrue(WildEncounters.Conditions.load(new CompoundTag()).time()==SpawnTime.ANY,"Legacy restriction");
        for (long time : new long[]{-1,0,11999,12000,23999,24000,35999,36000}) {
            boolean day = time==0 || time==11999 || time==24000 || time==35999;
            h.assertTrue(SpawnTime.ANY.allows(time) && SpawnTime.DAY.allows(time)==day
                    && SpawnTime.NIGHT.allows(time)!=day,"Time boundary at "+time);
        }
        h.succeed();
    }

    @GameTest(template="combat",batch="wild_list")
    public static void OperatorTransfersRulesAcrossDimensionsWithoutRuntimeState(GameTestHelper h) throws Exception {
        var level = h.getLevel();
        var server = level.getServer();
        var other = server.getLevel(Level.NETHER);
        var data = WildEncounters.get(server);
        var name = "test_" + UUID.randomUUID();
        var file = SableBlueprintRootFiles.path(server, name);
        var list = server.getServerDirectory().resolve("SableLife-WildLists/wild-"+name+".nbt");
        var dispatcher = server.getCommands().getDispatcher();
        var admin = server.createCommandSourceStack().withLevel(level);
        var survival = TestActors.creative(level);
        survival.setGameMode(net.minecraft.world.level.GameType.SURVIVAL);
        var player = survival.createCommandSourceStack().withPermission(2);
        String save = "sablelife wild export "+name, load = "sablelife wild import "+name;
        try {
            Files.createDirectories(file.getParent());
            try (var in = WildListGameTests.class.getResourceAsStream("/fixtures/reef-shark.nbt")) {
                Files.copy(in,file);
            }
            data.loadBlueprint(level,"",name,true);
            data.configure(level,name,12,350,80,true,false,FactionRegistry.WILDS,
                    new WildEncounters.Conditions(WildEncounters.Environment.UNDERWATER,false,false,
                            Set.of(),25,false,7,SpawnTime.NIGHT),3,false,new WildEncounters.Density(4,2,32,80));
            data.setAnnouncement(level,name,"Reef shark");
            data.setAnnouncementCoordinates(level,name,true);
            data.loadBlueprint(other,"",name,false);
            var settings = data.exportList();
            h.assertTrue(settings.getList("Rules",10).stream().map(CompoundTag.class::cast)
                    .noneMatch(row -> row.contains("Encounters") || row.contains("Next") || row.contains("Clearing")),
                    "Runtime fields leaked");
            h.assertTrue(dispatcher.execute(save,player)==1 && Files.isRegularFile(list),"Operator export failed");
            h.assertTrue(dispatcher.execute(save,admin)==0,"Overwrote an existing list");
            h.assertTrue(dispatcher.execute("sablelife wild import ..",admin)==0,"Invalid list name accepted");
            h.assertTrue(data.removeRule(level,name)&&data.removeRule(other,name),"Reset failed");
            var empty = data.exportList();
            var duplicate = settings.copy();
            duplicate.getList("Rules",10).add(settings.getList("Rules",10).getCompound(0).copy());
            h.assertTrue(data.importList(server,duplicate).error().equals("invalid"),"Duplicate key accepted");
            var missing = settings.copy();
            missing.getList("Rules",10).getCompound(missing.getList("Rules",10).size()-1).putString("File",name+"_missing");
            h.assertTrue(data.importList(server,missing).error().equals("blueprint")
                    && data.exportList().equals(empty),"Missing blueprint partially applied");
            var faction = settings.copy();
            faction.getList("Rules",10).stream().map(CompoundTag.class::cast)
                    .filter(row -> name.equals(row.getString("File"))).findFirst().orElseThrow()
                    .putUUID("Faction",UUID.randomUUID());
            var denied = data.importList(server,faction);
            h.assertTrue(denied.error().equals("faction") && data.exportList().equals(empty),
                    "Expected rejection for an unknown faction, got "+denied);
            h.assertTrue(dispatcher.execute(load,player)==1 && settings.equals(data.exportList()),"Rule transfer mismatch");
            h.assertTrue(dispatcher.execute(load,admin)==1 && settings.equals(data.exportList()),"Repeated import changed data");
            var reloaded = WildEncounters.load(data.save(new CompoundTag(),level.registryAccess()),level.registryAccess());
            h.assertTrue(reloaded.exportList().equals(settings),"Persistence mismatch");
            data.setAnnouncement(other,name,"different");
            data.removeRule(level,name);
            var changed = data.exportList();
            h.assertTrue(dispatcher.execute(load,admin)==0 && data.exportList().equals(changed),"Conflict partially applied");
            Files.write(list,new byte[]{10,0,0,1});
            h.assertTrue(dispatcher.execute(load,admin)==0 && data.exportList().equals(changed),"Corrupt file applied");
        } finally {
            data.removeRule(level,name);
            data.removeRule(other,name);
            Files.deleteIfExists(file);
            Files.deleteIfExists(list);
        }
        h.succeed();
    }
}
