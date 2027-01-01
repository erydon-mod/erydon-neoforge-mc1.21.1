package com.oliver.erydon.client.model;

import net.fabricmc.fabric.api.client.model.loading.v1.FabricBakedModelManager;
import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;

/** The NeoForge compiler sees the vanilla types before the renderer mixins apply. */
final class NeoModels {
    private NeoModels() {}

    static FabricBakedModelManager models(ModelManager manager) {
        return (FabricBakedModelManager) manager;
    }

    static FabricBakedModel renderer(BakedModel model) {
        return (FabricBakedModel) model;
    }
}
