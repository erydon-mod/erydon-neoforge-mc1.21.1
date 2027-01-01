package com.oliver.erydon.block;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Actual pitched placement/update callbacks, isolated from game windows and saved worlds. */
public final class PitchedSlopeCornerLaunchProbe implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            run();
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    public static void run() throws Exception {
        List<Profile> profiles = List.of(
                new Profile("standard", new SlopeBlock(settings()), new SlopeBlock(glass())),
                new Profile("shallow_lower", new ShallowSlopeBlock(settings(), ShallowSlopeBlock.Variant.LOWER),
                        new ShallowSlopeBlock(glass(), ShallowSlopeBlock.Variant.LOWER)),
                new Profile("shallow_upper", new ShallowSlopeBlock(settings(), ShallowSlopeBlock.Variant.UPPER),
                        new ShallowSlopeBlock(glass(), ShallowSlopeBlock.Variant.UPPER)),
                new Profile("steep_lower", new SlopeSteepBlock(settings(), SlopeSteepBlock.Variant.LOWER),
                        new SlopeSteepBlock(glass(), SlopeSteepBlock.Variant.LOWER)),
                new Profile("steep_upper", new SlopeSteepBlock(settings(), SlopeSteepBlock.Variant.UPPER),
                        new SlopeSteepBlock(glass(), SlopeSteepBlock.Variant.UPPER)));
        TestWorld world = DoubleColumnRepairLaunchProbe.allocate(TestWorld.class);
        world.states = new HashMap<>();
        int joins = 0, edits = 0, transforms = 0, placements = 0;
        for (Profile profile : profiles) for (Half half : Half.values()) {
            for (Direction facing : Direction.Plane.HORIZONTAL) {
                BlockState self = state(profile.block, facing, half, true);
                // A side click must choose the same half as ceiling/floor placement.
                for (Direction side : Direction.values()) for (double hit : new double[]{.25, .75}) {
                    world.states.clear();
                    world.water = true;
                    BlockState placed = place(profile.block, world, BlockPos.ZERO, facing, side, hit);
                    Half expected = side == Direction.DOWN || side != Direction.UP && hit > .5
                            ? Half.TOP : Half.BOTTOM;
                    require(placed.getValue(BlockStateProperties.HALF) == expected, "Wrong clicked half");
                    require(placed.getValue(BlockStateProperties.HORIZONTAL_FACING) == facing, "Wrong placement facing");
                    require(placed.getValue(BlockStateProperties.WATERLOGGED), "Placement lost waterlogging");
                    placements++;
                }
                for (boolean left : new boolean[]{false, true}) for (boolean front : new boolean[]{false, true}) {
                    Direction turn = left ? facing.getCounterClockWise() : facing.getClockWise();
                    Direction side = front ? facing : facing.getOpposite();
                    BlockPos neighbour = BlockPos.ZERO.relative(side);
                    Direction blockerSide = front ? turn.getOpposite() : turn;
                    BlockPos blocker = BlockPos.ZERO.relative(blockerSide);
                    String expected = (front ? "inner_" : "outer_") + (left ? "left" : "right");
                    String label = profile.name + " " + half + " " + facing + " " + expected;
                    for (Block material : new Block[]{profile.block, profile.otherMaterial}) {
                        BlockState other = state(material, turn, half, false);
                        // Both edit orders call the production placement and neighbour callbacks.
                        for (boolean neighbourFirst : new boolean[]{false, true}) {
                            world.states.clear();
                            world.water = true;
                            if (neighbourFirst) world.change(neighbour, other);
                            BlockState placed = place(profile.block, world, BlockPos.ZERO, facing,
                                    half == Half.TOP ? Direction.DOWN : Direction.UP, .5);
                            world.change(BlockPos.ZERO, placed);
                            if (!neighbourFirst) world.change(neighbour, other);
                            require(shape(world.getBlockState(BlockPos.ZERO)).equals(expected),
                                    "Corner does not match physical turn: " + label + " first=" + neighbourFirst);
                            require(world.getBlockState(BlockPos.ZERO).getValue(BlockStateProperties.WATERLOGGED),
                                    "Corner update lost waterlogging");
                            joins++;
                            world.change(neighbour, Blocks.AIR.defaultBlockState());
                            require(shape(world.getBlockState(BlockPos.ZERO)).equals("straight"),
                                    "Removal retained a stale corner: " + label);
                            edits++;
                        }
                        world.states.clear();
                        world.change(neighbour, other);
                        world.change(BlockPos.ZERO, self);
                        world.change(blocker, state(material, facing, half, false));
                        require(shape(world.getBlockState(BlockPos.ZERO)).equals("straight"),
                                "Straight-through row was cut into a corner: " + label);
                        world.change(blocker, Blocks.AIR.defaultBlockState());
                        require(shape(world.getBlockState(BlockPos.ZERO)).equals(expected),
                                "Removing blocker did not restore the corner: " + label);
                        edits += 2;
                        world.change(neighbour, state(material, turn, opposite(half), false));
                        require(shape(world.getBlockState(BlockPos.ZERO)).equals("straight"),
                                "Opposite halves joined: " + label);
                        edits++;
                    }
                    for (Profile incompatible : profiles) {
                        if (incompatible == profile) continue;
                        world.states.clear();
                        world.change(neighbour, state(incompatible.block, turn, half, false));
                        world.change(BlockPos.ZERO, self);
                        require(shape(world.getBlockState(BlockPos.ZERO)).equals("straight"),
                                "Different gradients/profiles joined: " + label + " / " + incompatible.name);
                        edits++;
                    }
                    // Resolve a physically transformed neighbourhood, not just a round-trip enum.
                    for (Rotation rotation : Rotation.values()) for (Mirror mirror : Mirror.values()) {
                        BlockState resolved = withShape(self, expected);
                        world.states.clear();
                        BlockState transformedOther = state(profile.block, turn, half, false).rotate(rotation).mirror(mirror);
                        BlockPos transformedNeighbour = transform(neighbour, rotation, mirror);
                        world.change(transformedNeighbour, transformedOther);
                        Direction transformedFacing = self.rotate(rotation).mirror(mirror).getValue(BlockStateProperties.HORIZONTAL_FACING);
                        world.change(BlockPos.ZERO, place(profile.block, world, BlockPos.ZERO, transformedFacing,
                                half == Half.TOP ? Direction.DOWN : Direction.UP, .5));
                        require(world.getBlockState(BlockPos.ZERO) == resolved.rotate(rotation).mirror(mirror),
                                "Transformed corner disagrees with transformed neighbours: " + label + " " + rotation + " " + mirror);
                        transforms++;
                    }
                }
                // Aligned and reverse-aligned rows never turn; vertical changes never invent a corner.
                for (Direction row : new Direction[]{facing, facing.getOpposite()}) {
                    world.states.clear();
                    world.change(BlockPos.ZERO.relative(facing), state(profile.block, row, half, false));
                    world.change(BlockPos.ZERO, self);
                    world.change(BlockPos.ZERO.above(), state(profile.block, facing.getClockWise(), half, false));
                    require(shape(world.getBlockState(BlockPos.ZERO)).equals("straight"), "Aligned/vertical row formed a corner");
                    edits++;
                }
                // An allowed front join takes precedence; its row blocker permits a back join instead.
                world.states.clear();
                Direction turn = facing.getCounterClockWise();
                world.change(BlockPos.ZERO.relative(facing), state(profile.block, turn, half, false));
                world.change(BlockPos.ZERO.relative(facing.getOpposite()), state(profile.block, turn, half, false));
                world.change(BlockPos.ZERO, place(profile.block, world, BlockPos.ZERO, facing,
                        half == Half.TOP ? Direction.DOWN : Direction.UP, .5));
                require(shape(world.getBlockState(BlockPos.ZERO)).equals("inner_left"), "Front/back priority changed");
                world.change(BlockPos.ZERO.relative(turn.getOpposite()), state(profile.otherMaterial, facing, half, false));
                require(shape(world.getBlockState(BlockPos.ZERO)).equals("outer_left"), "Blocked inner did not consider the outer join");
                edits += 2;
            }
        }
        System.out.println("ERYDON_PITCHED_CORNERS_OK: profiles=5 joins=" + joins + " edits=" + edits
                + " transformedNeighbourhoods=" + transforms + " clickPlacements=" + placements);
    }

    private static BlockBehaviour.Properties settings() { return BlockBehaviour.Properties.ofFullCopy(Blocks.STONE); }
    private static BlockBehaviour.Properties glass() { return BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS); }
    private static Half opposite(Half half) { return half == Half.TOP ? Half.BOTTOM : Half.TOP; }
    private static BlockState state(Block block, Direction facing, Half half, boolean water) {
        return block.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, facing)
                .setValue(BlockStateProperties.HALF, half).setValue(BlockStateProperties.WATERLOGGED, water);
    }
    private static BlockState withShape(BlockState state, String name) {
        String key = name.toUpperCase(java.util.Locale.ROOT);
        if (state.getBlock() instanceof SlopeBlock) return state.setValue(SlopeBlock.SHAPE, SlopeBlock.SlopeShape.valueOf(key));
        if (state.getBlock() instanceof ShallowSlopeBlock) return state.setValue(ShallowSlopeBlock.SHAPE, ShallowSlopeBlock.SlopeShape.valueOf(key));
        return state.setValue(SlopeSteepBlock.SHAPE, SlopeSteepBlock.SlopeShape.valueOf(key));
    }
    private static String shape(BlockState state) {
        if (state.getBlock() instanceof SlopeBlock) return state.getValue(SlopeBlock.SHAPE).getSerializedName();
        if (state.getBlock() instanceof ShallowSlopeBlock) return state.getValue(ShallowSlopeBlock.SHAPE).getSerializedName();
        return state.getValue(SlopeSteepBlock.SHAPE).getSerializedName();
    }
    private static BlockState place(Block block, TestWorld world, BlockPos pos, Direction facing, Direction side, double hitY) {
        return block.getStateForPlacement(new DirectionalPlaceContext(world, pos, facing, ItemStack.EMPTY, side) {
            @Override public Direction getHorizontalDirection() { return facing.getOpposite(); }
            @Override public Vec3 getClickLocation() { return new Vec3(pos.getX() + .5, pos.getY() + hitY, pos.getZ() + .5); }
        });
    }
    private static BlockPos transform(BlockPos pos, Rotation rotation, Mirror mirror) {
        BlockPos turned = pos.rotate(rotation);
        return switch (mirror) {
            case NONE -> turned;
            case LEFT_RIGHT -> new BlockPos(turned.getX(), turned.getY(), -turned.getZ());
            case FRONT_BACK -> new BlockPos(-turned.getX(), turned.getY(), turned.getZ());
        };
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
    private record Profile(String name, Block block, Block otherMaterial) {}

    /** In-memory notifications still invoke each real block's neighbour-update callback. */
    static final class TestWorld extends ServerLevel {
        Map<BlockPos, BlockState> states;
        boolean water;
        private TestWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos pos) { return water ? Fluids.WATER.getSource(false) : Fluids.EMPTY.defaultFluidState(); }
        @Override public void scheduleTick(BlockPos pos, Fluid fluid, int delay) {}
        void change(BlockPos pos, BlockState state) {
            if (state.isAir()) states.remove(pos); else states.put(pos.immutable(), state);
            ArrayDeque<BlockPos> changed = new ArrayDeque<>();
            changed.add(pos.immutable());
            int updates = 0;
            while (!changed.isEmpty()) {
                BlockPos source = changed.remove();
                for (Direction direction : Direction.values()) {
                    BlockPos target = source.relative(direction);
                    BlockState before = getBlockState(target);
                    if (!(before.getBlock() instanceof SlopeBlock || before.getBlock() instanceof ShallowSlopeBlock
                            || before.getBlock() instanceof SlopeSteepBlock)) continue;
                    BlockState after = before.updateShape(direction.getOpposite(),
                            getBlockState(source), this, target, source);
                    if (before != after) { states.put(target.immutable(), after); changed.add(target); }
                    require(++updates < 256, "Neighbour callbacks did not settle");
                }
            }
        }
    }
}
