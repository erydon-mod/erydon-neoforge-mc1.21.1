package com.oliver.erydon.block;

import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.util.StringRepresentable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * A complete large spiral-stair section owned by one pivot block.
 *
 * <p>The legacy A/B/C/D and cap properties remain in the state schema so published worlds
 * continue to load. New placements always use B, the original vertical pivot, while the
 * single world model extends across the former four-block footprint.</p>
 */
public class StairsSpiralLargeBlock extends HorizontalDirectionalBlock implements ClusterRebuildableBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends StairsSpiralLargeBlock> codec() {
        return simpleCodec(StairsSpiralLargeBlock::new);
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

    public enum Part implements StringRepresentable {
        A, B, C, D;

        @Override
        public String getSerializedName() {
            return name().toLowerCase();
        }
    }

    /** Retained only for blockstate compatibility with published worlds. */
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);
    /** Marks the highest section so its off-step landing can be added by multipart. */
    public static final BooleanProperty CAP = BooleanProperty.create("cap");

    private static final ThreadLocal<Boolean> REMOVING_LEGACY_LAYER =
            ThreadLocal.withInitial(() -> false);

    private static final VoxelShape COLLISION_A_NORTH = shape(
            0.201404375, 0, 0, 0.798595, 0.25, 1,
            0.0061875000000000124, 0.25, 0.5406249999999999, 0.3359375, 0.5, 0.6656249999999999,
            0.002437500000000037, 0.25, 0.4156249999999999, 0.3921875, 0.5, 0.5406249999999999,
            0.0004375000000000351, 0.25, 0.2906249999999999, 0.4421875, 0.5, 0.4156249999999999,
            0.004687500000000011, 0.25, 0.1656249999999999, 0.4921875, 0.5, 0.2906249999999999,
            0.005312499999999998, 0.25, 0.6656249999999999, 0.2890625, 0.5, 0.7906249999999999,
            0.0078125, 0.25, 0.7906249999999999, 0.2265625, 0.5, 0.9156249999999999,
            0, 0.25, 0.04062499999999991, 0.546875, 0.5, 0.1656249999999999,
            0, 0.25, 0.002375000000000016, 0.59375, 0.5, 0.04062499999999991,
            0, 0.5, 0.0036249999999999893, 0.375, 0.75, 0.04062499999999991,
            0, 0.5, 0.1656249999999999, 0.12262499999999998, 0.75, 0.2906249999999999,
            0, 0.5, 0.04062499999999991, 0.25, 0.75, 0.1656249999999999
    );
    private static final VoxelShape SHAFT = makeShaftShape();
    private static final VoxelShape COLLISION_B_NORTH = Shapes.or(SHAFT, shape(
            0.201404375, 0, 0.4375, 0.798595, 0.25, 1,
            0.10625, 0.25, 0.665625, 0.7, 0.5, 0.790625,
            0.05625, 0.25, 0.790625, 0.65, 0.5, 0.915625,
            0, 0.25, 0.915625, 0.59375, 0.5, 0.999875,
            0.15625, 0.25, 0.540625, 0.5625, 0.5, 0.665625,
            0.1640625, 0.5, 0.415625, 0.4921875, 0.75, 0.540625,
            0, 0.5, 0.540625, 0.62, 0.75, 0.665625,
            0, 0.5, 0.665625, 0.620125, 0.75, 0.790625,
            0, 0.5, 0.790625, 0.493125, 0.75, 0.915625,
            0, 0.5, 0.915625, 0.369125, 0.75, 1.0006249999999999,
            0.3359375, 0.75, 0.25, 0.4609375, 1, 0.84375,
            0.2109375, 0.75, 0.29375, 0.3359375, 1, 0.8875,
            0.0859375, 0.75, 0.346875, 0.2109375, 1, 0.940625,
            0, 0.75, 0.4, 0.086, 1, 1
    ));
    private static final VoxelShape COLLISION_C_NORTH = shape(
            0.6751249859333038, 0.25, 0.6656249999999999, 0.9999999859333039, 0.5, 0.7906249999999999,
            0.7421249897480011, 0.25, 0.5406249999999999, 0.9999999897480011, 0.5, 0.6656249999999999,
            0.796875, 0.25, 0.4156249999999999, 1, 0.5, 0.5406249999999999,
            0.5546875, 0.5, 0.5406249999999999, 0.7421875, 0.75, 0.6656249999999999,
            0.4234375, 0.5, 0.4156249999999999, 0.8765625, 0.75, 0.5406249999999999,
            0.296875, 0.5, 0.2906249999999999, 1, 0.75, 0.4156249999999999,
            0.18037499189376827, 0.5, 0.1656249999999999, 0.9999999918937683, 0.75, 0.2906249999999999,
            0.546875, 0.5, 0.04062499999999991, 1, 0.75, 0.1656249999999999,
            0.3359375, 0.75, 0, 0.4609375, 1, 0.2517499999999998,
            0.7109375, 0.75, 0, 0.8359375, 1, 0.09175,
            0.5859375, 0.75, 0, 0.7109375, 1, 0.141625,
            0.4609375, 0.75, 0, 0.5859375, 1, 0.19425000000000003,
            0.8359375, 0.75, 0, 0.9609375, 1, 0.04174999999999984,
            0.2109375, 0.75, 0, 0.3359375, 1, 0.30325,
            0.0859375, 0.75, 0, 0.2109375, 1, 0.35499999999999987
    );
    private static final VoxelShape COLLISION_D_NORTH = shape(
            0.9609375, 0.75, 0.4022499680519106, 1, 1, 0.9999999680519106,
            0.8359375, 0.75, 0.4492499589920046, 0.9609375, 1, 0.9999999589920044,
            0.7109375, 0.75, 0.49999997615814223, 0.8359375, 1, 0.9999999761581422,
            0.5859375, 0.75, 0.5482499957084657, 0.7109375, 1, 0.9999999957084656,
            0.4609375, 0.75, 0.6013749599456787, 0.5859375, 1, 0.9999999599456788,
            0.3359375, 0.75, 0.6582499504089357, 0.4609375, 1, 0.9999999504089356,
            0.2109375, 0.75, 0.7097500324249267, 0.3359375, 1, 1.0000000324249267,
            0.0859375, 0.75, 0.7625, 0.2109375, 1, 1
    );
    /** Horizontal coverage for all four offstep elements, with a 0.5-unit plate at their top. */
    private static final VoxelShape OFFSTEP_SECTION_NORTH = shape(
            0.6237, 0.96875, 0.0004, 0.9995, 1.0, 0.5593,
            0.5488, 0.96875, -1.0, 0.9996, 1.0, 0.0723,
            -0.9998, 0.96875, -1.0, 0.5488, 1.0, 0.8015,
            0.5488, 0.96875, 0.0722, 0.8121, 1.0, 0.3008
    );

    private static final VoxelShape BASE_SECTION_NORTH = makeBaseSectionShape();
    private static final VoxelShape BASE_SECTION_EAST = rotateShape(Direction.NORTH, Direction.EAST, BASE_SECTION_NORTH);
    private static final VoxelShape BASE_SECTION_SOUTH = rotateShape(Direction.NORTH, Direction.SOUTH, BASE_SECTION_NORTH);
    private static final VoxelShape BASE_SECTION_WEST = rotateShape(Direction.NORTH, Direction.WEST, BASE_SECTION_NORTH);
    private static final VoxelShape OFFSTEP_SECTION_EAST = rotateShape(Direction.NORTH, Direction.EAST, OFFSTEP_SECTION_NORTH);
    private static final VoxelShape OFFSTEP_SECTION_SOUTH = rotateShape(Direction.NORTH, Direction.SOUTH, OFFSTEP_SECTION_NORTH);
    private static final VoxelShape OFFSTEP_SECTION_WEST = rotateShape(Direction.NORTH, Direction.WEST, OFFSTEP_SECTION_NORTH);
    private static final VoxelShape CAPPED_SECTION_NORTH = Shapes.or(BASE_SECTION_NORTH, OFFSTEP_SECTION_NORTH);
    private static final VoxelShape CAPPED_SECTION_EAST = Shapes.or(BASE_SECTION_EAST, OFFSTEP_SECTION_EAST);
    private static final VoxelShape CAPPED_SECTION_SOUTH = Shapes.or(BASE_SECTION_SOUTH, OFFSTEP_SECTION_SOUTH);
    private static final VoxelShape CAPPED_SECTION_WEST = Shapes.or(BASE_SECTION_WEST, OFFSTEP_SECTION_WEST);

    private static final VoxelShape COLLISION_A_EAST = rotateShape(Direction.NORTH, Direction.EAST, COLLISION_A_NORTH);
    private static final VoxelShape COLLISION_A_SOUTH = rotateShape(Direction.NORTH, Direction.SOUTH, COLLISION_A_NORTH);
    private static final VoxelShape COLLISION_A_WEST = rotateShape(Direction.NORTH, Direction.WEST, COLLISION_A_NORTH);
    private static final VoxelShape COLLISION_C_EAST = rotateShape(Direction.NORTH, Direction.EAST, COLLISION_C_NORTH);
    private static final VoxelShape COLLISION_C_SOUTH = rotateShape(Direction.NORTH, Direction.SOUTH, COLLISION_C_NORTH);
    private static final VoxelShape COLLISION_C_WEST = rotateShape(Direction.NORTH, Direction.WEST, COLLISION_C_NORTH);
    private static final VoxelShape COLLISION_D_EAST = rotateShape(Direction.NORTH, Direction.EAST, COLLISION_D_NORTH);
    private static final VoxelShape COLLISION_D_SOUTH = rotateShape(Direction.NORTH, Direction.SOUTH, COLLISION_D_NORTH);
    private static final VoxelShape COLLISION_D_WEST = rotateShape(Direction.NORTH, Direction.WEST, COLLISION_D_NORTH);

    public StairsSpiralLargeBlock(BlockBehaviour.Properties settings) {
        super(settings);
        registerDefaultState(stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(PART, Part.B)
                .setValue(CAP, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, CAP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockPos pos = context.getClickedPos();
        BlockState below = context.getLevel().getBlockState(pos.below());
        BlockState above = context.getLevel().getBlockState(pos.above());

        Direction facing;
        if (isModernAnchor(below)) {
            facing = stackedFacing(below.getValue(FACING), true);
        } else if (isModernAnchor(above)) {
            facing = stackedFacing(above.getValue(FACING), false);
        } else {
            facing = context.getHorizontalDirection();
        }
        return defaultBlockState()
                .setValue(FACING, facing)
                .setValue(PART, Part.B)
                .setValue(CAP, !isSpiralAnchor(above));
    }

    static Direction stackedFacing(Direction adjacentFacing, boolean placingAbove) {
        return placingAbove ? adjacentFacing.getClockWise() : adjacentFacing.getCounterClockWise();
    }

    private boolean isModernAnchor(BlockState state) {
        return state.is(this) && state.getValue(PART) == Part.B;
    }

    private static boolean isSpiralAnchor(BlockState state) {
        return state.getBlock() instanceof StairsSpiralLargeBlock
                && state.hasProperty(PART)
                && state.getValue(PART) == Part.B;
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = ClusterRecalcSafety.getBlockState(world, seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        BlockPos anchor = legacyAnchorPos(seed, seedState);
        BlockState anchorState = ClusterRecalcSafety.getBlockState(world, anchor);
        if (!isModernAnchor(anchorState)) {
            return ClusterRecalcResult.none();
        }

        BlockPos lowest = anchor;
        int layers = 1;
        while (isModernAnchor(ClusterRecalcSafety.getBlockState(world, lowest.below()))) {
            if (ClusterRecalcSafety.isActive() && layers >= ClusterRecalcSafety.MAX_SPIRAL_LAYERS) {
                ClusterRecalcSafety.markTooLarge();
                break;
            }
            lowest = lowest.below();
            layers++;
        }

        List<BlockPos> anchors = new ArrayList<>();
        BlockPos cursor = lowest;
        while (isModernAnchor(ClusterRecalcSafety.getBlockState(world, cursor))) {
            if (ClusterRecalcSafety.isActive() && anchors.size() >= ClusterRecalcSafety.MAX_SPIRAL_LAYERS) {
                ClusterRecalcSafety.markTooLarge();
                break;
            }
            anchors.add(cursor.immutable());
            cursor = cursor.above();
        }

        List<LegacyHelper> legacyHelpers = new ArrayList<>();
        Set<BlockPos> candidates = new LinkedHashSet<>(anchors);
        for (BlockPos pos : anchors) {
            BlockState current = ClusterRecalcSafety.getBlockState(world, pos);
            Direction layerFacing = current.getValue(FACING);
            for (Map.Entry<Part, BlockPos> entry : legacyHelperPositions(pos, layerFacing).entrySet()) {
                BlockState helperState = ClusterRecalcSafety.getBlockState(world, entry.getValue());
                if (helperState.is(this)
                        && helperState.getValue(PART) == entry.getKey()
                        && helperState.getValue(FACING) == layerFacing) {
                    legacyHelpers.add(new LegacyHelper(entry.getKey(), entry.getValue(), layerFacing));
                    candidates.add(entry.getValue());
                }
            }
        }

        Set<BlockPos> touched = new LinkedHashSet<>();
        for (BlockPos pos : candidates) {
            if (!ClusterRecalcSafety.claim(pos)) {
                break;
            }
            touched.add(pos);
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(touched);
        if (unsafe != null) {
            return unsafe;
        }

        boolean alreadyRemovingLegacyLayer = REMOVING_LEGACY_LAYER.get();
        REMOVING_LEGACY_LAYER.set(true);
        try {
            for (LegacyHelper helper : legacyHelpers) {
                BlockState current = ClusterRecalcSafety.getBlockState(world, helper.pos());
                if (current.is(this)
                        && current.getValue(PART) == helper.part()
                        && current.getValue(FACING) == helper.facing()) {
                    world.setBlock(helper.pos(), Blocks.AIR.defaultBlockState(),
                            ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
                }
            }
        } finally {
            REMOVING_LEGACY_LAYER.set(alreadyRemovingLegacyLayer);
        }

        Direction facing = ClusterRecalcSafety.getBlockState(world, lowest).getValue(FACING);
        for (BlockPos pos : anchors) {
            BlockState current = ClusterRecalcSafety.getBlockState(world, pos);
            BlockState target = current.setValue(FACING, facing)
                    .setValue(PART, Part.B)
                    .setValue(CAP, !isSpiralAnchor(ClusterRecalcSafety.getBlockState(world, pos.above())));
            if (current != target) {
                world.setBlock(pos, target, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
            facing = stackedFacing(facing, true);
        }
        return new ClusterRecalcResult(touched, true);
    }

    @Override
    public void neighborChanged(BlockState state, Level world, BlockPos pos,
                               Block sourceBlock, BlockPos sourcePos, boolean notify) {
        super.neighborChanged(state, world, pos, sourceBlock, sourcePos, notify);
        if (world.isClientSide || state.getValue(PART) != Part.B || !sourcePos.equals(pos.above())) {
            return;
        }

        boolean cap = !isSpiralAnchor(world.getBlockState(pos.above()));
        if (state.getValue(CAP) != cap) {
            world.setBlock(pos, state.setValue(CAP, cap), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return collisionShape(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return selectionShape(state);
    }

    @Override
    public VoxelShape getInteractionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return selectionShape(state);
    }

    private static VoxelShape selectionShape(BlockState state) {
        // The legacy satellite parts retain their local shapes. A current pivot owns the whole rendered section.
        if (state.getValue(PART) != Part.B) return collisionShape(state);
        return Selection.SHAPES[state.getValue(CAP) ? 1 : 0][(state.getValue(FACING).get2DDataValue() + 3) & 3];
    }

    private static final class Selection {
        private static final VoxelShape[][] SHAPES = create();

        private static VoxelShape[][] create() {
            var components = HorizontalModelShape.readFamily("stairs/spiral/stairs_spiral_large",
                    "stairs/spiral/stairs_spiral_large_offstep");
            var tread = components[0];
            var landing = components[1];
            VoxelShape[][] shapes = new VoxelShape[2][4];
            for (int quarter = 0; quarter < 4; quarter++) {
                shapes[0][quarter] = tread[quarter].bake();
                tread[quarter].add(landing[quarter]);
                shapes[1][quarter] = tread[quarter].bake();
            }
            return shapes;
        }
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return collisionShape(state);
    }

    private static VoxelShape collisionShape(BlockState state) {
        Direction facing = state.getValue(FACING).getClockWise();
        if (state.getValue(PART) == Part.B) {
            VoxelShape section = orientedShape(facing, BASE_SECTION_NORTH, BASE_SECTION_EAST,
                    BASE_SECTION_SOUTH, BASE_SECTION_WEST);
            if (!state.getValue(CAP)) {
                return section;
            }
            return orientedShape(facing, CAPPED_SECTION_NORTH, CAPPED_SECTION_EAST,
                    CAPPED_SECTION_SOUTH, CAPPED_SECTION_WEST);
        }
        return switch (state.getValue(PART)) {
            case A -> orientedShape(facing, COLLISION_A_NORTH, COLLISION_A_EAST,
                    COLLISION_A_SOUTH, COLLISION_A_WEST);
            case C -> orientedShape(facing, COLLISION_C_NORTH, COLLISION_C_EAST,
                    COLLISION_C_SOUTH, COLLISION_C_WEST);
            case D -> orientedShape(facing, COLLISION_D_NORTH, COLLISION_D_EAST,
                    COLLISION_D_SOUTH, COLLISION_D_WEST);
            default -> BASE_SECTION_NORTH;
        };
    }

    private static VoxelShape orientedShape(Direction facing,
                                             VoxelShape north,
                                             VoxelShape east,
                                             VoxelShape south,
                                             VoxelShape west) {
        return switch (facing) {
            case EAST -> east;
            case SOUTH -> south;
            case WEST -> west;
            default -> north;
        };
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && state.getBlock() != newState.getBlock()
                && !REMOVING_LEGACY_LAYER.get() && isLegacyLayer(world, pos, state)) {
            removeLegacyLayer(world, pos, state);
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    public BlockState playerWillDestroy(Level world, BlockPos pos, BlockState state, Player player) {
        if (!world.isClientSide && isLegacyLayer(world, pos, state)) {
            BlockPos anchor = legacyAnchorPos(pos, state);
            BlockState anchorState = world.getBlockState(anchor);
            removeLegacyLayer(world, pos, state);
            if (!player.isCreative() && anchorState.is(this)) {
                Block.dropResources(anchorState, world, anchor, null, player, player.getMainHandItem());
            }
            return state;
        }
        return super.playerWillDestroy(world, pos, state, player);
    }

    private boolean isLegacyLayer(Level world, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        BlockPos originA = legacyOriginA(pos, facing, state.getValue(PART));
        BlockPos anchor = legacyPartPos(originA, facing, Part.B);
        BlockState anchorState = world.getBlockState(anchor);
        boolean anchorPresent = (anchor.equals(pos) && state.getValue(PART) == Part.B)
                || (anchorState.is(this) && anchorState.getValue(PART) == Part.B
                && anchorState.getValue(FACING) == facing);
        if (!anchorPresent) {
            return false;
        }

        for (Part part : List.of(Part.A, Part.C, Part.D)) {
            BlockState helper = world.getBlockState(legacyPartPos(originA, facing, part));
            if (helper.is(this) && helper.getValue(PART) == part && helper.getValue(FACING) == facing) {
                return true;
            }
        }
        return false;
    }

    private void removeLegacyLayer(Level world, BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        BlockPos originA = legacyOriginA(pos, facing, state.getValue(PART));
        REMOVING_LEGACY_LAYER.set(true);
        try {
            for (Part part : Part.values()) {
                BlockPos partPos = legacyPartPos(originA, facing, part);
                BlockState existing = world.getBlockState(partPos);
                if (existing.is(this) && existing.getValue(PART) == part
                        && existing.getValue(FACING) == facing) {
                    world.setBlock(partPos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        } finally {
            REMOVING_LEGACY_LAYER.set(false);
        }
    }

    private static BlockPos legacyAnchorPos(BlockPos pos, BlockState state) {
        Direction facing = state.getValue(FACING);
        BlockPos originA = legacyOriginA(pos, facing, state.getValue(PART));
        return legacyPartPos(originA, facing, Part.B);
    }

    private static BlockPos legacyOriginA(BlockPos pos, Direction facing, Part part) {
        Vec2i offset = legacyOffset(part);
        Vec2i rotated = rotateOffset(offset.x, offset.z, facing);
        return pos.offset(-rotated.x, 0, -rotated.z);
    }

    private static BlockPos legacyPartPos(BlockPos originA, Direction facing, Part part) {
        Vec2i offset = legacyOffset(part);
        Vec2i rotated = rotateOffset(offset.x, offset.z, facing);
        return originA.offset(rotated.x, 0, rotated.z);
    }

    static Map<Part, BlockPos> legacyHelperPositions(BlockPos anchor, Direction facing) {
        BlockPos originA = legacyOriginA(anchor, facing, Part.B);
        return Map.of(
                Part.A, legacyPartPos(originA, facing, Part.A),
                Part.C, legacyPartPos(originA, facing, Part.C),
                Part.D, legacyPartPos(originA, facing, Part.D)
        );
    }

    private static Vec2i legacyOffset(Part part) {
        return switch (part) {
            case A -> new Vec2i(0, 0);
            case B -> new Vec2i(1, 0);
            case C -> new Vec2i(0, -1);
            case D -> new Vec2i(1, -1);
        };
    }

    private static Vec2i rotateOffset(int x, int z, Direction facing) {
        return switch (facing) {
            case NORTH -> new Vec2i(x, z);
            case EAST -> new Vec2i(-z, x);
            case SOUTH -> new Vec2i(-x, -z);
            case WEST -> new Vec2i(z, -x);
            default -> new Vec2i(x, z);
        };
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    private static VoxelShape makeBaseSectionShape() {
        VoxelShape shape = COLLISION_B_NORTH;
        shape = Shapes.or(shape, COLLISION_A_NORTH.move(0.0D, 0.0D, 1.0D));
        shape = Shapes.or(shape, COLLISION_C_NORTH.move(-1.0D, 0.0D, 1.0D));
        shape = Shapes.or(shape, COLLISION_D_NORTH.move(-1.0D, 0.0D, 0.0D));
        return shape;
    }

    /**
     * Conservative 1/64-block profile of the eight rotated shaft bars in stairs_spiral_large.json.
     * The old half-block square reached into the clear diagonal walking lane. These nested
     * rectangles retain the rounded shaft, including its wider cardinal edges, without those
     * invisible square corners. Built once and shared by every material and facing.
     */
    private static VoxelShape makeShaftShape() {
        int[] halfWidths = {20, 20, 20, 20, 19, 19, 19, 18, 18, 17, 17, 16, 15, 14, 13, 12, 11, 9, 7, 4};
        VoxelShape shaft = Shapes.empty();
        for (int row = 0; row < halfWidths.length; row++) {
            if (row + 1 < halfWidths.length && halfWidths[row] == halfWidths[row + 1]) continue;
            double halfWidth = halfWidths[row] / 64.0D;
            double halfDepth = (row + 1) / 64.0D;
            shaft = Shapes.or(shaft, Shapes.box(
                    .5D - halfWidth, 0, .5D - halfDepth, .5D + halfWidth, 1, .5D + halfDepth));
        }
        return shaft;
    }

    private static VoxelShape shape(double... boxes) {
        if (boxes.length % 6 != 0) {
            throw new IllegalArgumentException("Collision coordinates must be groups of six.");
        }
        VoxelShape shape = Shapes.empty();
        for (int index = 0; index < boxes.length; index += 6) {
            shape = Shapes.or(shape, Shapes.box(
                    boxes[index], boxes[index + 1], boxes[index + 2],
                    boxes[index + 3], boxes[index + 4], boxes[index + 5]
            ));
        }
        return shape;
    }

    private static VoxelShape rotateShape(Direction from, Direction to, VoxelShape shape) {
        if (from == to) {
            return shape;
        }
        VoxelShape[] buffer = new VoxelShape[]{shape, Shapes.empty()};
        int rotations = (to.get2DDataValue() - from.get2DDataValue() + 4) % 4;
        for (int index = 0; index < rotations; index++) {
            VoxelShape current = buffer[0];
            buffer[1] = Shapes.empty();
            current.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
                double newMinX = 1 - maxZ;
                double newMinZ = minX;
                double newMaxX = 1 - minZ;
                double newMaxZ = maxX;
                buffer[1] = Shapes.or(buffer[1],
                        Shapes.box(newMinX, minY, newMinZ, newMaxX, maxY, newMaxZ));
            });
            buffer[0] = buffer[1];
        }
        return buffer[0];
    }

    private record Vec2i(int x, int z) {
    }

    private record LegacyHelper(Part part, BlockPos pos, Direction facing) {
    }
}
