package com.oliver.erydon.item;

import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceAssemblyBlock;
import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.block.CoverBlock;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.gameevent.GameEvent;

/** Vanilla placement side effects for adding a paid part to an occupied cell. */
final class CorniceAssemblyPlacement {
    private CorniceAssemblyPlacement() { }

    static boolean sharedHost(BlockState state) {
        return state.getBlock() instanceof CorniceBlock || state.getBlock() instanceof CoverBlock
                || state.getBlock() instanceof CorniceAssemblyBlock;
    }

    static BlockState stackState(BlockState state, ItemStack stack) {
        var tag = stack.get(net.minecraft.core.component.DataComponents.BLOCK_STATE);
        if (tag == null || state == null) return state;
        for (String name : tag.properties().keySet()) {
            Property<?> property = state.getBlock().getStateDefinition().getProperty(name);
            if (property != null) state = propertyValue(state, property, tag.properties().get(name));
        }
        return state;
    }

    private static <T extends Comparable<T>> BlockState propertyValue(BlockState state, Property<T> property, String value) {
        return property.getValue(value).map(parsed -> state.setValue(property, parsed)).orElse(state);
    }

    static InteractionResult add(BlockPlaceContext context, BlockState proposed) {
        var world = context.getLevel();
        BlockPos pos = context.getClickedPos();
        var player = context.getPlayer();
        BlockState part = stackState(proposed, context.getItemInHand());
        if (part == null || context.getItemInHand().isEmpty() || world.isOutsideBuildHeight(pos)
                || !world.getWorldBorder().isWithinBounds(pos)
                || player != null && (!world.mayInteract(player, pos)
                || !player.mayUseItemAt(pos, context.getClickedFace(), context.getItemInHand()))
                || !part.canSurvive(world, pos) || !CorniceAssembly.canAdd(world, pos, part)
                || !world.isUnobstructed(part, pos, player == null ? CollisionContext.empty() : CollisionContext.of(player))) {
            return InteractionResult.FAIL;
        }
        if (world.isClientSide) return InteractionResult.SUCCESS;
        if (!CorniceAssembly.add(world, pos, part)) return InteractionResult.FAIL;
        if (player instanceof ServerPlayer serverPlayer) {
            CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, pos, context.getItemInHand());
        }
        var sound = part.getSoundType();
        world.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1) / 2, sound.getPitch() * .8F);
        world.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(player, part));
        if (player == null || !player.getAbilities().instabuild) context.getItemInHand().shrink(1);
        return InteractionResult.CONSUME;
    }
}
