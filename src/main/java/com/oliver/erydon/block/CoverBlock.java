package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.item.CoverItem;
import com.oliver.erydon.item.CorniceItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class CoverBlock extends Block implements SimpleWaterloggedBlock, ClusterRebuildableBlock, ConfigurableLuminance {

    public static int luminance(BlockState state) {
        return CeilingCoverLighting.luminance(state.getValue(LIGHT).level);
    }

    public static boolean isLightEnabled(BlockState state) {
        return state.getValue(LIGHT) != CoverLight.OFF;
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        var held = player.getItemInHand(hand).getItem();
        if (held instanceof CorniceItem || held instanceof CoverItem) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && OptionPolicy.apply(server, pos, state, state.cycle(LIGHT))
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    /**
     * We store the SUPPORT direction (towards the block we’re clinging to).
     */
    public static final DirectionProperty ATTACH = BlockStateProperties.FACING;

    public static final EnumProperty<CoverSize> SIZE = EnumProperty.create("size", CoverSize.class);
    public static final EnumProperty<CoverFinish> FINISH = EnumProperty.create("finish", CoverFinish.class);
    public static final EnumProperty<CoverLight> LIGHT = EnumProperty.create("light", CoverLight.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    // Internal “no-overlap” flags for the 3x3 render. (Corners are derived in blockstate JSON.)
    public static final EnumProperty<CoverExt> EXT = EnumProperty.create("ext", CoverExt.class);
// Paper-thin outline
    private static final double T = 0.01;

    private static final VoxelShape SHAPE_DOWN  = box(0, 0,       0, 16, T,       16);
    private static final VoxelShape SHAPE_UP    = box(0, 16 - T,  0, 16, 16,     16);
    private static final VoxelShape SHAPE_NORTH = box(0, 0,       0, 16, 16,     T);
    private static final VoxelShape SHAPE_SOUTH = box(0, 0, 16 - T, 16, 16,     16);
    private static final VoxelShape SHAPE_WEST  = box(0, 0,       0, T,  16,     16);
    private static final VoxelShape SHAPE_EAST  = box(16 - T, 0,  0, 16, 16,     16);

    public CoverBlock(Properties settings) {
        super(settings);

        registerDefaultState(getStateDefinition().any()
                .setValue(ATTACH, Direction.DOWN)
                .setValue(SIZE, CoverSize.LARGE)
                .setValue(FINISH, CoverFinish.MATTE)
                .setValue(LIGHT, CoverLight.OFF)
                .setValue(WATERLOGGED, false)
                .setValue(EXT, CoverExt.M0)
        );
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        FluidState fluid = ctx.getLevel().getFluidState(ctx.getClickedPos());

        BlockState placed = defaultBlockState()
                .setValue(ATTACH, ctx.getClickedFace().getOpposite())
                .setValue(WATERLOGGED, fluid.getType() == Fluids.WATER);

        if (!ctx.getLevel().isClientSide) {
            placed = updateExtensions(placed, ctx.getLevel(), ctx.getClickedPos());
        }
        return placed;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        Direction attach = state.getValue(ATTACH);
        BlockPos supportPos = pos.relative(attach);
        BlockState support = world.getBlockState(supportPos);
        return support.isFaceSturdy(world, supportPos, attach.getOpposite());
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {

        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }

        // If our supporting block was removed, pop off.
        Direction attach = state.getValue(ATTACH);
        if (direction == attach && !state.canSurvive(world, pos)) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }

        // Any neighbour change might affect overlap culling for LARGE.
        if (!world.isClientSide()) {
            return updateExtensions(state, world, pos);
        }

        return state;
    }
    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (world.isClientSide) return;

        // Fix this block
        BlockState fixed = updateExtensions(state, world, pos);
        if (fixed != state) {
            world.setBlock(pos, fixed, Block.UPDATE_CLIENTS);
            state = fixed;
        }

        // Fix neighbours so earlier blocks stop overhanging into this one
        updateNeighboursInPlane(world, pos, state.getValue(ATTACH));
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide) {
            boolean remainsSameBlock = newState.is(this);
            CoverStateChangePolicy.Action action = CoverStateChangePolicy.classify(
                    remainsSameBlock,
                    remainsSameBlock && state.getValue(ATTACH) != newState.getValue(ATTACH),
                    remainsSameBlock && state.getValue(SIZE) != newState.getValue(SIZE));

            if (action == CoverStateChangePolicy.Action.REMOVED) {
                // The cover left this position, so old-plane neighbours may re-enable strips.
                updateNeighboursInPlane(world, pos, state.getValue(ATTACH));
            } else if (action == CoverStateChangePolicy.Action.TOPOLOGY_CHANGED) {
                // ATTACH/SIZE changes affect topology. EXT, finish, light, and water changes do not;
                // reacting to those internal changes re-enters this hook once per connected cover.
                Direction oldAttach = state.getValue(ATTACH);
                Direction newAttach = newState.getValue(ATTACH);
                updateNeighboursInPlane(world, pos, oldAttach);

                BlockState fixed = updateExtensions(newState, world, pos);
                if (fixed.getValue(EXT) != newState.getValue(EXT)) {
                    world.setBlock(pos, fixed, Block.UPDATE_CLIENTS);
                    newState = fixed;
                }
                updateNeighboursInPlane(world, pos, newAttach);
            }
        }

        super.onRemove(state, world, pos, newState, moved);
    }

    /**
     * Public so our DebugStick mixin can re-run this after the user changes SIZE/FACING.
     */
    public BlockState updateExtensions(BlockState state, LevelAccessor world, BlockPos pos) {
        if (state.getValue(SIZE) != CoverSize.LARGE) {
            return state.setValue(EXT, CoverExt.M0);
        }

        Direction attach = state.getValue(ATTACH);

        Direction wN = mapLocalToWorld(attach, LocalDir.NORTH);
        Direction wE = mapLocalToWorld(attach, LocalDir.EAST);
        Direction wS = mapLocalToWorld(attach, LocalDir.SOUTH);
        Direction wW = mapLocalToWorld(attach, LocalDir.WEST);

        // If a cover exists in the adjacent block-space (any size), do NOT render into it.
        boolean n = !isSamePlaneCover(world, pos.relative(wN), attach);
        boolean e = !isSamePlaneCover(world, pos.relative(wE), attach);
        boolean s = !isSamePlaneCover(world, pos.relative(wS), attach);
        boolean w = !isSamePlaneCover(world, pos.relative(wW), attach);

        int mask = 0;
        if (n) mask |= 1;
        if (e) mask |= 2;
        if (s) mask |= 4;
        if (w) mask |= 8;

        return state.setValue(EXT, CoverExt.fromMask(mask));
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        Direction attach = state.getValue(ATTACH);
        Direction rotatedAttach = rotateDirection(attach, rotation);
        BlockState rotated = state.setValue(ATTACH, rotatedAttach);

        if (state.getValue(SIZE) == CoverSize.LARGE) {
            int rotatedMask = rotateMask(state.getValue(EXT).mask, attach, rotatedAttach, rotation);
            rotated = rotated.setValue(EXT, CoverExt.fromMask(rotatedMask));
        }

        return rotated;
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction attach = state.getValue(ATTACH);
        Direction mirroredAttach = mirrorDirection(attach, mirror);
        BlockState mirrored = state.setValue(ATTACH, mirroredAttach);

        if (state.getValue(SIZE) == CoverSize.LARGE) {
            int mirroredMask = mirrorMask(state.getValue(EXT).mask, attach, mirroredAttach, mirror);
            mirrored = mirrored.setValue(EXT, CoverExt.fromMask(mirroredMask));
        }

        return mirrored;
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Direction attach = seedState.getValue(ATTACH);
        Set<BlockPos> component = collectPlaneComponent(world, seed, attach);
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        for (BlockPos pos : component) {
            BlockState state = world.getBlockState(pos);
            if (state.is(this) && !state.canSurvive(world, pos)) {
                world.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                        ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
        }

        for (BlockPos pos : component) {
            BlockState state = world.getBlockState(pos);
            if (!state.is(this) || state.getValue(ATTACH) != attach) {
                continue;
            }

            BlockState updated = updateExtensions(state, world, pos);
            if (!updated.equals(state)) {
                world.setBlock(pos, updated, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
        }

        return new ClusterRecalcResult(component, true);
    }

    private boolean isSamePlaneCover(LevelAccessor world, BlockPos otherPos, Direction attach) {
        BlockState other = coverAt(world, otherPos);
        if (other == null || !other.is(this)) return false;
        return other.getValue(ATTACH) == attach;
    }

    public void updateNeighboursInPlane(LevelAccessor world, BlockPos pos, Direction attach) {
        Direction wN = mapLocalToWorld(attach, LocalDir.NORTH);
        Direction wE = mapLocalToWorld(attach, LocalDir.EAST);
        Direction wS = mapLocalToWorld(attach, LocalDir.SOUTH);
        Direction wW = mapLocalToWorld(attach, LocalDir.WEST);

        // Cardinals
        updateIfCoverSamePlane(world, pos.relative(wN), attach);
        updateIfCoverSamePlane(world, pos.relative(wE), attach);
        updateIfCoverSamePlane(world, pos.relative(wS), attach);
        updateIfCoverSamePlane(world, pos.relative(wW), attach);

        // Diagonals (important for corner tiles so placement “settles” immediately)
        updateIfCoverSamePlane(world, pos.relative(wN).relative(wE), attach);
        updateIfCoverSamePlane(world, pos.relative(wN).relative(wW), attach);
        updateIfCoverSamePlane(world, pos.relative(wS).relative(wE), attach);
        updateIfCoverSamePlane(world, pos.relative(wS).relative(wW), attach);
    }

    private void updateIfCoverSamePlane(LevelAccessor world, BlockPos p, Direction attach) {
        BlockState other = coverAt(world, p);
        if (other == null || !other.is(this)) return;
        if (other.getValue(ATTACH) != attach) return;

        BlockState fixed = updateExtensions(other, world, p);
        if (fixed.getValue(EXT) != other.getValue(EXT)) {
            if (world.getBlockState(p).getBlock() instanceof CorniceAssemblyBlock && world instanceof Level live) {
                CorniceAssembly.replacePart(live, p, CorniceAssembly.contents(world, p).cornices().size(), fixed);
            } else {
                world.setBlock(p, fixed, Block.UPDATE_CLIENTS);
            }
        }
    }

    /** The skin retains its original material/state even when moulding shares its cell. */
    public static BlockState coverAt(BlockGetter world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof CoverBlock) return state;
        return state.getBlock() instanceof CorniceAssemblyBlock ? CorniceAssembly.contents(world, pos).cover() : null;
    }

    /** Local extension refresh used after an assembly publishes its new contents. */
    public static void refreshSharedCover(Level world, BlockPos pos) {
        BlockState cover = coverAt(world, pos);
        if (cover == null || world.isClientSide) return;
        CoverBlock block = (CoverBlock) cover.getBlock();
        block.updateIfCoverSamePlane(world, pos, cover.getValue(ATTACH));
        block.updateNeighboursInPlane(world, pos, cover.getValue(ATTACH));
    }

    private Set<BlockPos> collectPlaneComponent(LevelAccessor world, BlockPos seed, Direction attach) {
        Set<BlockPos> component = new LinkedHashSet<>();
        BlockState seedState = ClusterRecalcSafety.getBlockState(world, seed);
        if (!seedState.is(this) || seedState.getValue(ATTACH) != attach) {
            return component;
        }

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        if (!ClusterRecalcSafety.claim(seed)) {
            return component;
        }
        component.add(seed);
        queue.add(seed);

        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            for (BlockPos neighbor : planeNeighbours(pos, attach)) {
                if (component.contains(neighbor)) {
                    continue;
                }

                BlockState neighborState = ClusterRecalcSafety.getBlockState(world, neighbor);
                if (!neighborState.is(this) || neighborState.getValue(ATTACH) != attach) {
                    continue;
                }

                if (!ClusterRecalcSafety.claim(neighbor)) {
                    return component;
                }
                component.add(neighbor);
                queue.add(neighbor);
            }
        }

        return component;
    }

    private List<BlockPos> planeNeighbours(BlockPos pos, Direction attach) {
        Direction wN = mapLocalToWorld(attach, LocalDir.NORTH);
        Direction wE = mapLocalToWorld(attach, LocalDir.EAST);
        Direction wS = mapLocalToWorld(attach, LocalDir.SOUTH);
        Direction wW = mapLocalToWorld(attach, LocalDir.WEST);

        return List.of(
                pos.relative(wN),
                pos.relative(wE),
                pos.relative(wS),
                pos.relative(wW),
                pos.relative(wN).relative(wE),
                pos.relative(wE).relative(wS),
                pos.relative(wS).relative(wW),
                pos.relative(wW).relative(wN)
        );
    }

    private int rotateMask(int mask, Direction attach, Direction rotatedAttach, Rotation rotation) {
        int rotatedMask = 0;

        for (LocalDir local : LocalDir.values()) {
            int bit = bitFor(local);
            if ((mask & bit) == 0) {
                continue;
            }

            Direction worldDir = modelEdgeDirection(attach, local);
            Direction rotatedWorldDir = rotateDirection(worldDir, rotation);
            rotatedMask |= bitFor(mapWorldToLocal(rotatedAttach, rotatedWorldDir));
        }

        return rotatedMask;
    }

    private int mirrorMask(int mask, Direction attach, Direction mirroredAttach, Mirror mirror) {
        int mirroredMask = 0;

        for (LocalDir local : LocalDir.values()) {
            int bit = bitFor(local);
            if ((mask & bit) == 0) {
                continue;
            }

            Direction worldDir = modelEdgeDirection(attach, local);
            Direction mirroredWorldDir = mirrorDirection(worldDir, mirror);
            mirroredMask |= bitFor(mapWorldToLocal(mirroredAttach, mirroredWorldDir));
        }

        return mirroredMask;
    }



    private boolean isSamePlaneLargeCover(LevelAccessor world, BlockPos otherPos, Direction attach) {
        BlockState other = coverAt(world, otherPos);
        if (other == null || !other.is(this)) return false;
        if (other.getValue(SIZE) != CoverSize.LARGE) return false;
        return other.getValue(ATTACH) == attach;
    }

    private enum LocalDir { NORTH, EAST, SOUTH, WEST }

    /** Neighbour lookup used when calculating extension masks in existing builds. */
    private Direction mapLocalToWorld(Direction attach, LocalDir local) {
        return switch (attach) {
            case DOWN -> switch (local) {
                case NORTH -> Direction.NORTH;
                case EAST  -> Direction.EAST;
                case SOUTH -> Direction.SOUTH;
                case WEST  -> Direction.WEST;
            };
            case UP -> switch (local) {
                case NORTH -> Direction.SOUTH;
                case EAST  -> Direction.EAST;
                case SOUTH -> Direction.NORTH;
                case WEST  -> Direction.WEST;
            };
            case NORTH -> switch (local) {
                case NORTH -> Direction.UP;
                case EAST  -> Direction.EAST;
                case SOUTH -> Direction.DOWN;
                case WEST  -> Direction.WEST;
            };
            case SOUTH -> switch (local) {
                case NORTH -> Direction.DOWN;
                case EAST  -> Direction.EAST;
                case SOUTH -> Direction.UP;
                case WEST  -> Direction.WEST;
            };
            case WEST -> switch (local) {
                case NORTH -> Direction.UP;
                case EAST  -> Direction.SOUTH;
                case SOUTH -> Direction.DOWN;
                case WEST  -> Direction.NORTH;
            };
            case EAST -> switch (local) {
                case NORTH -> Direction.UP;
                case EAST  -> Direction.NORTH;
                case SOUTH -> Direction.DOWN;
                case WEST  -> Direction.SOUTH;
            };
        };
    }

    /** The east and west blockstate models both pitch the floor plate by 90 degrees. */
    private Direction modelEdgeDirection(Direction attach, LocalDir local) {
        Direction edge = mapLocalToWorld(attach, local);
        if (attach.getAxis() == Direction.Axis.X && edge.getAxis() == Direction.Axis.Y) {
            return edge.getOpposite();
        }
        return edge;
    }

    private LocalDir mapWorldToLocal(Direction attach, Direction worldDir) {
        for (LocalDir local : LocalDir.values()) {
            if (modelEdgeDirection(attach, local) == worldDir) {
                return local;
            }
        }
        throw new IllegalArgumentException("No local direction for attach=" + attach + ", worldDir=" + worldDir);
    }

    private static int bitFor(LocalDir local) {
        return switch (local) {
            case NORTH -> 1;
            case EAST -> 2;
            case SOUTH -> 4;
            case WEST -> 8;
        };
    }

    private static Direction rotateDirection(Direction direction, Rotation rotation) {
        return direction.getAxis().isHorizontal() ? rotation.rotate(direction) : direction;
    }

    private static Direction mirrorDirection(Direction direction, Mirror mirror) {
        return mirror.mirror(direction);
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
        // This is a “visual skin” block – do NOT block light (avoids lighting propagation weirdness).
        return 0;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(ATTACH)) {
            case UP -> SHAPE_UP;
            case DOWN -> SHAPE_DOWN;
            case NORTH -> SHAPE_NORTH;
            case SOUTH -> SHAPE_SOUTH;
            case WEST -> SHAPE_WEST;
            case EAST -> SHAPE_EAST;
        };
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        // So it truly “slips under” things and never blocks movement.
        return Shapes.empty();
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter world, BlockPos pos) {
        return false;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(ATTACH, SIZE, FINISH, LIGHT, WATERLOGGED, EXT);
    }

    public enum CoverSize implements StringRepresentable {
        SMALL("small"),
        LARGE("large");

        private final String id;
        CoverSize(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }
    }

    public enum CoverFinish implements StringRepresentable {
        MATTE("matte"),
        GLOSS("gloss");

        private final String id;
        CoverFinish(String id) { this.id = id; }
        @Override public String getSerializedName() { return id; }
    }

    public 
enum CoverExt implements StringRepresentable {
    M0("0", 0),
    M1("1", 1),
    M2("2", 2),
    M3("3", 3),
    M4("4", 4),
    M5("5", 5),
    M6("6", 6),
    M7("7", 7),
    M8("8", 8),
    M9("9", 9),
    M10("10", 10),
    M11("11", 11),
    M12("12", 12),
    M13("13", 13),
    M14("14", 14),
    M15("15", 15);

    private final String id;
    public final int mask;

    CoverExt(String id, int mask) {
        this.id = id;
        this.mask = mask;

    }

    @Override public String getSerializedName() {
        return id;
    }

    public static CoverExt fromMask(int mask) {
        return switch (mask & 15) {
            case 0 -> M0;
            case 1 -> M1;
            case 2 -> M2;
            case 3 -> M3;
            case 4 -> M4;
            case 5 -> M5;
            case 6 -> M6;
            case 7 -> M7;
            case 8 -> M8;
            case 9 -> M9;
            case 10 -> M10;
            case 11 -> M11;
            case 12 -> M12;
            case 13 -> M13;
            case 14 -> M14;
            default -> M15;
        };
    }
}
enum CoverLight implements StringRepresentable {
        OFF("off", 0),
        // Keep the string "low" so existing worlds don't break.
        DIM("low", 13),
        BRIGHT("bright", 15);

        private final String id;
        public final int level;

        CoverLight(String id, int level) {
            this.id = id;
            this.level = level;
        }

        @Override public String getSerializedName() { return id; }

}
}
