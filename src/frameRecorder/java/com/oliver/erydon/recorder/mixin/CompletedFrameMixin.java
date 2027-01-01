package com.oliver.erydon.recorder.mixin;

import com.oliver.erydon.recorder.FrameRecorder;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Minecraft.class)
abstract class CompletedFrameMixin {
    @Inject(method = "runTick(Z)V", at = @At("HEAD"))
    private void startingFrame(boolean tick, CallbackInfo callback) {
        FrameRecorder.frameStart();
    }

    // The proven 1.20.1 frame boundary includes swapBuffers and frame limiting.
    @Inject(method = "runTick(Z)V", at = @At("RETURN"))
    private void completedFrame(boolean tick, CallbackInfo callback) {
        FrameRecorder.frame((Minecraft) (Object) this);
    }

    @Inject(method = {"setScreen", "setOverlay", "setWindowActive"}, at = @At("HEAD"))
    private void guardTransition(CallbackInfo callback) {
        FrameRecorder.interrupted();
    }
}
