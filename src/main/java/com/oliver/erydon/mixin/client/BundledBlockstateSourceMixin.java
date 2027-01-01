package com.oliver.erydon.mixin.client;

import com.oliver.erydon.client.model.MultipartGrouping;
import net.minecraft.client.resources.model.BlockStateModelLoader;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockStateModelLoader.LoadedJson.class)
abstract class BundledBlockstateSourceMixin implements MultipartGrouping.Source {
    @Unique private ResourceLocation erydon$file;

    @Override public void erydon$markBundled(ResourceLocation file) { erydon$file = file; }
    @Override public ResourceLocation erydon$bundledFile() { return erydon$file; }
}
