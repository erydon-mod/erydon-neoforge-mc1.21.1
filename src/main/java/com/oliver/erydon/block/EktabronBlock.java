package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import com.oliver.erydon.item.PickedBlockProperties;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.material.PushReaction;
import com.oliver.erydon.util.ClusterRecalcSafety;

import java.util.Set;

/** One saved material block, with shared state-only shapes and no controller entity. */
public final class EktabronBlock extends Block implements ClusterRebuildableBlock, SimpleWaterloggedBlock {
    public static final IntegerProperty PART = IntegerProperty.create("part", 0, EktabronLayout.PART_COUNT - 1);
    public static final EnumProperty<Section> SECTION = EnumProperty.create("section", Section.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    private static final VoxelShape[][] SHAPES = EktabronShapes.build();

    public EktabronBlock(Properties settings) {
        super(settings.noOcclusion().pushReaction(PushReaction.BLOCK));
        registerDefaultState(getStateDefinition().any().setValue(PART, 0).setValue(SECTION, Section.SINGLE)
                .setValue(WATERLOGGED, false));
    }

    public enum Section implements StringRepresentable {
        SINGLE("single", true, true), BOTTOM("bottom", true, false),
        MIDDLE("middle", false, false), TOP("top", false, true);
        private final String name;
        private final boolean bottom, top;
        Section(String name, boolean bottom, boolean top) { this.name = name; this.bottom = bottom; this.top = top; }
        @Override public String getSerializedName() { return name; }
        public boolean bottom() { return bottom; }
        public boolean top() { return top; }
        public static Section of(boolean below, boolean above) {
            return below ? (above ? MIDDLE : TOP) : (above ? BOTTOM : SINGLE);
        }
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(PART, SECTION, WATERLOGGED);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        FluidState fluid = context.getLevel().getFluidState(context.getClickedPos());
        return defaultBlockState().setValue(WATERLOGGED, fluid.is(Fluids.WATER));
    }

    @Override public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (world.isClientSide || !(placer instanceof Player player) || !player.isCreative() || state.getValue(PART) != 0) return;
        int diameter = PickedBlockProperties.ektabronDiameter(stack);
        if (diameter > 1 && diameter <= EktabronLayout.MAX_DIAMETER) {
            EktabronPlacement.Access access = EktabronPlacement.access(world, player);
            EktabronPlacement.planSeedDiameter(access, pos, this, diameter).apply(access);
        }
    }

    public static boolean matchesNeighbour(BlockState state, BlockState other, Direction direction) {
        if (!(state.getBlock() instanceof EktabronBlock) || !other.is(state.getBlock())) return false;
        EktabronLayout.Part p = EktabronLayout.part(state.getValue(PART)), q = EktabronLayout.part(other.getValue(PART));
        return p.diameter() == q.diameter() && q.x() == p.x() + direction.getStepX()
                && q.z() == p.z() + direction.getStepZ();
    }

    private BlockState settle(BlockState state, LevelAccessor world, BlockPos pos) {
        if (EktabronPlacement.isApplying() || world.isClientSide()) return state;
        if (world instanceof Level actual && (!actual.hasChunkAt(pos.above()) || !actual.hasChunkAt(pos.below()))) return state;
        boolean below = matchesNeighbour(state, world.getBlockState(pos.below()), Direction.DOWN);
        boolean above = matchesNeighbour(state, world.getBlockState(pos.above()), Direction.UP);
        return state.setValue(SECTION, Section.of(below, above));
    }

    @Override public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
                                                          LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        return direction.getAxis() == Direction.Axis.Y ? settle(state, world, pos) : state;
    }

    @Override public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        if (world.isClientSide || EktabronPlacement.isApplying()) return;
        refresh(world, pos);
        refresh(world, pos.above());
        refresh(world, pos.below());
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos, BlockState replacement, boolean moved) {
        super.onRemove(state, world, pos, replacement, moved);
        if (!replacement.is(this) && !world.isClientSide && !EktabronPlacement.isApplying()) {
            refresh(world, pos.above());
            refresh(world, pos.below());
        }
    }

    void refresh(Level world, BlockPos pos) {
        if (world.isOutsideBuildHeight(pos) || !world.hasChunkAt(pos)) return;
        BlockState current = world.getBlockState(pos);
        if (!current.is(this)) return;
        BlockState next = settle(current, world, pos);
        if (next != current) world.setBlock(pos, next, Block.UPDATE_CLIENTS);
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return SHAPES[state.getValue(PART)][state.getValue(SECTION).ordinal()];
    }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }
    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) { return Shapes.empty(); }
    @Override public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return SHAPES[state.getValue(PART)][state.getValue(SECTION).ordinal()];
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        EktabronLayout.Part p = EktabronLayout.part(state.getValue(PART));
        int x = p.x(), z = p.z();
        return state.setValue(PART, switch (rotation) {
            case NONE -> state.getValue(PART);
            case CLOCKWISE_90 -> EktabronLayout.partIndex(p.diameter(), -z, x);
            case CLOCKWISE_180 -> EktabronLayout.partIndex(p.diameter(), -x, -z);
            case COUNTERCLOCKWISE_90 -> EktabronLayout.partIndex(p.diameter(), z, -x);
        });
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        EktabronLayout.Part p = EktabronLayout.part(state.getValue(PART));
        return state.setValue(PART, EktabronLayout.partIndex(p.diameter(),
                mirror == Mirror.FRONT_BACK ? -p.x() : p.x(),
                mirror == Mirror.LEFT_RIGHT ? -p.z() : p.z()));
    }

    @Override public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        if (!world.hasChunkAt(seed) || !world.getBlockState(seed).is(this)) return ClusterRecalcResult.none();
        BlockState selected = world.getBlockState(seed);
        EktabronLayout.Part part = EktabronLayout.part(selected.getValue(PART));
        var access = EktabronPlacement.access(world, null);
        var discovered = EktabronPlacement.members(access, seed);
        Set<BlockPos> positions = discovered.positions();
        if (discovered.status() == EktabronPlacement.Status.UNLOADED) return new ClusterRecalcResult(positions, RecalcStatus.UNLOADED_EDGE);
        var unsafe = ClusterRecalcSafety.unsafeResult(positions);
        if (unsafe != null) return unsafe;
        var plan = EktabronPlacement.planResize(access, seed, part.diameter());
        if (plan.status() == EktabronPlacement.Status.UNLOADED) return new ClusterRecalcResult(positions, RecalcStatus.UNLOADED_EDGE);
        var outcome = plan.apply(access);
        return new ClusterRecalcResult(positions, outcome.success() ? RecalcStatus.RECALCULATED : RecalcStatus.NONE);
    }
}
