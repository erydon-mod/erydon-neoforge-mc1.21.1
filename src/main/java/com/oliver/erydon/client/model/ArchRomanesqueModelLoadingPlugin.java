package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.profile.ErydonLoadProfiler;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public final class ArchRomanesqueModelLoadingPlugin implements ModelLoadingPlugin {

    @Override
    public void onInitializeModelLoader(Context pluginContext) {
        DynamicBakedModelCache cache = new DynamicBakedModelCache();
        pluginContext.addModels(extraModels());

        pluginContext.modifyModelAfterBake().register((model, context) -> {
            ModelResourceLocation mid = context.topLevelId();
            if (mid == null) {
                return model;
            }

            if (!Erydon.MOD_ID.equals(mid.id().getNamespace()) || !ErydonModelFamilyIndex.isArchRomanesqueBlock(mid.id().getPath())) {
                return model;
            }

            return cache.wrap(mid, model, ArchRomanesqueBakedModel::new,
                    ErydonLoadProfiler.customWrapObserver("romanesque_arches", "inventory".equals(mid.variant())));
        });
    }

    private static List<ResourceLocation> extraModels() {
        List<ResourceLocation> models = new ArrayList<>();
        for (String blockPath : ErydonModelFamilyIndex.get().romanesqueArches()) {
            for (String suffix : ArchRomanesqueBakedModel.modelSuffixes(blockPath)) {
                models.add(ArchRomanesqueBakedModel.modelId(blockPath, suffix));
            }
        }
        return models;
    }
}
