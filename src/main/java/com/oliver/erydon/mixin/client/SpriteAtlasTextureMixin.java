package com.oliver.erydon.mixin.client;

import com.oliver.erydon.client.pom.ErydonCuPomLookupTexture;
import com.oliver.erydon.client.pom.MetallicLookupTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(TextureAtlas.class)
public abstract class SpriteAtlasTextureMixin {
    @Inject(method = "upload", at = @At("HEAD"))
    private void erydon$registerInvalidCuPomLookupBeforeAtlasUpload(
            SpriteLoader.Preparations stitchResult,
            CallbackInfo ci
    ) {
        TextureAtlas atlas = (TextureAtlas) (Object) this;
        if (TextureAtlas.LOCATION_BLOCKS.equals(atlas.location())) {
            ErydonCuPomLookupTexture.registerPlaceholder();
            MetallicLookupTexture.registerPlaceholder();
        }
    }

    @Inject(method = "upload", at = @At("RETURN"))
    private void erydon$rebuildCuPomLookupAfterAtlasUpload(SpriteLoader.Preparations stitchResult, CallbackInfo ci) {
        ErydonCuPomLookupTexture.rebuildAfterBlockAtlasUpload((TextureAtlas) (Object) this);
        MetallicLookupTexture.rebuildAfterBlockAtlasUpload((TextureAtlas) (Object) this, stitchResult);
    }
}
