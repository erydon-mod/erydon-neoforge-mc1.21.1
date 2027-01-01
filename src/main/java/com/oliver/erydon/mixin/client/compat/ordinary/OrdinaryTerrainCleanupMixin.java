package com.oliver.erydon.mixin.client.compat.ordinary;

import com.oliver.erydon.client.pom.ordinary.OrdinaryTerrainRoute;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.SodiumPrograms;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = IrisRenderingPipeline.class, remap = false)
abstract class OrdinaryTerrainCleanupMixin {
    @Shadow @Final private SodiumPrograms sodiumPrograms;

    @Inject(method = "destroy", at = @At("HEAD"))
    private void erydon$releasePrograms(CallbackInfo ci) {
        if (sodiumPrograms instanceof OrdinaryTerrainRoute.ProgramOwner owner) owner.erydon$releaseOrdinary();
    }
}
