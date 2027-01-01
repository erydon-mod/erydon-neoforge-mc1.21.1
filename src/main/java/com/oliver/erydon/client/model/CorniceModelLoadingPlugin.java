package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.profile.ErydonLoadProfiler;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public final class CorniceModelLoadingPlugin implements ModelLoadingPlugin {

    @Override
    public void onInitializeModelLoader(Context pluginContext) {
        DynamicBakedModelCache cache = new DynamicBakedModelCache();
        CorniceFittedCache fittedQuads = new CorniceFittedCache();
        pluginContext.addModels(extraModels());

        pluginContext.modifyModelAfterBake().register((model, context) -> {
            ModelResourceLocation mid = context.topLevelId();
            if (mid == null) {
                return model;
            }

            if (!Erydon.MOD_ID.equals(mid.id().getNamespace()) || !ErydonModelFamilyIndex.isCorniceBlock(mid.id().getPath())) {
                return model;
            }

            return cache.wrap(mid, model, wrapped -> new CorniceBakedModel(wrapped, fittedQuads),
                    ErydonLoadProfiler.customWrapObserver("cornices", "inventory".equals(mid.variant())));
        });
    }

    private static List<ResourceLocation> extraModels() {
        List<ResourceLocation> models = new ArrayList<>();
        for (String blockPath : ErydonModelFamilyIndex.get().cornices()) {
            for (String suffix : CorniceBakedModel.modelSuffixes(blockPath)) {
                models.add(CorniceBakedModel.modelId(blockPath, suffix));
            }
        }
        return models;
    }
}
