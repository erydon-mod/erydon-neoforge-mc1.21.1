package com.oliver.erydon.client.compat.sodium;

import net.caffeinemc.mods.sodium.client.render.chunk.ChunkUpdateType;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;

import java.util.ArrayList;

/** Decisions for a section that was modified during a mesh build or sort in Sodium 0.6.13. */
public final class SodiumPendingRebuild {
    private SodiumPendingRebuild() { }

    public static boolean canRebuild(boolean built, RenderSection section) {
        // An in-flight first build already took its snapshot. A queued first build
        // without a task will see the edit when it takes that snapshot.
        return built || section.getTaskCancellationToken() != null;
    }

    public static boolean needsRebuild(boolean changed, ArrayList<BuilderTaskOutput> results) {
        if (changed) return true;
        // The visibility pass skips sections with an active task. If an upload leaves
        // visibility unchanged, request another pass now that the task has finished.
        // Sodium still owns the pending update, its priority and all task submission.
        for (int i = 0; i < results.size(); i++) {
            var result = results.get(i);
            var section = result.render;
            if (section.isDisposed() || section.getLastUploadFrame() != result.submitTime
                    || section.getTaskCancellationToken() != null) continue;
            var pending = section.getPendingUpdate();
            if (pending == ChunkUpdateType.REBUILD || pending == ChunkUpdateType.IMPORTANT_REBUILD) return true;
        }
        return false;
    }
}
