package com.oliver.erydon.client.model;

import com.oliver.erydon.block.GlazingShallowSlopeBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import sun.misc.Unsafe;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Placement and edited-neighbour matrices use actual registered blocks, independent of mesh generation. */
final class GlazingSlopePlacementLaunchChecks {
    private static final String[] FINISHES = {"tinted", "silver", "crystal", "bronze"};
    static final String[] FORMS = {"slope", "shallow_slope_lower", "shallow_slope_upper"};

    static void run() throws Exception {
        TestWorld world = world();
        int clicks = 0, joins = 0, transforms = 0;
        for (String form : FORMS) for (String finish : FINISHES) {
            Block block = block(finish, form);
            // The game populates each state's cached fluid after block registration.
            block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
            for (Direction facing : Direction.Plane.HORIZONTAL) for (Direction side : Direction.values()) {
                for (double hitY : new double[]{.1, .5, .9}) for (boolean water : new boolean[]{false, true}) {
                    world.states.clear(); world.water = water;
                    BlockState placed = block.getStateForPlacement(context(world, facing, side, hitY));
                    Half expectedHalf = form.equals("slope")
                            ? side == Direction.DOWN || (side.getAxis().isHorizontal() && hitY > .5) ? Half.TOP : Half.BOTTOM
                            : form.endsWith("upper") ? Half.TOP : Half.BOTTOM;
                    require(placed != null && placed.getValue(BlockStateProperties.HORIZONTAL_FACING) == facing
                                    && placed.getValue(BlockStateProperties.HALF) == expectedHalf
                                    && placed.getValue(BlockStateProperties.WATERLOGGED) == water && isShape(placed, "straight"),
                            "Held glazing section/half/facing changed during placement: " + form + " " + side + " " + hitY);
                    require((placed.getFluidState().getType() == Fluids.WATER) == water, "Waterlogged fluid differs");
                    clicks++;
                }
            }
            for (String otherFinish : FINISHES) for (Direction facing : Direction.Plane.HORIZONTAL) {
                for (Half half : Half.values()) for (boolean front : new boolean[]{false, true}) {
                    for (boolean left : new boolean[]{false, true}) for (boolean neighbourFirst : new boolean[]{false, true}) {
                        for (boolean water : new boolean[]{false, true}) {
                            BlockState self = block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                                    .setValue(BlockStateProperties.HALF, half).setValue(BlockStateProperties.WATERLOGGED, water);
                            Direction turn = left ? facing.getCounterClockWise() : facing.getClockWise();
                            Direction side = front ? facing : facing.getOpposite();
                            BlockPos neighbourPos = BlockPos.ZERO.relative(side);
                            BlockState neighbour = block(otherFinish, form).defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, turn)
                                    .setValue(BlockStateProperties.HALF, half);
                            String expected = (front ? "inner_" : "outer_") + (left ? "left" : "right");
                            world.states.clear(); world.water = water;
                            if (neighbourFirst) world.states.put(neighbourPos, neighbour);
                            // A saved shallow HALF is deliberately inert, unlike ordinary45° HALF.
                            BlockState placed = block.getStateForPlacement(context(world, facing,
                                    half == Half.TOP ? Direction.DOWN : Direction.UP, .5));
                            if (block instanceof GlazingShallowSlopeBlock) placed = placed.setValue(BlockStateProperties.HALF, half);
                            if (!neighbourFirst) {
                                require(isShape(placed, "straight"), "A lone pane formed a corner");
                                world.states.put(neighbourPos, neighbour);
                                placed = update(placed, side, world);
                            }
                            require(isShape(placed, expected), "Placement order lost glazing corner: " + form + " " + self + " " + expected);
                            require(placed.getValue(BlockStateProperties.WATERLOGGED) == water, "Corner update lost waterlogging");
                            joins++;

                            // A matching aligned neighbour in the flank suppresses the corner.
                            Direction flank = front ? turn.getOpposite() : turn;
                            world.states.put(BlockPos.ZERO.relative(flank), self);
                            require(isShape(update(self, side, world), "straight"), "Aligned flank failed to suppress a corner");
                            world.states.remove(BlockPos.ZERO.relative(flank));

                            //45° joins require matching HALF; shallow blocks preserve their registered section.
                            world.states.put(neighbourPos, neighbour.setValue(BlockStateProperties.HALF,
                                    half == Half.TOP ? Half.BOTTOM : Half.TOP));
                            require(isShape(update(self, side, world), form.equals("slope") ? "straight" : expected),
                                    "Glazing half compatibility changed: " + form);
                            world.states.put(neighbourPos, neighbour);
                            for (String incompatible : FORMS) if (!incompatible.equals(form)) {
                                world.states.put(neighbourPos, block(otherFinish, incompatible).defaultBlockState()
                                        .setValue(BlockStateProperties.HORIZONTAL_FACING, turn).setValue(BlockStateProperties.HALF, half));
                                require(isShape(update(self, side, world), "straight"), "Different glazing gradients formed a corner");
                            }
                            world.states.put(neighbourPos, neighbour);

                            // Rotate/reflect the actual neighbourhood and resolve again, including cross-finish neighbours.
                            for (Rotation rotation : Rotation.values()) {
                                BlockState moved = self.rotate(rotation);
                                BlockState movedNeighbour = neighbour.rotate(rotation);
                                Direction movedSide = rotation.rotate(side);
                                world.states.clear(); world.states.put(BlockPos.ZERO.relative(movedSide), movedNeighbour);
                                BlockState result = update(moved, movedSide, world);
                                require(result == placed.rotate(rotation), "Rotated glazing neighbourhood changed corner");
                                transforms++;
                            }
                            for (Mirror mirror : Mirror.values()) {
                                BlockState moved = self.mirror(mirror);
                                BlockState movedNeighbour = neighbour.mirror(mirror);
                                Direction movedSide = mirror.getRotation(side).rotate(side);
                                world.states.clear(); world.states.put(BlockPos.ZERO.relative(movedSide), movedNeighbour);
                                require(update(moved, movedSide, world) == placed.mirror(mirror),
                                        "Mirrored glazing neighbourhood changed corner: " + mirror);
                                transforms++;
                            }
                            world.states.clear();
                            require(isShape(update(placed, side, world), "straight"), "Removing a neighbour failed to restore straight glazing");
                            world.states.put(BlockPos.ZERO.above(), neighbour);
                            require(isShape(update(self, side, world), "straight"), "Vertical stack formed a horizontal glass corner");
                        }
                    }
                }
            }
        }
        System.out.println("ERYDON_GLAZING_PLACEMENT_OK: clickPlacements=" + clicks + " joins=" + joins
                + " transformedNeighbourhoods=" + transforms + " profiles=3 finishes=4");
    }

    static Block block(String finish, String form) {
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("erydon", "glazing_framed_" + finish + "_" + form);
        require(BuiltInRegistries.BLOCK.containsKey(id), "Missing canonical glazing fixture: " + id);
        return BuiltInRegistries.BLOCK.get(id);
    }
    static <T extends Comparable<T>> BlockState shape(BlockState state, Property<T> property, String name) {
        return state.setValue(property, property.getValue(name).orElseThrow());
    }
    static BlockState shape(BlockState state, String name) {
        return shape(state, state.getBlock().getStateDefinition().getProperty("shape"), name);
    }
    static boolean isShape(BlockState state, String name) {
        Property<?> property = state.getBlock().getStateDefinition().getProperty("shape");
        return property != null && state.getValue(property).equals(property.getValue(name).orElseThrow());
    }
    private static BlockState update(BlockState state, Direction direction, TestWorld world) {
        BlockPos neighbour = BlockPos.ZERO.relative(direction);
        return state.updateShape(direction, world.getBlockState(neighbour), world,
                BlockPos.ZERO, neighbour);
    }
    private static DirectionalPlaceContext context(TestWorld world, Direction facing, Direction side, double hitY) {
        return new DirectionalPlaceContext(world, BlockPos.ZERO, facing, ItemStack.EMPTY, side) {
            @Override public Vec3 getClickLocation() { return new Vec3(.5, hitY, .5); }
        };
    }
    private static TestWorld world() throws Exception {
        var field = Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
        TestWorld world = (TestWorld) ((Unsafe) field.get(null)).allocateInstance(TestWorld.class);
        world.states = new HashMap<>();
        return world;
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private static final class TestWorld extends ServerLevel {
        Map<BlockPos, BlockState> states;
        boolean water;
        private TestWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos pos) { return water ? Fluids.WATER.getSource(false) : Fluids.EMPTY.defaultFluidState(); }
        @Override public void scheduleTick(BlockPos pos, Fluid fluid, int delay) {}
    }
}
