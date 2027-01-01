package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.erydon.block.ConfigurableLuminance;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Vanilla caches its callback result at state construction; configurable lights must stay live. */
@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class ConfiguredLuminanceMixin {
    @ModifyReturnValue(method = "getLightEmission", at = @At("RETURN"))
    private int erydon$currentConfiguredLuminance(int original) {
        BlockState state = (BlockState) (Object) this;
        return state.getBlock() instanceof ConfigurableLuminance light
                ? light.configuredLuminance(state) : original;
    }
}
