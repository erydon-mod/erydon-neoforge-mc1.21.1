package com.oliver.erydon.mixin.client;

import com.oliver.erydon.block.CorniceAssemblyBlock;
import com.oliver.erydon.block.CorniceAssembly;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.MultiPlayerGameMode;
import net.minecraft.core.BlockPos;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The authoritative part update keeps the other local pieces visible while the server processes mining. */
@Mixin(MultiPlayerGameMode.class)
public abstract class CorniceAssemblyClientBreakMixin {
    @Inject(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/Block;playerWillDestroy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/level/block/state/BlockState;"), cancellable = true)
    private void erydon$keepUnbrokenParts(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        var client = Minecraft.getInstance();
        var world = client.level;
        if (world == null || client.player == null || !(world.getBlockState(pos).getBlock() instanceof CorniceAssemblyBlock)) return;
        var start = client.player.getEyePosition();
        int index = CorniceAssembly.partIndexAt(world, pos, start, start.add(client.player.getViewVector(1).scale(6)));
        if (index < 0) { callback.setReturnValue(false); return; }
        var part = CorniceAssembly.contents(world, pos).parts().get(index);
        if (!client.player.getMainHandItem().getItem().canAttackBlock(part, world, pos, client.player)) {
            callback.setReturnValue(false);
            return;
        }
        // Vanilla onBreak supplies this player's one local sound/debris event;
        // the server sends the matching event only to the other players.
        part.getBlock().playerWillDestroy(world, pos, part, client.player);
        callback.setReturnValue(true);
    }
}
