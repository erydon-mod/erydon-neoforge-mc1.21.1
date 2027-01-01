package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.migration.ErydonIdMigration;
import com.oliver.erydon.block.WindowArchBlock;
import net.fabricmc.fabric.api.renderer.v1.Renderer;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.material.BlendMode;
import net.fabricmc.fabric.api.renderer.v1.material.MaterialFinder;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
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

public final class WindowArchBakedModel implements BakedModel, FabricBakedModel {
    private static final String MODEL_PATH = "block/window/arch/";
    public static final ResourceLocation MIRROR_MATERIAL_MODEL = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, MODEL_PATH + "mirror_material");
    private static final Object MATERIAL_LOCK = new Object();
    private static RenderMaterial solidMaterial;
    private static RenderMaterial translucentMaterial;

    public static final String[] MODEL_SUFFIXES = {
            "single_upper",
            "multi_upper",
            "mid_upper",
            "wall",
            "glass_lower",
            "void",
            "sill"
    };

    private final BakedModel wrapped;
    private final boolean highPolish;
    private final boolean highPolishTwoWay;
    private final TextureAtlasSprite particle;
    // A wrapper belongs to one model reload, so its sprite cannot outlive the atlas.
    private volatile TextureAtlasSprite mirrorSprite;

    public WindowArchBakedModel(BakedModel wrapped) {
        this(wrapped, false);
    }

    public WindowArchBakedModel(BakedModel wrapped, boolean highPolish) {
        this(wrapped, highPolish, false);
    }

    public WindowArchBakedModel(BakedModel wrapped, boolean highPolish, boolean highPolishTwoWay) {
        this.highPolishTwoWay = highPolishTwoWay;
        this.highPolish = highPolish;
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
        if (!(state.getBlock() instanceof WindowArchBlock)
                || !state.hasProperty(WindowArchBlock.FACING)
                || !state.hasProperty(WindowArchBlock.PIECE)
                || !state.hasProperty(WindowArchBlock.OPEN)
                || !state.hasProperty(WindowArchBlock.SILL)) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        boolean splitLayers = pushSplitLayerTransform(context, state);
        try {
            int rotation = rotationForFacing(state.getValue(WindowArchBlock.FACING));
            WindowArchBlock.Piece piece = state.getValue(WindowArchBlock.PIECE);

            switch (piece) {
                case UPPER_SINGLE -> emit(state, context, "single_upper", rotation);
                case UPPER_LEFT -> emit(state, context, "multi_upper", rotation);
                case UPPER_MID -> emit(state, context, "mid_upper", rotation);
                case UPPER_RIGHT -> emit(state, context, "multi_upper", rotation + 180);
                case LOWER_SINGLE -> emitLowerSingle(state, context, rotation);
                case LOWER_LEFT -> emitLowerLeft(state, context, rotation);
                case LOWER_RIGHT -> emitLowerRight(state, context, rotation);
                case LOWER_GLASS -> emit(state, context, state.getValue(WindowArchBlock.OPEN) ? "void" : "glass_lower", rotation);
            }

            if (state.getValue(WindowArchBlock.SILL) && state.getValue(WindowArchBlock.SILL_ENABLED)) {
                emit(state, context, "sill", rotation);
            }
        } finally {
            if (splitLayers) {
                context.popTransform();
            }
        }
    }

    @Override
    @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        context.fallbackConsumer().accept(wrapped);
    }

    private static void emitLowerSingle(BlockState state, RenderContext context, int rotation) {
        emit(state, context, "wall", rotation);
        if (!state.getValue(WindowArchBlock.OPEN)) {
            emit(state, context, "glass_lower", rotation);
        }
        emit(state, context, "wall", rotation + 180);
    }

    private static void emitLowerLeft(BlockState state, RenderContext context, int rotation) {
        emit(state, context, "wall", rotation);
        if (!state.getValue(WindowArchBlock.OPEN)) {
            emit(state, context, "glass_lower", rotation);
        }
    }

    private static void emitLowerRight(BlockState state, RenderContext context, int rotation) {
        if (!state.getValue(WindowArchBlock.OPEN)) {
            emit(state, context, "glass_lower", rotation);
        }
        emit(state, context, "wall", rotation + 180);
    }

    private static void emit(BlockState state, RenderContext context, String suffix, int degrees) {
        BakedModel model = getModel(state, suffix);
        if (model != null) {
            emitTransformed(context, model, degrees);
        }
    }

    private static BakedModel getModel(BlockState state, String suffix) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId == null || !Erydon.MOD_ID.equals(blockId.getNamespace())) {
            return null;
        }

        return NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockId.getPath(), suffix));
    }

    public static ResourceLocation modelId(String blockPath, String suffix) {
        String resourcePath = ErydonIdMigration.legacyResourcePath(blockPath);
        boolean aged = resourcePath.endsWith("_aged");
        String basePath = aged ? resourcePath.substring(0, resourcePath.length() - "_aged".length()) : resourcePath;
        return ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, MODEL_PATH + basePath + "_" + suffix + (aged ? "_aged" : ""));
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
        WorldAlignedYRotation.emit(context, model, degrees, true);
    }

    private boolean pushSplitLayerTransform(RenderContext context, BlockState state) {
        if (!ensureMaterials()) {
            return false;
        }

        WindowArchBlock.Glass glass = state.getValue(WindowArchBlock.GLASS);
        Direction outside = state.getValue(WindowArchBlock.FACING);
        TextureAtlasSprite mirror = glass.isTwoWay() ? mirrorSprite() : null;
        RenderMaterial stone = solidMaterial;
        RenderMaterial mirrorMaterial = highPolishTwoWay
                && com.oliver.erydon.client.ErydonHighPolishStatus.supportedGlassShaderInUse()
                ? translucentMaterial : solidMaterial;
        context.pushTransform(quad -> {
            // The child rotation runs before this transform, including the 180-degree right upper.
            applyGlassFinish(quad, glass, outside, mirror, solidMaterial, translucentMaterial, stone, mirrorMaterial);
            return true;
        });
        return true;
    }

    static void applyGlassFinish(MutableQuadView quad, WindowArchBlock.Glass glass, Direction outside,
                                 TextureAtlasSprite mirror, RenderMaterial solid, RenderMaterial translucent) {
        applyGlassFinish(quad, glass, outside, mirror, solid, translucent, solid);
    }

    static void applyGlassFinish(MutableQuadView quad, WindowArchBlock.Glass glass, Direction outside,
                                 TextureAtlasSprite mirror, RenderMaterial solid, RenderMaterial translucent, RenderMaterial stone) {
        applyGlassFinish(quad, glass, outside, mirror, solid, translucent, stone, solid);
    }

    static void applyGlassFinish(MutableQuadView quad, WindowArchBlock.Glass glass, Direction outside,
                                 TextureAtlasSprite mirror, RenderMaterial solid, RenderMaterial translucent,
                                 RenderMaterial stone, RenderMaterial mirrorMaterial) {
        if (glass.mirrorsFace(outside, quad.lightFace(), quad.colorIndex())) {
            quad.spriteBake(mirror, MutableQuadView.BAKE_LOCK_UV);
            quad.colorIndex(-1);
            quad.material(mirrorMaterial);
        } else {
            quad.material(quad.colorIndex() == 0 ? translucent : quad.colorIndex() < 0 ? stone : solid);
        }
    }

    private TextureAtlasSprite mirrorSprite() {
        TextureAtlasSprite sprite = mirrorSprite;
        if (sprite == null) {
            sprite = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(MIRROR_MATERIAL_MODEL).getParticleIcon();
            mirrorSprite = sprite;
        }
        return sprite;
    }

    private static boolean ensureMaterials() {
        if (solidMaterial != null && translucentMaterial != null) {
            return true;
        }

        Renderer renderer = RendererAccess.INSTANCE.getRenderer();
        if (renderer == null) {
            return false;
        }

        synchronized (MATERIAL_LOCK) {
            if (solidMaterial == null || translucentMaterial == null) {
                MaterialFinder finder = renderer.materialFinder();
                solidMaterial = finder.clear().blendMode(BlendMode.SOLID).find();
                translucentMaterial = finder.clear().blendMode(BlendMode.TRANSLUCENT).find();
            }
        }

        return true;
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (!(state != null
                && state.getBlock() instanceof WindowArchBlock
                && state.hasProperty(WindowArchBlock.FACING)
                && state.hasProperty(WindowArchBlock.PIECE)
                && state.hasProperty(WindowArchBlock.OPEN)
                && state.hasProperty(WindowArchBlock.SILL))) {
            return wrapped.getQuads(state, face, random);
        }

        int rotation = rotationForFacing(state.getValue(WindowArchBlock.FACING));
        WindowArchBlock.Piece piece = state.getValue(WindowArchBlock.PIECE);
        List<BakedQuad> quads = new ArrayList<>();

        switch (piece) {
            case UPPER_SINGLE -> addQuads(quads, state, "single_upper", rotation, face, random);
            case UPPER_LEFT -> addQuads(quads, state, "multi_upper", rotation, face, random);
            case UPPER_MID -> addQuads(quads, state, "mid_upper", rotation, face, random);
            case UPPER_RIGHT -> addQuads(quads, state, "multi_upper", rotation + 180, face, random);
            case LOWER_SINGLE -> addLowerSingleQuads(quads, state, rotation, face, random);
            case LOWER_LEFT -> addLowerLeftQuads(quads, state, rotation, face, random);
            case LOWER_RIGHT -> addLowerRightQuads(quads, state, rotation, face, random);
            case LOWER_GLASS -> addQuads(quads, state, state.getValue(WindowArchBlock.OPEN) ? "void" : "glass_lower", rotation, face, random);
        }

        if (state.getValue(WindowArchBlock.SILL) && state.getValue(WindowArchBlock.SILL_ENABLED)) {
            addQuads(quads, state, "sill", rotation, face, random);
        }
        WindowArchBlock.Glass glass = state.getValue(WindowArchBlock.GLASS);
        if (glass.isTwoWay()) {
            TextureAtlasSprite mirror = mirrorSprite();
            Direction outside = state.getValue(WindowArchBlock.FACING);
            for (int i = 0; i < quads.size(); i++) {
                BakedQuad quad = quads.get(i);
                if (glass.mirrorsFace(outside, quad.getDirection(), quad.getTintIndex())) {
                    quads.set(i, mirrorQuad(quad, mirror));
                }
            }
        }
        return quads;
    }

    static BakedQuad mirrorQuad(BakedQuad quad, TextureAtlasSprite mirror) {
        int[] data = quad.getVertices().clone();
        TextureAtlasSprite original = quad.getSprite();
        for (int vertex = 0; vertex < 4; vertex++) {
            int offset = vertex * 8;
            float u = Float.intBitsToFloat(data[offset + 4]);
            float v = Float.intBitsToFloat(data[offset + 5]);
            data[offset + 4] = Float.floatToRawIntBits(mirror.getU(
                    (u - original.getU0()) / (original.getU1() - original.getU0())));
            data[offset + 5] = Float.floatToRawIntBits(mirror.getV(
                    (v - original.getV0()) / (original.getV1() - original.getV0())));
        }
        return new BakedQuad(data, -1, quad.getDirection(), mirror, quad.isShade());
    }

    private static void addLowerSingleQuads(List<BakedQuad> quads,
                                            BlockState state,
                                            int rotation,
                                            Direction face,
                                            RandomSource random) {
        addQuads(quads, state, "wall", rotation, face, random);
        if (!state.getValue(WindowArchBlock.OPEN)) {
            addQuads(quads, state, "glass_lower", rotation, face, random);
        }
        addQuads(quads, state, "wall", rotation + 180, face, random);
    }

    private static void addLowerLeftQuads(List<BakedQuad> quads,
                                          BlockState state,
                                          int rotation,
                                          Direction face,
                                          RandomSource random) {
        addQuads(quads, state, "wall", rotation, face, random);
        if (!state.getValue(WindowArchBlock.OPEN)) {
            addQuads(quads, state, "glass_lower", rotation, face, random);
        }
    }

    private static void addLowerRightQuads(List<BakedQuad> quads,
                                           BlockState state,
                                           int rotation,
                                           Direction face,
                                           RandomSource random) {
        if (!state.getValue(WindowArchBlock.OPEN)) {
            addQuads(quads, state, "glass_lower", rotation, face, random);
        }
        addQuads(quads, state, "wall", rotation + 180, face, random);
    }

    private static void addQuads(List<BakedQuad> quads,
                                 BlockState state,
                                 String suffix,
                                 int degrees,
                                 Direction face,
                                 RandomSource random) {
        AxiomFallbackQuads.addWithState(quads, getModel(state, suffix), state, degrees, face, random, true);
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
