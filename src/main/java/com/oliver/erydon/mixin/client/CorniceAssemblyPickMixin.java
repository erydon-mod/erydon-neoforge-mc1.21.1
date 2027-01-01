package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.block.CorniceAssemblyBlock;
import com.oliver.erydon.client.ErydonBlockPick;
import com.oliver.erydon.client.ErydonPropertyPickGesture;
import com.oliver.erydon.item.PickedBlockProperties;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(Minecraft.class)
public abstract class CorniceAssemblyPickMixin {
    @WrapOperation(method = "pickBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getCloneItemStack(Lnet/minecraft/world/phys/HitResult;Lnet/minecraft/world/level/LevelReader;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/entity/player/Player;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack erydon$pickOriginalPart(BlockState state, HitResult hit, LevelReader world, BlockPos pos, Player player,
                                              Operation<ItemStack> original) {
        return PickedBlockProperties.owns(state) ? ErydonBlockPick.pick(world, pos, state, ErydonPropertyPickGesture.isCopying())
                : original.call(state, hit, world, pos, player);
    }

    @WrapOperation(method = "pickBlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/multiplayer/ClientLevel;getBlockEntity(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity erydon$avoidCarrierNbtOnPartItem(ClientLevel world, BlockPos pos, Operation<BlockEntity> original) {
        return world.getBlockState(pos).getBlock() instanceof CorniceAssemblyBlock ? null : original.call(world, pos);
    }
}
