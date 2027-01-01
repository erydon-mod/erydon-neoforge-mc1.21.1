package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.EmptyBlockGetter;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

public class StoneFaceCullingTest {
    /** Run after Fabric has bootstrapped the actual Minecraft block states. */
    @SuppressWarnings("deprecation")
    public static void verifyPlacedStates() {
        List<BlockState> states = new ArrayList<>();
        for (Block block : List.of(new LayerBlock(BlockBehaviour.Properties.of()),
                new LayerVerticalBlock(BlockBehaviour.Properties.of()), new PostBlock(BlockBehaviour.Properties.of()),
                new VerticalSliceBlock(BlockBehaviour.Properties.of()), new HorizontalSliceBlock(BlockBehaviour.Properties.of()))) {
            states.addAll(block.getStateDefinition().getPossibleStates());
        }
        boolean enabled = Boolean.parseBoolean(System.getProperty("erydon.perf.stoneFaceCulling", "true"));
        BlockState glass = new DiaphanesBlock.Layer(BlockBehaviour.Properties.of(), Blocks.GLASS)
                .defaultBlockState().setValue(LayerBlock.LAYERS, 8);
        int joins = 0;
        for (BlockState from : states) {
            VoxelShape shape = from.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            for (Direction side : Direction.values()) {
                assertFalse(from.skipRendering(glass, side));
                for (BlockState to : states) {
                    VoxelShape other = to.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
                    assertEquals(enabled && Shapes.blockOccudes(shape, other, side),
                            from.skipRendering(to, side),
                            () -> from + " facing " + side + " against " + to);
                    joins++;
                }
            }
        }
        System.out.println("ERYDON_STONE_JOINS_OK states=" + states.size() + " joins=" + joins + " enabled=" + enabled);
    }

    @Test
    void everyCuboidJoinMatchesMinecraftFaceCoverage() {
        List<VoxelShape> shapes = new ArrayList<>();
        for (int depth = 1; depth <= 8; depth++) {
            double d = depth / 8.0;
            double inset = (1 - d) / 2;
            // All three post axes.
            shapes.add(Shapes.box(inset, 0, inset, 1-inset, 1, 1-inset));
            shapes.add(Shapes.box(0, inset, inset, 1, 1-inset, 1-inset));
            shapes.add(Shapes.box(inset, inset, 0, 1-inset, 1-inset, 1));
            for (double x : new double[]{0, 1-d}) {
                // Horizontal and vertical layers (including half slabs).
                shapes.add(Shapes.box(x, 0, 0, x+d, 1, 1));
                shapes.add(Shapes.box(0, x, 0, 1, x+d, 1));
                shapes.add(Shapes.box(0, 0, x, 1, 1, x+d));
                for (double z : new double[]{0, 1-d}) {
                    // Vertical and horizontal slices at each corner.
                    shapes.add(Shapes.box(x, 0, z, x+d, 1, z+d));
                    shapes.add(Shapes.box(x, z, 0, x+d, z+d, 1));
                    shapes.add(Shapes.box(0, x, z, 1, x+d, z+d));
                }
            }
        }
        for (VoxelShape from : shapes) {
            for (VoxelShape to : shapes) {
                for (Direction side : Direction.values()) {
                    assertEquals(Shapes.blockOccudes(from, to, side),
                            StoneFaceCulling.covered(from, to, side),
                            () -> from + " facing " + side + " against " + to);
                }
            }
        }
    }
}
