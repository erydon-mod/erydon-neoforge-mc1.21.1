package com.oliver.erydon.client;

import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.repository.PackCompatibility;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackSelectionConfig;
import net.minecraft.server.packs.repository.Pack;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.network.chat.Component;

import java.util.List;
import java.util.Optional;
import java.util.function.Supplier;

public final class TestResourcePacks {
    private TestResourcePacks() {}

    public static PackLocationInfo info(String id) {
        return new PackLocationInfo(id, Component.literal(id), PackSource.DEFAULT, Optional.empty());
    }

    public static Pack profile(String id, Supplier<PackResources> factory, String description) {
        return new Pack(info(id), new Pack.ResourcesSupplier() {
            @Override public PackResources openPrimary(PackLocationInfo info) {
                return factory.get();
            }

            @Override public PackResources openFull(PackLocationInfo info, Pack.Metadata metadata) {
                return factory.get();
            }
        }, new Pack.Metadata(Component.literal(description), PackCompatibility.COMPATIBLE,
                FeatureFlagSet.of(), List.of()),
                new PackSelectionConfig(false, Pack.Position.TOP, false));
    }
}
