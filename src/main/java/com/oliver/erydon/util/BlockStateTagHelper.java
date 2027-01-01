package com.oliver.erydon.util;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.DebugStickState;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.properties.Property;

public final class BlockStateTagHelper {
    private BlockStateTagHelper() {}

    public static boolean hasBlockStateTag(ItemStack stack) {
        return stack.getItem() instanceof BlockItem && stack.has(DataComponents.BLOCK_STATE);
    }

    public static BlockState applyBlockStateTag(BlockState state, ItemStack stack) {
        return hasBlockStateTag(stack) ? stack.get(DataComponents.BLOCK_STATE).apply(state) : state;
    }

    public static CompoundTag customData(ItemStack stack) {
        return stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
    }

    public static String debugProperty(ItemStack stack, Block block) {
        Property<?> property = stack.getOrDefault(DataComponents.DEBUG_STICK_STATE,
                DebugStickState.EMPTY).properties().get(block.builtInRegistryHolder());
        return property == null ? "" : property.getName();
    }

    public static void selectProperty(ItemStack stack, Block block, Property<?> property) {
        stack.update(DataComponents.DEBUG_STICK_STATE, DebugStickState.EMPTY,
                selection -> selection.withProperty(block.builtInRegistryHolder(), property));
    }
}
