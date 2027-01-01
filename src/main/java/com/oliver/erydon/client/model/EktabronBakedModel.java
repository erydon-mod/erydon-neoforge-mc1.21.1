package com.oliver.erydon.client.model;

import com.oliver.erydon.block.EktabronBlock;
import com.oliver.erydon.block.EktabronLayout;
import net.fabricmc.fabric.api.renderer.v1.Renderer;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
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

/** Replays immutable cell-owned meshes; no geometry calculation on chunk rebuilds. */
public final class EktabronBakedModel implements BakedModel, FabricBakedModel {
    private static final ThreadLocal<BlockPos.MutableBlockPos> NEIGHBOUR_CURSOR = ThreadLocal.withInitial(BlockPos.MutableBlockPos::new);
    private final BakedModel wrapped;
    private final EktabronMeshGeometry geometry;
    private final EktabronMeshGeometry.Prepared meshes;
    private final RenderContext.QuadTransform texture;
    private final AtomicReferenceArray<List<BakedQuad>> fallback = new AtomicReferenceArray<>(EktabronLayout.PART_COUNT * EktabronMeshGeometry.ROLE_COUNT);

    EktabronBakedModel(BakedModel wrapped, EktabronMeshGeometry geometry) {
        this.wrapped = wrapped;
        this.geometry = geometry;
        TextureAtlasSprite sprite = wrapped.getParticleIcon();
        this.texture = quad -> { quad.spriteBake(sprite, MutableQuadView.BAKE_NORMALIZED); return true; };
        Renderer renderer = RendererAccess.INSTANCE.getRenderer();
        this.meshes = renderer == null ? null : geometry.prepare(renderer);
    }

    @Override public boolean isVanillaAdapter() { return false; }

    private static EktabronMeshGeometry.Role role(BlockState state) {
        return switch (state.getValue(EktabronBlock.SECTION)) {
            case SINGLE -> EktabronMeshGeometry.Role.SINGLE;
            case BOTTOM -> EktabronMeshGeometry.Role.BOTTOM;
            case MIDDLE -> EktabronMeshGeometry.Role.MIDDLE;
            case TOP -> EktabronMeshGeometry.Role.TOP;
        };
    }

    @Override public void emitBlockQuads(BlockAndTintGetter view, BlockState state, BlockPos pos,
                                         Supplier<RandomSource> randomSupplier, RenderContext context) {
        if (!(state.getBlock() instanceof EktabronBlock)) return;
        if (meshes == null) { context.fallbackConsumer().accept(this); return; }
        int part = state.getValue(EktabronBlock.PART);
        EktabronMeshGeometry.Role role = role(state);
        EktabronMeshGeometry.Cell cell = meshes.cell(part, role);
        EktabronMeshGeometry.Faces faces = geometry.faces(part, role);
        BlockPos.MutableBlockPos cursor = view == null || pos == null ? null : NEIGHBOUR_CURSOR.get();
        int lighting = ColumnMeshLighting.pushPlinth(view, pos);
        context.pushTransform(texture);
        try {
            cell.shell().outputTo(context.getEmitter());
            for (int side = 0; side < 4; side++) {
                if (faces.cuts().get(side).isEmpty()) continue;
                Direction direction = EktabronMeshGeometry.horizontal(side);
                BlockState neighbour = cursor == null ? null : view.getBlockState(cursor.set(
                        pos.getX() + direction.getStepX(), pos.getY(), pos.getZ() + direction.getStepZ()));
                // Differently exposed stack ends need the step's closing face.
                if (neighbour != null && EktabronBlock.matchesNeighbour(state, neighbour, direction)
                        && state.getValue(EktabronBlock.SECTION) == neighbour.getValue(EktabronBlock.SECTION)) continue;
                cell.cuts()[side].outputTo(context.getEmitter());
            }
        } finally {
            context.popTransform();
            ColumnMeshLighting.restore(lighting);
        }
    }

    @Override public void emitItemQuads(ItemStack stack, Supplier<RandomSource> randomSupplier, RenderContext context) {
        if (meshes == null) { context.fallbackConsumer().accept(this); return; }
        context.pushTransform(texture);
        try {
            EktabronMeshGeometry.Cell cell = meshes.cell(0, EktabronMeshGeometry.Role.SINGLE);
            cell.shell().outputTo(context.getEmitter());
            for (var cut : cell.cuts()) cut.outputTo(context.getEmitter());
        } finally { context.popTransform(); }
    }

    @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
        if (face != null) return List.of();
        int part = state == null ? 0 : state.getBlock() instanceof EktabronBlock ? state.getValue(EktabronBlock.PART) : -1;
        if (part < 0) return List.of();
        EktabronMeshGeometry.Role role = state == null ? EktabronMeshGeometry.Role.SINGLE : role(state);
        int key = EktabronMeshGeometry.key(part, role);
        List<BakedQuad> result = fallback.get(key);
        if (result == null) synchronized (fallback) {
            result = fallback.get(key);
            if (result == null) {
                result = EktabronMeshGeometry.baked(geometry.faces(part, role).complete(), wrapped.getParticleIcon());
                fallback.set(key, result);
            }
        }
        return result;
    }

    @Override public boolean useAmbientOcclusion() { return false; }
    @Override public boolean isGui3d() { return wrapped.isGui3d(); }
    @Override public boolean usesBlockLight() { return wrapped.usesBlockLight(); }
    @Override public boolean isCustomRenderer() { return false; }
    @Override public TextureAtlasSprite getParticleIcon() { return wrapped.getParticleIcon(); }
    @Override public ItemTransforms getTransforms() { return wrapped.getTransforms(); }
    @Override public ItemOverrides getOverrides() { return wrapped.getOverrides(); }
}
