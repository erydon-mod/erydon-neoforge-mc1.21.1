package com.oliver.erydon.client.model;

import com.oliver.erydon.block.DoubleCircularColumnBlock;
import com.oliver.erydon.block.ColumnComponents;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** Renders each part of the shared circular model in its own 2x2 cell. */
public final class DoubleCircularColumnBakedModel implements BakedModel, FabricBakedModel {
    private final BakedModel wrapped;
    private final DoubleColumnMeshBaker.MaterialMeshes meshes;
    public DoubleCircularColumnBakedModel(BakedModel wrapped) { this(wrapped, null); }
    DoubleCircularColumnBakedModel(BakedModel wrapped, DoubleColumnMeshBaker.MaterialMeshes meshes) {
        this.wrapped = wrapped;
        this.meshes = meshes;
    }

    private static String suffix(BlockState state) {
        if (!(state.getBlock() instanceof DoubleCircularColumnBlock)) return null;
        return ColumnComponents.largeSuffix(state);
    }

    private static BakedModel child(BlockState state, String suffix) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        String sourcePath = path.substring(0, path.length() - "_double".length());
        return NeoModels.models(Minecraft.getInstance().getModelManager())
                .getModel(ColumnBakedModel.modelId(sourcePath, suffix));
    }

    private static int layer(BlockState state) {
        return switch (state.getValue(DoubleCircularColumnBlock.SECTION)) {
            case BASE_UPPER, CAPITAL_UPPER -> 1;
            default -> 0;
        };
    }

    @Override public boolean isVanillaAdapter() { return false; }

    @Override public void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos,
                                         Supplier<RandomSource> randomSupplier, RenderContext context) {
        emitBlockQuads(view, state, pos, randomSupplier, context, null);
    }

    void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos,
                        Supplier<RandomSource> randomSupplier, RenderContext context, SynapheiaRepeatBakedModel owner) {
        String suffix = suffix(state);
        if (suffix == null) return;
        if (meshes != null) {
            int previousLight = ColumnMeshLighting.push(view, pos);
            try {
                boolean shaft = state.getValue(DoubleCircularColumnBlock.SECTION) == DoubleCircularColumnBlock.Section.SHAFT;
                int hiddenEnds = shaft && meshes.shaftMeshes != null
                        ? DoubleColumnShaft.terrainMask(view, state, pos, context, owner) : 0;
                meshes.emit(suffix, shaft, layer(state), state.getValue(DoubleCircularColumnBlock.X),
                        state.getValue(DoubleCircularColumnBlock.Z), hiddenEnds, context);
            } finally {
                ColumnMeshLighting.restore(previousLight);
            }
            return;
        }
        BakedModel model = child(state, suffix);
        if (model == null) return;
        boolean shaft = state.getValue(DoubleCircularColumnBlock.SECTION) == DoubleCircularColumnBlock.Section.SHAFT;
        int partX = state.getValue(DoubleCircularColumnBlock.X);
        int partZ = state.getValue(DoubleCircularColumnBlock.Z);
        SpriteFinder sprites = SpriteFinder.get(Minecraft.getInstance().getModelManager()
                .getAtlas(InventoryMenu.BLOCK_ATLAS));
        int[] passCount = {1};
        for (int pass = 0; pass < passCount[0]; pass++) {
            int currentPass = pass;
            context.pushTransform(quad -> DoubleColumnSlice.transform(
                    quad, layer(state), partX, partZ, shaft,
                    currentPass, passCount, sprites.find(quad)));
            try {
                SharedGeometryChildModel.emit(context, model);
            } finally {
                context.popTransform();
            }
        }
    }

    @Override public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        context.fallbackConsumer().accept(wrapped);
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (state == null) return wrapped.getQuads(null, face, random);
        String suffix = suffix(state);
        if (suffix == null || face != null) return List.of();
        if (meshes != null) return meshes.baked(suffix,
                state.getValue(DoubleCircularColumnBlock.SECTION) == DoubleCircularColumnBlock.Section.SHAFT,
                layer(state), state.getValue(DoubleCircularColumnBlock.X), state.getValue(DoubleCircularColumnBlock.Z));
        BakedModel model = child(state, suffix);
        if (model == null) return List.of();
        boolean shaft = state.getValue(DoubleCircularColumnBlock.SECTION) == DoubleCircularColumnBlock.Section.SHAFT;
        int partX = state.getValue(DoubleCircularColumnBlock.X);
        int partZ = state.getValue(DoubleCircularColumnBlock.Z);
        List<BakedQuad> result = new ArrayList<>();
        for (Direction sourceFace : new Direction[]{null, Direction.DOWN, Direction.UP,
                Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST}) {
            for (BakedQuad quad : model.getQuads(null, sourceFace, random)) {
                result.addAll(DoubleColumnSlice.bake(quad, layer(state), partX, partZ, shaft));
            }
        }
        return result;
    }

    @Override public boolean useAmbientOcclusion() { return false; }
    @Override public boolean isGui3d() { return wrapped.isGui3d(); }
    @Override public boolean usesBlockLight() { return wrapped.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return wrapped.isCustomRenderer(); }
    @Override public TextureAtlasSprite getParticleIcon() { return wrapped.getParticleIcon(); }
    @Override public ItemTransforms getTransforms() { return wrapped.getTransforms(); }
    @Override public ItemOverrides getOverrides() { return wrapped.getOverrides(); }
}
