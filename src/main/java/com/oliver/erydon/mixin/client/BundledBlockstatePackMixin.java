package com.oliver.erydon.mixin.client;

import com.mojang.datafixers.util.Pair;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.model.MultipartGrouping;
import net.fabricmc.fabric.api.resource.ModResourcePack;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;
import java.util.Map;

@Mixin(ModelManager.class)
abstract class BundledBlockstatePackMixin {
    // Check the resource stack before discarded parse failures can obscure an override.
    @Inject(method = "lambda$loadBlockStates$12", at = @At("RETURN"))
    private static void erydon$verifySource(Map.Entry<ResourceLocation, List<Resource>> input,
            CallbackInfoReturnable<Pair<ResourceLocation, List<BlockStateModelLoader.LoadedJson>>> cir) {
        if (!Erydon.MOD_ID.equals(input.getKey().getNamespace()) || input.getValue().size() != 1) return;
        var resource = input.getValue().getFirst();
        var parsed = cir.getReturnValue().getSecond();
        if (parsed.size() == 1 && Erydon.MOD_ID.equals(resource.sourcePackId())
                && resource.source() instanceof ModResourcePack pack
                && Erydon.MOD_ID.equals(pack.getFabricModMetadata().getId())
                && Erydon.MOD_ID.equals(parsed.getFirst().source())
                && (Object) parsed.getFirst() instanceof MultipartGrouping.Source source) {
            source.erydon$markBundled(input.getKey());
        }
    }
}
