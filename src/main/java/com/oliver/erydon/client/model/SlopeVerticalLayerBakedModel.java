package com.oliver.erydon.client.model;

import com.oliver.erydon.block.SlopeVerticalLayerBlock;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

final class SlopeVerticalLayerBakedModel extends NeoForwardingModel.Geometry {
    private static final SlopeVerticalLayerGeometry ITEM_SHAPE = SlopeVerticalLayerGeometry.of(Direction.NORTH, 1, 0);
    private final TextureAtlasSprite particle;
    private final ItemTransforms transformation;
    private final Map<SlopeVerticalLayerGeometry, BakedFaces> fallback = new ConcurrentHashMap<>();

    SlopeVerticalLayerBakedModel(BakedModel wrapped) {
        this.wrapped = wrapped;
        this.particle = wrapped.getParticleIcon();
        this.transformation = ErydonSlopeItemTransforms.forFamily(
                ErydonSlopeModelClassifier.Family.VERTICAL, wrapped.getTransforms());
    }

    @Override
    public boolean isVanillaAdapter() {
        return false;
    }

    @Override
    public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context,
                                     com.mojang.blaze3d.vertex.PoseStack poses, boolean leftHand) {
        getTransforms().getTransform(context).apply(leftHand, poses);
        return this;
    }

    @Override
    public ItemTransforms getTransforms() {
        return transformation;
    }

    @Override
    public void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos,
                               Supplier<RandomSource> random, RenderContext context) {
        if (!(state.getBlock() instanceof SlopeVerticalLayerBlock)) {
            NeoModels.renderer(wrapped).emitBlockQuads(view, state, pos, random, context);
            return;
        }

        boolean occlusion = SlopeNeighbourOcclusion.push(view, state, pos, context);
        try {
            emit(SlopeVerticalLayerGeometry.of(state), ErydonCtmService.slopeSprites(state, pos, particle), context, true);
        } finally {
            if (occlusion) context.popTransform();
        }
    }

    @Override
    public void emitItemQuads(ItemStack stack, Supplier<RandomSource> random, RenderContext context) {
        emit(ITEM_SHAPE, face -> particle, context, false);
    }

    private static void emit(SlopeVerticalLayerGeometry geometry, ErydonCtmService.FaceSprites sprites,
                             RenderContext context, boolean placed) {
        var emitter = context.getEmitter();
        for (var quad : geometry.quads) {
            emitter.cullFace(placed ? quad.cullFace() : null);
            emitter.nominalFace(quad.face());
            emitter.color(-1, -1, -1, -1);
            for (int index = 0; index < 4; index++) {
                var cell = quad.vertex(index);
                var point = cell.vertex();
                emitter.pos(index, point.x(), point.y(), point.z());
                emitter.uv(index, cell.localS() * 16, cell.localT() * 16);
            }
            emitter.spriteBake(sprites.sprite(quad.face()), MutableQuadView.BAKE_ROTATE_NONE);
            emitter.emit();
        }
    }

    @Override
    public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (state != null && !(state.getBlock() instanceof SlopeVerticalLayerBlock)) {
            return wrapped.getQuads(state, face, random);
        }
        // Vanilla/Axiom fetches unculled faces and the six neighbour-culled buckets separately.
        var geometry = state == null ? ITEM_SHAPE : SlopeVerticalLayerGeometry.of(state);
        BakedFaces faces = fallback.computeIfAbsent(geometry, this::bakeFaces);
        return face == null ? faces.unculled : faces.culled.getOrDefault(face, List.of());
    }

    private BakedFaces bakeFaces(SlopeVerticalLayerGeometry geometry) {
        List<BakedQuad> unculled = new ArrayList<>();
        Map<Direction, List<BakedQuad>> culled = new EnumMap<>(Direction.class);
        for (var quad : geometry.quads) {
            int[] data = new int[32];
            for (int index = 0; index < 4; index++) {
                var cell = quad.vertex(index);
                var point = cell.vertex();
                int offset = index * 8;
                data[offset] = Float.floatToRawIntBits(point.x());
                data[offset + 1] = Float.floatToRawIntBits(point.y());
                data[offset + 2] = Float.floatToRawIntBits(point.z());
                data[offset + 3] = -1;
                data[offset + 4] = Float.floatToRawIntBits(particle.getU(cell.localS()));
                data[offset + 5] = Float.floatToRawIntBits(particle.getV(cell.localT()));
            }
            BakedQuad baked = new BakedQuad(data, -1, quad.face(), particle, true);
            if (quad.cullFace() == null) unculled.add(baked);
            else culled.computeIfAbsent(quad.cullFace(), face -> new ArrayList<>()).add(baked);
        }
        culled.replaceAll((face, quads) -> List.copyOf(quads));
        return new BakedFaces(List.copyOf(unculled), Map.copyOf(culled));
    }

    private record BakedFaces(List<BakedQuad> unculled, Map<Direction, List<BakedQuad>> culled) {
    }
}
