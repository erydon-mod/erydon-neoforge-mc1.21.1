package com.oliver.erydon.axiom;

import com.oliver.erydon.ModBlocks;
import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.client.ErydonBlockPick;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;

import java.util.HashSet;
import java.util.List;
import java.util.function.Consumer;

final class CornicePickFixture {
    private CornicePickFixture() {}

    private static List<BlockState> parts() {
        return List.of(ModBlocks.AGANITE_CORNICE_MODERN.defaultBlockState().setValue(CorniceBlock.FACING, Direction.NORTH),
                ModBlocks.GLACIUM_CORNICE_GEORGIAN.defaultBlockState().setValue(CorniceBlock.FACING, Direction.WEST));
    }

    static void seed(ServerLevel world, BlockPos pos) {
        CorniceAssembly.replace(world, pos, new CorniceAssembly.Contents(parts(), null));
    }

    static void verify(BlockGetter world, BlockPos pos, Rotation rotation, Consumer<String> problem) {
        var expected = parts().stream().map(state -> state.rotate(rotation)).toList();
        var actual = CorniceAssembly.contents(world, pos).parts();
        if (!expected.equals(actual)) {
            problem.accept("Two-cornice assembly at " + pos + " expected " + expected + " got " + actual);
            return;
        }
        var seen = new HashSet<BlockState>();
        for (int x = 1; x < 16; x += 2) for (int z = 1; z < 16; z += 2) {
            Vec3 above = new Vec3(pos.getX() + x/16.0, pos.getY() + 1.5, pos.getZ() + z/16.0);
            var hit = ErydonBlockPick.cornicePart(world, pos, above, new Vec3(0, -1, 0));
            if (hit != null) seen.add(hit);
        }
        if (!seen.containsAll(expected)) problem.accept("Could not pick both cornices inside the shared cell at " + pos);
    }
}
