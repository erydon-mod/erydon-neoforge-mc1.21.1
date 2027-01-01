package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.ColumnBlock;
import com.oliver.erydon.block.ColumnComponents;
import com.oliver.erydon.migration.ErydonIdMigration;
import com.oliver.erydon.util.ErydonIdNaming;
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

import java.util.List;
import java.util.function.Supplier;

public final class ColumnBakedModel implements BakedModel, FabricBakedModel {
    private static final String MODEL_ROOT = "block/column/";

    public static final String[] MODEL_SUFFIXES = {
            "plinth",
            "base",
            "base_narrow",
            "pillar",
            "capital",
            "capital_guilloche",
            "capital_narrow"
    };

    private static final List<String> GOTHIC_MODEL_SUFFIXES = List.of(
            "plinth",
            "base",
            "pillar",
            "capital"
    );

    private final BakedModel wrapped;
    private final TextureAtlasSprite particle;

    public ColumnBakedModel(BakedModel wrapped) {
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
        if (!(state.getBlock() instanceof ColumnBlock)
                || !state.hasProperty(ColumnBlock.PART)
                || !state.hasProperty(ColumnBlock.BASE)
                || !state.hasProperty(ColumnBlock.CAPITAL)) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        String suffix = suffixForState(state);
        BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(state, suffix));
        if (model != null) {
            WorldAlignedYRotation.emit(context, model, orientationDegrees(state));
        }
    }

    @Override
    @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        context.fallbackConsumer().accept(wrapped);
    }

    private static String suffixForState(BlockState state) {
        return ColumnComponents.suffix(state);
    }

    private static int orientationDegrees(BlockState state) {
        return ColumnComponents.orientation(state).degrees();
    }

    private static ResourceLocation modelId(BlockState state, String suffix) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return modelId(blockId.getPath(), suffix);
    }

    public static ResourceLocation modelId(String blockPath, String suffix) {
        String resourcePath = ErydonIdMigration.legacyResourcePath(blockPath);
        boolean aged = ErydonIdNaming.isAged(resourcePath);
        String basePath = ErydonIdNaming.withoutAged(resourcePath);
        String stylePath = stylePath(basePath);
        return ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID,
                MODEL_ROOT + stylePath + "/" + basePath + "_" + suffix + (aged ? "_aged" : ""));
    }

    public static List<String> modelSuffixes(String blockPath) {
        String resourcePath = ErydonIdMigration.legacyResourcePath(blockPath);
        if (resourcePath.contains("column_gothic")) {
            return GOTHIC_MODEL_SUFFIXES;
        }
        if (resourcePath.contains("column_circular")) {
            return List.of(MODEL_SUFFIXES);
        }

        return List.of(
                "plinth",
                "base",
                "base_narrow",
                "pillar",
                "capital",
                "capital_guilloche"
        );
    }

    private static String stylePath(String basePath) {
        if (basePath.contains("column_gothic")) {
            return "gothic";
        }
        if (basePath.contains("column_circular")) {
            return "circular";
        }
        return "square";
    }


    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (!(state != null
                && state.getBlock() instanceof ColumnBlock
                && state.hasProperty(ColumnBlock.PART)
                && state.hasProperty(ColumnBlock.BASE)
                && state.hasProperty(ColumnBlock.CAPITAL))) {
            return wrapped.getQuads(state, face, random);
        }

        BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(state, suffixForState(state)));
        return AxiomFallbackQuads.collectColumn(model, orientationDegrees(state), face, random);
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
