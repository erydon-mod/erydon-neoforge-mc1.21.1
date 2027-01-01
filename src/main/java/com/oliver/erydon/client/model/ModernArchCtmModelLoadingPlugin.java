package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;

/** Applies Modern arch world projection before the final Synapheia pass. */
public final class ModernArchCtmModelLoadingPlugin implements ModelLoadingPlugin {
    static final ResourceLocation REPEAT_CTM_PHASE = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "modern_arch_repeat_ctm");

    @Override
    public void onInitializeModelLoader(Context pluginContext) {
        pluginContext.modifyModelAfterBake().addPhaseOrdering(ModelModifier.WRAP_LAST_PHASE, REPEAT_CTM_PHASE);
        pluginContext.modifyModelAfterBake().register(REPEAT_CTM_PHASE, (model, context) -> {
            ModelResourceLocation modelId = context.topLevelId();
            if (modelId == null
                    || !isWorldModernArchModel(modelId)) {
                return model;
            }
            if (model == null) {
                return null;
            }
            String ctmSet = ErydonCtmService.get(null).modernArchCtmSetName(modelId.id().getPath());
            return ctmSet == null ? model : new ArchRepeatCtmRenderer(
                    model, ctmSet, ArchRepeatCtmRenderer.Family.MODERN);
        });
    }

    static boolean isWorldModernArchModel(ModelResourceLocation id) {
        if (!Erydon.MOD_ID.equals(id.id().getNamespace()) || "inventory".equals(id.variant())) {
            return false;
        }
        return ErydonModelFamilyIndex.isArchModernBlock(id.id().getPath());
    }
}
