package dev.sablelife.testing;

import dev.sablelife.heart.HeartBlockEntity;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.world.level.ChunkPos;

/** Start timed actions only when Minecraft can tick the newly assembled plot. */
final class GameTestCoreTicks {
    private GameTestCoreTicks() {}

    static void whenReady(GameTestHelper test, HeartBlockEntity core, Runnable start) {
        var level = test.getLevel();
        var pos = core.getBlockPos();
        // A Sable plot can report ENTITY_TICKING while its entity data is still loading.
        // Use a sequence so start can schedule timed checks outside the timer map's iteration.
        test.startSequence().thenWaitUntil(() -> {
            var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
            test.assertTrue(chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)
                    && level.shouldTickBlocksAt(pos) && level.areEntitiesLoaded(ChunkPos.asLong(pos)),
                    "Plot is not ready to tick its core");
        }).thenExecute(() -> {
            test.assertTrue(!core.isRemoved() && core.getLevel() == level && level.getBlockEntity(pos) == core,
                    "The plot lost its original core");
            start.run();
        });
    }
}
