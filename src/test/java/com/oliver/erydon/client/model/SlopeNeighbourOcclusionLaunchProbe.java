package com.oliver.erydon.client.model;

import com.oliver.erydon.block.StoneFaceCullingTest;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;

/** Checks real block states/render layers, exiting before a window or world is opened. */
public final class SlopeNeighbourOcclusionLaunchProbe implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            // Pre-launch skips the shader reload that initializes Iris's per-block render layers.
            if (net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) {
                Class<?> type = Class.forName("net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings");
                Object settings = type.getField("INSTANCE").get(null);
                if (type.getMethod("getBlockTypeIds").invoke(settings) == null) {
                    type.getMethod("setBlockTypeIds", java.util.Map.class).invoke(settings, java.util.Map.of());
                }
            }
            StoneFaceCullingTest.verifyPlacedStates();
            SlopeNeighbourOcclusionTest.runNeighbourChecks();
            System.out.println("ERYDON_SLOPE_OCCLUSION_OK");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }
}
