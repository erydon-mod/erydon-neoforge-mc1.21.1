package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.HandedSurroundBlock;
import com.oliver.erydon.block.SurroundBlock;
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

import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

public final class SurroundBakedModel implements BakedModel, FabricBakedModel {
    private static final String MODEL_ROOT = "block/surround/";

    private static final String[] GEORGIAN_MODEL_SUFFIXES = {
            "corbel",
            "mantel",
            "mantel_stub_lh",
            "mantel_stub_rh",
            "plinth",
            "shaft",
            "short_jamb",
            "short_mantel",
            "short_mantel_stub_lh",
            "short_mantel_stub_rh",
            "hearth",
            "hearth_stub_lh",
            "hearth_stub_rh"
    };

    private static final String[] HANDED_MODEL_SUFFIXES = {
            "corbel",
            "corbel_lh",
            "corbel_rh",
            "mantel",
            "mantel_stub_lh",
            "mantel_stub_rh",
            "plinth",
            "plinth_lh",
            "plinth_rh",
            "shaft",
            "shaft_lh",
            "shaft_rh",
            "short_jamb",
            "short_jamb_lh",
            "short_jamb_rh",
            "short_mantel",
            "short_mantel_stub_lh",
            "short_mantel_stub_rh",
            "hearth",
            "hearth_stub_lh",
            "hearth_stub_rh"
    };

    private final BakedModel wrapped;
    private final TextureAtlasSprite particle;

    public SurroundBakedModel(BakedModel wrapped) {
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
        if (!(state.getBlock() instanceof SurroundBlock)
                || !state.hasProperty(SurroundBlock.SECTION)
                || !state.hasProperty(SurroundBlock.FACING)) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        Style style = styleForBlockPath(blockId.getPath());
        if (style == null) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }

        SurroundBlock.Section section = state.getValue(SurroundBlock.SECTION);
        if (style == Style.GEORGIAN && isHanded(section.outerPiece)) {
            return;
        }

        int rotation = rotationForFacing(state.getValue(SurroundBlock.FACING));
        var outside = style == Style.ROMANESQUE ? HandedSurroundBlock.romanesqueOuter(section) : section.outerPiece;
        emitPiece(state, context, style, outside, rotation);
        emitPiece(state, context, style, section.innerPiece, rotation);
    }

    @Override
    @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        if (!CarvedStoneModels.emitIcon(stack, context, "_surround_romanesque")) {
            context.fallbackConsumer().accept(wrapped);
        }
    }

    private static void emitPiece(BlockState state,
                                  RenderContext context,
                                  Style style,
                                  SurroundBlock.PieceType piece,
                                  int rotation) {
        String suffix = suffixForPiece(style, piece);
        if (suffix != null) {
            WorldAlignedYRotation.emit(context, getModel(state, suffix), rotation);
        }
    }

    static boolean locksHorizontalUv(SurroundBlock.PieceType piece) {
        return piece != SurroundBlock.PieceType.NONE;
    }

    private static String suffixForPiece(Style style, SurroundBlock.PieceType piece) {
        if (piece == SurroundBlock.PieceType.NONE) {
            return null;
        }
        if (style != Style.GEORGIAN) {
            return piece.getSerializedName();
        }

        return switch (piece) {
            case CORBEL -> "corbel";
            case MANTEL -> "mantel";
            case MANTEL_STUB_LH -> "mantel_stub_lh";
            case MANTEL_STUB_RH -> "mantel_stub_rh";
            case PLINTH -> "plinth";
            case SHAFT -> "shaft";
            case SHORT_JAMB -> "short_jamb";
            case SHORT_MANTEL -> "short_mantel";
            case SHORT_MANTEL_STUB_LH -> "short_mantel_stub_lh";
            case SHORT_MANTEL_STUB_RH -> "short_mantel_stub_rh";
            case HEARTH -> "hearth";
            case HEARTH_STUB_LH -> "hearth_stub_lh";
            case HEARTH_STUB_RH -> "hearth_stub_rh";
            default -> null;
        };
    }

    private static boolean isHanded(SurroundBlock.PieceType piece) {
        return switch (piece) {
            case CORBEL_LH, CORBEL_RH,
                    PLINTH_LH, PLINTH_RH,
                    SHAFT_LH, SHAFT_RH,
                    SHORT_JAMB_LH, SHORT_JAMB_RH -> true;
            default -> false;
        };
    }

    private static BakedModel getModel(BlockState state, String suffix) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return NeoModels.models(Minecraft.getInstance().getModelManager()).getModel(modelId(blockId.getPath(), suffix));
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
        if (blockPath.contains("_surround_romanesque")) return Style.ROMANESQUE;
        if (blockPath.contains("_surround_georgian")) {
            return Style.GEORGIAN;
        }
        if (blockPath.contains("_surround_guilloche")) {
            return Style.GUILLOCHE;
        }
        if (blockPath.contains("_surround_gothic_ornate")) {
            return Style.GOTHIC_ORNATE;
        }
        if (blockPath.contains("_surround_modern")) {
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

    private enum Style {
        ROMANESQUE("romanesque", java.util.stream.Stream.concat(
                java.util.Arrays.stream(HANDED_MODEL_SUFFIXES), java.util.stream.Stream.of("icon")).toArray(String[]::new)),
        GEORGIAN("georgian", GEORGIAN_MODEL_SUFFIXES),
        GUILLOCHE("guilloche", HANDED_MODEL_SUFFIXES),
        GOTHIC_ORNATE("gothic_ornate", HANDED_MODEL_SUFFIXES),
        MODERN("modern", HANDED_MODEL_SUFFIXES);

        private final String path;
        private final String[] suffixes;

        Style(String path, String[] suffixes) {
            this.path = path;
            this.suffixes = suffixes;
        }
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (!(state != null
                && state.getBlock() instanceof SurroundBlock
                && state.hasProperty(SurroundBlock.SECTION)
                && state.hasProperty(SurroundBlock.FACING))) {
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

        SurroundBlock.Section section = state.getValue(SurroundBlock.SECTION);
        if (style == Style.GEORGIAN && isHanded(section.outerPiece)) {
            return List.of();
        }

        int rotation = rotationForFacing(state.getValue(SurroundBlock.FACING));
        List<BakedQuad> quads = new ArrayList<>();
        var outside = style == Style.ROMANESQUE ? HandedSurroundBlock.romanesqueOuter(section) : section.outerPiece;
        addPieceQuads(quads, state, style, outside, rotation, face, random);
        addPieceQuads(quads, state, style, section.innerPiece, rotation, face, random);
        return quads;
    }

    private static void addPieceQuads(List<BakedQuad> quads,
                                      BlockState state,
                                      Style style,
                                      SurroundBlock.PieceType piece,
                                      int rotation,
                                      Direction face,
                                      RandomSource random) {
        String suffix = suffixForPiece(style, piece);
        if (suffix != null) {
            AxiomFallbackQuads.add(quads, getModel(state, suffix), rotation, face, random,
                    locksHorizontalUv(piece));
        }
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
