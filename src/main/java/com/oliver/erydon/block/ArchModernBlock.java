package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

public class ArchModernBlock extends ArchRomanesqueBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends ArchModernBlock> codec() {
        return simpleCodec(ArchModernBlock::new);
    }


    private static final VoxelShape SHAPE_EMPTY = Shapes.empty();
    private static final VoxelShape SHAPE_CORNER_SMALL = makeCornerSmallShape();
    private static final VoxelShape SHAPE_CORNER_MEDIUM = makeCornerMediumShape();
    private static final VoxelShape SHAPE_CORNER_LARGE_UPPER = makeCornerLargeUpperShape();
    private static final VoxelShape SHAPE_CORNER_LARGE_LOWER = makeCornerLargeLowerShape();
    private static final VoxelShape SHAPE_SIDE_SMALL = makeSideSmallShape();
    private static final VoxelShape SHAPE_SIDE_MEDIUM = makeSideMediumShape();
    private static final VoxelShape SHAPE_SIDE_LARGE = makeSideLargeShape();
    private static final VoxelShape SHAPE_SIDE_MEDIUM_UPPER = makeSideMediumUpperShape();
    private static final VoxelShape SHAPE_SIDE_LARGE_UPPER = makeSideLargeUpperShape();
    private static final VoxelShape SHAPE_TOP_LARGE = makeTopLargeShape();
    private static final VoxelShape[] MODERN_SHAPE_CACHE = new VoxelShape[Arrangement.values().length * 8];

    public ArchModernBlock(Properties settings) {
        super(settings);
    }

    @Override
    protected boolean supportsColumnStyle() {
        return false;
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (state.getValue(ARRANGEMENT).isWide()) {
            VoxelShape shape = WideArchShapes.shape(state);
            return shape.isEmpty() ? Shapes.block() : shape;
        }
        if (state.getValue(ARRANGEMENT).isVoid()) {
            return Shapes.block();
        }
        return ArchitecturalInteractionShapes.arch(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        if (state.getValue(ARRANGEMENT).isWide()) return WideArchShapes.shape(state);
        if (state.getValue(ARRANGEMENT).isVoid()) {
            return SHAPE_EMPTY;
        }
        return ArchitecturalInteractionShapes.arch(state);
    }

    @Override
    public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        Arrangement arrangement = state.getValue(ARRANGEMENT);
        if (arrangement.isWide()) {
            VoxelShape original = WideArchShapes.cullingShape(state);
            return original.isEmpty() ? Shapes.block() : original;
        }
        return arrangement.isVoid() ? Shapes.block() : nativeCullingShape(state);
    }

    VoxelShape nativeCullingShape(BlockState state) {
        return getModernWorldSpaceShape(state);
    }

    private static VoxelShape getModernWorldSpaceShape(BlockState state) {
        Direction facing = state.getValue(FACING);
        Arrangement arrangement = state.getValue(ARRANGEMENT);
        boolean reflected = state.getValue(REFLECTED);
        int index = shapeCacheIndex(arrangement, facing, reflected);
        if (ArchShapeTransformSharing.ENABLED) {
            return SharedTransforms.GEOMETRY.shape(arrangement, facing, facingTurns(facing), reflected, index);
        }
        VoxelShape cached = MODERN_SHAPE_CACHE[index];
        if (cached != null) {
            return cached;
        }

        VoxelShape rotated = rotateShapeY(northShape(arrangement), facingTurns(facing));
        if (reflected) {
            rotated = reflectWorldShape(rotated, facing, arrangement.hasTopLarge());
        }
        rotated = rotated.optimize();
        MODERN_SHAPE_CACHE[index] = rotated;
        return rotated;
    }

    private static VoxelShape northShape(Arrangement arrangement) {
        VoxelShape shape = SHAPE_EMPTY;
        shape = Shapes.or(shape, modernCornerShape(arrangement.corner(), arrangement.cornerFlip()));
        shape = Shapes.or(shape, modernSideShape(arrangement.sideL(), false));
        shape = Shapes.or(shape, modernSideShape(arrangement.sideR(), true));
        shape = Shapes.or(shape, modernUpperShape(arrangement.upperL(), false));
        shape = Shapes.or(shape, modernUpperShape(arrangement.upperR(), true));
        if (arrangement.hasTopLarge()) {
            shape = Shapes.or(shape, SHAPE_TOP_LARGE);
        }
        return shape;
    }

    private static final class SharedTransforms {
        static final ArchShapeTransformSharing.Legacy GEOMETRY = new ArchShapeTransformSharing.Legacy(
                "modern", MODERN_SHAPE_CACHE, ArchModernBlock::northShape, ArchModernBlock::rotateShape90Y);
    }

    private static VoxelShape modernCornerShape(Corner corner, boolean flip) {
        VoxelShape shape = switch (corner) {
            case NONE -> SHAPE_EMPTY;
            case SMALL -> SHAPE_CORNER_SMALL;
            case MEDIUM -> SHAPE_CORNER_MEDIUM;
            case LARGE_UPPER -> SHAPE_CORNER_LARGE_UPPER;
            case LARGE_LOWER -> SHAPE_CORNER_LARGE_LOWER;
        };
        return rotateShapeY(shape, flip ? 0 : 2);
    }

    private static VoxelShape modernSideShape(Side side, boolean right) {
        VoxelShape shape = switch (side) {
            case NONE -> SHAPE_EMPTY;
            case SMALL -> SHAPE_SIDE_SMALL;
            case MEDIUM -> SHAPE_SIDE_MEDIUM;
            case LARGE -> SHAPE_SIDE_LARGE;
        };
        return rotateShapeY(shape, right ? 0 : 2);
    }

    private static VoxelShape modernUpperShape(Upper upper, boolean right) {
        VoxelShape shape = switch (upper) {
            case NONE -> SHAPE_EMPTY;
            case MEDIUM -> SHAPE_SIDE_MEDIUM_UPPER;
            case LARGE -> SHAPE_SIDE_LARGE_UPPER;
        };
        return rotateShapeY(shape, right ? 0 : 2);
    }

    private static int shapeCacheIndex(Arrangement arrangement, Direction facing, boolean reflected) {
        return arrangement.ordinal() * 8 + facingTurns(facing) * 2 + (reflected ? 1 : 0);
    }

    private static int facingTurns(Direction facing) {
        return switch (facing) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    private static VoxelShape rotateShapeY(VoxelShape shape, int turns) {
        if (shape.isEmpty()) {
            return shape;
        }
        VoxelShape rotated = shape;
        for (int i = 0; i < Math.floorMod(turns, 4); i++) {
            rotated = rotateShape90Y(rotated);
        }
        return rotated;
    }

    private static VoxelShape rotateShape90Y(VoxelShape shape) {
        final VoxelShape[] result = { Shapes.empty() };
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            result[0] = Shapes.or(result[0], Shapes.box(1.0 - maxZ, minY, minX, 1.0 - minZ, maxY, maxX));
        });
        return result[0].optimize();
    }

    private static VoxelShape makeCornerSmallShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.00169286, 0.54481846, 0.0, 0.14475544, 0.73382622, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.08491329, 0.7014392, 0.0, 0.26462846, 0.88115436, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.23224183, 0.8213123, 0.0, 0.42125016, 0.96437511, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.08, 0.70143438, 0.0000625, 0.14494437, 0.88644437, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.08, 0.88644437, 0.0000625, 0.92, 1.00077437, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.14494437, 0.8215, 0.0000625, 0.26527438, 0.88644437, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.85524456, 0.54481846, 0.0, 0.99830714, 0.73382622, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.73537154, 0.7014392, 0.0, 0.91508671, 0.88115436, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.57874984, 0.8213123, 0.0, 0.76775817, 0.96437511, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.85505562, 0.70143438, 0.0000625, 0.92, 0.88644437, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.73472563, 0.8215, 0.0000625, 0.85505562, 0.88644437, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.42125, 0.8861875, 0.0, 0.57875, 0.9649375, 1.0));
        return shape.optimize();
    }
    private static VoxelShape makeCornerMediumShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.71011062, 0.40165312, 0.0000625, 0.84, 0.77167312, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.46945063, 0.64178375, 0.0000625, 0.71011062, 0.77167312, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.0, 0.77167312, 0.0000625, 0.84, 1.00033313, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.71048907, 0.08842027, 0.0, 0.99661445, 0.46643636, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.47074306, 0.40166369, 0.0, 0.83017384, 0.76109447, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.15750006, 0.64140897, 0.0, 0.53551615, 0.92753435, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.0, 0.77115875, 0.0, 0.158, 0.92865875, 1.0));
        return shape.optimize();
    }
    private static VoxelShape makeCornerLargeUpperShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.20697453, 0.10188703, 0.0, 0.74612047, 0.64103297, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.0, 0.65701, 0.0000625, 0.761, 1.0, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.56627625, 0.10175, 0.0000625, 0.76111, 0.65778, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.20528625, 0.46217625, 0.0000625, 0.56627625, 0.65701, 0.9999375));
        return shape.optimize();
    }
    private static VoxelShape makeCornerLargeLowerShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.56659319, 0.63202298, 0.0, 0.99578115, 1.19904682, 1.0));
        return shape.optimize();
    }
    private static VoxelShape makeSideSmallShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.92037, 0.0, 0.0000625, 1.0, 1.0, 0.9999375));
        return shape.optimize();
    }
    private static VoxelShape makeSideMediumShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.84074, 0.0, 0.0000625, 1.0, 1.0, 0.9999375));
        return shape.optimize();
    }
    private static VoxelShape makeSideLargeShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.76111, 0.0, 0.0000625, 1.0, 1.0, 0.9999375));
        return shape.optimize();
    }
    private static VoxelShape makeSideMediumUpperShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.84074, 0.40625, 0.0000625, 1.0, 1.0, 0.9999375));
        return shape.optimize();
    }
    private static VoxelShape makeSideLargeUpperShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.76111, 0.78125, 0.0000625, 1.0, 1.0, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.745485, 0.71875, 0.0, 1.0, 0.78125, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.74548491, 0.67091432, 0.000625, 0.88488756, 0.77649222, 0.999375));
        shape = Shapes.or(shape, Shapes.box(0.83209906, 0.59448508, 0.00125, 0.99614783, 0.75853386, 0.99875));
        shape = Shapes.or(shape, Shapes.box(0.88643092, 0.52996831, 0.000625, 0.99801403, 0.67185841, 0.999375));
        shape = Shapes.or(shape, Shapes.box(0.93426625, 0.52996875, 0.0, 0.99926625, 0.71896875, 1.0));
        return shape.optimize();
    }
    private static VoxelShape makeTopLargeShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.or(shape, Shapes.box(0.0, 0.65701, 0.0000625, 1.0, 1.0, 0.9999375));
        shape = Shapes.or(shape, Shapes.box(0.263, 0.65613, 0.0, 0.7365, 0.89238, 1.0));
        shape = Shapes.or(shape, Shapes.box(0.73711038, 0.46150549, 0.0, 1.30413422, 0.89069345, 1.0));
        shape = Shapes.or(shape, Shapes.box(-0.30413383, 0.4615059, 0.0, 0.26289001, 0.89069385, 1.0));
        return shape.optimize();
    }
}
