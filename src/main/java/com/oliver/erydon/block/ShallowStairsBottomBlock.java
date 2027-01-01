package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

public class ShallowStairsBottomBlock extends ShallowStairsBlockBase {

    public ShallowStairsBottomBlock(BlockState baseBlockState, Properties settings) {
        super(baseBlockState, settings);
        registerDefaultState(defaultBlockState()
                .setValue(BlockStateProperties.HALF, Half.BOTTOM)
                .setValue(BlockStateProperties.WATERLOGGED, false));
    }

    @Override
    protected boolean isTopHalf() { return false; }
}
