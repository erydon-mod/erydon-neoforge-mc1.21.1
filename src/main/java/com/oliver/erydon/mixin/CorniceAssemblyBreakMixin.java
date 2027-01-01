package com.oliver.erydon.mixin;

import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceAssemblyBlock;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Remove one aimed-at paid component only after the NeoForge break event and vanilla permission checks. */
@Mixin(ServerPlayerGameMode.class)
public abstract class CorniceAssemblyBreakMixin {
    @Shadow protected ServerLevel level;
    @Shadow @Final protected ServerPlayer player;

    @Inject(method = "destroyBlock", at = @At("HEAD"), cancellable = true)
    private void erydon$checkAssemblyPermission(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        if (level.getBlockState(pos).getBlock() instanceof CorniceAssemblyBlock && !level.mayInteract(player, pos)) {
            callback.setReturnValue(false);
        }
    }

    // Both branches diverge here. In survival NeoForge damages the tool before removeBlock.
    @Inject(method = "destroyBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerPlayerGameMode;isCreative()Z"), cancellable = true)
    private void erydon$breakAssemblyPart(BlockPos pos, CallbackInfoReturnable<Boolean> callback) {
        if (!(level.getBlockState(pos).getBlock() instanceof CorniceAssemblyBlock)) return;
        if (!level.mayInteract(player, pos)) { callback.setReturnValue(false); return; }
        Vec3 start = player.getEyePosition();
        Vec3 end = start.add(player.getViewVector(1).scale(6));
        int index = CorniceAssembly.partIndexAt(level, pos, start, end);
        if (index < 0) { callback.setReturnValue(false); return; }
        BlockState part = CorniceAssembly.contents(level, pos).parts().get(index);
        ItemStack tool = player.getMainHandItem();
        if (!tool.getItem().canAttackBlock(part, level, pos, player)) { callback.setReturnValue(false); return; }
        ItemStack originalTool = tool.copy();
        boolean harvest = part.canHarvestBlock(level, pos, player);
        if (CorniceAssembly.removePart(level, pos, index) == null) { callback.setReturnValue(false); return; }
        // The normal whole-block removal path is bypassed for a single paid part.
        PlayerBlockBreakEvents.AFTER.invoker().afterBlockBreak(level, player, pos, part, null);
        part.getBlock().destroy(level, pos, part);
        if (!player.isCreative()) {
            tool.mineBlock(level, part, pos, player);
            if (harvest) part.getBlock().playerDestroy(level, player, pos, part, null, originalTool);
            if (tool.isEmpty() && !originalTool.isEmpty()) {
                net.neoforged.neoforge.event.EventHooks.onPlayerDestroyItem(
                        player, originalTool, net.minecraft.world.InteractionHand.MAIN_HAND);
            }
        }
        callback.setReturnValue(true);
    }
}
