package com.oliver.erydon.block;

import com.oliver.erydon.ErydonConfig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;

public final class LightPendantHaloBlock extends Block implements ConfigurableLuminance {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;

    public LightPendantHaloBlock(Properties settings) {
        // Vanilla LIGHT now reads WATERLOGGED for map color. This invisible helper only has LIT.
        super(settings.mapColor(net.minecraft.world.level.material.MapColor.NONE));
        this.registerDefaultState(this.getStateDefinition().any().setValue(LIT, true));
    }

    public static int luminance(BlockState state) {
        return state.getValue(LIT) ? ErydonConfig.pendantLightLevel() : 0;
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.INVISIBLE;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, net.minecraft.core.BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, net.minecraft.core.BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, net.minecraft.core.BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return true;
    }
}
