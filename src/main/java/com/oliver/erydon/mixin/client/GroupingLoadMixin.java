package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.model.MultipartGrouping;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.List;
import java.util.Map;

@Mixin(BlockStateModelLoader.class)
abstract class GroupingLoadMixin {
    @Shadow @Final private Map<ResourceLocation, List<BlockStateModelLoader.LoadedJson>> blockStateResources;

    @WrapMethod(method = "loadBlockStateDefinitions")
    private void erydon$scope(ResourceLocation id, StateDefinition<Block, BlockState> manager, Operation<Void> original) {
        boolean bundled = false;
        if (Erydon.MOD_ID.equals(id.getNamespace())) {
            var file = BlockStateModelLoader.BLOCKSTATE_LISTER.idToFile(id);
            var stack = blockStateResources.get(file);
            bundled = stack != null && stack.size() == 1
                    && (Object) stack.getFirst() instanceof MultipartGrouping.Source source
                    && file.equals(source.erydon$bundledFile());
        }
        MultipartGrouping.load(manager, bundled, () -> original.call(id, manager));
    }

    @ModifyExpressionValue(method = "loadBlockStateDefinitions", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/block/model/BlockModelDefinition;getMultiPart()Lnet/minecraft/client/renderer/block/model/multipart/MultiPart;"))
    private MultiPart erydon$watchComponents(MultiPart model) {
        MultipartGrouping.observe(model);
        return model;
    }
}
