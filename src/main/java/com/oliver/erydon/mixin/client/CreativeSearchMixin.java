package com.oliver.erydon.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.item.ErydonBlockCategories;
import com.oliver.erydon.item.ErydonBlockItem;
import net.minecraft.client.multiplayer.SessionSearchTrees;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.stream.Stream;

/** 1.21 indexes with a registry-backed context, so a null world no longer identifies a search. */
@Mixin(SessionSearchTrees.class)
abstract class CreativeSearchMixin {
    @ModifyReturnValue(method = "lambda$getTooltipLines$0", at = @At("RETURN"))
    private static Stream<Component> erydon$searchTerms(Stream<Component> original, Item.TooltipContext context,
                                                   TooltipFlag type, ItemStack stack) {
        if (!type.isCreative() || context == Item.TooltipContext.EMPTY
                || !(stack.getItem() instanceof ErydonBlockItem)) return original;
        var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (!Erydon.MOD_ID.equals(id.getNamespace())) return original;
        return Stream.concat(original, ErydonBlockCategories.searchTerms(id.getPath()).stream().map(Component::literal));
    }
}
