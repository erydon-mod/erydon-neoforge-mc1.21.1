package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.profile.ErydonLoadProfiler;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class CeilingCofferedModelLoadingPlugin implements ModelLoadingPlugin {

    @Override
    public void onInitializeModelLoader(Context pluginContext) {
        DynamicBakedModelCache cache = new DynamicBakedModelCache();
        pluginContext.addModels(extraModels());

        pluginContext.modifyModelAfterBake().register((model, context) -> {
            ModelResourceLocation mid = context.topLevelId();
            if (mid == null) {
                return model;
            }

            if (!Erydon.MOD_ID.equals(mid.id().getNamespace()) || !ErydonModelFamilyIndex.isCofferedCeilingBlock(mid.id().getPath())) {
                return model;
            }

            return cache.wrap(mid, model, CeilingCofferedBakedModel::new,
                    ErydonLoadProfiler.customWrapObserver("coffered_ceilings", "inventory".equals(mid.variant())));
        });
    }

    private static List<ResourceLocation> extraModels() {
        Set<ResourceLocation> models = new LinkedHashSet<>();
        for (String blockPath : ErydonModelFamilyIndex.get().cofferedCeilings()) {
            for (ResourceLocation modelId : CeilingCofferedBakedModel.modelIdsForBlock(blockPath)) {
                if (!isCorniceModel(modelId)) {
                    models.add(modelId);
                }
            }
        }
        return new ArrayList<>(models);
    }

    private static boolean isCorniceModel(ResourceLocation id) {
        return Erydon.MOD_ID.equals(id.getNamespace()) && id.getPath().startsWith("block/cornice/");
    }

}
