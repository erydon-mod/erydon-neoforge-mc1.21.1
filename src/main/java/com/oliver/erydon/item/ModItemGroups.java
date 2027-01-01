package com.oliver.erydon.item;

import com.oliver.erydon.Erydon;
import net.fabricmc.fabric.api.itemgroup.v1.FabricItemGroup;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;


public final class ModItemGroups {

    public static final CreativeModeTab ERYDON = Registry.register(
            BuiltInRegistries.CREATIVE_MODE_TAB,
            ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "erydon"),
            FabricItemGroup.builder()
                    .icon(() -> new ItemStack(ModItems.EMBLEM))
                    .title(Component.translatable("itemGroup.erydon"))
                    .displayItems((context, entries) -> {
                        ErydonItemOrdering.orderedBlockItems().forEach(entries::accept);
                    })
                    .build()
    );

    private ModItemGroups() {}

    public static void register() {
        // Calling this ensures the class loads, which triggers the static registration above.
    }
}
