package com.oliver.erydon.item;

import com.oliver.erydon.block.LayerBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;

public class ErydonLayerItem extends ErydonBlockItem {
    public ErydonLayerItem(Block block, Item.Properties settings) {
        super(block, settings);
    }

    private void playPlaceSound(Level world, BlockPos pos, Player player, BlockState state) {
        SoundType soundGroup = state.getSoundType();
        world.playSound(player, pos, soundGroup.getPlaceSound(), SoundSource.BLOCKS,
                (soundGroup.getVolume() + 1.0F) / 2.0F,
                soundGroup.getPitch() * 0.8F);
    }

    @Override
    public InteractionResult useOn(UseOnContext context) {
        if (context.getPlayer() != null && context.getPlayer().isShiftKeyDown()) {
            return super.useOn(context);
        }
        Level world = context.getLevel();
        BlockPos clickedPos = context.getClickedPos();
        Direction face = context.getClickedFace();
        BlockState clickedState = world.getBlockState(clickedPos);

        // Case 1: Clicking a layer block itself (top or bottom face) -> increment in place
        if (clickedState.getBlock() == this.getBlock() && clickedState.hasProperty(LayerBlock.LAYERS)) {
            int layers = clickedState.getValue(LayerBlock.LAYERS);
            if (layers < 8 && (face == Direction.UP || face == Direction.DOWN)) {
                if (!world.isClientSide) {
                    BlockState newState = clickedState.setValue(LayerBlock.LAYERS, layers + 1);
                    world.setBlock(clickedPos, newState, Block.UPDATE_ALL);
                    playPlaceSound(world, clickedPos, context.getPlayer(), newState);
                    Player player = context.getPlayer();
                    ItemStack stack = context.getItemInHand();
                    if (player == null || !player.getAbilities().instabuild) {
                        stack.shrink(1);
                    }
                }
                return InteractionResult.SUCCESS;
            }
        }

        // Case 2: Clicking the underside of ANY block -> try to increment the adjacent layer below
        if (face == Direction.DOWN) {
            BlockPos belowPos = clickedPos.below();
            BlockState belowState = world.getBlockState(belowPos);
            if (belowState.getBlock() == this.getBlock() && belowState.hasProperty(LayerBlock.LAYERS)) {
                int layers = belowState.getValue(LayerBlock.LAYERS);
                if (layers < 8) {
                    if (!world.isClientSide) {
                        BlockState newState = belowState.setValue(LayerBlock.LAYERS, layers + 1);
                        world.setBlock(belowPos, newState, Block.UPDATE_ALL);
                        playPlaceSound(world, belowPos, context.getPlayer(), newState);
                        Player player = context.getPlayer();
                        ItemStack stack = context.getItemInHand();
                        if (player == null || !player.getAbilities().instabuild) {
                            stack.shrink(1);
                        }
                    }
                    return InteractionResult.SUCCESS;
                }
            }
        }

        // Fallback to normal placement rules (this covers placing a new stack above/below)
        return super.useOn(context);
    }
}
