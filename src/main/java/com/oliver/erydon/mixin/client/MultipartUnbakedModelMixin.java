package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.oliver.erydon.Erydon;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import java.util.IdentityHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Function;

@Mixin(MultiPart.class)
public abstract class MultipartUnbakedModelMixin implements com.oliver.erydon.client.model.ErydonMultipart {
    @Unique private boolean erydon$reuse;
    @Override public void erydon$enableBakeReuse() { erydon$reuse = true; }

    @Unique
    private static final AtomicBoolean ERYDON$REUSE_LOGGED = new AtomicBoolean();

    @Unique
    private final Map<ModelState, BakedModel> erydon$cachedBakes = new IdentityHashMap<>();

    @WrapMethod(method = "bake")
    private BakedModel erydon$reuseMultipartBake(ModelBaker baker,
                                                  Function<Material, TextureAtlasSprite> textureGetter,
                                                  ModelState settings,
                                                  Operation<BakedModel> original) {
        if (!erydon$reuse) {
            return original.call(baker, textureGetter, settings);
        }

        synchronized (erydon$cachedBakes) {
            if (erydon$cachedBakes.containsKey(settings)) {
                if (ERYDON$REUSE_LOGGED.compareAndSet(false, true)) {
                    Erydon.LOGGER.info("[{}] Reload-scoped multipart blockstate bake reuse is active.", Erydon.MOD_ID);
                }
                return erydon$cachedBakes.get(settings);
            }

            BakedModel baked = original.call(baker, textureGetter, settings);
            erydon$cachedBakes.put(settings, baked);
            return baked;
        }
    }
}
