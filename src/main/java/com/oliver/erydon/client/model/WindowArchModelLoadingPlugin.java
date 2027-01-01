package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.profile.ErydonLoadProfiler;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

public final class WindowArchModelLoadingPlugin implements ModelLoadingPlugin {

    @Override
    public void onInitializeModelLoader(Context pluginContext) {
        DynamicBakedModelCache cache = new DynamicBakedModelCache();
        pluginContext.addModels(extraModels());

        pluginContext.modifyModelAfterBake().register((model, context) -> {
            ModelResourceLocation mid = context.topLevelId();
            if (mid == null) {
                return model;
            }

            if (!Erydon.MOD_ID.equals(mid.id().getNamespace()) || !ErydonModelFamilyIndex.isWindowArchBlock(mid.id().getPath())) {
                return model;
            }

            return cache.wrap(mid, model, WindowArchBakedModel::new,
                    ErydonLoadProfiler.customWrapObserver("arch_windows", "inventory".equals(mid.variant())));
        });
    }

    private static List<ResourceLocation> extraModels() {
        List<ResourceLocation> models = new ArrayList<>();
        models.add(WindowArchBakedModel.MIRROR_MATERIAL_MODEL);
        for (String blockPath : ErydonModelFamilyIndex.get().archWindows()) {
            for (String suffix : WindowArchBakedModel.MODEL_SUFFIXES) {
                models.add(WindowArchBakedModel.modelId(blockPath, suffix));
            }
        }
        return models;
    }
}
