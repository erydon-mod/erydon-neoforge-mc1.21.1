package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.block.CorniceConnections;
import com.oliver.erydon.migration.ErydonIdMigration;
import com.oliver.erydon.util.ErydonIdNaming;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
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

public final class CorniceBakedModel implements BakedModel, FabricBakedModel {
    private static final String MODEL_ROOT = "block/cornice/";

    private final BakedModel wrapped;
    private final TextureAtlasSprite particle;
    private final CorniceFittedCache fittedQuads;
    private final List<BakedQuad> profileVolumes;
    private volatile List<BakedQuad> straightQuads;

    public CorniceBakedModel(BakedModel wrapped) {
        this(wrapped, new CorniceFittedCache());
    }

    CorniceBakedModel(BakedModel wrapped, CorniceFittedCache fittedQuads) {
        this(wrapped, fittedQuads, null);
    }

    CorniceBakedModel(BakedModel wrapped, CorniceFittedCache fittedQuads, List<BakedQuad> profileVolumes) {
        this.wrapped = wrapped;
        this.particle = wrapped.getParticleIcon();
        this.fittedQuads = fittedQuads;
        this.profileVolumes = profileVolumes == null ? null : List.copyOf(profileVolumes);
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
        if (!(state.getBlock() instanceof CorniceBlock)
                || !state.hasProperty(CorniceBlock.FACING)
                || !state.hasProperty(CorniceBlock.SHAPE)) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId == null || !Erydon.MOD_ID.equals(blockId.getNamespace())) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        Style style = styleForBlockPath(blockId.getPath());
        if (style == null) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        if (style != Style.ROMANESQUE && state.getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.OUTER_CORNER) {
            var material = RendererAccess.INSTANCE.getRenderer().materialFinder().find();
            for (BakedQuad quad : outer(blockId.getPath(), state.getValue(CorniceBlock.FACING)))
                context.getEmitter().fromVanilla(quad, material, null)
                        .tag(CopingTexturePlane.corniceTag(quad.getDirection())).emit();
            return;
        }
        var components = CorniceConnections.components(view, state, pos);
        if (state.getValue(CorniceBlock.SHAPE).isAngled()
                || components.stream().anyMatch(component -> component.joinedStart() || component.joinedEnd())) {
            var material = RendererAccess.INSTANCE.getRenderer().materialFinder().find();
            for (BakedQuad quad : fitted(blockId.getPath(), components)) {
                context.getEmitter().fromVanilla(quad, material, null)
                        .tag(CopingTexturePlane.corniceTag(quad.getDirection())).emit();
            }
            return;
        }

        int rotation = rotationForFacing(state.getValue(CorniceBlock.FACING));
        switch (state.getValue(CorniceBlock.SHAPE)) {
            case STRAIGHT -> emit(context, blockId.getPath(), "straight", rotation);
            case INNER_CORNER -> emitInnerCorner(context, blockId.getPath(), style, rotation);
            case OUTER_CORNER -> emit(context, blockId.getPath(), style.outerSuffix, style.outerRotation(rotation));
        }
    }

    private List<BakedQuad> fitted(String blockPath, List<CorniceConnections.Segment> segments) {
        List<BakedQuad> cached = fittedQuads.get(blockPath, segments);
        if (cached != null) return cached;
        List<BakedQuad> source = straight(blockPath);
        List<BakedQuad> result = new ArrayList<>();
        for (var segment : segments) result.addAll(CorniceAngledGeometry.fit(source,
                profileVolumes == null ? source : profileVolumes, segment));
        cached = List.copyOf(result);
        fittedQuads.put(blockPath, segments, cached);
        return cached;
    }

    private List<BakedQuad> straight(String blockPath) {
        if (straightQuads == null) {
            BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockPath, "straight"));
            straightQuads = List.copyOf(AxiomFallbackQuads.collect(model, null, RandomSource.create(0)));
        }
        return straightQuads;
    }

    private List<BakedQuad> outer(String blockPath, Direction facing) {
        List<BakedQuad> result = fittedQuads.getOuter(blockPath, facing);
        if (result == null) {
            result = List.copyOf(CorniceOuterCornerGeometry.outer(straight(blockPath), facing));
            fittedQuads.putOuter(blockPath, facing, result);
        }
        return result;
    }

    @Override
    @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        if (!CarvedStoneModels.emitIcon(stack, context, "_cornice_romanesque")) {
            context.fallbackConsumer().accept(wrapped);
        }
    }

    private static void emitInnerCorner(RenderContext context, String blockPath, Style style, int rotation) {
        if (style == Style.MODERN || style == Style.ROMANESQUE) {
            emit(context, blockPath, "inner", rotation);
            return;
        }

        emit(context, blockPath, "straight", rotation);
        emit(context, blockPath, "straight", rotation - 90);
    }

    private static void emit(RenderContext context, String blockPath, String suffix, int degrees) {
        BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockPath, suffix));
        if (model != null) {
            emitTransformed(context, model, degrees);
        }
    }

    public static String[] modelSuffixes(String blockPath) {
        Style style = styleForBlockPath(ErydonIdMigration.legacyResourcePath(blockPath));
        if (style == null) {
            return new String[0];
        }
        return style.suffixes;
    }

    public static ResourceLocation modelId(String blockPath, String suffix) {
        String resourcePath = ErydonIdMigration.legacyResourcePath(blockPath);
        boolean aged = ErydonIdNaming.isAged(resourcePath);
        String basePath = ErydonIdNaming.withoutAged(resourcePath);
        Style style = styleForBlockPath(basePath);
        if (style == null) {
            return ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, MODEL_ROOT + basePath + "_" + suffix + (aged ? "_aged" : ""));
        }

        return ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID,
                MODEL_ROOT + style.path + "/" + basePath + "_" + suffix + (aged ? "_aged" : ""));
    }

    private static Style styleForBlockPath(String blockPath) {
        blockPath = ErydonIdMigration.legacyResourcePath(blockPath);
        if (blockPath.contains("cornice_romanesque")) return Style.ROMANESQUE;
        if (blockPath.contains("cornice_gothic")) {
            return Style.GOTHIC;
        }
        if (blockPath.contains("cornice_georgian")) {
            return Style.GEORGIAN;
        }
        if (blockPath.contains("cornice_guilloche")) {
            return Style.GUILLOCHE;
        }
        if (blockPath.contains("cornice_modern")) {
            return Style.MODERN;
        }
        return null;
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

    private enum Style {
        ROMANESQUE("romanesque", "outer", 0, new String[]{"straight", "inner", "outer", "icon"}),
        GOTHIC("gothic", "outer_corner", -90, new String[]{"straight", "outer_corner"}),
        GEORGIAN("georgian", "outer_corner", -90, new String[]{"straight", "outer_corner"}),
        GUILLOCHE("guilloche", "outer_corner", -90, new String[]{"straight", "outer_corner"}),
        MODERN("modern", "outer", 0, new String[]{"straight", "inner", "outer"});

        private final String path;
        private final String outerSuffix;
        private final int outerRotationOffset;
        private final String[] suffixes;

        Style(String path, String outerSuffix, int outerRotationOffset, String[] suffixes) {
            this.path = path;
            this.outerSuffix = outerSuffix;
            this.outerRotationOffset = outerRotationOffset;
            this.suffixes = suffixes;
        }

        private int outerRotation(int baseRotation) {
            return baseRotation + outerRotationOffset;
        }
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (!(state != null
                && state.getBlock() instanceof CorniceBlock
                && state.hasProperty(CorniceBlock.FACING)
                && state.hasProperty(CorniceBlock.SHAPE))) {
            return wrapped.getQuads(state, face, random);
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (blockId == null || !Erydon.MOD_ID.equals(blockId.getNamespace())) {
            return wrapped.getQuads(state, face, random);
        }

        Style style = styleForBlockPath(blockId.getPath());
        if (style == null) {
            return wrapped.getQuads(state, face, random);
        }

        if (style != Style.ROMANESQUE && state.getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.OUTER_CORNER)
            return face == null ? outer(blockId.getPath(), state.getValue(CorniceBlock.FACING)) : List.of();
        if (state.getValue(CorniceBlock.SHAPE).isAngled()) {
            return face == null ? fitted(blockId.getPath(), CorniceConnections.nativeComponents(state)) : List.of();
        }

        int rotation = rotationForFacing(state.getValue(CorniceBlock.FACING));
        List<BakedQuad> quads = new ArrayList<>();
        switch (state.getValue(CorniceBlock.SHAPE)) {
            case STRAIGHT -> addModelQuads(quads, blockId.getPath(), "straight", rotation, face, random);
            case INNER_CORNER -> addInnerCornerQuads(quads, blockId.getPath(), style, rotation, face, random);
            case OUTER_CORNER -> addModelQuads(quads, blockId.getPath(), style.outerSuffix, style.outerRotation(rotation), face, random);
        }
        return quads;
    }

    private static void addInnerCornerQuads(List<BakedQuad> quads,
                                            String blockPath,
                                            Style style,
                                            int rotation,
                                            Direction face,
                                            RandomSource random) {
        if (style == Style.MODERN || style == Style.ROMANESQUE) {
            addModelQuads(quads, blockPath, "inner", rotation, face, random);
            return;
        }

        addModelQuads(quads, blockPath, "straight", rotation, face, random);
        addModelQuads(quads, blockPath, "straight", rotation - 90, face, random);
    }

    private static void addModelQuads(List<BakedQuad> quads,
                                      String blockPath,
                                      String suffix,
                                      int degrees,
                                      Direction face,
                                      RandomSource random) {
        BakedModel model = NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockPath, suffix));
        AxiomFallbackQuads.add(quads, model, degrees, face, random, true);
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
