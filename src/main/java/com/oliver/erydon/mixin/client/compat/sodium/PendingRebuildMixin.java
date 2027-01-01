package com.oliver.erydon.mixin.client.compat.sodium;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.client.compat.sodium.SodiumPendingRebuild;
import net.caffeinemc.mods.sodium.client.render.chunk.RenderSection;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.BuilderTaskOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

import java.util.ArrayList;

/** Preserve a second block edit received while Sodium 0.6.13 is building a visible section. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.RenderSectionManager", remap = false)
public abstract class PendingRebuildMixin {
    @WrapOperation(method = "scheduleRebuild(IIIZ)V", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/RenderSection;isBuilt()Z"),
            require = 1, remap = false)
    private boolean erydon$keepEditsDuringFirstBuild(RenderSection section, Operation<Boolean> original) {
        return SodiumPendingRebuild.canRebuild(original.call(section), section);
    }

    @ModifyReturnValue(method = "processChunkBuildResults(Ljava/util/ArrayList;)Z",
            at = @At("RETURN"), require = 1, remap = false)
    private boolean erydon$wakePending(boolean changed, ArrayList<BuilderTaskOutput> results) {
        return SodiumPendingRebuild.needsRebuild(changed, results);
    }
}
