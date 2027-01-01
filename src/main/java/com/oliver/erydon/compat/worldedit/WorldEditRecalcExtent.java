package com.oliver.erydon.compat.worldedit;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.util.ClusterRecalcSupport;
import com.sk89q.worldedit.WorldEditException;
import com.sk89q.worldedit.extent.AbstractDelegateExtent;
import com.sk89q.worldedit.extent.Extent;
import com.sk89q.worldedit.function.operation.Operation;
import com.sk89q.worldedit.function.operation.RunContext;
import com.sk89q.worldedit.math.BlockVector3;
import com.sk89q.worldedit.world.block.BlockState;
import com.sk89q.worldedit.world.block.BlockStateHolder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class WorldEditRecalcExtent extends AbstractDelegateExtent {

    private static final int RECALC_MARGIN = 1;

    private final ServerLevel world;
    private final Map<Long, DirtyBox> dirtyBoxes = new HashMap<>();

    WorldEditRecalcExtent(Extent extent, ServerLevel world) {
        super(extent);
        this.world = world;
    }

    @Override
    public <T extends BlockStateHolder<T>> boolean setBlock(BlockVector3 location, T block) throws WorldEditException {
        BlockState oldState = getBlock(location);
        if (!super.setBlock(location, block)) {
            return false;
        }

        if (shouldTrack(location, oldState, block)) {
            markDirty(location.x(), location.y(), location.z());
        }
        return true;
    }

    @Override
    protected Operation commitBefore() {
        if (dirtyBoxes.isEmpty()) {
            return null;
        }

        List<ClusterRecalcSupport.Box> scanBoxes = new ArrayList<>(dirtyBoxes.size());
        for (DirtyBox dirtyBox : dirtyBoxes.values()) {
            scanBoxes.add(dirtyBox.toScanBox().expand(RECALC_MARGIN));
        }
        dirtyBoxes.clear();

        return new Operation() {
            private boolean complete;

            @Override
            public Operation resume(RunContext run) {
                if (!complete) {
                    ClusterRecalcSupport.scanBoxes(world, scanBoxes);
                    complete = true;
                }
                return null;
            }

            @Override
            public void cancel() {
            }
        };
    }

    private boolean shouldTrack(BlockVector3 location, BlockState oldState, BlockStateHolder<?> newState) {
        if (isErydonBlock(oldState.getBlockType().id()) || isErydonBlock(newState.getBlockType().id())) {
            return true;
        }

        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        for (Direction direction : Direction.values()) {
            mutable.set(
                    location.x() + direction.getStepX(),
                    location.y() + direction.getStepY(),
                    location.z() + direction.getStepZ()
            );
            if (world.isOutsideBuildHeight(mutable)) {
                continue;
            }
            if (isErydonBlock(mutable)) {
                return true;
            }
        }

        return false;
    }

    private boolean isErydonBlock(BlockPos pos) {
        return Erydon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(world.getBlockState(pos).getBlock()).getNamespace());
    }

    private static boolean isErydonBlock(String blockId) {
        return blockId.startsWith(Erydon.MOD_ID + ":");
    }

    private void markDirty(int x, int y, int z) {
        long chunkKey = ChunkPos.asLong(x >> 4, z >> 4);
        dirtyBoxes.computeIfAbsent(chunkKey, ignored -> new DirtyBox()).include(x, y, z);
    }

    private static final class DirtyBox {
        private int minX = Integer.MAX_VALUE;
        private int minY = Integer.MAX_VALUE;
        private int minZ = Integer.MAX_VALUE;
        private int maxX = Integer.MIN_VALUE;
        private int maxY = Integer.MIN_VALUE;
        private int maxZ = Integer.MIN_VALUE;

        private void include(int x, int y, int z) {
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
        }

        private ClusterRecalcSupport.Box toScanBox() {
            return new ClusterRecalcSupport.Box(minX, minY, minZ, maxX, maxY, maxZ);
        }
    }
}
