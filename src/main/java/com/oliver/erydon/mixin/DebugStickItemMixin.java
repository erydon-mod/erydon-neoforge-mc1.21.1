package com.oliver.erydon.mixin;

import com.oliver.erydon.block.*;
import com.oliver.erydon.compat.daedalon.CapitalDebugControls;
import com.oliver.erydon.options.OptionPolicy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DebugStickItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.network.chat.Component;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// The later-applied lower-priority HEAD injection runs before the older companion's handler.
@Mixin(value = DebugStickItem.class, priority = 900)
public abstract class DebugStickItemMixin {
    @Inject(method = "handleInteraction", at = @At("HEAD"), cancellable = true)
    private void erydon$controls(Player player, BlockState state, LevelAccessor world, BlockPos pos,
            boolean update, ItemStack stack, CallbackInfoReturnable<Boolean> callback) {
        if (CapitalDebugControls.handles(state)) {
            callback.setReturnValue(CapitalDebugControls.use(player, state, world, pos, update, stack));
            return;
        }
        var id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (!id.getNamespace().equals("erydon")) return;
        callback.setReturnValue(player instanceof ServerPlayer server && player.canUseGameMasterBlocks()
                && server.serverLevel() == world && OptionPolicy.editable(server, pos)
                && erydon$edit(server, state, pos, update, stack));
    }

    private static boolean erydon$edit(ServerPlayer player, BlockState state, BlockPos pos,
                                       boolean update, ItemStack stick) {
        var world = player.serverLevel();
        boolean reverse = player.isSecondaryUseActive();
        var block = state.getBlock();
        if (block instanceof EktabronBlock)
            return EktabronDebugControls.use(player, state, world, pos, update, stick);
        if (block instanceof CorniceAssemblyBlock)
            return CorniceAssemblyDebugControls.use(player, world, pos, update, stick);
        if (block instanceof AlcoveBlock alcove) return alcove.changeWidth(player, pos, update, reverse);
        if (block instanceof ArchRomanesqueBlock arch) return arch.debugWidth(player, pos, update, reverse);
        if (block instanceof DiagonalWallBlock wall) return wall.changeSpacing(player, pos, update, reverse);

        var controls = OptionPolicy.controls(world, pos, state);
        if (controls.isEmpty()) return false;
        String previous = com.oliver.erydon.util.BlockStateTagHelper.debugProperty(stick, block);
        if (block instanceof ColumnBlock && ColumnComponents.turnsTogether(state)
                && previous.equals(ColumnBlock.BASE_ORIENTATION.getName()))
            previous = ColumnBlock.CAPITAL_ORIENTATION.getName();
        int index = -1;
        for (int i = 0; i < controls.size(); i++)
            if (controls.get(i).getName().equals(previous)) index = i;
        if (index < 0) index = reverse && !update ? controls.size() - 1 : 0;
        else if (!update) index = Math.floorMod(index + (reverse ? -1 : 1), controls.size());
        var property = controls.get(index);
        com.oliver.erydon.util.BlockStateTagHelper.selectProperty(stick, block, property);
        if (update) {
            var next = OptionPolicy.cycle(world, pos, state, property, reverse);
            if (!OptionPolicy.apply(player, pos, state, next)) return false;
            state = world.getBlockState(pos);
        }
        player.displayClientMessage(Component.translatable(update ? "item.minecraft.debug_stick.update"
                : "item.minecraft.debug_stick.select", property.getName(), erydon$value(state, property)), true);
        return true;
    }

    private static <T extends Comparable<T>> String erydon$value(BlockState state, Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
