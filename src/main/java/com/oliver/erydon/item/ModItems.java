package com.oliver.erydon.item;

import com.oliver.erydon.Erydon;
import net.minecraft.world.item.Item;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;

public final class ModItems {

    public static final Item EMBLEM = Registry.register(
            BuiltInRegistries.ITEM,
            ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "emblem"),
            new Item(new Item.Properties())
    );

    private ModItems() {}

    public static void register() {
        // forces class load (and therefore registration)
    }
}
