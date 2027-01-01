package com.oliver.erydon.mixin.client.compat.ordinary;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.erydon.client.pom.ordinary.OrdinaryTerrainRoute;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.gl.device.MultiDrawBatch;
import net.caffeinemc.mods.sodium.client.gl.tessellation.GlTessellation;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.caffeinemc.mods.sodium.client.render.chunk.DefaultChunkRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderList;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderInterface;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.DefaultTerrainRenderPasses;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.TerrainRenderPass;
import net.caffeinemc.mods.sodium.client.render.viewport.CameraTransform;
import net.irisshaders.iris.shadows.ShadowRenderingState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = DefaultChunkRenderer.class, remap = false)
abstract class OrdinaryTerrainRendererMixin {
    @Invoker("setModelMatrixUniforms")
    static void erydon$setModel(ChunkShaderInterface shader, RenderRegion region, CameraTransform camera) {
        throw new AssertionError("Ordinary route region uniform invoker");
    }

    @WrapMethod(method = "render")
    private void erydon$fastScope(ChunkRenderMatrices matrices, CommandList commands,
            net.caffeinemc.mods.sodium.client.render.chunk.lists.ChunkRenderListIterable lists,
            TerrainRenderPass pass, CameraTransform camera, Operation<Void> original) {
        if (pass != DefaultTerrainRenderPasses.SOLID || ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
            original.call(matrices, commands, lists, pass, camera);
            return;
        }
        OrdinaryTerrainRoute.beginFastScope();
        try {
            original.call(matrices, commands, lists, pass, camera);
        } finally {
            OrdinaryTerrainRoute.endFastScope();
        }
    }

    @WrapOperation(method = "render", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/DefaultChunkRenderer;executeDrawBatch(Lnet/caffeinemc/mods/sodium/client/gl/device/CommandList;Lnet/caffeinemc/mods/sodium/client/gl/tessellation/GlTessellation;Lnet/caffeinemc/mods/sodium/client/gl/device/MultiDrawBatch;)V"))
    private void erydon$draw(CommandList commands, GlTessellation tessellation, MultiDrawBatch batch,
            Operation<Void> original, @Local ChunkRenderList list, @Local(argsOnly = true) ChunkRenderMatrices matrices,
            @Local(argsOnly = true) TerrainRenderPass pass, @Local(argsOnly = true) CameraTransform camera) {
        if (pass != DefaultTerrainRenderPasses.SOLID || ShadowRenderingState.areShadowsCurrentlyBeingRendered()) {
            original.call(commands, tessellation, batch);
            return;
        }
        OrdinaryTerrainRoute.draw(commands, tessellation, batch, original, list, matrices,
                shader -> erydon$setModel(shader, list.getRegion(), camera));
    }
}
