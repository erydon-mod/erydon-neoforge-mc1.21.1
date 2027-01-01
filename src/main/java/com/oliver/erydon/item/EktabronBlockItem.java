package com.oliver.erydon.item;

import com.oliver.erydon.block.EktabronBlock;
import com.oliver.erydon.block.EktabronPlacement;
import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.gameevent.GameEvent;

/** A top/bottom click assembles a whole fitted layer; sneaking starts an independent seed. */
public final class EktabronBlockItem extends ErydonBlockItem {
    public EktabronBlockItem(Block block, Properties settings) { super(block, settings); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var world = context.getLevel();
        BlockPos hit = context.getClickedPos();
        Player player = context.getPlayer();
        BlockState selected = world.getBlockState(hit);
        if (!selected.is(getBlock()) || context.getClickedFace().getAxis() != Direction.Axis.Y
                || (player != null && player.isShiftKeyDown())) return super.useOn(context);
        if (world.isClientSide) return InteractionResult.SUCCESS;
        var access = EktabronPlacement.access(world, player);
        var plan = EktabronPlacement.planAddLayer(access, hit, context.getClickedFace());
        if (plan.status() == EktabronPlacement.Status.UNLOADED) {
            if (player != null) player.displayClientMessage(Component.translatable("message.erydon.ektabron.unloaded"), true);
            return InteractionResult.FAIL;
        }
        if (plan.created() == 0 || plan.status() != EktabronPlacement.Status.APPLIED) return InteractionResult.CONSUME;
        ItemStack held = context.getItemInHand();
        boolean creative = player != null && player.getAbilities().instabuild;
        if (!creative && available(player, held) < plan.created()) {
            if (player != null) player.displayClientMessage(Component.translatable("message.erydon.ektabron.items", plan.created()), true);
            return InteractionResult.FAIL;
        }
        var outcome = plan.apply(access);
        if (!outcome.success()) return InteractionResult.FAIL;
        BlockPos placed = plan.changes().stream().filter(c -> !c.before().is(getBlock()) && c.after().is(getBlock()))
                .findFirst().orElseThrow().pos();
        if (player instanceof ServerPlayer serverPlayer) CriteriaTriggers.PLACED_BLOCK.trigger(serverPlayer, placed, held);
        if (!creative) consume(player, held, plan.created());
        if (player != null) player.awardStat(Stats.ITEM_USED.get(this));
        var sound = getBlock().defaultBlockState().getSoundType();
        world.playSound(null, placed, sound.getPlaceSound(), SoundSource.BLOCKS,
                (sound.getVolume() + 1) / 2, sound.getPitch() * .8f);
        world.gameEvent(GameEvent.BLOCK_PLACE, placed, GameEvent.Context.of(player, world.getBlockState(placed)));
        return InteractionResult.CONSUME;
    }

    private int available(Player player, ItemStack held) {
        int count = held.getCount();
        if (player != null) for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack != held && stack.is(this)) count += stack.getCount();
        }
        return count;
    }

    private void consume(Player player, ItemStack held, int count) {
        int fromHand = Math.min(count, held.getCount());
        held.shrink(fromHand);
        count -= fromHand;
        if (player != null) for (int i = 0; i < player.getInventory().getContainerSize() && count > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack == held || !stack.is(this)) continue;
            int take = Math.min(count, stack.getCount());
            stack.shrink(take);
            count -= take;
        }
        if (count != 0) throw new IllegalStateException("Ektabron placement inventory changed during synchronous edit");
    }
}
