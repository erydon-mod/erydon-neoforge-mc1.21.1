package com.oliver.erydon.mixin.client.compat.iris;

import com.oliver.erydon.client.pom.ErydonCuPomRuntimeState;
import net.irisshaders.iris.pipeline.programs.SodiumPrograms;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Confirms the adapted terrain path only after every Sodium pass links. */
@Pseudo
@Mixin(value = SodiumPrograms.class, remap = false)
public abstract class IrisChunkProgramOverridesMixin {
    @Inject(method = "<init>", at = @At(value = "INVOKE", target = "Ljava/lang/Object;<init>()V",
            shift = At.Shift.AFTER), require = 1, remap = false)
    private void erydon$beginTerrainProgramCompilation(CallbackInfo ci) {
        ErydonCuPomRuntimeState.beginTerrainProgramCompilation();
    }

    @Inject(method = "<init>", at = @At("RETURN"), require = 1, remap = false)
    private void erydon$confirmTerrainProgramsCompiled(CallbackInfo ci) {
        ErydonCuPomRuntimeState.confirmTerrainProgramsCompiled();
    }
}
