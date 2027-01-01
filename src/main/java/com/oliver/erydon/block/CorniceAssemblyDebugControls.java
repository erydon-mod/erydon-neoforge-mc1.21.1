package com.oliver.erydon.block;

import com.oliver.erydon.options.OptionPolicy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.util.List;

/** Edit the actual part under the cursor, retaining the normal debug-stick controls. */
public final class CorniceAssemblyDebugControls {
    private CorniceAssemblyDebugControls() { }

    public static boolean use(Player player, Level world, BlockPos pos, boolean update, ItemStack stack) {
        if (!player.canUseGameMasterBlocks()) return false;
        var contents = CorniceAssembly.contents(world, pos);
        if (contents.parts().isEmpty()) return false;
        var start = player.getEyePosition();
        int index = CorniceAssembly.partIndexAt(world, pos, start, start.add(player.getViewVector(1).scale(8)));
        if (index < 0 || index >= contents.parts().size()) return false;
        BlockState part = contents.parts().get(index);
        List<Property<?>> properties = OptionPolicy.controls(world, pos, part);
        if (properties.isEmpty()) return false;
        String id = BuiltInRegistries.BLOCK.getKey(part.getBlock()).toString();
        String selectedName = com.oliver.erydon.util.BlockStateTagHelper.debugProperty(stack, part.getBlock());
        int selectedIndex = -1;
        for (int i = 0; i < properties.size(); i++) {
            if (properties.get(i).getName().equals(selectedName)) selectedIndex = i;
        }
        if (selectedIndex < 0) selectedIndex = !update && player.isSecondaryUseActive() ? properties.size() - 1 : 0;
        else if (!update) selectedIndex = Math.floorMod(selectedIndex + (player.isSecondaryUseActive() ? -1 : 1), properties.size());
        Property<?> selected = properties.get(selectedIndex);
        com.oliver.erydon.util.BlockStateTagHelper.selectProperty(stack, part.getBlock(), selected);
        BlockState displayed = part;
        if (update) {
            BlockState next = OptionPolicy.cycle(world, pos, part, selected, player.isSecondaryUseActive());
            if (CorniceAssembly.replacePart(world, pos, index, next)) {
                CoverBlock.refreshSharedCover(world, pos);
                displayed = next;
            }
        }
        player.displayClientMessage(Component.translatable(update ? "item.minecraft.debug_stick.update" : "item.minecraft.debug_stick.select",
                selected.getName(), value(displayed, selected)), true);
        return true;
    }

    private static <T extends Comparable<T>> String value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
