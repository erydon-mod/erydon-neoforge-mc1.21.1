package com.oliver.erydon.client.compat.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.ChunkUpdateType;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkBuildOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.ChunkSortOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.data.BuiltSectionInfo;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.VisibleChunkCollector;
import net.caffeinemc.mods.sodium.client.util.task.CancellationToken;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.oliver.erydon.client.compat.sodium.SodiumPendingRebuild.*;
import static net.caffeinemc.mods.sodium.client.render.chunk.ChunkUpdateType.*;
import static org.junit.jupiter.api.Assertions.*;

class SodiumPendingRebuildTest {
    private static final int FRAME = 25;
    private static final CancellationToken BUSY = new CancellationToken() {
        public boolean isCancelled() { return false; }
        public void setCancelled() { fail("The fix must never cancel a job"); }
    };

    @Test void retainEditsDuringAnInitialBuildWithoutReplacingQueuedInitialWork() {
        var section = new RenderSection(null, -1, 4, -4);
        section.setPendingUpdate(INITIAL_BUILD);
        assertFalse(canRebuild(section.isBuilt(), section));
        assertSame(INITIAL_BUILD, section.getPendingUpdate());

        section.setPendingUpdate(null);
        section.setTaskCancellationToken(BUSY);
        assertFalse(section.isBuilt());
        assertTrue(canRebuild(section.isBuilt(), section));
        section.setTaskCancellationToken(null);
        section.setInfo(BuiltSectionInfo.EMPTY);
        assertTrue(canRebuild(section.isBuilt(), section));
    }

    @Test void finishedMeshOrSortCanReleaseABlockedRebuildAtEitherPriority() {
        for (var priority : List.of(REBUILD, IMPORTANT_REBUILD)) {
            for (boolean sort : new boolean[]{false, true}) {
                var section = new RenderSection(null, -1, 4, -4);
                section.setInfo(BuiltSectionInfo.EMPTY);
                section.setTaskCancellationToken(BUSY);
                section.setPendingUpdate(priority);
                assertFalse(queued(section, priority));

                BuilderTaskOutput output = sort ? new ChunkSortOutput(section, FRAME)
                        : new ChunkBuildOutput(section, FRAME, null, BuiltSectionInfo.EMPTY, Map.of());
                var results = new ArrayList<>(List.of(output));
                // Without a camera change or new visibility data Sodium skips the next graph pass.
                assertFalse(section.setInfo(BuiltSectionInfo.EMPTY));
                section.setLastUploadFrame(FRAME);
                assertFalse(needsRebuild(false, results));
                section.setTaskCancellationToken(null);
                assertTrue(needsRebuild(false, results));
                assertSame(priority, section.getPendingUpdate());
                assertTrue(queued(section, priority));
            }
        }
    }

    @Test void preserveExistingWakeupsAndIgnoreSupersededDisposedOrUnrelatedResults() {
        var section = new RenderSection(null, 0, 4, -4);
        var results = new ArrayList<BuilderTaskOutput>();
        assertTrue(needsRebuild(true, results));
        assertFalse(needsRebuild(false, results));
        results.add(new ChunkSortOutput(section, FRAME));
        section.setLastUploadFrame(FRAME);
        assertFalse(needsRebuild(false, results));
        for (var other : List.of(SORT, IMPORTANT_SORT, INITIAL_BUILD)) {
            section.setPendingUpdate(other);
            assertFalse(needsRebuild(false, results));
        }
        section.setPendingUpdate(REBUILD);
        section.setLastUploadFrame(FRAME + 1);
        assertFalse(needsRebuild(false, results));
        results.add(new ChunkSortOutput(section, FRAME + 1));
        assertTrue(needsRebuild(false, results));
        section.delete();
        assertFalse(needsRebuild(false, results));
    }

    private static boolean queued(RenderSection section, ChunkUpdateType priority) {
        var collector = new VisibleChunkCollector(FRAME + 1);
        collector.visit(section);
        return collector.getRebuildLists().get(priority).contains(section);
    }
}
