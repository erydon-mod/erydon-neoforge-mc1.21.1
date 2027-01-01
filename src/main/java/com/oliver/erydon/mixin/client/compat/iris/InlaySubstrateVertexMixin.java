package com.oliver.erydon.mixin.client.compat.iris;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.erydon.client.pom.InlaySubstrateTransport;
import com.oliver.erydon.client.pom.CornicePartMaterialTransport;
import com.oliver.erydon.client.pom.ColumnMeshNormalTransport;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import org.lwjgl.system.MemoryUtil;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Iris 1.8 chooses its attribute offsets for each pipeline. A zero offset means absent. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.vertices.sodium.terrain.XHFPTerrainVertex", remap = false)
public abstract class InlaySubstrateVertexMixin {
    @Shadow @Final private int stride;
    @Shadow @Final private int normalOffset;
    @Shadow @Final private int blockIdOffset;
    @Shadow @Final private int midBlockOffset;

    @ModifyReturnValue(method = "write(JI[Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)J",
            at = @At("RETURN"), remap = false, require = 1)
    private long erydon$writeInlaySubstrate(long result, long cursor, int material,
                                           ChunkVertexEncoder.Vertex[] vertices, int section) {
        if (vertices.length != 4 || stride < 24 || stride > 36 || (stride & 3) != 0
                || result <= 4L * stride) return result;
        // XHFPTerrainVertex advances its pointer parameter as it writes. At RETURN
        // the captured local can already be the end cursor, just like the result.
        long pointer = result - 4L * stride;
        if (cursor != pointer && cursor != result) return result;
        if (normalOffset != 0) ColumnMeshNormalTransport.writeNormals(result, vertices, stride, normalOffset);
        if (blockIdOffset != 20 && midBlockOffset == 0) return result;
        var part = CornicePartMaterialTransport.current();
        boolean partActive = part != null && InlaySubstrateTransport.rendererSupported();
        // A shader may request midBlock (including emission) without requesting mc_Entity.
        if (partActive && midBlockOffset >= 20 && midBlockOffset + 4 == stride) {
            for (int i = 0; i < 4; i++)
                MemoryUtil.memPutByte(pointer + i * (long) stride + midBlockOffset + 3, (byte) part.getLightEmission());
        }
        if (blockIdOffset != 20) return result;
        short renderType = InlaySubstrateTransport.currentEncodedRenderType();
        if (renderType == 0 && !partActive) return result;
        int encoded = MemoryUtil.memGetInt(pointer + blockIdOffset);
        if (partActive) {
            var ids = WorldRenderingSettings.INSTANCE.getBlockStateIds();
            if (ids != null) encoded = ((ids.getOrDefault(part, -1) + 1) << 1) | (encoded & 1);
        }
        encoded = InlaySubstrateTransport.packEntity(encoded, renderType);
        for (int i = 0; i < 4; i++) MemoryUtil.memPutInt(pointer + i * (long) stride + blockIdOffset, encoded);
        return result;
    }
}
