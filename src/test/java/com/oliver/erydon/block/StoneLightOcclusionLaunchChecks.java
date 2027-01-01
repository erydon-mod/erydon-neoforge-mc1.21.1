package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.LightEngine;
import net.minecraft.world.level.lighting.ChunkSkyLightSources;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.level.lighting.LevelLightEngine;

import java.util.function.BiConsumer;

final class StoneLightOcclusionLaunchChecks {
    private static final BlockPos LAMP = new BlockPos(8, 66, 8);
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();

    private StoneLightOcclusionLaunchChecks() {
    }

    static void run() {
        var slab = register("stone_slab", new SlabBlock(settings()));
        var diaphanes = register("white_diaphanes_slab", new SlabBlock(settings()));
        var layer = register("stone_layer", new LayerBlock(settings()));
        var multiface = register("stone_multiface", new LayerMultifaceBlock(settings()));
        var vertical = register("stone_vertical_layer", new LayerVerticalBlock(settings()));
        var slice = register("stone_slice", new HorizontalSliceBlock(settings()));
        var post = register("stone_post", new PostBlock(settings()));
        var ceiling = register("stone_ceiling", new CeilingBlock(settings()));
        var slope = register("stone_slope", new SlopeBlock(settings()));
        var shallow = register("stone_shallow", new ShallowSlopeBlock(settings(), ShallowSlopeBlock.Variant.LOWER));
        var steep = register("stone_steep", new SlopeSteepBlock(settings(), SlopeSteepBlock.Variant.LOWER));
        var ektabron = register("stone_ektabron", new EktabronBlock(settings()));

        check(AIR, Direction.UP, 13);
        check(slab.setValue(SlabBlock.TYPE, SlabType.TOP), Direction.UP, 0);
        check(slab.setValue(SlabBlock.TYPE, SlabType.BOTTOM).setValue(BlockStateProperties.WATERLOGGED, true), Direction.DOWN, 0);
        check(diaphanes.setValue(SlabBlock.TYPE, SlabType.DOUBLE), Direction.UP, 13);
        check(layer.setValue(LayerBlock.TOP, true), Direction.UP, 0);
        check(layer.setValue(BlockStateProperties.WATERLOGGED, true), Direction.UP, 0);
        check(multiface, Direction.EAST, 13);
        check(multiface.setValue(LayerMultifaceBlock.EAST, true), Direction.EAST, 0);
        check(multiface.setValue(LayerMultifaceBlock.EAST, true).setValue(LayerMultifaceBlock.WEST, true)
                .setValue(BlockStateProperties.LAYERS, 4), Direction.UP, 0);
        check(vertical.setValue(LayerVerticalBlock.FACING, Direction.WEST), Direction.EAST, 0);
        check(slice, Direction.UP, 13);
        check(slice.setValue(BlockStateProperties.LAYERS, 8), Direction.UP, 0);
        check(post, Direction.SOUTH, 13);
        check(post.setValue(BlockStateProperties.LAYERS, 8), Direction.SOUTH, 0);
        check(ceiling, Direction.UP, 0);
        check(shallow, Direction.UP, 0);
        check(steep, Direction.UP, 13);
        check(ektabron.setValue(EktabronBlock.PART, EktabronLayout.partIndex(3, 0, 0)), Direction.UP, 0);
        check(ektabron.setValue(EktabronBlock.PART, EktabronLayout.partIndex(3, 1, 1)), Direction.UP, 13);

        for (Direction facing : Direction.Plane.HORIZONTAL) {
            for (Half half : Half.values()) {
                for (SlopeBlock.SlopeShape shape : SlopeBlock.SlopeShape.values()) {
                    var state = slope.setValue(SlopeBlock.FACING, facing).setValue(SlopeBlock.HALF, half)
                            .setValue(SlopeBlock.SHAPE, shape);
                    check(state, Direction.UP, 0);
                    var rotation = BlockModelRotation.by(half == Half.TOP ? 180 : 0,
                            SlopeOrientation.standard(facing, half, shape));
                    var faces = rotation.actualRotation();
                    int expected = StoneLightOcclusion.bit(faces.rotate(Direction.DOWN));
                    if (shape == SlopeBlock.SlopeShape.STRAIGHT || shape.name().startsWith("INNER")) {
                        expected |= StoneLightOcclusion.bit(faces.rotate(Direction.WEST));
                    }
                    if (shape.name().startsWith("INNER")) expected |= StoneLightOcclusion.bit(faces.rotate(Direction.SOUTH));
                    if (StoneLightOcclusion.blockedFaces(state) != expected) {
                        throw new AssertionError("Light faces differ from model rotation for " + state);
                    }
                }
            }
        }

        // Both states have the same vanilla opacity, but one closes the vertical light path.
        var tunnel = new Tunnel(slice, Direction.UP);
        expect(tunnel.sample(), 13, slice);
        var closed = slice.setValue(BlockStateProperties.LAYERS, 8);
        closed.initCache();
        if (!LightEngine.hasDifferentLightProperties(tunnel, tunnel.barrierPos, slice, closed)) {
            throw new AssertionError("Changing only the stone boundaries did not invalidate lighting");
        }
        tunnel.change(closed);
        expect(tunnel.sample(), 0, closed);
        tunnel.change(slice);
        expect(tunnel.sample(), 13, slice);
    }

    private static Block.Properties settings() {
        return Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion();
    }

    private static BlockState register(String path, Block block) {
        StoneLightOcclusion.register(path, block);
        Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon_lighting_probe", path), block);
        return block.defaultBlockState();
    }

    private static void check(BlockState state, Direction travel, int level) {
        state.initCache();
        expect(new Tunnel(state, travel).sample(), level, state);
    }

    private static void expect(int actual, int expected, BlockState state) {
        if (actual != expected) throw new AssertionError(state + " transmitted " + actual + ", expected " + expected);
    }

    private static final class Tunnel implements LightChunkGetter, LightChunk {
        private final BlockPos barrierPos;
        private final BlockPos receiver;
        private final LevelLightEngine light = new LevelLightEngine(this, true, false);
        private BlockState barrier;

        Tunnel(BlockState barrier, Direction travel) {
            this.barrier = barrier;
            barrierPos = LAMP.relative(travel);
            receiver = barrierPos.relative(travel);
            light.updateSectionStatus(SectionPos.of(LAMP), false);
            light.propagateLightSources(new ChunkPos(LAMP));
        }

        void change(BlockState state) {
            barrier = state;
            light.checkBlock(barrierPos);
        }

        int sample() {
            for (int steps = 0; light.hasLightWork(); steps++) {
                if (steps == 1_000) throw new AssertionError("Light updates did not settle");
                light.runLightUpdates();
            }
            var view = light.getLayerListener(LightLayer.BLOCK);
            if (view.getLightValue(LAMP) != 15) throw new AssertionError("Lamp did not light the tunnel");
            return view.getLightValue(receiver);
        }

        @Override public BlockGetter getLevel() { return this; }
        @Override public LightChunk getChunkForLighting(int x, int z) { return x == 0 && z == 0 ? this : null; }
        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public ChunkSkyLightSources getSkyLightSources() { throw new UnsupportedOperationException("Block light only"); }
        @Override public void findBlockLightSources(BiConsumer<BlockPos, BlockState> out) {
            out.accept(LAMP, Blocks.GLOWSTONE.defaultBlockState());
        }

        @Override public BlockState getBlockState(BlockPos pos) {
            if (pos.equals(LAMP)) return Blocks.GLOWSTONE.defaultBlockState();
            if (pos.equals(barrierPos)) return barrier;
            if (pos.equals(receiver)) return AIR;
            return Blocks.BEDROCK.defaultBlockState();
        }
    }
}
