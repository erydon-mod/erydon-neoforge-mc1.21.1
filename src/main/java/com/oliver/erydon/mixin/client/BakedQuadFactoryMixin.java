package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.oliver.erydon.client.model.HorizontalUvLock;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

// 1.21 no longer passes the model ID into BakedQuadFactory. Intercept both
// the culled and unculled quad paths while the JSON model is still available.
@Mixin(BlockModel.class)
public abstract class BakedQuadFactoryMixin {
    @Shadow public String name;

    // NeoForge delegates JSON model baking from bake to bakeVanilla.
    @ModifyExpressionValue(
            method = "bakeVanilla(Lnet/minecraft/client/resources/model/ModelBaker;Lnet/minecraft/client/renderer/block/model/BlockModel;Ljava/util/function/Function;Lnet/minecraft/client/resources/model/ModelState;Z)Lnet/minecraft/client/resources/model/BakedModel;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/model/BlockModel;bakeFace(Lnet/minecraft/client/renderer/block/model/BlockElement;Lnet/minecraft/client/renderer/block/model/BlockElementFace;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;Lnet/minecraft/core/Direction;Lnet/minecraft/client/resources/model/ModelState;)Lnet/minecraft/client/renderer/block/model/BakedQuad;"),
            require = 2)
    private BakedQuad erydon$projectFlatHorizontalUvs(BakedQuad quad) {
        return name != null && name.startsWith("erydon:") && HorizontalUvLock.shouldProjectAtBake(ResourceLocation.tryParse(name))
                ? HorizontalUvLock.projectFlatHorizontal(quad) : quad;
    }
}
