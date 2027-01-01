package com.oliver.erydon.mixin.client;

import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.client.CorniceClientRedraw;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Vanilla skips its render listener when a received owner state already matches the chunk. */
@Mixin(ClientLevel.class)
public abstract class CorniceRedrawMixin {
    @Inject(method = "setServerVerifiedBlockState", at = @At("TAIL"))
    private void erydon$redrawLiveCornice(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
        if (!(state.getBlock() instanceof CorniceBlock)) return;
        ClientLevel world = (ClientLevel) (Object) this;
        CorniceClientRedraw.afterPacket(world, pos, state,
                () -> world.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS));
    }
}
