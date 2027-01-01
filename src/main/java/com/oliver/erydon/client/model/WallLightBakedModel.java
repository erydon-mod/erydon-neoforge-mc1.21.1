package com.oliver.erydon.client.model;

import com.oliver.erydon.block.WallLightMount;
import com.oliver.erydon.block.WallLightSupport;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.function.Supplier;

/** Translate existing JSON/Continuity geometry; retain every material, UV, normal and child model. */
public final class WallLightBakedModel implements BakedModel, FabricBakedModel {
    private static final AtomicReferenceArray<RenderContext.QuadTransform> TRANSLATIONS =
            new AtomicReferenceArray<>(WallLightMount.POSE_COUNT);
    private final BakedModel wrapped;

    public WallLightBakedModel(BakedModel wrapped) { this.wrapped = wrapped; }

    @Override public boolean isVanillaAdapter() { return false; }

    @Override
    public void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos,
                               Supplier<RandomSource> randomSupplier, RenderContext context) {
        WallLightMount mount = WallLightSupport.offset(view, pos, state);
        if (mount != WallLightMount.NONE) context.pushTransform(translation(mount));
        try {
            NeoModels.renderer(wrapped).emitBlockQuads(view, state, pos, randomSupplier, context);
        } finally {
            if (mount != WallLightMount.NONE) context.popTransform();
        }
    }

    private static RenderContext.QuadTransform translation(WallLightMount mount) {
        int index = mount.cacheIndex();
        RenderContext.QuadTransform cached = TRANSLATIONS.get(index);
        if (cached != null) return cached;
        RenderContext.QuadTransform transform = quad -> {
            Direction nominal = quad.nominalFace();
            for (int v = 0; v < 4; v++) quad.pos(v, quad.x(v) + mount.x(), quad.y(v), quad.z(v) + mount.z());
            // The translated face may extend past the owner boundary.
            quad.cullFace(null);
            quad.nominalFace(nominal);
            return true;
        };
        return TRANSLATIONS.compareAndSet(index, null, transform) ? transform : TRANSLATIONS.get(index);
    }

    @Override
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        NeoModels.renderer(wrapped).emitItemQuads(stack, randomSupplier, context);
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) { return wrapped.getQuads(state, face, random); }
    @Override public boolean useAmbientOcclusion() { return wrapped.useAmbientOcclusion(); }
    @Override public boolean isGui3d() { return wrapped.isGui3d(); }
    @Override public boolean usesBlockLight() { return wrapped.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return wrapped.isCustomRenderer(); }
    @Override public TextureAtlasSprite getParticleIcon() { return wrapped.getParticleIcon(); }
    @Override public ItemTransforms getTransforms() { return wrapped.getTransforms(); }
    @Override public ItemOverrides getOverrides() { return wrapped.getOverrides(); }
}
