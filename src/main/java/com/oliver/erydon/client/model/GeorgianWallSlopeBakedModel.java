package com.oliver.erydon.client.model;

import com.oliver.erydon.block.DiagonalWallBlock;
import com.oliver.erydon.block.GeorgianWallOblique;
import com.oliver.erydon.block.GeorgianWallSlopeResolver;
import com.oliver.erydon.block.GeorgianWallPierFooting;
import com.oliver.erydon.block.GeorgianWallJunction;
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
import java.util.function.Supplier;

final class GeorgianWallSlopeBakedModel implements BakedModel, FabricBakedModel {
    private final BakedModel wrapped;
    private final GeorgianWallRenderMeshes meshes;
    private final GeorgianWallSlopeModelLoadingPlugin.PreparedModels models;

    GeorgianWallSlopeBakedModel(BakedModel wrapped,
                                GeorgianWallSlopeModelLoadingPlugin.PreparedModels models) {
        this(wrapped, models, null);
    }

    GeorgianWallSlopeBakedModel(BakedModel wrapped, GeorgianWallSlopeModelLoadingPlugin.PreparedModels models,
                                GeorgianWallRenderMeshes meshes) {
        this.meshes = meshes;
        this.wrapped = wrapped;
        this.models = models;
    }

    boolean usesNativeMesh() {
        return meshes != null;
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
        if (meshes != null && state != null && state.getBlock() instanceof DiagonalWallBlock) {
            meshes.resolve(view, state, pos).emit(context, wrapped.getParticleIcon());
            return;
        }
        if (models == null) {
            context.fallbackConsumer().accept(wrapped);
            return;
        }
        if (models.obliqueArms != null) {
            for (int bits = GeorgianWallOblique.visibleMask(view, pos, state); bits != 0; bits &= bits - 1) {
                models.obliqueArms[Integer.numberOfTrailingZeros(bits)].emit(context, wrapped.getParticleIcon());
            }
        }
        GeorgianWallSlopeResolver.Mode mode = GeorgianWallSlopeResolver.resolve(view, state, pos);
        if (mode.isSlope()) {
            var joins = GeorgianWallJunction.slopeArms(view, pos, state, mode);
            int arms = joins.rails();
            // Keep the active material and resource pack's particle sprite for every component.
            boolean pier = arms != 0 && GeorgianWallJunction.hasPier(state, mode);
            var footing = pier ? GeorgianWallPierFooting.at(view, pos, mode) : GeorgianWallPierFooting.FLAT;
            if (emitResolved(mode, arms, joins.columns(), pier, footing, context, wrapped.getParticleIcon())) return;
        } else {
            emitColumnEnds(GeorgianWallJunction.flatColumnEnds(view, pos, state), context, wrapped.getParticleIcon());
        }
        context.fallbackConsumer().accept(wrapped);
    }

    boolean emitResolved(GeorgianWallSlopeResolver.Mode mode, int arms, boolean pier,
                         GeorgianWallPierFooting footing, RenderContext context, TextureAtlasSprite sprite) {
        return emitResolved(mode, arms, 0, pier, footing, context, sprite);
    }

    boolean emitResolved(GeorgianWallSlopeResolver.Mode mode, int arms, int columns, boolean pier,
                         GeorgianWallPierFooting footing, RenderContext context, TextureAtlasSprite sprite) {
        boolean sharedLanding = mode.isJunction();
        GeorgianWallSlopeGeometry geometry = sharedLanding ? null : models.forMode(mode);
        if (!sharedLanding && geometry == null) return false;
        if (!sharedLanding && arms == 0 && !pier) {
            geometry.emit(context, mode.uphill(), sprite);
            return true;
        }
        if (!models.hasJunctionComponents() || pier && (models.pier == null || models.pierStub == null)) return false;

        boolean throughFlight = !sharedLanding && mode.variant() == GeorgianWallSlopeResolver.Variant.REGULAR;
        int centreRise = GeorgianWallJunction.centreRise(mode);
        if (pier) models.seatedPier(footing, centreRise).emit(context, Direction.NORTH, sprite, centreRise);
        if (throughFlight) {
            (pier ? models.throughPier(mode) : geometry).emit(context, mode.uphill(), sprite);
        } else {
            if (!pier) models.post.emit(context, Direction.NORTH, sprite);
            if (sharedLanding) {
                for (Direction outward : Direction.Plane.HORIZONTAL) {
                    GeorgianWallSlopeResolver.Mode flight = mode.flight(outward);
                    if (flight.isSlope()) emitEndpoint(flight, outward == flight.uphill(), arms & ~columns, context, sprite);
                }
            } else {
                emitEndpoint(mode, GeorgianWallJunction.hasUphillIncline(mode), arms & ~columns, context, sprite);
            }
        }
        GeorgianWallSlopeGeometry sideArm = pier && centreRise == 0
                ? models.pierStub : models.levelArm(false, centreRise, throughFlight);
        emitLevelArms(arms, sideArm,
                models.levelArm(true, centreRise, throughFlight), context, sprite);
        emitColumnEnds(columns, context, sprite);
        return true;
    }

    private void emitColumnEnds(int columns, RenderContext context, TextureAtlasSprite sprite) {
        if (models.columnEnd == null) return;
        for (int bits = columns; bits != 0; bits &= bits - 1) {
            models.columnEnd.emit(context, Direction.from2DDataValue(Integer.numberOfTrailingZeros(bits)), sprite);
        }
    }

    private void emitEndpoint(GeorgianWallSlopeResolver.Mode mode, boolean rising, int arms,
                              RenderContext context, TextureAtlasSprite sprite) {
        models.inclineArm(mode, rising).emit(context, mode.uphill(), sprite);
        if (GeorgianWallJunction.hasShallowLandingFiller(mode, arms)) {
            models.landingFiller.emit(context, mode.uphill(), sprite);
        }
    }

    private static void emitLevelArms(int arms, GeorgianWallSlopeGeometry sideArm,
                                      GeorgianWallSlopeGeometry diagonalArm, RenderContext context, TextureAtlasSprite sprite) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            if ((arms & GeorgianWallJunction.bit(direction)) != 0) {
                sideArm.emit(context, direction, sprite);
            }
            if ((arms & GeorgianWallJunction.diagonalBit(direction)) != 0) {
                diagonalArm.emit(context, direction, sprite);
            }
        }
    }

    @Override
    @SuppressWarnings("removal")
    public void emitItemQuads(ItemStack stack,
                              Supplier<RandomSource> randomSupplier,
                              RenderContext context) {
        context.fallbackConsumer().accept(wrapped);
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        return wrapped.getQuads(state, face, random);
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
        return wrapped.getParticleIcon();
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
