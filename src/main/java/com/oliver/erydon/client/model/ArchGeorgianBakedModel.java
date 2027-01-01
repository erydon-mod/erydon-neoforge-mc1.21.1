package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.ArchGeorgianBlock;
import com.oliver.erydon.block.ArchRomanesqueBlock;
import com.oliver.erydon.block.GeorgianArchLayout;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;

/** Pre-derived Georgian cells retain fixed detailing through every cluster width. */
public final class ArchGeorgianBakedModel implements BakedModel, FabricBakedModel, ArchQuadSources.Complete {
    private static final int ARRANGEMENT_COUNT = ArchRomanesqueBlock.Arrangement.values().length;
    private final BakedModel wrapped;
    // Each wrapper and its child references belong to one resource reload.
    private final Map<Block, ComponentModels> children = new ConcurrentHashMap<>();

    public ArchGeorgianBakedModel(BakedModel wrapped) { this.wrapped = wrapped; }

    public static List<String> modelSuffixes(String blockPath) { return GeorgianArchLayout.modelSuffixes(); }

    public static ResourceLocation modelId(String blockPath, String suffix) {
        return ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "block/arch/georgian/" + blockPath + "_" + suffix);
    }

    @Override public boolean isVanillaAdapter() { return false; }

    @Override @SuppressWarnings("removal")
    public void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos,
                               Supplier<RandomSource> randomSupplier, RenderContext context) {
        if (!supports(state)) { context.fallbackConsumer().accept(wrapped); return; }
        ComponentModels models = components(state.getBlock());
        if (models == null) return;
        int rotation = rotation(state.getValue(ArchRomanesqueBlock.FACING));
        for (BakedModel child : models.forState(state.getValue(ArchRomanesqueBlock.ARRANGEMENT),
                state.getValue(ArchRomanesqueBlock.WIDTH))) WorldAlignedYRotation.emit(context, child, rotation);
    }

    @Override @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        if (stack.getItem() instanceof BlockItem item && item.getBlock() instanceof ArchGeorgianBlock) {
            var models = components(item.getBlock());
            if (models != null && models.icon != null) { SharedGeometryChildModel.emit(context, models.icon); return; }
        }
        context.fallbackConsumer().accept(wrapped);
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (!supports(state)) return wrapped.getQuads(state, face, random);
        var result = new ArrayList<BakedQuad>();
        var models = components(state.getBlock());
        if (models == null) return result;
        int rotation = rotation(state.getValue(ArchRomanesqueBlock.FACING));
        for (BakedModel child : models.forState(state.getValue(ArchRomanesqueBlock.ARRANGEMENT),
                state.getValue(ArchRomanesqueBlock.WIDTH))) {
            AxiomFallbackQuads.add(result, child, rotation, face, random, true);
        }
        return result;
    }

    private static boolean supports(BlockState state) { return state != null && state.getBlock() instanceof ArchGeorgianBlock; }

    private static int rotation(Direction facing) {
        return switch (facing) { case NORTH -> 180; case EAST -> 270; case WEST -> 90; default -> 0; };
    }

    private ComponentModels components(Block block) {
        return children.computeIfAbsent(block, candidate -> {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(candidate);
            if (id == null || !Erydon.MOD_ID.equals(id.getNamespace())) return null;
            var manager = Minecraft.getInstance().getModelManager();
            return new ComponentModels(id.getPath(), NeoModels.models(manager)::getModel);
        });
    }

    static final class ComponentModels {
        private final BakedModel icon;
        private final List<List<BakedModel>> selections;

        ComponentModels(String blockPath, Function<ResourceLocation, BakedModel> resolver) {
            var resolved = new HashMap<String, BakedModel>();
            for (String suffix : modelSuffixes(blockPath)) resolved.put(suffix, resolver.apply(modelId(blockPath, suffix)));
            var models = Collections.unmodifiableMap(resolved);
            icon = models.get("icon");
            var states = new ArrayList<List<BakedModel>>();
            for (int width = 1; width <= 6; width++) for (var arrangement : ArchRomanesqueBlock.Arrangement.values()) {
                var selection = new ArrayList<BakedModel>(2);
                for (String suffix : GeorgianArchLayout.components(arrangement, width)) {
                    var child = models.get(suffix);
                    if (child != null) selection.add(child);
                }
                states.add(List.copyOf(selection));
            }
            selections = List.copyOf(states);
        }

        List<BakedModel> forState(ArchRomanesqueBlock.Arrangement arrangement, int width) {
            return selections.get((Math.max(1, Math.min(6, width)) - 1) * ARRANGEMENT_COUNT
                    + arrangement.ordinal());
        }
    }

    @Override public boolean useAmbientOcclusion() { return wrapped.useAmbientOcclusion(); }
    @Override public boolean isGui3d() { return wrapped.isGui3d(); }
    @Override public boolean usesBlockLight() { return wrapped.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return wrapped.isCustomRenderer(); }
    @Override public TextureAtlasSprite getParticleIcon() { return wrapped.getParticleIcon(); }
    @Override public ItemTransforms getTransforms() { return wrapped.getTransforms(); }
    @Override public ItemOverrides getOverrides() { return wrapped.getOverrides(); }
}
