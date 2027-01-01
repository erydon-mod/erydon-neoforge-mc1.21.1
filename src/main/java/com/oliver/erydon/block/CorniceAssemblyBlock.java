package com.oliver.erydon.block;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.oliver.erydon.block.entity.CorniceAssemblyBlockEntity;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.Arrays;

/** A shared cell holds independent paid cornices and a cover without occupying their supports. */
public final class CorniceAssemblyBlock extends Block implements EntityBlock, SimpleWaterloggedBlock, ClusterRebuildableBlock, ConfigurableLuminance {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty MIRRORED = BooleanProperty.create("mirrored");
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final EnumProperty<Light> LIGHT = EnumProperty.create("light", Light.class);
    // Includes retained component shapes in the weight, so evicting the source raster cache still frees its budget.
    private static final Cache<List<VoxelShape>, VoxelShape> SHAPES = CacheBuilder.newBuilder().maximumWeight(8 * 1024 * 1024)
            .weigher((List<VoxelShape> key, VoxelShape value) -> {
                long bytes = 256L + CorniceInteractionShapes.estimatedBytes(value);
                for (VoxelShape part : key) bytes += CorniceInteractionShapes.estimatedBytes(part);
                return (int) Math.min(Integer.MAX_VALUE, bytes);
            }).build();

    public CorniceAssemblyBlock(Properties settings) {
        super(settings.noOcclusion().dynamicShape().lightLevel(CorniceAssemblyBlock::luminance));
        registerDefaultState(getStateDefinition().any().setValue(FACING, Direction.NORTH)
                .setValue(MIRRORED, false).setValue(WATERLOGGED, false).setValue(LIGHT, Light.OFF));
    }

    public static int luminance(BlockState state) {
        return CeilingCoverLighting.luminance(state.getValue(LIGHT).level);
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, MIRRORED, WATERLOGGED, LIGHT);
    }

    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new CorniceAssemblyBlockEntity(pos, state);
    }

    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        return mirror == Mirror.NONE ? state : state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
                .setValue(MIRRORED, !state.getValue(MIRRORED));
    }

    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (world instanceof ServerLevel server && !server.getServer().isSameThread()) return Shapes.empty();
        world = LoadedInteractionView.of(world);
        List<VoxelShape> shapes = new ArrayList<>();
        for (BlockState part : CorniceAssembly.contents(world, pos).parts()) {
            shapes.add(part.getShape(world, pos, context));
        }
        return combined(shapes);
    }

    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (world instanceof ServerLevel server && !server.getServer().isSameThread()) return Shapes.empty();
        world = LoadedInteractionView.of(world);
        List<VoxelShape> shapes = new ArrayList<>();
        for (BlockState part : CorniceAssembly.contents(world, pos).cornices()) {
            // Apply the collision budget once to the complete assembly.
            shapes.add(((com.oliver.erydon.mixin.AuthoredCollisionAccessor) part.getBlock()).erydon$authoredCollision(part, world, pos, context));
        }
        return combined(shapes);
    }

    @Override public VoxelShape getBlockSupportShape(BlockState state, BlockGetter world, BlockPos pos) {
        if (world instanceof ServerLevel server && !server.getServer().isSameThread()) return Shapes.empty();
        world = LoadedInteractionView.of(world);
        // The shared cell contributes the same support faces as its saved cornice parts.
        List<VoxelShape> shapes = new ArrayList<>();
        for (BlockState part : CorniceAssembly.contents(world, pos, state).cornices()) {
            shapes.add(part.getBlockSupportShape(world, pos));
        }
        return combined(shapes);
    }

    static VoxelShape combined(List<VoxelShape> shapes) {
        if (shapes.isEmpty()) return Shapes.empty();
        if (shapes.size() == 1) return shapes.get(0);
        List<VoxelShape> key = List.copyOf(shapes);
        VoxelShape cached = SHAPES.getIfPresent(key);
        if (cached != null) return cached;
        List<AABB> boxes = new ArrayList<>();
        TreeSet<Double> xValues = new TreeSet<>(), yValues = new TreeSet<>(), zValues = new TreeSet<>();
        for (VoxelShape shape : shapes) for (AABB box : shape.toAabbs()) {
            boxes.add(box);
            xValues.add(coordinate(box.minX)); xValues.add(coordinate(box.maxX));
            yValues.add(coordinate(box.minY)); yValues.add(coordinate(box.maxY));
            zValues.add(coordinate(box.minZ)); zValues.add(coordinate(box.maxZ));
        }
        if (boxes.isEmpty()) return Shapes.empty();
        double[] x = xValues.stream().mapToDouble(Double::doubleValue).toArray();
        double[] y = yValues.stream().mapToDouble(Double::doubleValue).toArray();
        double[] z = zValues.stream().mapToDouble(Double::doubleValue).toArray();
        BitSetDiscreteVoxelShape cells = new BitSetDiscreteVoxelShape(x.length - 1, y.length - 1, z.length - 1);
        for (AABB box : boxes) {
            int x0 = Arrays.binarySearch(x, coordinate(box.minX)), x1 = Arrays.binarySearch(x, coordinate(box.maxX));
            int y0 = Arrays.binarySearch(y, coordinate(box.minY)), y1 = Arrays.binarySearch(y, coordinate(box.maxY));
            int z0 = Arrays.binarySearch(z, coordinate(box.minZ)), z1 = Arrays.binarySearch(z, coordinate(box.maxZ));
            for (int ix = x0; ix < x1; ix++) for (int iy = y0; iy < y1; iy++) for (int iz = z0; iz < z1; iz++) {
                cells.fill(ix, iy, iz);
            }
        }
        // One exact grid keeps the paper-thin cover and native authored planes.
        // Repeated union/simplify otherwise rebuilds these same hundreds of boxes.
        VoxelShape result = new CombinedShape(cells, x, y, z);
        SHAPES.put(key, result);
        return result;
    }

    private static double coordinate(double value) { return value == 0 ? 0 : value; }

    static final class CombinedShape extends ArrayVoxelShape {
        final int estimatedBytes;
        private final List<AABB> boxes;

        private CombinedShape(BitSetDiscreteVoxelShape cells, double[] x, double[] y, double[] z) {
            super(cells, x, y, z);
            boxes = List.copyOf(super.toAabbs());
            estimatedBytes = (int) Math.min(Integer.MAX_VALUE, 512L + 8L * (x.length + y.length + z.length)
                    + ((long) (x.length - 1) * (y.length - 1) * (z.length - 1) + 7) / 8 + 80L * boxes.size());
        }

        @Override public List<AABB> toAabbs() { return boxes; }
    }

    @Override public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) { return 0; }
    @Override public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) { return true; }
    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) { return Shapes.empty(); }
    @Override public RenderShape getRenderShape(BlockState state) { return RenderShape.MODEL; }

    @Override public ItemStack getCloneItemStack(net.minecraft.world.level.LevelReader world, BlockPos pos, BlockState state) {
        List<BlockState> parts = CorniceAssembly.contents(world, pos).parts();
        return parts.isEmpty() ? ItemStack.EMPTY : CorniceAssembly.stackFor(parts.get(0));
    }

    @Override public float getDestroyProgress(BlockState state, Player player, BlockGetter world, BlockPos pos) {
        var start = player.getEyePosition();
        int index = CorniceAssembly.partIndexAt(world, pos, start, start.add(player.getViewVector(1).scale(6)));
        if (index < 0) return 0;
        BlockState part = CorniceAssembly.contents(world, pos).parts().get(index);
        return part.getDestroyProgress(player, world, pos);
    }

    @Override public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        var start = player.getEyePosition();
        int index = CorniceAssembly.partIndexAt(world, pos, start, start.add(player.getViewVector(1).scale(6)));
        if (index < 0) return state;
        BlockState part = CorniceAssembly.contents(world, pos).parts().get(index);
        if (!player.getMainHandItem().getItem().canAttackBlock(part, world, pos, player)) return state;
        part.getBlock().playerWillDestroy(world, pos, part, player);
        return state;
    }

    @Override public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override public BlockState updateShape(BlockState state, Direction side, BlockState neighbor,
                                                         LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        if (!world.isClientSide()) world.scheduleTick(pos, this, 1);
        return state;
    }

    @Override public void tick(BlockState state, ServerLevel world, BlockPos pos, RandomSource random) {
        reconcile(world, pos);
    }

    private static boolean reconcile(ServerLevel world, BlockPos pos) {
        LoadedInteractionView view = LoadedInteractionView.tracking(world);
        if (!(view.getBlockState(pos).getBlock() instanceof CorniceAssemblyBlock carrier)) return false;
        if (!(view.getBlockEntity(pos) instanceof CorniceAssemblyBlockEntity entity)) {
            return retryWhenReady(world, pos, carrier);
        }
        CorniceAssembly.Contents contents = entity.worldContents(entity.getBlockState());
        List<BlockState> retained = new ArrayList<>();
        List<BlockState> removed = new ArrayList<>();
        BlockState cover = contents.cover();
        for (BlockState part : contents.cornices()) {
            // A cover does not freeze the automatic shape of a single cornice.
            // Multiple paid mouldings keep their independent saved attachments;
            // combining them into inferred inner corners would duplicate arms.
            BlockState resolved = contents.cornices().size() == 1
                    ? ((CorniceBlock) part.getBlock()).resolveState(part, view, pos, part.getValue(CorniceBlock.FACING))
                    : part;
            if (CorniceAssembly.supported(view, pos, resolved)) retained.add(resolved);
            else removed.add(part);
        }
        if (cover != null && !CorniceAssembly.supported(view, pos, cover)) {
            removed.add(cover);
            cover = null;
        }
        CorniceAssembly.Contents remaining = new CorniceAssembly.Contents(retained, cover);
        boolean ordinary = remaining.size() == 1 && (remaining.cover() != null || !view.getFluidState(pos).is(Fluids.WATER));
        boolean change = remaining.isEmpty() || ordinary || !remaining.equals(contents);
        // A support's own side-solid test can itself read additional blocks.
        // Only a mutation or an explicit reciprocal redraw needs the full write perimeter.
        if (!view.incomplete()) {
            for (int x = (pos.getX() - 5) >> 4; x <= (pos.getX() + 5) >> 4; x++) {
                for (int z = (pos.getZ() - 5) >> 4; z <= (pos.getZ() + 5) >> 4; z++) {
                    if (!view.ready(x, z)) break;
                }
                if (view.incomplete()) break;
            }
        }
        if (view.incomplete()) {
            return retryWhenReady(world, pos, carrier);
        }
        if (change) {
            if (CorniceAssembly.replace(world, pos, remaining)) {
                for (BlockState part : removed) popResource(world, pos, new ItemStack(part.getBlock()));
            }
        }
        else {
            CorniceAssembly.refreshCover(world, pos, contents.cover());
            CorniceAssembly.redraw(world, pos);
        }
        return true;
    }

    private static boolean retryWhenReady(ServerLevel world, BlockPos pos, CorniceAssemblyBlock carrier) {
        // Minecraft coalesces this with other ticks for the same carrier and saves it with its chunk.
        // Spread a large connected run across two seconds, with at most one recovery attempt per five seconds.
        world.scheduleTick(pos, carrier, 100 + Math.floorMod(pos.hashCode(), 40));
        return false;
    }

    @Override public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        if (!(world instanceof ServerLevel server) || !server.getServer().isSameThread()) return ClusterRecalcResult.none();
        Set<BlockPos> affected = Set.of(seed.immutable());
        var ready = LoadedInteractionView.tracking(server);
        BlockState owner = ready.getBlockState(seed);
        if (ready.incomplete()) return new ClusterRecalcResult(affected, RecalcStatus.UNLOADED_EDGE);
        if (owner.getBlock() != this) return ClusterRecalcResult.none();
        if (!ClusterRecalcSafety.claim(seed)) {
            ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(affected);
            return unsafe == null ? ClusterRecalcResult.none() : unsafe;
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(affected);
        if (unsafe != null) return unsafe;
        if (!reconcile(server, seed)) return new ClusterRecalcResult(affected, RecalcStatus.UNLOADED_EDGE);
        CorniceBlock.refreshAroundAssembly(world, seed);
        return new ClusterRecalcResult(affected, true);
    }

    @Override public void onRemove(BlockState state, Level world, BlockPos pos, BlockState replacement, boolean moved) {
        boolean removed = state.getBlock() != replacement.getBlock();
        BlockState oldCover = null;
        // The world already exposes the replacement state here, but the old
        // entity still owns the cover plane until super removes that entity.
        if (!world.isClientSide && removed && world.getBlockEntity(pos) instanceof CorniceAssemblyBlockEntity entity) {
            oldCover = entity.worldContents(state).cover();
        }
        super.onRemove(state, world, pos, replacement, moved);
        if (!world.isClientSide && removed) {
            if (oldCover != null) CorniceAssembly.refreshCover(world, pos, oldCover);
            CorniceAssembly.redraw(world, pos);
        }
    }

    @Override public List<ItemStack> getDrops(BlockState state, LootParams.Builder builder) {
        if (!(builder.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CorniceAssemblyBlockEntity entity)) return List.of();
        return entity.worldContents(state).parts().stream().map(part -> new ItemStack(part.getBlock())).toList();
    }

    public enum Light implements StringRepresentable {
        OFF("off", 0), DIM("low", 13), BRIGHT("bright", 15);
        private final String id;
        public final int level;
        Light(String id, int level) { this.id = id; this.level = level; }
        @Override public String getSerializedName() { return id; }
        public static Light of(int level) { return level == 15 ? BRIGHT : level == 13 ? DIM : OFF; }
        /** Transfer the saved mode, not its currently scaled emission, into the carrier. */
        public static Light ofCover(BlockState cover) {
            return of(cover == null ? 0 : cover.getValue(CoverBlock.LIGHT).level);
        }
    }
}
