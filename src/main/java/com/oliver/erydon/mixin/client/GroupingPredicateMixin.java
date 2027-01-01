package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.oliver.erydon.client.model.MultipartGrouping;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.world.level.block.state.StateDefinition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

@Mixin(targets = "net.minecraft.client.resources.model.BlockStateModelLoader$ModelGroupKey")
abstract class GroupingPredicateMixin {
    @WrapOperation(method = "lambda$create$0", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/model/multipart/Selector;getPredicate(Lnet/minecraft/world/level/block/state/StateDefinition;)Ljava/util/function/Predicate;"))
    private static Predicate<BlockState> erydon$prepared(Selector component,
            StateDefinition<Block, BlockState> manager, Operation<Predicate<BlockState>> original) {
        return MultipartGrouping.get(component, manager, original);
    }
}
