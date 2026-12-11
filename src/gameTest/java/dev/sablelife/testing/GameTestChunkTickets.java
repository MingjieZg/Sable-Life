package dev.sablelife.testing;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestInfo;
import net.minecraft.gametest.framework.GameTestListener;
import net.minecraft.gametest.framework.GameTestRunner;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Keep scenario chunks ticking for one test without touching tickets owned by other callers. */
final class GameTestChunkTickets implements GameTestListener {
    private static final TicketType<UUID> TYPE = TicketType.create("sablelife_gametest", UUID::compareTo);
    private static final int TICKING_DISTANCE = 2;

    private final UUID owner = UUID.randomUUID();
    private final ServerLevel level;
    private final Set<ChunkPos> chunks = new HashSet<>();

    GameTestChunkTickets(GameTestHelper test) {
        level = test.getLevel();
        test.testInfo.addListener(this);
    }

    void load(int x, int z) {
        var chunk = new ChunkPos(x, z);
        if (chunks.add(chunk)) {
            level.getChunkSource().addRegionTicket(TYPE, chunk, TICKING_DISTANCE, owner, true);
            level.getChunk(x, z);
        }
    }

    @Override
    public void testStructureLoaded(GameTestInfo info) {}

    @Override
    public void testAddedForRerun(GameTestInfo original, GameTestInfo retry, GameTestRunner runner) {
        release();
    }

    @Override
    public void testPassed(GameTestInfo info, GameTestRunner runner) {
        release();
    }

    @Override
    public void testFailed(GameTestInfo info, GameTestRunner runner) {
        release();
    }

    private void release() {
        for (var chunk : chunks) {
            level.getChunkSource().removeRegionTicket(TYPE, chunk, TICKING_DISTANCE, owner, true);
        }
        chunks.clear();
    }
}
