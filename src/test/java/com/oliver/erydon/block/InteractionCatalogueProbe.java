package com.oliver.erydon.block;

import com.oliver.erydon.ModBlocks;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;

import java.io.BufferedWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.StreamSupport;

/** Standalone headless sweep. Multi-cell behaviour is tested using the individual family fixtures. */
public final class InteractionCatalogueProbe implements PreLaunchEntrypoint {
    private static final BlockPos ORIGIN = new BlockPos(0, 64, 0);
    private static final class IsolatedCell implements BlockGetter {
        BlockState state;
        public BlockState getBlockState(BlockPos pos) { return ORIGIN.equals(pos) ? state : Blocks.AIR.defaultBlockState(); }
        public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        public int getHeight() { return 384; }
        public int getMinBuildHeight() { return -64; }
    }

    @Override public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            ModBlocks.registerModBlocks();
            sweep();
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void sweep() throws Exception {
        IsolatedCell view = new IsolatedCell();
        CollisionContext context = CollisionContext.empty();
        var blocks = StreamSupport.stream(BuiltInRegistries.BLOCK.spliterator(), false)
                .filter(block -> BuiltInRegistries.BLOCK.getKey(block).getNamespace().equals("erydon"))
                .sorted(Comparator.comparing(BuiltInRegistries.BLOCK::getKey)).toList();
        if (blocks.isEmpty()) throw new AssertionError("Empty ERYDON block registry");
        long total = 0;
        Path output = Path.of("interaction-catalogue.tsv");
        try (BufferedWriter report = Files.newBufferedWriter(output)) {
            report.write("block\timplementation\tstates\tempty_outline\tempty_collision\tempty_side_override\toutline_beyond_cell\n");
            for (Block block : blocks) {
                ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
                int emptyOutline = 0, emptyCollision = 0, emptySideOverride = 0, outside = 0;
                var states = block.getStateDefinition().getPossibleStates();
                for (BlockState state : states) {
                    view.state = state;
                    try {
                        AABB outline = bounds(state.getShape(view, ORIGIN, context));
                        if (outline == null) emptyOutline++;
                        else if (extendsOutside(outline)) outside++;
                        if (bounds(state.getCollisionShape(view, ORIGIN, context)) == null) emptyCollision++;
                        if (bounds(state.getInteractionShape(view, ORIGIN)) == null) emptySideOverride++;
                    } catch (RuntimeException | AssertionError failure) {
                        throw new AssertionError("Invalid shape in " + state, failure);
                    }
                }
                report.write(id + "\t" + block.getClass().getName() + "\t" + states.size() + "\t" + emptyOutline
                        + "\t" + emptyCollision + "\t" + emptySideOverride + "\t" + outside + "\n");
                total += states.size();
            }
        }
        System.out.println("ERYDON_INTERACTION_CATALOGUE_OK blocks=" + blocks.size() + " states=" + total
                + " report=" + output.toAbsolutePath());
    }

    private static AABB bounds(VoxelShape shape) {
        if (shape.isEmpty()) return null;
        AABB b = shape.bounds();
        if (!Double.isFinite(b.minX) || !Double.isFinite(b.minY) || !Double.isFinite(b.minZ)
                || !Double.isFinite(b.maxX) || !Double.isFinite(b.maxY) || !Double.isFinite(b.maxZ)
                || b.minX >= b.maxX || b.minY >= b.maxY || b.minZ >= b.maxZ)
            throw new AssertionError("Invalid non-empty bounds " + b);
        return b;
    }

    private static boolean extendsOutside(AABB b) {
        return b.minX < -1e-6 || b.minY < -1e-6 || b.minZ < -1e-6
                || b.maxX > 1 + 1e-6 || b.maxY > 1 + 1e-6 || b.maxZ > 1 + 1e-6;
    }
}
