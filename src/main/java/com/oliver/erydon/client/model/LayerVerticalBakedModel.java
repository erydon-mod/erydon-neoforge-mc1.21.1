package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.LayerVerticalBlock;
import com.oliver.erydon.migration.ErydonIdMigration;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class LayerVerticalBakedModel implements BakedModel, FabricBakedModel {
    private static final String SOLID_MODEL_ROOT = "block/layer/layer/";
    private static final String GLAZING_MODEL_ROOT = "block/glazing/layer/";

    private final BakedModel wrapped;
    private final TextureAtlasSprite particle;

    public LayerVerticalBakedModel(BakedModel wrapped) {
        this.wrapped = wrapped;
        this.particle = wrapped.getParticleIcon();
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    @SuppressWarnings("removal")
    public void emitBlockQuads(BlockAndTintGetter view,
                               BlockState state,
                               BlockPos pos,
                               Supplier<RandomSource> randomSupplier,
                               RenderContext context) {
        if (!state.hasProperty(LayerVerticalBlock.LAYERS) || !state.hasProperty(LayerVerticalBlock.FACING)) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId == null || !Erydon.MOD_ID.equals(blockId.getNamespace()) || !isLayerVerticalBlock(blockId.getPath())) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        int layers = state.getValue(LayerVerticalBlock.LAYERS);
        BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockId.getPath(), layers));
        if (model != null) {
            emitTransformed(context, model, rotationForFacing(state.getValue(LayerVerticalBlock.FACING)));
        }
    }

    @Override
    @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        context.fallbackConsumer().accept(wrapped);
    }

    public static List<ResourceLocation> modelIdsForBlock(String blockPath) {
        List<ResourceLocation> ids = new ArrayList<>();
        for (int layers = 1; layers <= 8; layers++) {
            ids.add(modelId(blockPath, layers));
        }
        return ids;
    }

    public static ResourceLocation modelId(String blockPath, int layers) {
        String resourcePath = ErydonIdMigration.legacyResourcePath(blockPath);
        boolean aged = resourcePath.endsWith("_aged");
        String basePath = aged ? resourcePath.substring(0, resourcePath.length() - "_aged".length()) : resourcePath;
        String suffix = "_depth" + (layers * 2) + (aged ? "_aged" : "");
        return ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, modelRoot(basePath) + basePath + suffix);
    }

    public static boolean isLayerVerticalBlock(String path) {
        return path.contains("layer_vertical") && !path.contains("slope");
    }

    private static String modelRoot(String basePath) {
        return basePath.startsWith("glazing_") || basePath.contains("_diaphanes_") ? GLAZING_MODEL_ROOT : SOLID_MODEL_ROOT;
    }

    private static int rotationForFacing(Direction facing) {
        return switch (facing) {
            case EAST -> 90;
            case SOUTH -> 180;
            case WEST -> 270;
            default -> 0;
        };
    }

    private static void emitTransformed(RenderContext context, BakedModel model, int degrees) {
        WorldAlignedYRotation.emit(context, model, degrees);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (state == null || !state.hasProperty(LayerVerticalBlock.LAYERS) || !state.hasProperty(LayerVerticalBlock.FACING)) {
            return wrapped.getQuads(state, face, random);
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId == null || !Erydon.MOD_ID.equals(blockId.getNamespace()) || !isLayerVerticalBlock(blockId.getPath())) {
            return wrapped.getQuads(state, face, random);
        }

        BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockId.getPath(), state.getValue(LayerVerticalBlock.LAYERS)));
        List<BakedQuad> quads = new ArrayList<>();
        AxiomFallbackQuads.add(quads, model, rotationForFacing(state.getValue(LayerVerticalBlock.FACING)), face, random, true);
        return quads;
    }

    @Override
    public boolean useAmbientOcclusion() {
        return wrapped.useAmbientOcclusion();
    }

    @Override
    public boolean isGui3d() {
        return wrapped.isGui3d();
    }

    @Override
    public boolean usesBlockLight() {
        return wrapped.usesBlockLight();
    }

    @Override
    public boolean isCustomRenderer() {
        return wrapped.isCustomRenderer();
    }

    @Override
    public TextureAtlasSprite getParticleIcon() {
        return particle;
    }

    @Override
    public ItemTransforms getTransforms() {
        return wrapped.getTransforms();
    }

    @Override
    public ItemOverrides getOverrides() {
        return wrapped.getOverrides();
    }

}
