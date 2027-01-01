package com.oliver.erydon.client.tooltip;

import com.oliver.erydon.ErydonConfig;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.Util;

import java.util.List;

public final class ErydonTooltipDelay {
    private static final long HOVER_CONTINUITY_MS = 250L;

    private static ResourceLocation lastHoveredItemId;
    private static long lastHoverTimeMs;
    private static long hoverStartTimeMs;

    private ErydonTooltipDelay() {
    }

    public static List<Component> getTooltipLines(ItemStack stack) {
        if (!ErydonConfig.tooltipsEnabled()) {
            return List.of();
        }
        updateHoverState(stack);
        if (!hasDelayElapsed()) {
            return List.of();
        }
        return ErydonTooltipRegistry.getTooltipLines(stack);
    }

    private static void updateHoverState(ItemStack stack) {
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (itemId == null) {
            return;
        }

        long now = Util.getMillis();
        boolean hoverExpired = now - lastHoverTimeMs > HOVER_CONTINUITY_MS;
        if (!itemId.equals(lastHoveredItemId) || hoverExpired) {
            lastHoveredItemId = itemId;
            hoverStartTimeMs = now;
        }
        lastHoverTimeMs = now;
    }

    private static boolean hasDelayElapsed() {
        return Util.getMillis() - hoverStartTimeMs >= ErydonConfig.tooltipDelayMs();
    }
}
