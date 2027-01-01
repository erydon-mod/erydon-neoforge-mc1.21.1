package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.profile.ErydonLoadProfiler;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

public final class ErydonModelPerformanceProbePlugin implements ModelLoadingPlugin {
    private static final ResourceLocation SLOPE_MINI_CTM_PHASE = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "slope_mini_ctm");
    private static final ResourceLocation PROBE_PHASE = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "model_performance_probe");

    @Override
    public void onInitializeModelLoader(Context pluginContext) {
        if (!ErydonLoadProfiler.isEnabled()) {
            return;
        }

        ErydonLoadProfiler.beginModelReload();
        pluginContext.modifyModelAfterBake().addPhaseOrdering(ModelModifier.WRAP_LAST_PHASE, PROBE_PHASE);
        pluginContext.modifyModelAfterBake().addPhaseOrdering(SLOPE_MINI_CTM_PHASE, PROBE_PHASE);
        pluginContext.modifyModelAfterBake().addPhaseOrdering(GothicArchCtmModelLoadingPlugin.REPEAT_CTM_PHASE, PROBE_PHASE);
        pluginContext.modifyModelAfterBake().addPhaseOrdering(ModernArchCtmModelLoadingPlugin.REPEAT_CTM_PHASE, PROBE_PHASE);
        pluginContext.modifyModelAfterBake().register(PROBE_PHASE, (model, context) -> {
            ModelResourceLocation mid = context.topLevelId();
            ResourceLocation id = mid == null ? context.resourceId() : mid.id();
            if (mid == null) {
                return model;
            }

            if (!Erydon.MOD_ID.equals(id.getNamespace())) {
                ErydonLoadProfiler.inspectFinalModel(mid, model);
                return model;
            }

            ErydonLoadProfiler.inspectFinalModel(mid, model);
            return model;
        });
    }
}
