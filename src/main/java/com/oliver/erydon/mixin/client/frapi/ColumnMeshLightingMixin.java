package com.oliver.erydon.mixin.client.frapi;

import com.oliver.erydon.client.model.ColumnMeshLighting;
import net.caffeinemc.mods.sodium.client.render.frapi.mesh.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.frapi.render.AbstractBlockRenderContext;
import net.caffeinemc.mods.sodium.client.model.light.LightMode;
import net.fabricmc.fabric.api.renderer.v1.material.ShadeMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = AbstractBlockRenderContext.class, remap = false)
abstract class ColumnMeshLightingMixin {
    @Inject(method = "shadeQuad", at = @At("HEAD"), remap = false, require = 1)
    private void erydon$beginColumnLight(MutableQuadViewImpl quad, LightMode mode,
                                        boolean emissive, ShadeMode shade, CallbackInfo ci) {
        ColumnMeshLighting.beginQuad(quad, mode == LightMode.FLAT && !emissive);
    }

    @ModifyArg(method = "shadeQuad", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/frapi/helper/ColorHelper;maxBrightness(II)I"), index = 1, remap = false, require = 1)
    private int erydon$continuousColumnLight(int nativeFloor) {
        int sampled = ColumnMeshLighting.next();
        return sampled < 0 ? nativeFloor : sampled;
    }

    @Inject(method = "shadeQuad", at = @At("RETURN"), remap = false, require = 1)
    private void erydon$endColumnLight(MutableQuadViewImpl quad, LightMode mode,
                                      boolean emissive, ShadeMode shade, CallbackInfo ci) {
        ColumnMeshLighting.finishQuad(quad, emissive);
    }
}
