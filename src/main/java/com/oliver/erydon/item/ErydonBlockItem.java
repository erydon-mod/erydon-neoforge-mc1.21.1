package com.oliver.erydon.item;

import com.oliver.erydon.Erydon;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

import java.util.List;

public class ErydonBlockItem extends BlockItem {
    public ErydonBlockItem(Block block, Item.Properties settings) {
        super(block, settings);
    }

    @Override
    public void appendHoverText(ItemStack stack, Item.TooltipContext tooltipContext, List<Component> tooltip, TooltipFlag context) {
        super.appendHoverText(stack, tooltipContext, tooltip, context);

        if (tooltipContext != Item.TooltipContext.EMPTY || !context.isCreative()) {
            return;
        }

        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId == null || !Erydon.MOD_ID.equals(itemId.getNamespace())) {
            return;
        }

        for (String searchTerm : ErydonBlockCategories.searchTerms(itemId.getPath())) {
            tooltip.add(Component.literal(searchTerm));
        }
    }
}
