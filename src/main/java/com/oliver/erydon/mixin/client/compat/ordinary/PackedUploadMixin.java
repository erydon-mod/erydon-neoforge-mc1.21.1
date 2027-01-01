package com.oliver.erydon.mixin.client.compat.ordinary;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.oliver.erydon.client.pom.ordinary.OrdinaryTerrainCertificate;
import net.caffeinemc.mods.sodium.client.gl.device.CommandList;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegion;
import net.caffeinemc.mods.sodium.client.render.chunk.region.RenderRegionManager;
import org.spongepowered.asm.mixin.Mixin;

import java.util.Collection;

@Mixin(value = RenderRegionManager.class, remap = false)
abstract class PackedUploadMixin {
    @WrapMethod(method = "uploadResults(Lnet/caffeinemc/mods/sodium/client/gl/device/CommandList;Lnet/caffeinemc/mods/sodium/client/render/chunk/region/RenderRegion;Ljava/util/Collection;)V")
    private void erydon$observeActualUpload(CommandList commands, RenderRegion region,
                                            Collection<BuilderTaskOutput> builds, Operation<Void> original) {
        try (var ignored = OrdinaryTerrainCertificate.prepareUpload(region, builds)) {
            original.call(commands, region, builds);
        }
    }
}
