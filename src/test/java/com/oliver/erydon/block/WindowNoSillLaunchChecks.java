package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.DirectionalPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;

import static com.oliver.erydon.block.WindowArchBlock.*;

/** Persisted arch controls, real shapes and cluster operations in the existing isolated launch probe. */
public final class WindowNoSillLaunchChecks {
    private WindowNoSillLaunchChecks() { }

    public static void run() throws Exception {
        var block = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "aganite_window_arch"),
                new WindowArchBlock(BlockBehaviour.Properties.of()));
        require(block.defaultBlockState().getValue(SILL_ENABLED), "Old arch windows must retain the sill by default");
        require(block.getStateDefinition().getPossibleStates().size() == 768, "Unexpected arch state expansion");
        int states = 0, clusters = 0;
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            var saved = NbtUtils.writeBlockState(state);
            require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved) == state,
                    "Arch sill visibility did not survive persistence");
            if (state.getValue(SILL_ENABLED)) {
                saved.getCompound("Properties").remove("sill_enabled");
                require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved) == state,
                        "A published arch state without sill_enabled lost its original appearance");
            } else {
                BlockState frameOnly = state.setValue(SILL, false).setValue(SILL_ENABLED, true);
                VoxelShape expected = block.getCollisionShape(frameOnly, null, BlockPos.ZERO, null);
                same(block.getCollisionShape(state, null, BlockPos.ZERO, null), expected,
                        "No-sill Arch collision differs from its native jamb feet/opening");
                same(state.getShape(null, BlockPos.ZERO, null), expected,
                        "No-sill Arch outline differs from its native jamb feet/opening");
                VoxelShape particles = expected.isEmpty() ? expected : Shapes.create(expected.bounds());
                same(block.getBreakParticleShape(state), particles,
                        "No-sill Arch particles differ from its authored frame bounds");
            }
            require(block.getCollisionShape(state, null, BlockPos.ZERO, null)
                            == block.getCollisionShape(state, null, BlockPos.ZERO, null),
                    "Arch sill option stopped reusing cached shapes");
            require(state.getInteractionShape(null, BlockPos.ZERO).isEmpty(),
                    "Arched window replaced the face of its frame, sill or open passage");
            for (Mirror mirror : Mirror.values()) {
                BlockState mirrored = state.mirror(mirror);
                require(mirrored.getValue(SILL_ENABLED) == state.getValue(SILL_ENABLED)
                                && block.mirror(mirrored, mirror) == state,
                        "Arch mirroring changed the sill option or its reversible piece mapping");
            }
            for (Rotation rotation : Rotation.values())
                require(state.rotate(rotation).getValue(SILL_ENABLED) == state.getValue(SILL_ENABLED),
                        "Arch rotation changed the sill option");
            states++;
        }
        for (Direction facing : Direction.Plane.HORIZONTAL) for (boolean enabled : new boolean[]{false, true}) {
            var world = WindowFrenchGeorgianLaunchProbe.world();
            BlockPos anchor = new BlockPos(0, 64, 0);
            Direction right = facing.getClockWise();
            for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++)
                world.states.put(anchor.relative(right, x).above(y), block.defaultBlockState().setValue(FACING, facing)
                        .setValue(SILL_ENABLED, enabled).setValue(GLASS, Glass.TWO_WAY).setValue(OPEN, true));
            require(block.recalcCluster(world, anchor).recalculated(), "Arch cluster did not recalculate");
            require(world.states.values().stream().allMatch(s -> s.getValue(SILL_ENABLED) == enabled),
                    "Arch reflow reset the selected sill option");
            for (var entry : world.states.entrySet())
                require(entry.getValue().getValue(SILL) == (entry.getKey().getY() == anchor.getY()),
                        "Arch no-sill option corrupted automatic bottom-row metadata");
            for (Direction extension : new Direction[]{Direction.UP, right}) {
                BlockPos target = extension == Direction.UP ? anchor.above(3) : anchor.relative(right, 3);
                var context = new DirectionalPlaceContext(world, target, facing.getOpposite(),
                        new ItemStack(Items.STONE), extension);
                BlockState placed = block.getStateForPlacement(context);
                require(placed != null && placed.getValue(SILL_ENABLED) == enabled
                                && placed.getValue(GLASS) == Glass.TWO_WAY && placed.getValue(OPEN),
                        "A new arch window did not inherit its neighbour's sill/glass/open controls");
            }
            BlockState before = world.getBlockState(anchor), after = before.setValue(SILL_ENABLED, !enabled);
            world.states.put(anchor, after);
            block.onPlace(after, world, anchor, before, false);
            require(world.states.values().stream().allMatch(s -> s.getValue(SILL_ENABLED) != enabled),
                    "Arch debug edit did not synchronise the connected cluster");
            require(block.recalcCluster(world, anchor).recalculated(), "Arch reflow after debug edit failed");
            require(world.states.values().stream().allMatch(s -> s.getValue(SILL_ENABLED) != enabled
                            && s.getValue(GLASS) == Glass.TWO_WAY && s.getValue(OPEN)),
                    "Arch reflow lost sill selection or existing glass/open options");
            clusters++;
        }
        System.out.println("ERYDON_ARCH_NO_SILL_OK states=" + states + " clusters=" + clusters
                + " legacyDefault=preserved persistence=exact shapes=cached transforms=preserved inheritance+reflow+debugSync=passed");
    }

    private static VoxelShape rail(Direction facing) {
        boolean alongX = facing.getAxis() == Direction.Axis.Z;
        return Shapes.box(alongX ? 0 : 6.516 / 16, 0, alongX ? 6.516 / 16 : 0,
                alongX ? 1 : 9.484 / 16, .5 / 16, alongX ? 9.484 / 16 : 1);
    }

    private static void same(VoxelShape a, VoxelShape b, String message) {
        require(!Shapes.joinIsNotEmpty(a, b, BooleanOp.NOT_SAME), message);
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
