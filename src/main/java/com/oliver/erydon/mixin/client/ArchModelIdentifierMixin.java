package com.oliver.erydon.mixin.client;

import com.oliver.erydon.block.ArchRomanesqueBlock;
import com.oliver.erydon.block.ArchLayerBlock;
import com.oliver.erydon.block.EktabronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/** Runtime family wrappers read the supplied state, so each material needs one model ID. */
@Mixin(BlockModelShaper.class)
public abstract class ArchModelIdentifierMixin {
    @Unique private static final Map<ResourceLocation, ModelResourceLocation> erydon$archIds = new ConcurrentHashMap<>();

    @Inject(method = "stateToModelLocation(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/world/level/block/state/BlockState;)Lnet/minecraft/client/resources/model/ModelResourceLocation;",
            at = @At("HEAD"), cancellable = true)
    private static void erydon$sharedArchModel(ResourceLocation id, BlockState state,
                                              CallbackInfoReturnable<ModelResourceLocation> cir) {
        if (state.getBlock() instanceof ArchRomanesqueBlock || state.getBlock() instanceof ArchLayerBlock
                || state.getBlock() instanceof EktabronBlock) {
            cir.setReturnValue(erydon$archIds.computeIfAbsent(id, key -> new ModelResourceLocation(key, "")));
        }
    }
}
