package com.oliver.erydon.mixin.client;

import com.oliver.erydon.util.ErydonBlockTags;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Cover both the block below a fluid and the waterlogged block holding it. */
@Mixin(ClientLevel.class)
public abstract class ImpermeableDripMixin {
    @Inject(method = "trySpawnDripParticles(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/core/particles/ParticleOptions;Z)V",
            at = @At("HEAD"), cancellable = true)
    private void erydon$suppressImpermeableDrips(BlockPos pos, BlockState state, ParticleOptions particle,
                                                boolean upperFullSquare, CallbackInfo ci) {
        // Vanilla passes the block BELOW the fluid to this helper. For a
        // waterlogged slab that can be air, so checking only state allows a
        // particle to escape directly from the impermeable slab's underside.
        if (state.is(ErydonBlockTags.IMPERMEABLE)
                || ((ClientLevel) (Object) this).getBlockState(pos.above()).is(ErydonBlockTags.IMPERMEABLE)) {
            ci.cancel();
        }
    }
}
