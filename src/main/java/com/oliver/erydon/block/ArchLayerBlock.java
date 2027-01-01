package com.oliver.erydon.block;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.oliver.erydon.block.entity.ArchLayerBlockEntity;
import com.oliver.erydon.util.BlockStateTagHelper;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachedBlockView;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;

import static com.oliver.erydon.block.ArchRomanesqueBlock.ARRANGEMENT;
import static com.oliver.erydon.block.ArchRomanesqueBlock.REFLECTED;
import static com.oliver.erydon.block.ArchRomanesqueBlock.StyleSet;
import static com.oliver.erydon.block.ArchRomanesqueBlock.WATERLOGGED;
import static com.oliver.erydon.block.ArchRomanesqueBlock.WIDTH;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS;

/** An independent wall-depth stack. Only edits reselect the crown and jambs. */
public final class ArchLayerBlock extends HorizontalDirectionalBlock
        implements StackableLayer, EntityBlock, ClusterRebuildableBlock {
    private final ArchRomanesqueBlock source;
    private record ShapeKey(VoxelShape original, Direction front, int layers) {}
    private static final Cache<ShapeKey, VoxelShape> SHAPES = CacheBuilder.newBuilder()
            .maximumSize(1024).build();

    public ArchLayerBlock(Properties settings, ArchRomanesqueBlock source) {
        super(settings.noOcclusion().dynamicShape());
        this.source = source;
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(LAYERS, 1)
                .setValue(WATERLOGGED, false).setValue(REFLECTED, false));
    }

    @Override protected com.mojang.serialization.MapCodec<? extends ArchLayerBlock> codec() {
        return simpleCodec(settings -> new ArchLayerBlock(settings, source));
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, LAYERS, WATERLOGGED, REFLECTED);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ArchLayerBlockEntity(pos, state);
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .cycle(REFLECTED);
    }

    private boolean sameStyle(BlockState other) {
        return other.getBlock() instanceof ArchLayerBlock layer && layer.source.getClass() == source.getClass();
    }

    @Override public boolean canBeReplaced(BlockState state, BlockPlaceContext context) {
        return !StackableLayer.placeSeparately(context) && context.getClickedFace() == state.getValue(FACING)
                && StackableLayer.canThickenClickedLayer(state, context);
    }

    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        var world = context.getLevel();
        var pos = context.getClickedPos();
        var old = world.getBlockState(pos);
        if (old.is(this)) return canBeReplaced(old, context) ? old.setValue(LAYERS, old.getValue(LAYERS) + 1) : null;

        Direction side = context.getClickedFace();
        Direction front = side.getAxis().isHorizontal() ? side : context.getHorizontalDirection().getOpposite();
        var neighbour = world.getBlockState(pos.relative(side.getOpposite()));
        boolean inherit = sameStyle(neighbour) && neighbour.getValue(FACING).getAxis() != side.getAxis();
        Direction anchor = StackableLayer.singleVerticalFace(neighbour);
        if (inherit) front = neighbour.getValue(FACING);
        else if (anchor != null && anchor.getAxis() != side.getAxis()) front = anchor.getOpposite();
        var initial = defaultBlockState().setValue(FACING, front).setValue(REFLECTED, inherit && neighbour.getValue(REFLECTED))
                .setValue(WATERLOGGED, world.getFluidState(pos).getType() == Fluids.WATER);
        return BlockStateTagHelper.applyBlockStateTag(initial, context.getItemInHand());
    }

    @Override public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override public BlockState updateShape(BlockState state, Direction side, BlockState neighbour,
                                                          LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        return state;
    }

    @Override public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(world, pos, state, placer, stack);
        if (!world.isClientSide && world.getBlockEntity(pos) instanceof ArchLayerBlockEntity entity && !entity.assigned()) {
            recalcCluster(world, pos);
        }
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos, BlockState next, boolean moved) {
        super.onRemove(state, world, pos, next, moved);
        if (world.isClientSide || next.is(this)) return;
        var visited = new HashSet<BlockPos>();
        for (Direction side : plane(state.getValue(FACING))) {
            BlockPos seed = pos.relative(side);
            if (visited.contains(seed) || !world.hasChunkAt(seed)) continue;
            var other = world.getBlockState(seed);
            if (sameStyle(other) && other.getValue(FACING) == state.getValue(FACING)) {
                visited.addAll(recalcCluster(world, seed).positions());
            }
        }
    }

    private static Direction[] plane(Direction front) {
        return new Direction[]{Direction.UP, Direction.DOWN, front.getClockWise(), front.getCounterClockWise()};
    }

    @Override public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        var start = ClusterRecalcSafety.getBlockState(world, seed);
        if (!sameStyle(start)) return ClusterRecalcResult.none();
        Direction front = start.getValue(FACING);
        Direction right = source.getClusterRightDirection(front);
        var directions = plane(front);
        var cells = new HashSet<BlockPos>();
        var visited = new HashSet<BlockPos>();
        var queue = new ArrayDeque<BlockPos>();
        queue.add(seed.immutable());
        int min = column(seed, right), max = min;
        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            if (!visited.add(pos)) continue;
            if (!world.hasChunkAt(pos)) return new ClusterRecalcResult(cells, RecalcStatus.UNLOADED_EDGE);
            var state = ClusterRecalcSafety.getBlockState(world, pos);
            if (!sameStyle(state) || state.getValue(FACING) != front) continue;
            if (!ClusterRecalcSafety.claim(pos) || cells.size() >= ClusterRecalcSafety.MAX_CLUSTER_BLOCKS) {
                return new ClusterRecalcResult(cells, RecalcStatus.TOO_LARGE);
            }
            cells.add(pos);
            min = Math.min(min, column(pos, right));
            max = Math.max(max, column(pos, right));
            for (Direction side : directions) queue.add(pos.relative(side));
        }
        var unsafe = ClusterRecalcSafety.unsafeResult(cells);
        if (unsafe != null) return unsafe;

        // Each complete six-column run has independent top and bottom bounds.
        var spans = new Bounds[(max - min) / 6 + 1];
        for (int i = 0; i < spans.length; i++) spans[i] = new Bounds();
        for (var pos : cells) spans[(column(pos, right) - min) / 6].include(pos.getY());
        for (var pos : cells) {
            if (!(world.getBlockEntity(pos) instanceof ArchLayerBlockEntity entity)) continue;
            int index = column(pos, right) - min;
            var bounds = spans[index / 6];
            int width = Math.min(6, max - min + 1 - index / 6 * 6);
            int x = index % 6;
            // Store in local coordinates so a structure mirror only needs to flip the state.
            if (world.getBlockState(pos).getValue(REFLECTED)) x = width - 1 - x;
            entity.setCell(new Cell(width, bounds.top - bounds.bottom + 1, x, bounds.top - pos.getY()));
        }
        return new ClusterRecalcResult(cells, true);
    }

    private static int column(BlockPos pos, Direction right) {
        return pos.getX() * right.getStepX() + pos.getZ() * right.getStepZ();
    }

    private static final class Bounds {
        int top = Integer.MIN_VALUE, bottom = Integer.MAX_VALUE;
        void include(int y) { top = Math.max(top, y); bottom = Math.min(bottom, y); }
    }

    public record Cell(int width, int height, int x, int row) {
        public static final Cell SINGLE = new Cell(1, 1, 0, 0);

        public boolean valid() {
            return width >= 1 && width <= 6 && height >= 1 && height <= ClusterRecalcSafety.MAX_CLUSTER_BLOCKS
                    && x >= 0 && x < width && row >= 0 && row < height;
        }
    }

    public BlockState sourceState(BlockState state, Cell cell) {
        boolean reflected = state.getValue(REFLECTED);
        int x = reflected ? cell.width - 1 - cell.x : cell.x;
        var arrangement = source.computeArrangement(cell.width, cell.height, x, cell.row, StyleSet.BASE);
        return source.defaultBlockState().setValue(FACING, state.getValue(FACING)).setValue(WIDTH, cell.width)
                .setValue(ARRANGEMENT, arrangement).trySetValue(REFLECTED, reflected);
    }

    public BlockState sourceState(BlockState state, BlockGetter view, BlockPos pos) {
        if (!(view instanceof Level) && !(view instanceof LoadedInteractionView)
                && view instanceof RenderAttachedBlockView attached) {
            if (attached.getBlockEntityRenderAttachment(pos) instanceof BlockState snapshot
                    && snapshot.is(source)) return snapshot;
        } else if (LoadedInteractionView.of(view).getBlockEntity(pos) instanceof ArchLayerBlockEntity entity) {
            return entity.sourceState(state);
        }
        return sourceState(state, Cell.SINGLE);
    }

    // The support lies at depth 0 for a positive front, 1 for a negative front.
    public static double depth(Direction front, int layers, double coordinate) {
        double anchor = front.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 0 : 1;
        return anchor + (coordinate - anchor) * (layers / 8.0);
    }

    static VoxelShape fit(VoxelShape original, Direction front, int layers) {
        if (original.isEmpty() || layers == 8) return original;
        var key = new ShapeKey(original, front, layers);
        var cached = SHAPES.getIfPresent(key);
        if (cached != null) return cached;
        var boxes = new ArrayList<double[]>();
        int axis = front.getAxis() == Direction.Axis.X ? 0 : 2;
        for (var box : original.toAabbs()) {
            double[] next = {box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ};
            next[axis] = depth(front, layers, next[axis]);
            next[axis+3] = depth(front, layers, next[axis+3]);
            boxes.add(next);
        }
        var fitted = AlcoveVoxelShapes.fromBoxes(boxes, true);
        SHAPES.put(key, fitted);
        return fitted;
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter view, BlockPos pos, CollisionContext context) {
        var full = sourceState(state, view, pos);
        return fit(source.getCollisionShape(full, EmptyBlockGetter.INSTANCE, pos, context),
                state.getValue(FACING), state.getValue(LAYERS));
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter view, BlockPos pos, CollisionContext context) {
        var shape = getCollisionShape(state, view, pos, context);
        return shape.isEmpty() ? fit(Shapes.block(), state.getValue(FACING), state.getValue(LAYERS)) : shape;
    }

    // Light propagation must never request a block entity or a neighbouring chunk.
    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter view, BlockPos pos) { return Shapes.empty(); }
    @Override public int getLightBlock(BlockState state, BlockGetter view, BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state, BlockGetter view, BlockPos pos) { return true; }
}
