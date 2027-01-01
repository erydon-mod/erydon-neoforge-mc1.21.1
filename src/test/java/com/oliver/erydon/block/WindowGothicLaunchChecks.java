package com.oliver.erydon.block;

import com.oliver.erydon.block.WindowFrenchGeorgianBlock.SillSide;
import com.oliver.erydon.client.model.GothicWindowRenderingLaunchChecks;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;

import static com.oliver.erydon.block.WindowGothicBlock.*;

public final class WindowGothicLaunchChecks {
    private WindowGothicLaunchChecks() {}

    public static void run() throws Exception {
        var block = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "gothic_window_layout_test"),
                new WindowGothicBlock(BlockBehaviour.Properties.of().noOcclusion().dynamicShape()));
        var states = block.getStateDefinition().getPossibleStates();
        require(states.size() == 288, "Unexpected Gothic state count");
        for (var state : states) {
            var saved = NbtUtils.writeBlockState(state);
            require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved) == state,
                    "Gothic window NBT failed to round-trip");
            for (var mirror : Mirror.values()) {
                var reflected = state.mirror(mirror);
                require(block.mirror(reflected, mirror) == state, "Mirror changed the original window");
                if (secondaryFacing(state) != null) {
                    require(secondaryFacing(reflected) == mirror.mirror(secondaryFacing(state)), "Wrong mirrored corner");
                }
            }
            require(block.rotate(state.rotate(Rotation.CLOCKWISE_90),
                    Rotation.COUNTERCLOCKWISE_90) == state, "Rotation changed window");
            require(layout(state, null, null).topRail() == Wing.NONE, "Detached window has a floating rail");
        }
        for (Direction face : Direction.Plane.HORIZONTAL) {
            for (Join join : Join.values()) {
                exercise(block, block.defaultBlockState().setValue(FACING, face).setValue(JOIN, join).setValue(OPEN, true));
            }
            placement(block, face);
        }
        cluster(block);
        GothicWindowRenderingLaunchChecks.run(block);
        System.out.println("ERYDON_GOTHIC_WINDOW_OK states=288 facings=4 joins=4 steppedRails=both cluster=turn");
    }

    private static void exercise(WindowGothicBlock block, BlockState state) throws Exception {
        var world = WindowFrenchGeorgianLaunchProbe.world();
        BlockPos p = new BlockPos(15, 64, 15);
        Direction face = state.getValue(FACING);
        Direction right = face.getClockWise();
        boolean corner = secondaryFacing(state) != null;
        world.states.put(p, state);
        require(layout(state, world, p).top() && layout(state, world, p).bottom(), "Missing isolated head");
        require(layout(state, world, p).topRail() == Wing.NONE, "A single head has an open rail");
        world.states.put(p.below(), state);
        world.states.put(p.below(2), state);
        for (int sides = 0; sides < 4; sides++) {
            for (int sign : new int[]{-1, 1}) {
                BlockPos other = p.below().relative(right, sign);
                if ((sides & (sign == -1 ? 1 : 2)) == 0) world.states.remove(other);
                else world.states.put(other, state.setValue(JOIN, Join.HINGE_LEFT));
            }
            Wing wing = corner || sides == 3 ? Wing.NONE
                    : sides == 1 ? Wing.LH : sides == 2 ? Wing.RH
                    : state.getValue(JOIN) == Join.HINGE_LEFT ? Wing.LH : Wing.RH;
            Layout head = layout(state, world, p), leaf = layout(state, world, p.below());
            require(head.top() && !head.bottom() && head.wing() == Wing.NONE && head.topRail() == wing,
                    "Head must follow the panel directly below it");
            require(!leaf.top() && !leaf.bottom() && leaf.wing() == wing && leaf.topRail() == Wing.NONE,
                    "Unexpected moving panel");
            VoxelShape cap = block.getCollisionShape(state, world, p, CollisionContext.empty());
            VoxelShape middle = block.getCollisionShape(state, world, p.below(), CollisionContext.empty());
            require(cap == block.getCollisionShape(state, world, p, CollisionContext.empty()), "Rebuilt cap shape");
            require(contains(cap, face, 8, 4, 2), "Open head is missing its fixed plane");
            if (wing != Wing.NONE) {
                double x = wing == Wing.LH ? 14.5 : 1.5;
                require(contains(cap, face, x, 1, 12) && !contains(cap, face, x, 2, 12)
                        && contains(middle, face, x, 8, 12), "Turned leaf and top rail disagree");
            } else if (!corner) {
                require(middle.isEmpty() && !state.getShape(world, p.below(), CollisionContext.empty()).isEmpty(),
                        "An open centre must be passable and selectable");
                require(block.getOcclusionShape(state, world, p.below()).isEmpty(), "Open centre hides its neighbour");
            } else {
                require(contains(middle, face, secondaryFacing(state) == right ? 14 : 2, 8, 2)
                        && !contains(middle, face, 8, 8, 2), "Open corner must keep just its post");
            }
        }
        BlockPos foot = p.below(2);
        require(contains(block.getCollisionShape(state, world, foot, CollisionContext.empty()), face, 8, .5, 2),
                "Missing threshold");
        require(!contains(block.getCollisionShape(state.setValue(SILL_SIDE, SillSide.NONE), world, foot,
                CollisionContext.empty()), face, 8, .5, 2), "No-sill opening has an obstruction");
        var sill = state.getShape(world, foot, CollisionContext.empty());
        require(contains(sill, face, 8, .2, -1) && contains(sill, face, 8, -.85, -2.24)
                && !contains(sill, face, 8, .8, -1), "Gothic sill outline changed");
    }

    private static void placement(WindowGothicBlock block, Direction face) throws Exception {
        var world = WindowFrenchGeorgianLaunchProbe.world();
        var p = new BlockPos(15, 64, 15);
        var state = block.defaultBlockState().setValue(FACING, face).setValue(JOIN, Join.HINGE_RIGHT)
                .setValue(GLASS, WindowArchBlock.Glass.TWO_WAY).setValue(OPEN, true).setValue(SILL_SIDE, SillSide.INWARD);
        world.states.put(p, state);
        Direction right = face.getClockWise();
        for (Direction d : new Direction[]{right, Direction.UP}) {
            var ctx = new DirectionalPlaceContext(world, p.relative(d), face.getOpposite(), new ItemStack(Items.STONE), d);
            require(block.getStateForPlacement(ctx) == state, "An extension did not inherit its settings");
        }
        var corner = new DirectionalPlaceContext(world, p, right.getOpposite(), new ItemStack(Items.STONE), right);
        require(block.getStateForPlacement(corner) == state.setValue(JOIN, Join.CORNER_RIGHT), "Turn rejected on a free end");
        world.states.put(p.relative(right), state);
        require(block.getStateForPlacement(corner) == null, "Interior T junction allowed");
    }

    private static void cluster(WindowGothicBlock block) throws Exception {
        var world = WindowFrenchGeorgianLaunchProbe.world();
        var p = new BlockPos(15, 64, 15);
        var plain = block.defaultBlockState();
        var turn = plain.setValue(JOIN, Join.CORNER_RIGHT);
        var changed = turn.setValue(OPEN, true).setValue(SILL_SIDE, SillSide.NONE).setValue(GLASS, WindowArchBlock.Glass.TWO_WAY);
        world.states.put(p, changed);
        world.states.put(p.west(), plain);
        world.states.put(p.south(), plain.setValue(FACING, Direction.EAST));
        world.states.put(p.south().above(), plain.setValue(FACING, Direction.EAST));
        world.states.put(p.north(), plain);
        block.onPlace(changed, world, p, turn, true);
        for (var q : new BlockPos[]{p.west(), p.south(), p.south().above()}) {
            BlockState s = world.getBlockState(q);
            require(s.getValue(OPEN) && s.getValue(SILL_SIDE) == SillSide.NONE && s.getValue(GLASS) == WindowArchBlock.Glass.TWO_WAY,
                    "Connected control failed through corner");
        }
        require(world.getBlockState(p.north()) == plain, "Parallel window behind the turn was changed");
        world.states.put(p.west(), plain);
        var result = ClusterRecalcSafety.run(world, () -> block.recalcCluster(world, p));
        require(result.recalculated() && result.positions().size() == 4 && world.getBlockState(p.west()).getValue(OPEN),
                "Cluster recalc missed an arm");
    }

    static boolean contains(VoxelShape shape, Direction face, double x, double y, double z) {
        for (int i = 0; i < ((face.get2DDataValue() + 2) & 3); i++) {
            double next = 16 - z;
            z = x;
            x = next;
        }
        for (var box : shape.toAabbs()) if (box.contains(x / 16, y / 16, z / 16)) return true;
        return false;
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
