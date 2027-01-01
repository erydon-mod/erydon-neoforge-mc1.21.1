package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** A single visible diameter control; ownership coordinates and end roles stay internal. */
public final class EktabronDebugControls {
    private EktabronDebugControls() { }

    public static boolean use(Player player, BlockState state, Level world, BlockPos pos,
                              boolean update, ItemStack stick) {
        if (!player.canUseGameMasterBlocks()) return false;
        int diameter = EktabronLayout.part(state.getValue(EktabronBlock.PART)).diameter();
        // Diameter is a virtual control, not a serializable block property.
        net.minecraft.world.item.component.CustomData.update(net.minecraft.core.component.DataComponents.CUSTOM_DATA, stick,
                nbt -> nbt.putString("erydon:ektabron_control", "diameter"));
        if (update && !world.isClientSide) {
            int desired = Math.max(1, Math.min(8, diameter + (player.isSecondaryUseActive() ? -1 : 1)));
            var outcome = EktabronPlacement.resize(EktabronPlacement.access(world, player), pos, desired);
            if (outcome.status() == EktabronPlacement.Status.UNLOADED) {
                player.displayClientMessage(Component.translatable("message.erydon.ektabron.unloaded"), true);
                return true;
            }
            if (outcome.status() == EktabronPlacement.Status.APPLIED) diameter = desired;
        }
        if (!world.isClientSide) player.displayClientMessage(Component.translatable("message.erydon.ektabron.diameter", diameter), true);
        return true;
    }
}
