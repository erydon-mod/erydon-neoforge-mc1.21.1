package com.oliver.erydon.client;

import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceAssemblyBlock;
import com.oliver.erydon.block.CorniceSlopePlacement;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.Direction;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

/** Same-state owner packets still invalidate geometry assembled from neighbouring walls and cornices. */
public final class CorniceClientRedraw {
    private CorniceClientRedraw() { }

    public static void afterPacket(BlockGetter world, BlockPos pos, BlockState packetState, Runnable redraw) {
        if (CorniceAssembly.isOwner(packetState) && world.getBlockState(pos) == packetState) redraw.run();
    }

    /** Run after the changed block data is applied, so packet ordering cannot leave peers rebuilt against an older scene. */
    public static void afterChange(Level world, BlockPos pos, BlockState oldState, BlockState newState) {
        if (!world.isClientSide || oldState == newState) return;
        int radius;
        if (CorniceAssembly.isOwner(oldState) || CorniceAssembly.isOwner(newState)) {
            radius = 4;
        } else {
            radius = 0;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos neighbourPos = pos.relative(side);
                BlockState neighbour = world.getBlockState(neighbourPos);
                if (isAngledOwner(neighbour)) radius = Math.max(radius, 5);
                if (CorniceSlopePlacement.narrowWideSide(neighbour) != side.getOpposite()) continue;
                // The wide wall is two steps from either legal cornice owner.
                for (Direction outward : Direction.Plane.HORIZONTAL) {
                    if (CorniceSlopePlacement.shapeFor(neighbour, outward) != null
                            && isAngledOwner(world.getBlockState(neighbourPos.relative(outward)))) radius = 6;
                }
            }
            if (radius == 0) return;
        }
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            BlockPos owner = pos.offset(x, 0, z);
            BlockState state = world.getBlockState(owner);
            if (CorniceAssembly.isOwner(state)) world.sendBlockUpdated(owner, state, state, Block.UPDATE_CLIENTS);
        }
    }

    private static boolean isAngledOwner(BlockState state) {
        return state.getBlock() instanceof CorniceAssemblyBlock
                || state.getBlock() instanceof CorniceBlock && state.getValue(CorniceBlock.SHAPE).isAngled();
    }
}
