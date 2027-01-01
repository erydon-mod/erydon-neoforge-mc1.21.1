package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.core.Direction;
import org.jetbrains.annotations.Nullable;

/** Layer blocks apply copied properties on fresh placement and preserve the target when stacking. */
public interface StackableLayer extends SimpleWaterloggedBlock {
    static @Nullable Direction singleVerticalFace(BlockState state) {
        var block = state.getBlock();
        if (block instanceof LayerVerticalBlock || block instanceof LayerVerticalTranslucentBlock) {
            return state.getValue(LayerVerticalBlock.FACING);
        }
        return block instanceof LayerMultifaceBlock ? LayerMultifaceBlock.singleVerticalFace(state) : null;
    }

    /** The multiface variant reserves sneak for its only way to thicken all faces. */
    static boolean placeSeparately(BlockPlaceContext context) {
        return context.getPlayer() != null && context.getPlayer().isShiftKeyDown();
    }

    static boolean canThickenClickedLayer(BlockState state, BlockPlaceContext context) {
        // The placement context also queries the adjacent cell when the original hit cannot be replaced.
        return context.replacingClickedOnBlock() && context.getItemInHand().is(state.getBlock().asItem())
                && state.getValue(BlockStateProperties.LAYERS) < 8;
    }
}
