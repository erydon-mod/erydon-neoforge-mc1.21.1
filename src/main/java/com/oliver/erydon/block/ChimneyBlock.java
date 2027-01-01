package com.oliver.erydon.block;

import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import java.util.LinkedHashSet;
import java.util.Set;

public class ChimneyBlock extends Block implements ClusterRebuildableBlock {
    public static final EnumProperty<ChimneyPart> PART = EnumProperty.create("part", ChimneyPart.class);

    private static final VoxelShape SMALL_SHAPE = model("small");
    private static final VoxelShape LARGE_LOWER_SHAPE = model("large_lower");
    private static final VoxelShape LARGE_UPPER_SHAPE = model("large_upper");
    // Retain the former culling envelope. A narrower interactive flue should not reveal or hide neighbour faces.
    private static final VoxelShape UPPER_CULLING = Shapes.or(
            Block.box(15.75, 0, 0, 16, 16, 16), Block.box(0, 0, 0, .25, 16, 16),
            Block.box(0, 0, 15.75, 16, 16, 16), Block.box(0, 0, 0, 16, 16, .25));
    private static final VoxelShape BASE_CULLING = Shapes.or(UPPER_CULLING,
            Block.box(-2, 0, -2, 16, 2, .25), Block.box(0, 0, 15.75, 18, 2, 18),
            Block.box(15.75, 0, -2, 18, 2, 16), Block.box(-2, 0, 0, .25, 2, 18));

    public ChimneyBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any().setValue(PART, ChimneyPart.SMALL));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        return this.defaultBlockState().setValue(PART, getPartFor(ctx.getLevel(), ctx.getClickedPos()));
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        BlockState updated = recompute(state, world, pos);
        if (updated != state) {
            world.setBlock(pos, updated, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        }
        updateNeighbor(world, pos.above());
        updateNeighbor(world, pos.below());
    }

    @Override
    public BlockState updateShape(
            BlockState state,
            Direction direction,
            BlockState neighborState,
            LevelAccessor world,
            BlockPos pos,
            BlockPos neighborPos
    ) {
        if (direction.getAxis() != Direction.Axis.Y) {
            return state;
        }
        return recompute(state, world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!state.is(newState.getBlock())) {
            updateNeighbor(world, pos.above());
            updateNeighbor(world, pos.below());
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return Shapes.empty();
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return shapeFor(state);
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return state.getValue(PART) == ChimneyPart.LARGE_UPPER ? UPPER_CULLING : BASE_CULLING;
    }

    private void updateNeighbor(Level world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (!state.is(this)) {
            return;
        }

        BlockState updated = recompute(state, world, pos);
        if (updated != state) {
            world.setBlock(pos, updated, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        }
    }

    private BlockState recompute(BlockState state, LevelAccessor world, BlockPos pos) {
        ChimneyPart part = getPartFor(world, pos);
        return state.getValue(PART) == part ? state : state.setValue(PART, part);
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Set<BlockPos> component = collectVerticalComponent(world, seed);
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        for (BlockPos pos : component) {
            updateNeighbor(world, pos);
        }
        return new ClusterRecalcResult(component, true);
    }

    private ChimneyPart getPartFor(LevelAccessor world, BlockPos pos) {
        boolean sameBelow = world.getBlockState(pos.below()).is(this);
        boolean sameAbove = world.getBlockState(pos.above()).is(this);

        if (sameBelow) {
            return ChimneyPart.LARGE_UPPER;
        }
        if (sameAbove) {
            return ChimneyPart.LARGE_LOWER;
        }
        return ChimneyPart.SMALL;
    }

    private Set<BlockPos> collectVerticalComponent(LevelAccessor world, BlockPos seed) {
        Set<BlockPos> component = new LinkedHashSet<>();
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return component;
        }

        BlockPos bottom = seed;
        while (ClusterRecalcSafety.getBlockState(world, bottom.below()).is(this)) {
            bottom = bottom.below();
        }

        for (BlockPos current = bottom;
             ClusterRecalcSafety.getBlockState(world, current).is(this);
             current = current.above()) {
            if (!ClusterRecalcSafety.claim(current)) {
                break;
            }
            component.add(current);
        }

        return component;
    }

    private VoxelShape shapeFor(BlockState state) {
        return switch (state.getValue(PART)) {
            case SMALL -> SMALL_SHAPE;
            case LARGE_LOWER -> LARGE_LOWER_SHAPE;
            case LARGE_UPPER -> LARGE_UPPER_SHAPE;
        };
    }

    public enum ChimneyPart implements StringRepresentable {
        SMALL("small"),
        LARGE_LOWER("large_lower"),
        LARGE_UPPER("large_upper");

        private final String name;

        ChimneyPart(String name) {
            this.name = name;
        }

        @Override
        public String getSerializedName() {
            return this.name;
        }

        @Override
        public String toString() {
            return this.name;
        }
    }

    private static VoxelShape model(String part) {
        return AuthoredModelShape.load("chimney/circular/chimney_circular_" + part, element -> true);
    }
}
