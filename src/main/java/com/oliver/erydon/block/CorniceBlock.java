package com.oliver.erydon.block;

import com.oliver.erydon.migration.ErydonIdMigration;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

import java.util.ArrayDeque;
import java.util.EnumSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class CorniceBlock extends HorizontalDirectionalBlock implements ClusterRebuildableBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends CorniceBlock> codec() {
        return simpleCodec(CorniceBlock::new);
    }


    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<CorniceShape> SHAPE =
            EnumProperty.create("shape", CorniceShape.class);

    private enum CorniceProfile {
        MODERN,
        GEORGIAN,
        GUILLOCHE,
        GOTHIC,
        ROMANESQUE
    }

    // Shared profile for the straight run and the angled and mitred shape builders.
    private static final double[][] ROMANESQUE_STRAIGHT_BOXES = {
            {0, 8, 0, 16, 8.3, 1.5}, {0, 8.3, 0, 16, 9, 2.1},
            {0, 9, 0, 16, 13.5, 2.15}, {0, 13.5, 0, 16, 13.95, 2.3},
            {0, 13.95, 0, 16, 14.35, 3.1}, {0, 14.35, 0, 16, 15.15, 3.48},
            {0, 15.15, 0, 16, 16, 4.25}
    };
    private static final double[][] MODERN_STRAIGHT_BOXES = new double[][] {
            {0.0D, 8.0D, 0.0D, 16.0D, 10.0D, 2.0D},
            {0.0D, 10.0D, 0.0D, 16.0D, 12.0D, 4.0D},
            {0.0D, 12.0D, 0.0D, 16.0D, 14.0D, 6.0D},
            {0.0D, 14.0D, 0.0D, 16.0D, 16.0D, 8.0D}
    };

    private static final double[][] MODERN_OUTER_BOXES = new double[][] {
            {0.0D, 8.0D, 0.0D, 2.0D, 10.0D, 2.0D},
            {0.0D, 10.0D, 0.0D, 4.0D, 12.0D, 4.0D},
            {0.0D, 12.0D, 0.0D, 6.0D, 14.0D, 6.0D},
            {0.0D, 14.0D, 0.0D, 8.0D, 16.0D, 8.0D}
    };

    private static final double[][] GEORGIAN_STRAIGHT_BOXES = new double[][] {
            {0.0D, 10.0D, 1.0D, 16.0D, 15.0D, 2.0D},
            {0.0D, 11.0D, 2.0D, 16.0D, 15.0D, 3.0D},
            {0.0D, 8.0D, 0.0D, 16.0D, 15.0D, 1.0D},
            {0.5D, 10.0D, 2.0D, 1.5D, 11.0D, 3.0D},
            {2.5D, 10.0D, 2.0D, 3.5D, 11.0D, 3.0D},
            {4.5D, 10.0D, 2.0D, 5.5D, 11.0D, 3.0D},
            {6.5D, 10.0D, 2.0D, 7.5D, 11.0D, 3.0D},
            {12.5D, 10.0D, 2.0D, 13.5D, 11.0D, 3.0D},
            {10.5D, 10.0D, 2.0D, 11.5D, 11.0D, 3.0D},
            {8.5D, 10.0D, 2.0D, 9.5D, 11.0D, 3.0D},
            {14.5D, 10.0D, 2.0D, 15.5D, 11.0D, 3.0D},
            {0.0D, 8.0D, 1.0D, 16.0D, 10.0D, 2.0D},
            {0.0D, 6.0D, 0.0D, 16.0D, 8.0D, 1.0D},
            {0.0D, 15.0D, 0.0D, 16.0D, 16.0D, 5.0D}
    };

    private static final double[][] GEORGIAN_OUTER_BOXES = new double[][] {
            {13.0D, 10.004D, 0.5D, 14.0D, 11.004D, 1.5D},
            {13.0D, 11.0D, 0.0D, 16.0D, 15.0D, 3.0D},
            {11.0D, 15.0D, 0.0D, 16.0D, 16.0D, 5.0D},
            {14.0D, 8.0D, 0.0D, 16.0D, 11.0D, 2.0D},
            {14.5D, 10.0D, 2.0D, 15.5D, 11.0D, 3.0D},
            {15.0D, 6.0D, 0.0D, 16.0D, 8.0D, 1.0D}
    };

    private static final double[][] GUILLOCHE_STRAIGHT_BOXES = new double[][] {
            {0.0D, 9.5D, 1.0D, 16.0D, 14.5D, 3.0D},
            {0.0D, 5.5D, 0.0D, 16.0D, 15.5D, 1.0D},
            {0.0D, 14.5D, 1.0D, 16.0D, 15.5D, 4.0D},
            {0.0D, 7.5D, 1.0D, 16.0D, 9.5D, 3.0D},
            {0.01D, 8.5D, 2.0D, 15.99D, 9.5D, 4.0D},
            {0.0D, 15.5D, 0.0D, 16.0D, 16.0D, 5.5D},
            {1.0D, 11.5D, 3.0D, 2.5D, 12.5D, 4.0D},
            {3.01D, 9.49D, 3.0D, 4.01D, 10.99D, 3.8D},
            {0.01D, 13.01D, 3.0D, 0.51D, 14.51D, 3.8D},
            {0.01D, 9.49D, 3.0D, 0.51D, 10.99D, 3.8D},
            {4.5D, 11.5D, 3.0D, 6.0D, 12.5D, 4.0D},
            {6.51D, 9.49D, 3.0D, 9.51D, 10.99D, 3.8D},
            {3.01D, 13.01D, 3.0D, 4.01D, 14.51D, 3.8D},
            {10.0D, 11.5D, 3.0D, 11.5D, 12.5D, 4.0D},
            {12.01D, 9.49D, 3.0D, 13.01D, 10.99D, 3.8D},
            {6.51D, 13.01D, 3.0D, 9.51D, 14.51D, 3.8D},
            {13.5D, 11.5D, 3.0D, 15.0D, 12.5D, 4.0D},
            {15.51D, 9.49D, 3.0D, 16.0D, 10.99D, 3.8D},
            {12.01D, 13.01D, 3.0D, 13.01D, 14.51D, 3.8D},
            {15.51D, 13.01D, 3.0D, 16.0D, 14.51D, 3.8D}
    };

    private static final double[][] GUILLOCHE_OUTER_BOXES = new double[][] {
            {10.5D, 15.5D, 0.0D, 16.0D, 16.0D, 5.5D},
            {14.0D, 6.5D, 0.0D, 16.0D, 7.5D, 2.0D},
            {13.0D, 9.5D, 0.0D, 16.0D, 14.5D, 3.0D},
            {15.0D, 5.5D, 0.0D, 16.0D, 6.5D, 1.0D},
            {12.0D, 14.5D, 0.0D, 16.0D, 15.5D, 4.0D},
            {13.0D, 7.5D, 0.0D, 16.0D, 8.5D, 3.0D},
            {12.0D, 8.5D, 0.0D, 16.0D, 9.5D, 4.0D},
            {15.51367D, 13.01367D, 3.0D, 16.01367D, 14.51367D, 3.8D},
            {13.5D, 11.5D, 3.0D, 15.0D, 12.5D, 3.6D},
            {12.4D, 11.5D, 1.0D, 13.0D, 12.5D, 2.5D},
            {12.2D, 9.48633D, 0.01833D, 13.0D, 10.98633D, 0.48633D},
            {12.2D, 12.98633D, 0.00233D, 13.0D, 14.48633D, 0.48633D},
            {15.51367D, 9.48633D, 3.0D, 16.01367D, 10.98633D, 3.8D}
    };

    private static final double[][] GOTHIC_STRAIGHT_BOXES = new double[][] {
            {0.0D, 8.0D, 0.0D, 16.0D, 15.0D, 2.0D},
            {0.0D, 7.0D, 0.0D, 16.0D, 8.0D, 2.80268D},
            {0.0D, 15.0D, 0.0D, 16.0D, 16.0D, 5.0D},
            {0.0D, 4.30533D, 0.0D, 16.0D, 7.0D, 1.03067D}
    };

    private static final double[][] GOTHIC_OUTER_BOXES = new double[][] {
            {15.73D, 8.0D, 1.79999D, 16.0D, 9.09408D, 2.79999D},
            {14.02667D, 8.0D, 0.0D, 16.0D, 15.0D, 1.96401D},
            {13.19733D, 7.0D, 0.0D, 16.0D, 8.0D, 2.79999D},
            {11.0D, 15.0D, 0.0D, 16.0D, 16.0D, 5.0D},
            {14.96934D, 4.30533D, 0.0D, 16.0D, 7.0D, 1.02667D},
            {13.19733D, 8.0D, 1.81067D, 14.19733D, 9.09408D, 2.79999D},
            {13.19733D, 8.0D, 0.0D, 14.19733D, 9.09408D, 0.26999D}
    };

    private static final VoxelShape[] ROMANESQUE_RUN_SHAPES = orientedShapes(Direction.NORTH, createShape(ROMANESQUE_STRAIGHT_BOXES));
    private static final VoxelShape[] ROMANESQUE_INNER_SHAPES = innerShapes(ROMANESQUE_RUN_SHAPES);
    private static final VoxelShape[] ROMANESQUE_OUTER_SHAPES = orientedShapes(Direction.NORTH, createShape(new double[][]{
            {0, 8, 0, 1.5, 8.3, 1.5}, {0, 8.3, 0, 2.1, 9, 2.1}, {0, 9, 0, 1.8, 13.5, 1.8},
            {0, 10.51, 0, 2.17, 10.96, 2.17}, {0, 13.5, 0, 2.3, 13.95, 2.3},
            {0, 13.95, 0, 3.1, 14.35, 3.1}, {0, 14.35, 0, 3.48, 15.15, 3.48},
            {0, 15.15, 0, 4.25, 16, 4.25}
    }));
    private static final VoxelShape[] MODERN_RUN_SHAPES = orientedShapes(Direction.NORTH, createShape(MODERN_STRAIGHT_BOXES));
    private static final VoxelShape[] MODERN_INNER_SHAPES = innerShapes(MODERN_RUN_SHAPES);
    private static final VoxelShape[] MODERN_OUTER_SHAPES = orientedShapes(Direction.NORTH, createShape(MODERN_OUTER_BOXES));

    private static final VoxelShape[] GEORGIAN_RUN_SHAPES = orientedShapes(Direction.NORTH, createShape(GEORGIAN_STRAIGHT_BOXES));
    private static final VoxelShape[] GEORGIAN_INNER_SHAPES = innerShapes(GEORGIAN_RUN_SHAPES);
    private static final VoxelShape[] GEORGIAN_OUTER_SHAPES = orientedShapes(Direction.EAST, createShape(GEORGIAN_OUTER_BOXES));

    private static final VoxelShape[] GUILLOCHE_RUN_SHAPES = orientedShapes(Direction.NORTH, createShape(GUILLOCHE_STRAIGHT_BOXES));
    private static final VoxelShape[] GUILLOCHE_INNER_SHAPES = innerShapes(GUILLOCHE_RUN_SHAPES);
    private static final VoxelShape[] GUILLOCHE_OUTER_SHAPES = orientedShapes(Direction.EAST, createShape(GUILLOCHE_OUTER_BOXES));

    private static final VoxelShape[] GOTHIC_RUN_SHAPES = orientedShapes(Direction.NORTH, createShape(GOTHIC_STRAIGHT_BOXES));
    private static final VoxelShape[] GOTHIC_INNER_SHAPES = innerShapes(GOTHIC_RUN_SHAPES);
    private static final VoxelShape[] GOTHIC_OUTER_SHAPES = orientedShapes(Direction.EAST, createShape(GOTHIC_OUTER_BOXES));

    private static VoxelShape createShape(double[][] boxes) {
        VoxelShape shape = Shapes.empty();
        for (double[] box : boxes) {
            shape = Shapes.joinUnoptimized(
                    shape,
                    Block.box(box[0], box[1], box[2], box[3], box[4], box[5]),
                    BooleanOp.OR
            );
        }
        return shape.optimize();
    }

    private static VoxelShape[] orientedShapes(Direction baseFacing, VoxelShape baseShape) {
        VoxelShape[] shapes = new VoxelShape[4];
        int baseIndex = facingIndex(baseFacing);
        shapes[baseIndex] = baseShape;
        for (int step = 1; step < 4; step++) {
            int previousIndex = (baseIndex + step - 1) % 4;
            int currentIndex = (baseIndex + step) % 4;
            shapes[currentIndex] = rotateYClockwise(shapes[previousIndex]);
        }
        return shapes;
    }

    private static VoxelShape[] innerShapes(VoxelShape[] runShapes) {
        VoxelShape[] shapes = new VoxelShape[4];
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            shapes[facingIndex(facing)] = Shapes.joinUnoptimized(
                    runShape(runShapes, facing),
                    runShape(runShapes, facing.getCounterClockWise()),
                    BooleanOp.OR
            ).optimize();
        }
        return shapes;
    }

    private static VoxelShape rotateYClockwise(VoxelShape shape) {
        final VoxelShape[] acc = new VoxelShape[] {Shapes.empty()};
        shape.forAllBoxes((minX, minY, minZ, maxX, maxY, maxZ) -> {
            double nextMinX = 1.0D - maxZ;
            double nextMaxX = 1.0D - minZ;
            double nextMinZ = minX;
            double nextMaxZ = maxX;
            acc[0] = Shapes.joinUnoptimized(
                    acc[0],
                    Shapes.box(nextMinX, minY, nextMinZ, nextMaxX, maxY, nextMaxZ),
                    BooleanOp.OR
            );
        });
        return acc[0].optimize();
    }

    private static int facingIndex(Direction facing) {
        return switch (facing) {
            case NORTH -> 0;
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }

    private static VoxelShape runShape(VoxelShape[] shapes, Direction facing) {
        return shapes[facingIndex(facing)];
    }

    private static CorniceProfile resolveProfile(BlockState state) {
        String path = ErydonIdMigration.legacyResourcePath(
                BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath());
        if (path.contains("_cornice_georgian")) {
            return CorniceProfile.GEORGIAN;
        }
        if (path.contains("_cornice_guilloche")) {
            return CorniceProfile.GUILLOCHE;
        }
        if (path.contains("_cornice_romanesque")) {
            return CorniceProfile.ROMANESQUE;
        }
        if (path.contains("_cornice_gothic")) {
            return CorniceProfile.GOTHIC;
        }
        return CorniceProfile.MODERN;
    }

    static boolean sameProfile(BlockState first, BlockState second) {
        return resolveProfile(first) == resolveProfile(second);
    }

    private static VoxelShape[] runShapes(CorniceProfile profile) {
        return switch (profile) {
            case GEORGIAN -> GEORGIAN_RUN_SHAPES;
            case GUILLOCHE -> GUILLOCHE_RUN_SHAPES;
            case ROMANESQUE -> ROMANESQUE_RUN_SHAPES;
            case GOTHIC -> GOTHIC_RUN_SHAPES;
            case MODERN -> MODERN_RUN_SHAPES;
        };
    }

    private static VoxelShape[] innerShapes(CorniceProfile profile) {
        return switch (profile) {
            case GEORGIAN -> GEORGIAN_INNER_SHAPES;
            case GUILLOCHE -> GUILLOCHE_INNER_SHAPES;
            case ROMANESQUE -> ROMANESQUE_INNER_SHAPES;
            case GOTHIC -> GOTHIC_INNER_SHAPES;
            case MODERN -> MODERN_INNER_SHAPES;
        };
    }

    private static VoxelShape[] outerShapes(CorniceProfile profile) {
        return switch (profile) {
            case GEORGIAN -> GEORGIAN_OUTER_SHAPES;
            case GUILLOCHE -> GUILLOCHE_OUTER_SHAPES;
            case ROMANESQUE -> ROMANESQUE_OUTER_SHAPES;
            case GOTHIC -> GOTHIC_OUTER_SHAPES;
            case MODERN -> MODERN_OUTER_SHAPES;
        };
    }

    public CorniceBlock(Properties settings) {
        super(settings.noOcclusion().dynamicShape());
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(FACING, Direction.NORTH)
                .setValue(SHAPE, CorniceShape.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SHAPE);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (state.getValue(SHAPE).isAngled()) return CorniceSlopePlacement.mirror(state, mirror);
        EnumSet<Direction> mirroredWalls = EnumSet.noneOf(Direction.class);
        for (Direction wall : coveredWalls(state)) {
            mirroredWalls.add(mirrorWall(wall, mirror));
        }

        return state.setValue(FACING, facingFromWalls(mirroredWalls));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Direction preferredWall = getPreferredWall(ctx);
        CorniceShape requested = ctx instanceof com.oliver.erydon.item.CorniceItem.Placement placement ? placement.fittedShape() : null;
        BlockState angled = CorniceSlopePlacement.resolve(this.defaultBlockState(), ctx.getLevel(), ctx.getClickedPos(), preferredWall, requested);
        if (angled != null) return angled;
        // A clicked hypotenuse cannot fall back to another attachment after duplicate rejection.
        if (CorniceSlopePlacement.shapeFor(ctx.getLevel().getBlockState(ctx.getClickedPos().relative(preferredWall)),
                preferredWall.getOpposite()) != null) return null;
        BlockState resolved = this.resolveState(
                this.defaultBlockState().setValue(FACING, preferredWall),
                ctx.getLevel(),
                ctx.getClickedPos(),
                preferredWall
        );

        return resolved.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? resolved : null;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return this.hasAttachment(state, world, pos);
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
        BlockState resolved = this.resolveState(state, world, pos, state.getValue(FACING));
        if (state.getValue(SHAPE).isAngled() && direction.getAxis().isHorizontal()
                && world instanceof Level live && !live.isClientSide) {
            // A full return wall can change both live arms while leaving the
            // saved slope pose untouched. Its reciprocal peers must redraw too.
            redrawNearbyCornices(live, pos);
        }
        return resolved.canSurvive(world, pos) ? resolved : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world.isClientSide || state.getBlock() == oldState.getBlock()) {
            return;
        }

        refreshCorniceAt(world, pos);
        refreshNearbyCornices(world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        // Conversion publishes its entity payload after setBlockState returns.
        // Refreshing now would expose an empty carrier to dependent outer corners.
        if (!world.isClientSide && !(newState.getBlock() instanceof CorniceAssemblyBlock)) {
            if (newState.getBlock() instanceof CorniceBlock) {
                refreshCorniceAt(world, pos);
            }
            if (state.getBlock() instanceof CorniceBlock || newState.getBlock() instanceof CorniceBlock) {
                refreshNearbyCornices(world, pos);
            }
        }

        super.onRemove(state, world, pos, newState, moved);
    }

    BlockState resolveState(BlockState state, BlockGetter world, BlockPos pos, Direction preferredWall) {
        if (state.getValue(SHAPE).isAngled()) return state;
        boolean northWall = isWall(world, pos, Direction.NORTH);
        boolean eastWall = isWall(world, pos, Direction.EAST);
        boolean southWall = isWall(world, pos, Direction.SOUTH);
        boolean westWall = isWall(world, pos, Direction.WEST);
        // Two support faces describe a room corner, not an actual return of the
        // moulding. Only inspect continuations where perpendicular walls exist;
        // ordinary straight runs keep their existing constant-cost update path.
        int continuedWalls = 0;
        if ((northWall || southWall) && (eastWall || westWall)) {
            for (Direction wall : Direction.Plane.HORIZONTAL) {
                if (hasWall(wall, northWall, eastWall, southWall, westWall)
                        && (hasRealCorniceRun(world, pos.relative(wall.getClockWise()), wall)
                        || hasRealCorniceRun(world, pos.relative(wall.getCounterClockWise()), wall))) {
                    continuedWalls |= wallBit(wall);
                }
            }
        }

        if (northWall && westWall && continuesOn(continuedWalls, Direction.NORTH, Direction.WEST)) {
            return state.setValue(FACING, Direction.NORTH).setValue(SHAPE, CorniceShape.INNER_CORNER);
        }

        if (northWall && eastWall && continuesOn(continuedWalls, Direction.NORTH, Direction.EAST)) {
            return state.setValue(FACING, Direction.EAST).setValue(SHAPE, CorniceShape.INNER_CORNER);
        }

        if (eastWall && southWall && continuesOn(continuedWalls, Direction.EAST, Direction.SOUTH)) {
            return state.setValue(FACING, Direction.SOUTH).setValue(SHAPE, CorniceShape.INNER_CORNER);
        }

        if (southWall && westWall && continuesOn(continuedWalls, Direction.SOUTH, Direction.WEST)) {
            return state.setValue(FACING, Direction.WEST).setValue(SHAPE, CorniceShape.INNER_CORNER);
        }

        Direction outerFacing = this.resolveOuterFacing(world, pos, northWall, eastWall, southWall, westWall);
        if (outerFacing != null) {
            return state.setValue(FACING, outerFacing).setValue(SHAPE, CorniceShape.OUTER_CORNER);
        }

        if (continuedWalls != 0) {
            // Demoting an old corner must retain the arm that still exists,
            // even when it is not the corner state's canonical facing.
            Direction remaining = resolveStraightFacing(
                    (continuedWalls & wallBit(Direction.NORTH)) != 0,
                    (continuedWalls & wallBit(Direction.EAST)) != 0,
                    (continuedWalls & wallBit(Direction.SOUTH)) != 0,
                    (continuedWalls & wallBit(Direction.WEST)) != 0,
                    preferredWall, state.getValue(FACING));
            return state.setValue(FACING, remaining).setValue(SHAPE, CorniceShape.STRAIGHT);
        }

        Direction straightFacing = resolveStraightFacing(
                northWall,
                eastWall,
                southWall,
                westWall,
                preferredWall,
                state.getValue(FACING)
        );

        return state.setValue(FACING, straightFacing).setValue(SHAPE, CorniceShape.STRAIGHT);
    }

    private static int wallBit(Direction wall) { return 1 << wall.get2DDataValue(); }

    private static boolean continuesOn(int mask, Direction first, Direction second) {
        int required = wallBit(first) | wallBit(second);
        return (mask & required) == required;
    }

    private boolean hasRealCorniceRun(BlockGetter world, BlockPos pos, Direction wall) {
        BlockState owner = world.getBlockState(pos);
        if (owner.is(this)) return coversWall(owner, wall);
        if (owner.getBlock() instanceof CorniceAssemblyBlock) {
            for (BlockState part : CorniceAssembly.contents(world, pos).cornices()) {
                if (coversWall(part, wall)) return true;
            }
        }
        return false;
    }

    private Direction resolveOuterFacing(BlockGetter world, BlockPos pos,
                                         boolean northWall, boolean eastWall, boolean southWall, boolean westWall) {
        if (this.hasOuterCorner(world, pos, Direction.NORTH, Direction.EAST, northWall, eastWall)) {
            return Direction.EAST;
        }

        if (this.hasOuterCorner(world, pos, Direction.SOUTH, Direction.EAST, southWall, eastWall)) {
            return Direction.SOUTH;
        }

        if (this.hasOuterCorner(world, pos, Direction.SOUTH, Direction.WEST, southWall, westWall)) {
            return Direction.WEST;
        }

        if (this.hasOuterCorner(world, pos, Direction.NORTH, Direction.WEST, northWall, westWall)) {
            return Direction.NORTH;
        }

        return null;
    }

    private boolean hasOuterCorner(BlockGetter world, BlockPos pos, Direction first, Direction second,
                                   boolean firstWall, boolean secondWall) {
        if (firstWall || secondWall) {
            return false;
        }

        if (!hasFilledCorner(world, pos, first, second)) {
            return false;
        }

        return this.hasCorniceRun(world, pos.relative(first), second)
                && this.hasCorniceRun(world, pos.relative(second), first);
    }

    private boolean hasCorniceRun(BlockGetter world, BlockPos pos, Direction wallDirection) {
        BlockState state = world.getBlockState(pos);
        if (state.is(this)) {
            return this.coversWall(state, wallDirection);
        }
        if (state.getBlock() instanceof CorniceAssemblyBlock) {
            for (BlockState part : CorniceAssembly.contents(world, pos).cornices()) {
                if (this.coversWall(part, wallDirection)) return true;
            }
        }

        return isWall(world, pos, wallDirection);
    }

    private boolean coversWall(BlockState state, Direction wallDirection) {
        if (!state.is(this)) {
            return false;
        }

        Direction facing = state.getValue(FACING);
        CorniceShape shape = state.getValue(SHAPE);
        if (shape.isAngled()) return false;

        if (shape == CorniceShape.STRAIGHT) {
            return facing == wallDirection;
        }

        return wallDirection == facing || wallDirection == facing.getCounterClockWise();
    }

    private boolean hasAttachment(BlockState state, BlockGetter world, BlockPos pos) {
        if (state.getValue(SHAPE).isAngled()) return CorniceSlopePlacement.attached(state, world, pos);
        Direction facing = state.getValue(FACING);
        CorniceShape shape = state.getValue(SHAPE);

        if (shape == CorniceShape.STRAIGHT) {
            return isWall(world, pos, facing);
        }

        if (shape == CorniceShape.INNER_CORNER) {
            return isWall(world, pos, facing) && isWall(world, pos, facing.getCounterClockWise());
        }

        Direction first = facing.getCounterClockWise();
        Direction second = facing;
        return this.hasOuterCorner(
                world,
                pos,
                first,
                second,
                isWall(world, pos, first),
                isWall(world, pos, second)
        );
    }

    public boolean isSupported(BlockState state, BlockGetter world, BlockPos pos) {
        return hasAttachment(state, world, pos);
    }

    private static Direction resolveStraightFacing(boolean northWall, boolean eastWall, boolean southWall, boolean westWall,
                                                   Direction preferredWall, Direction fallbackWall) {
        if (hasWall(preferredWall, northWall, eastWall, southWall, westWall)) {
            return preferredWall;
        }

        if (hasWall(fallbackWall, northWall, eastWall, southWall, westWall)) {
            return fallbackWall;
        }

        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if (hasWall(direction, northWall, eastWall, southWall, westWall)) {
                return direction;
            }
        }

        return preferredWall;
    }

    private static boolean hasWall(Direction direction, boolean northWall, boolean eastWall, boolean southWall, boolean westWall) {
        return switch (direction) {
            case NORTH -> northWall;
            case EAST -> eastWall;
            case SOUTH -> southWall;
            case WEST -> westWall;
            default -> false;
        };
    }

    private static Direction getPreferredWall(BlockPlaceContext ctx) {
        Direction side = ctx.getClickedFace();
        if (side.getAxis().isHorizontal()) {
            return side.getOpposite();
        }

        return ctx.getHorizontalDirection().getOpposite();
    }

    private static boolean isWall(BlockGetter world, BlockPos pos, Direction direction) {
        BlockPos wallPos = pos.relative(direction);
        BlockState wallState = world.getBlockState(wallPos);
        if (CorniceAssembly.isOwner(wallState)) return false;
        return wallState.isFaceSturdy(world, wallPos, direction.getOpposite());
    }

    private static boolean hasFilledCorner(BlockGetter world, BlockPos pos, Direction first, Direction second) {
        BlockPos cornerPos = pos.relative(first).relative(second);
        BlockState cornerState = world.getBlockState(cornerPos);
        if (CorniceAssembly.isOwner(cornerState)) return false;
        return cornerState.isFaceSturdy(world, cornerPos, first.getOpposite())
                && cornerState.isFaceSturdy(world, cornerPos, second.getOpposite());
    }

    private static EnumSet<Direction> coveredWalls(BlockState state) {
        EnumSet<Direction> walls = EnumSet.of(state.getValue(FACING));
        if (state.getValue(SHAPE) != CorniceShape.STRAIGHT) {
            walls.add(state.getValue(FACING).getCounterClockWise());
        }
        return walls;
    }

    private static Direction mirrorWall(Direction wall, Mirror mirror) {
        return mirror.mirror(wall);
    }

    private static Direction facingFromWalls(EnumSet<Direction> walls) {
        if (walls.size() == 1) {
            return walls.iterator().next();
        }
        if (walls.contains(Direction.NORTH) && walls.contains(Direction.WEST)) {
            return Direction.NORTH;
        }
        if (walls.contains(Direction.NORTH) && walls.contains(Direction.EAST)) {
            return Direction.EAST;
        }
        if (walls.contains(Direction.SOUTH) && walls.contains(Direction.EAST)) {
            return Direction.SOUTH;
        }
        if (walls.contains(Direction.SOUTH) && walls.contains(Direction.WEST)) {
            return Direction.WEST;
        }
        return walls.iterator().next();
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Set<BlockPos> component = collectPlanarComponent(world, seed);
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
            refreshCorniceAt(world, pos);
        }
        return new ClusterRecalcResult(component, true);
    }

    private Set<BlockPos> collectPlanarComponent(LevelAccessor world, BlockPos seed) {
        Set<BlockPos> component = new LinkedHashSet<>();
        if (!ClusterRecalcSafety.getBlockState(world, seed).is(this)) {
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
            for (BlockPos neighbor : planarNeighbours(pos)) {
                if (component.contains(neighbor)
                        || !ClusterRecalcSafety.getBlockState(world, neighbor).is(this)) {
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

    private static List<BlockPos> planarNeighbours(BlockPos pos) {
        return List.of(
                pos.north(),
                pos.east(),
                pos.south(),
                pos.west(),
                pos.north().east(),
                pos.east().south(),
                pos.south().west(),
                pos.west().north()
        );
    }

    private static void refreshNearbyCornices(LevelAccessor world, BlockPos pos) {
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) {
            if (x == 0 && z == 0) continue;
            BlockPos neighbour = pos.offset(x, 0, z);
            refreshCorniceAt(world, neighbour);
        }
        if (world instanceof Level live) redrawNearbyCornices(live, pos);
    }

    public static void refreshAroundAssembly(Level world, BlockPos pos) {
        refreshNearbyCornices(world, pos);
    }

    private static void redrawNearbyCornices(Level world, BlockPos pos) {
        // A source discovers an adjacent target within two cells, and the
        // target's own two-cell search can reject that source as ambiguous.
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            BlockPos owner = pos.offset(x, 0, z);
            BlockState current = world.getBlockState(owner);
            if (CorniceAssembly.isOwner(current)) {
                // Listener-only flags redraw remote owner chunks without
                // invoking neighbour updates or altering their saved poses.
                world.sendBlockUpdated(owner, current, current, Block.UPDATE_CLIENTS);
            }
        }
    }

    private static void refreshCorniceAt(LevelAccessor world, BlockPos pos) {
        BlockState current = world.getBlockState(pos);
        if (!(current.getBlock() instanceof CorniceBlock cornice)) {
            return;
        }

        BlockState resolved = cornice.resolveState(current, world, pos, current.getValue(FACING));
        if (!resolved.equals(current)) {
            world.setBlock(pos, resolved, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        }
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        boolean lightingWorker = world instanceof ServerLevel serverWorld && !serverWorld.getServer().isSameThread();
        List<CorniceConnections.Segment> components = lightingWorker
                ? CorniceConnections.nativeComponents(state) : CorniceConnections.components(LoadedInteractionView.of(world), state, pos);
        return shapeForComponents(state, components);
    }

    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter world, BlockPos pos) {
        // A neighbour checking for support may also be resolving its own joins.
        // Only the saved cornice geometry contributes to support faces.
        return shapeForComponents(state, CorniceConnections.nativeComponents(state));
    }

    private static VoxelShape shapeForComponents(BlockState state, List<CorniceConnections.Segment> components) {
        Direction facing = state.getValue(FACING);
        CorniceShape shape = state.getValue(SHAPE);
        CorniceProfile profile = resolveProfile(state);
        if (shape.isAngled() || components.stream().anyMatch(component -> component.joinedStart() || component.joinedEnd())) {
            double[][] boxes = switch (profile) {
                case GEORGIAN -> GEORGIAN_STRAIGHT_BOXES;
                case GUILLOCHE -> GUILLOCHE_STRAIGHT_BOXES;
                case ROMANESQUE -> ROMANESQUE_STRAIGHT_BOXES;
                case GOTHIC -> GOTHIC_STRAIGHT_BOXES;
                case MODERN -> MODERN_STRAIGHT_BOXES;
            };
            String style = switch (profile) {
                case GEORGIAN -> "georgian";
                case GUILLOCHE -> "guilloche";
                case ROMANESQUE -> "romanesque";
                case GOTHIC -> "gothic";
                case MODERN -> "modern";
            };
            boxes = CorniceInteractionShapes.profileBoxes(style, boxes);
            return CorniceInteractionShapes.shape(state, components, boxes);
        }

        if (shape == CorniceShape.OUTER_CORNER) {
            if (profile == CorniceProfile.ROMANESQUE) return runShape(outerShapes(profile), facing);
            double[][] boxes = switch (profile) {
                case GEORGIAN -> GEORGIAN_STRAIGHT_BOXES;
                case GUILLOCHE -> GUILLOCHE_STRAIGHT_BOXES;
                case ROMANESQUE -> ROMANESQUE_STRAIGHT_BOXES;
                case GOTHIC -> GOTHIC_STRAIGHT_BOXES;
                case MODERN -> MODERN_STRAIGHT_BOXES;
            };
            String style = switch (profile) {
                case GEORGIAN -> "georgian"; case GUILLOCHE -> "guilloche";
                case ROMANESQUE -> "romanesque";
                case GOTHIC -> "gothic"; case MODERN -> "modern";
            };
            return CorniceInteractionShapes.outerShape(CorniceInteractionShapes.profileBoxes(style, boxes), facing);
        }

        if (shape == CorniceShape.INNER_CORNER) {
            return runShape(innerShapes(profile), facing);
        }

        return runShape(runShapes(profile), facing);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    /** Keep vanilla debris bounded while detailed outlines retain their fine moulding geometry. */
    public VoxelShape getBreakParticleShape(BlockState state) {
        CorniceRun.Point centre = state.getValue(SHAPE).isAngled()
                ? CorniceSlopePlacement.run(state).point(.5, .125) : new CorniceRun.Point(.5, .5);
        return Shapes.box(centre.x() - .5, .25, centre.z() - .5, centre.x() + .5, 1, centre.z() + .5);
    }

    public enum CorniceShape implements StringRepresentable {
        STRAIGHT("straight"),
        INNER_CORNER("inner_corner"),
        OUTER_CORNER("outer_corner"),
        DIAGONAL_PRIMARY("diagonal_primary"),
        DIAGONAL_SECONDARY("diagonal_secondary"),
        BROAD_RIGHT_PRIMARY("broad_right_primary"),
        BROAD_RIGHT_SECONDARY("broad_right_secondary"),
        BROAD_LEFT_PRIMARY("broad_left_primary"),
        BROAD_LEFT_SECONDARY("broad_left_secondary"),
        NARROW_RIGHT_PRIMARY("narrow_right_primary"),
        NARROW_RIGHT_SECONDARY("narrow_right_secondary"),
        NARROW_LEFT_PRIMARY("narrow_left_primary"),
        NARROW_LEFT_SECONDARY("narrow_left_secondary"),
        HALF_INSET("half_inset"),
        HALF_EDGE_LOW("half_edge_low"),
        HALF_EDGE_HIGH("half_edge_high"),
        HALF_INSET_LOW("half_inset_low"),
        HALF_INSET_HIGH("half_inset_high");

        private final String name;

        CorniceShape(String name) {
            this.name = name;
        }

        public boolean isHalfSupport() {
            return ordinal() >= HALF_INSET.ordinal();
        }

        public boolean isNarrowSlope() {
            return ordinal() >= NARROW_RIGHT_PRIMARY.ordinal() && ordinal() <= NARROW_LEFT_SECONDARY.ordinal();
        }

        public boolean isAngled() {
            return ordinal() >= DIAGONAL_PRIMARY.ordinal();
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
}
