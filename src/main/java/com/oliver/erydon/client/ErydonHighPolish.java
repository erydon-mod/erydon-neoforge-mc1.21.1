package com.oliver.erydon.client;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.ErydonConfig;
import com.oliver.erydon.HighPolishSettings;
import com.oliver.erydon.block.AlcoveBlock;
import net.fabricmc.fabric.api.blockrenderlayer.v1.BlockRenderLayerMap;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

/** Restart-bound preference: no settings polling, world scanning or extra render passes. */
public final class ErydonHighPolish {
    private static final HighPolishSettings ACTIVE = ErydonConfig.clientSettings().highPolish();

    private ErydonHighPolish() { }

    public static boolean usesHighPolish(String namespace, String path) {
        return PolishedStoneMaterials.enabled(ACTIVE, namespace, path);
    }

    public static HighPolishSettings activeSettings() { return ACTIVE; }

    public static boolean twoWayEnabled() { return ACTIVE.twoWayEnabled(); }

    public static void registerLayers() {
        int matched = 0;
        for (var block : BuiltInRegistries.BLOCK) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            // Raw-authoring alcoves are stone too. Their JSON version does not
            // justify transparent terrain, even when the polish option is on.
            if (block instanceof AlcoveBlock && Erydon.MOD_ID.equals(id.getNamespace())) {
                BlockRenderLayerMap.INSTANCE.putBlock(block, RenderType.solid());
            }
            if (!PolishedStoneMaterials.includes(id.getNamespace(), id.getPath())) continue;
            matched++;
        }
        Erydon.LOGGER.info("[{}] High polish {} using opaque stone ({} eligible blocks; glazing {}; two-way {}; changes require restart)",
                Erydon.MOD_ID, ACTIVE.enabled() ? "on" : "off", matched,
                ACTIVE.glazingEnabled() ? "on" : "off",
                ACTIVE.twoWayEnabled() ? "on" : "off");
    }
}
