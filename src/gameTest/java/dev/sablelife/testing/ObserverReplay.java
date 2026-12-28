package dev.sablelife.testing;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.rew1nd.sableschematicapi.blueprint.*;
import dev.sablelife.heart.HeartBlockEntity;
import dev.sablelife.module.*;
import net.minecraft.gametest.framework.*;
import net.minecraft.nbt.*;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.GameType;
import net.minecraft.sounds.SoundEvents;
import net.neoforged.neoforge.gametest.*;

@GameTestHolder("observer_replay")
@PrefixGameTestTemplate(false)
public class ObserverReplay {
 @GameTest(template="combat",timeoutTicks=140)
 public static void replay(GameTestHelper h)throws Exception{
    var level=h.getLevel();
    var tag=NbtIo.readCompressed(java.nio.file.Path.of("../observer-input/observer.nbt"),NbtAccounter.create(16000000));
    var bp=SableBlueprint.loadWithDiagnostics(tag);
    var placed=SableBlueprintPlacer.place(level,bp.blueprint(),h.absolutePos(new BlockPos(5,10,5)).getCenter());
    System.out.println("REPLAY "+placed.placedSubLevels()+" "+placed.diagnostics().isEmpty());
    bp.diagnostics().logSummary(com.mojang.logging.LogUtils.getLogger(),"Observer decode");
    placed.diagnostics().logSummary(com.mojang.logging.LogUtils.getLogger(),"Observer placement");
    var core=placed.subLevelUuidMap().values().stream()
        .map(id -> SubLevelContainer.getContainer(level).getSubLevel(id))
        .flatMap(body -> body.getPlot().getLoadedChunks().stream())
        .flatMap(chunk -> chunk.getChunk().getBlockEntities().values().stream())
        .filter(HeartBlockEntity.class::isInstance).map(HeartBlockEntity.class::cast).findFirst().orElseThrow();
    var sensor=core.modules().all().stream().filter(m->m.type().equals("sound_sensor")).findFirst().orElseThrow();
    var links=core.modules().all().stream().filter(m->sensor.id().equals(m.soundLinkId())).toList();
    System.out.println("REPLAY modules="+core.modules().all().size()+" links="+links.stream().map(VirtualModule::type).toList()+" mask="+SoundCategories.mask(sensor)+" creative="+sensor.value("hearCreative"));
    h.assertTrue(links.size()>=2 && sensor.value("hearCreative")==1,"Legacy links");
    if(!core.operational())ContactSensorGameTests.activate(h,core);
    var p=TestActors.creative(level);
    for(int k=0;k<2;k++){
        int step=k;
        h.runAfterDelay(6+k*25,()->{
            p.setGameMode(step==0?GameType.SURVIVAL:GameType.CREATIVE);
            var at=ModuleArena.corePosition(core);
            var floor=BlockPos.containing(at).east(4).south(step==0?4:-4).below();
            for(int i=0;i<8;i++)level.setBlockAndUpdate(floor.east(i),net.minecraft.world.level.block.Blocks.STONE.defaultBlockState());
            p.setPos(floor.above().east(step).getBottomCenter());
            p.setShiftKeyDown(true);
            p.setPose(net.minecraft.world.entity.Pose.CROUCHING);
            var old=core.modules().soundPoint(core,links.getFirst());
            for(int i=0;i<35;i++){
                p.setOnGround(true);
                p.move(net.minecraft.world.entity.MoverType.PLAYER,new net.minecraft.world.phys.Vec3(.1,0,0));
            }
            var walked=core.modules().soundPoint(core,links.getFirst());
            p.playSound(SoundEvents.STONE_STEP,0.15F,1);
            var heard=core.modules().soundPoint(core,links.getFirst());
            System.out.println("REPLAY creative="+p.isCreative()+" old="+old+" walked="+walked+" step="+heard);
            h.assertTrue(java.util.Objects.equals(old,walked)&&java.util.Objects.equals(old,heard),"Sneaking refreshed position");
            p.setShiftKeyDown(false);
            p.setPose(net.minecraft.world.entity.Pose.STANDING);
            for(int i=0;i<24;i++){
                p.setOnGround(true);
                p.move(net.minecraft.world.entity.MoverType.PLAYER,new net.minecraft.world.phys.Vec3(-.1,-.08,0));
            }
            for(var m:links) {
                var next=core.modules().soundPoint(core,m);
                h.assertTrue(next!=null && !next.equals(old),"Normal walk lost "+m.type());
            }
            if(step==1)h.succeed();
        });
    }
 }
}
