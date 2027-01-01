package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.Direction;

@SuppressWarnings("deprecation")
public class GlazingBlock extends Block {
    public GlazingBlock(Properties settings) {
        super(settings);
    }

    @Override
    public boolean skipRendering(BlockState state, BlockState neighborState, Direction direction) {
        if (neighborState.getBlock() instanceof GlazingBlock) {
            return true;
        }
        return super.skipRendering(state, neighborState, direction);
    }
}
