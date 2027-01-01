package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.HashMap;

import static net.minecraft.world.level.block.StairBlock.*;

/** Placement, neighbour updates and physical transforms of both shallow stair sections. */
final class LowerShallowStairLaunchChecks {
    private static final BlockPos ORIGIN = BlockPos.ZERO;

    static void run() throws Exception {
        var lower = new ShallowStairsBottomBlock(Blocks.STONE.defaultBlockState(), BlockBehaviour.Properties.ofFullCopy(Blocks.STONE));
        var upper = new ShallowStairsTopBlock(Blocks.STONE.defaultBlockState(), BlockBehaviour.Properties.ofFullCopy(Blocks.STONE));
        var world = DoubleColumnRepairLaunchProbe.allocate(GlazingShallowSlopeLaunchChecks.TestWorld.class);
        world.states = new HashMap<>();
        int placements = checkPlacementAndNeighbourUpdates(lower, upper, world)
                + checkPlacementAndNeighbourUpdates(upper, lower, world);
        int transforms = checkTransforms(lower) + checkTransforms(upper);
        System.out.println("ERYDON_LOWER_SHALLOW_STAIR_CORNERS_OK: placements=" + placements + " transforms=" + transforms);
    }

    private static int checkPlacementAndNeighbourUpdates(ShallowStairsBlockBase stair, ShallowStairsBlockBase otherSection,
                                                         GlazingShallowSlopeLaunchChecks.TestWorld world) {
        int placements = 0;
        Half section = stair.defaultBlockState().getValue(HALF);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (boolean left : new boolean[]{false, true}) {
                Direction turn = left ? facing.getCounterClockWise() : facing.getClockWise();
                for (boolean front : new boolean[]{false, true}) {
                    Direction side = front ? facing : facing.getOpposite();
                    StairsShape corner = front ? (left ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT)
                            : (left ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT);
                    BlockPos neighbourPos = ORIGIN.relative(side);
                    // A builder tool can leave the stored half out of step with the physical section.
                    BlockState neighbour = stair.defaultBlockState().setValue(FACING, turn).cycle(HALF);
                    world.states.clear();
                    world.states.put(neighbourPos, neighbour);
                    for (Direction clickedFace : Direction.values()) {
                        for (double hitHeight : new double[]{.125, .875}) {
                            for (boolean wet : new boolean[]{false, true}) {
                                world.water = wet;
                                var context = new DirectionalPlaceContext(world, ORIGIN, facing, ItemStack.EMPTY, clickedFace) {
                                    @Override public Vec3 getClickLocation() { return new Vec3(.5, hitHeight, .5); }
                                };
                                BlockState placed = stair.getStateForPlacement(context);
                                require(placed.getValue(HALF) == section && placed.getValue(FACING) == facing
                                        && placed.getValue(SHAPE) == corner && placed.getValue(WATERLOGGED) == wet,
                                        "Wrong corner on " + clickedFace + " at " + hitHeight + ": " + placed);
                                placements++;
                            }
                        }
                    }

                    BlockState stale = stair.defaultBlockState().setValue(FACING, facing).cycle(HALF).setValue(WATERLOGGED, true);
                    BlockState updated = update(stale, side, world);
                    require(updated == stale.setValue(SHAPE, corner), "Neighbour update changed saved properties or missed " + corner);
                    BlockPos continuation = ORIGIN.relative(front ? turn.getOpposite() : turn);
                    world.states.put(continuation, stair.defaultBlockState().setValue(FACING, facing));
                    require(update(updated, side, world) == stale, "Corner cut through a straight continuation");
                    world.states.remove(continuation);
                    world.states.put(neighbourPos, otherSection.defaultBlockState().setValue(FACING, turn).setValue(HALF, section));
                    require(update(updated, side, world) == stale, "Different physical sections formed a corner");
                    world.states.remove(neighbourPos);
                    require(update(updated, side, world) == stale, "Removing a neighbour left a stale corner");
                    world.states.put(neighbourPos, Blocks.STONE_STAIRS.defaultBlockState().setValue(FACING, turn).setValue(HALF, section));
                    require(update(stale, side, world) == updated, "Matching vanilla stair stopped connecting");
                }
            }
        }
        return placements;
    }

    private static BlockState update(BlockState state, Direction direction, GlazingShallowSlopeLaunchChecks.TestWorld world) {
        BlockPos neighbour = ORIGIN.relative(direction);
        return state.updateShape(direction, world.getBlockState(neighbour), world, ORIGIN, neighbour);
    }

    private static int checkTransforms(ShallowStairsBlockBase stair) {
        Half saved = stair.defaultBlockState().cycle(HALF).getValue(HALF);
        double offset = stair instanceof ShallowStairsTopBlock ? .5 : 0;
        int cases = 0;
        for (StairsShape shape : StairsShape.values()) {
            int high = switch (shape) { // NW, NE, SW, SE, with the leftmost bit assigned to SE.
                case STRAIGHT -> 0b0011;
                case INNER_LEFT -> 0b0111;
                case INNER_RIGHT -> 0b1011;
                case OUTER_LEFT -> 0b0001;
                case OUTER_RIGHT -> 0b0010;
            };
            BlockState north = stair.defaultBlockState().setValue(FACING, Direction.NORTH).setValue(SHAPE, shape)
                    .setValue(HALF, saved).setValue(WATERLOGGED, true);
            for (Rotation rotation : Rotation.values()) {
                BlockState rotated = north.rotate(rotation);
                require(rotated == north.setValue(FACING, rotation.rotate(Direction.NORTH)), "Rotation changed more than facing");
                for (Mirror mirror : Mirror.values()) {
                    BlockState state = rotated.mirror(mirror);
                    require(state.getValue(FACING) == mirror.mirror(rotated.getValue(FACING)) && state.mirror(mirror) == rotated,
                            "Mirror failed to reflect or round-trip " + rotated + " with " + mirror);
                    require(state.getValue(HALF) == saved && state.getValue(WATERLOGGED), "Mirror changed saved properties");
                    VoxelShape outline = stair.getShape(state, null, ORIGIN, null);
                    require(outline == stair.getCollisionShape(state, null, ORIGIN, null), "Collision and selection diverged");
                    assertVolume(outline, high, offset, rotation, mirror, state);
                    cases++;
                }
            }
        }
        return cases;
    }

    private static void assertVolume(VoxelShape shape, int high, double offset, Rotation rotation, Mirror mirror,
                                     BlockState state) {
        for (int cell = 0; cell < 4; cell++) {
            int x = (cell % 2) * 8 - 4;
            int z = (cell / 2) * 8 - 4;
            BlockPos point = new BlockPos(x, 0, z).rotate(rotation);
            double px = .5 + (mirror == Mirror.FRONT_BACK ? -point.getX() : point.getX()) / 16.0;
            double pz = .5 + (mirror == Mirror.LEFT_RIGHT ? -point.getZ() : point.getZ()) / 16.0;
            var top = shape.clip(new Vec3(px, 2, pz), new Vec3(px, -1, pz), ORIGIN);
            var bottom = shape.clip(new Vec3(px, -1, pz), new Vec3(px, 2, pz), ORIGIN);
            double topY = offset + ((high & (1 << cell)) == 0 ? .25 : .5);
            // Tread thickness decreases from 12/16 at its nose to 8/16 uphill.
            double bottomY = topY - .625;
            require(top != null && bottom != null && top.getLocation().y == topY && bottom.getLocation().y == bottomY,
                    "Wrong shallow stair tread or underside after " + rotation + " " + mirror + " at " + px + "," + pz + ": " + state);
        }
    }

    private static void require(boolean result, String message) {
        if (!result) throw new AssertionError(message);
    }
}
