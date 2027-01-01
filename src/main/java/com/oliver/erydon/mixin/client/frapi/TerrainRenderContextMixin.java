package com.oliver.erydon.mixin.client.frapi;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.client.pom.ColumnMeshNormalTransport;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.builder.ChunkMeshBufferBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(value = BlockRenderer.class, remap = false)
abstract class TerrainRenderContextMixin {
    // Sodium 0.6 stages every quad in NORMAL order, including A-B-C-C triangles.
    @WrapOperation(method = "bufferQuad", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder;push("
                    + "[Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)V"),
            remap = false, require = 1)
    private void erydon$columnCornerNormals(ChunkMeshBufferBuilder buffer, ChunkVertexEncoder.Vertex[] vertices,
                                           int bits, Operation<Void> original, MutableQuadViewImpl quad,
                                           float[] brightness, Material material) {
        if (!ColumnMeshNormalTransport.isColumn(quad.tag()) && !ColumnMeshNormalTransport.hasScope()) {
            original.call(buffer, vertices, bits);
            return;
        }
        int previous = ColumnMeshNormalTransport.push(quad, vertices, 0, 1, 2, 3);
        try {
            original.call(buffer, vertices, bits);
        } finally {
            ColumnMeshNormalTransport.restore(previous);
        }
    }
}
