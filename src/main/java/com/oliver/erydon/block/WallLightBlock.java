package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

public final class WallLightBlock extends LightBlock {
    public WallLightBlock(Properties settings) {
        super(settings, Layout.WALL);
    }

    @Override
    protected boolean usesCompactWallStateSchema() {
        return true;
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        var held = player.getItemInHand(hand);
        var lightItem = asItem();
        if (hand == InteractionHand.MAIN_HAND && held.isEmpty() && player.getItemInHand(InteractionHand.OFF_HAND).is(lightItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!held.is(lightItem)) return super.useItemOn(usedStack, state, world, pos, player, hand, hit);
        if (player.isSecondaryUseActive()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && OptionPolicy.apply(server, pos, state, state.cycle(STYLE))
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }
}
