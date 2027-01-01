package com.oliver.erydon.client.model;

import com.oliver.erydon.block.ShallowSlopeBlock;
import com.oliver.erydon.block.SlopeVerticalBlock;
import com.oliver.erydon.block.SlopeVerticalLayerBlock;
import com.oliver.erydon.block.SlopeVerticalShallowBroadBlock;
import com.oliver.erydon.block.SlopeVerticalShallowNarrowBlock;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;

/** Rejects enclosed boundaries, including proven identical native extrusion seams. */
final class SlopeNeighbourOcclusion {
    private static final float EPSILON = 0.000001F;
    // Matches SlopeQuadUtil's deliberate displacement of partial horizontal boundaries.
    private static final float HORIZONTAL_OUTSET = 0.0005F;
    private static final Direction[] DIRECTIONS = Direction.values();
    private static final RenderContext.QuadTransform[] TRANSFORMS = createTransforms();

    private SlopeNeighbourOcclusion() {
    }

    static boolean push(BlockAndTintGetter view, BlockState state, BlockPos pos, RenderContext context) {
        int mask = occludedNeighbourMask(view, state, pos);
        if (mask == 0) return false;
        // FRAPI applies the last pushed transform first: reject before Synapheia
        // captures the surface or generates its repeat/inlay overlays.
        context.pushTransform(transform(mask));
        return true;
    }

    static int occludedNeighbourMask(BlockAndTintGetter view, BlockState state, BlockPos pos) {
        int mask = 0;
        int matchingFaces = matchingExtrusionFaces(state);
        boolean layeredSlope = state.getBlock() instanceof SlopeVerticalLayerBlock;
        boolean solidChecked = false;
        boolean solid = false;
        BlockPos.MutableBlockPos neighbourPos = pos.mutable();
        for (Direction face : DIRECTIONS) {
            neighbourPos.set(pos).move(face);
            BlockState neighbour = view.getBlockState(neighbourPos);
            int bit = 1 << face.ordinal();
            if (neighbour.isSolidRender(view, neighbourPos)) {
                mask |= bit;
            } else if ((neighbour == state && (matchingFaces & bit) != 0)
                    || (layeredSlope && neighbour.getBlock() instanceof SlopeVerticalLayerBlock
                    && ItemBlockRenderTypes.getChunkRenderType(neighbour) == RenderType.solid()
                    && layeredBoundaryCovered(state, neighbour, face))) {
                if (!solidChecked) {
                    solid = ItemBlockRenderTypes.getChunkRenderType(state) == RenderType.solid();
                    solidChecked = true;
                }
                if (solid) mask |= bit;
            }
        }
        return mask;
    }

    static boolean layeredBoundaryCovered(BlockState state, BlockState neighbour, Direction face) {
        return switch (face) {
            case UP -> layerFootprintCovered(state, 8, neighbour, 1);
            case DOWN -> layerFootprintCovered(state, 1, neighbour, 8);
            default -> {
                int height = layerSideHeight(state, face);
                yield height > 0 && layerSideHeight(neighbour, face.getOpposite()) >= height;
            }
        };
    }

    private static int layerSideHeight(BlockState state, Direction face) {
        return Math.max(SlopeVerticalLayerBlock.layersAt(state, face),
                SlopeVerticalLayerBlock.layersAt(state, face.getClockWise()));
    }

    private static boolean layerFootprintCovered(BlockState state, int height, BlockState neighbour, int coverHeight) {
        int source = layerFootprint(state, height);
        int covered = layerFootprint(neighbour, coverHeight);
        // Two complementary triangles fill the square, regardless of which diagonal divides it.
        return source != 0 && (Integer.bitCount(covered) == 2 || (source & covered) == source);
    }

    private static int layerFootprint(BlockState state, int height) {
        Direction first = state.getValue(SlopeVerticalLayerBlock.DIAGONAL) == SlopeVerticalLayerBlock.Diagonal.NORTH_SOUTH
                ? Direction.NORTH : Direction.EAST;
        int footprint = state.getValue(SlopeVerticalLayerBlock.FIRST_LAYERS) >= height ? 1 << first.get2DDataValue() : 0;
        return state.getValue(SlopeVerticalLayerBlock.SECOND_LAYERS) >= height
                ? footprint | 1 << first.getOpposite().get2DDataValue() : footprint;
    }

    private static int matchingExtrusionFaces(BlockState state) {
        Class<?> block = state.getBlock().getClass();
        Direction facing;
        if (block == ShallowSlopeBlock.class
                && ((ShallowSlopeBlock) state.getBlock()).variant() == ShallowSlopeBlock.Variant.UPPER
                && state.getValue(ShallowSlopeBlock.SHAPE) == ShallowSlopeBlock.SlopeShape.STRAIGHT) {
            facing = state.getValue(ShallowSlopeBlock.FACING);
        } else if (block == SlopeVerticalBlock.class || block == SlopeVerticalShallowBroadBlock.class
                || block == SlopeVerticalShallowNarrowBlock.class) {
            // Every native vertical prism is a constant full-height extrusion.
            return (1 << Direction.UP.ordinal()) | (1 << Direction.DOWN.ordinal());
        } else {
            // Standard, shallow-lower and steep side ends include a .001 fin
            // above the inclined roof. An equal opposing face is not sufficient
            // to prove that fin is enclosed by the neighbouring slope volume.
            return 0;
        }
        // Straight horizontal slopes are constant across their lateral axis.
        // Identical states have exactly matching opposite boundary domains;
        // neither the stepped collision shape nor a partial-neighbour mask is used.
        Direction lateral = facing.getAxis() == Direction.Axis.X ? Direction.NORTH : Direction.WEST;
        return (1 << lateral.ordinal()) | (1 << lateral.getOpposite().ordinal());
    }

    static RenderContext.QuadTransform transform(int mask) {
        return TRANSFORMS[mask];
    }

    private static RenderContext.QuadTransform[] createTransforms() {
        RenderContext.QuadTransform[] transforms = new RenderContext.QuadTransform[64];
        for (int mask = 0; mask < transforms.length; mask++) {
            int opaqueFaces = mask;
            transforms[mask] = quad -> {
                Direction face = quad.nominalFace();
                return face == null || (opaqueFaces & (1 << face.ordinal())) == 0
                        || !enclosedBoundary(quad, face);
            };
        }
        return transforms;
    }

    private static boolean enclosedBoundary(QuadView quad, Direction face) {
        Direction.Axis axis = face.getAxis();
        float boundary = face.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1.0F : 0.0F;
        float plane = coordinate(quad, 0, axis);
        if (!near(plane, boundary)
                && !(axis == Direction.Axis.Y
                && near(plane, boundary + face.getStepY() * HORIZONTAL_OUTSET))) {
            return false;
        }
        for (int vertex = 0; vertex < 4; vertex++) {
            if (!near(coordinate(quad, vertex, axis), plane)
                    || axis != Direction.Axis.X && !withinUnit(quad.x(vertex))
                    || axis != Direction.Axis.Y && !withinUnit(quad.y(vertex))
                    || axis != Direction.Axis.Z && !withinUnit(quad.z(vertex))) {
                return false;
            }
        }
        // Do not discard inward-facing surfaces or malformed/self-crossing quads.
        // Both triangles may include a duplicate vertex, as in native slope caps.
        float first = outwardArea(quad, 0, 1, 2, face);
        float second = outwardArea(quad, 0, 2, 3, face);
        return first >= 0.0F && second >= 0.0F && first + second > 0.0F;
    }

    private static float outwardArea(QuadView quad, int a, int b, int c, Direction face) {
        float abX = quad.x(b) - quad.x(a), abY = quad.y(b) - quad.y(a), abZ = quad.z(b) - quad.z(a);
        float acX = quad.x(c) - quad.x(a), acY = quad.y(c) - quad.y(a), acZ = quad.z(c) - quad.z(a);
        return switch (face.getAxis()) {
            case X -> (abY * acZ - abZ * acY) * face.getStepX();
            case Y -> (abZ * acX - abX * acZ) * face.getStepY();
            case Z -> (abX * acY - abY * acX) * face.getStepZ();
        };
    }

    private static float coordinate(QuadView quad, int vertex, Direction.Axis axis) {
        return switch (axis) {
            case X -> quad.x(vertex);
            case Y -> quad.y(vertex);
            case Z -> quad.z(vertex);
        };
    }

    private static boolean withinUnit(float value) {
        return value >= -EPSILON && value <= 1.0F + EPSILON;
    }

    private static boolean near(float a, float b) {
        return Math.abs(a - b) <= EPSILON;
    }
}
