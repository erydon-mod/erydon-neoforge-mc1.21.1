package com.oliver.erydon.mixin;

import com.oliver.erydon.Erydon;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.item.PickedBlockProperties;
import com.oliver.erydon.block.ClusterRebuildableBlock;
import com.oliver.erydon.block.StackableLayer;
import com.oliver.erydon.util.BlockStateTagHelper;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BlockItem.class)
public abstract class BlockItemMixin {
    @WrapOperation(method = "place(Lnet/minecraft/world/item/context/BlockPlaceContext;)Lnet/minecraft/world/InteractionResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/Block;setPlacedBy(Lnet/minecraft/world/level/Level;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;)V"))
    private void erydon$placeAuthoredSettings(Block block, Level world, BlockPos pos, BlockState state,
                                              LivingEntity placer, ItemStack stack, Operation<Void> original) {
        original.call(block, world, pos, state, placer, stack);
        if (world instanceof ServerLevel server) PickedBlockProperties.restoreSettings(server, pos, stack);
    }

    @Inject(method = "updateBlockStateFromTag", at = @At("HEAD"), cancellable = true)
    private void erydon$preserveLayerPlacement(BlockPos pos, Level world, ItemStack stack,
                                              BlockState state, CallbackInfoReturnable<BlockState> cir) {
        // Layers already apply copied settings to fresh placements. Reapplying them here would undo an edit.
        if (state.getBlock() instanceof StackableLayer) cir.setReturnValue(state);
    }

    @Inject(method = "updateCustomBlockEntityTag", at = @At("TAIL"))
    private void erydon$restoreCopiedBlockStateAfterPlacement(
            BlockPos pos,
            Level world,
            @Nullable Player player,
            ItemStack stack,
            BlockState state,
            CallbackInfoReturnable<Boolean> cir
    ) {
        if (world.isClientSide() || !cir.getReturnValueZ() || !BlockStateTagHelper.hasBlockStateTag(stack)) {
            return;
        }

        BlockState current = world.getBlockState(pos);
        if (current.getBlock() instanceof StackableLayer) return;
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(current.getBlock());
        if (!Erydon.MOD_ID.equals(blockId.getNamespace())) {
            return;
        }

        BlockState restored = BlockStateTagHelper.applyBlockStateTag(current, stack);
        if (!restored.equals(current)) {
            world.setBlock(pos, restored, Block.UPDATE_ALL);
            current = restored;
        }

        if (current.getBlock() instanceof ClusterRebuildableBlock rebuildable) {
            rebuildable.recalcCluster(world, pos);
        }
    }
}
