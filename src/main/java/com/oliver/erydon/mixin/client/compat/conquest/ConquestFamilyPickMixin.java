package com.oliver.erydon.mixin.client.compat.conquest;

import com.oliver.erydon.client.ErydonPropertyPickGesture;
import com.oliver.erydon.item.PickedBlockProperties;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "com.conquestrefabricated.client.events.BlockPicker", remap = false)
abstract class ConquestFamilyPickMixin {
    // A non-empty gather result bypasses the normal picker. Conquest also writes the directionless
    // stack into the hotbar before returning, so let our block's own pick run before either write.
    @Inject(method = "onPick", at = @At("HEAD"), cancellable = true, require = 0)
    private static void erydon$useFamilyPick(CallbackInfoReturnable<ItemStack> callback) {
        Minecraft client = Minecraft.getInstance();
        if (client.level != null && client.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && ErydonPropertyPickGesture.isCopying()
                && PickedBlockProperties.owns(client.level.getBlockState(hit.getBlockPos()))) {
            callback.setReturnValue(ItemStack.EMPTY);
        }
    }
}
