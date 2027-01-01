package com.oliver.erydon.mixin;

import com.oliver.erydon.network.AuthoredSettingsNetworking;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(PlayerChunkSender.class)
abstract class AuthoredSettingsChunkWatchMixin {
    @Inject(method = "sendChunk", at = @At("TAIL"))
    private static void erydon$sendAuthoredSettings(ServerGamePacketListenerImpl handler, ServerLevel world,
                                                    LevelChunk chunk, CallbackInfo ci) {
        AuthoredSettingsNetworking.onChunkSent(handler.player, chunk.getPos());
    }
}
