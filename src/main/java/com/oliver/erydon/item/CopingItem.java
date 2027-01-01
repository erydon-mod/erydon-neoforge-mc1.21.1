package com.oliver.erydon.item;

import com.oliver.erydon.block.CopingBlock;
import com.oliver.erydon.block.ShallowSlopeBlock;
import com.oliver.erydon.block.SlopeBlock;
import com.oliver.erydon.block.SlopeSteepBlock;
import com.oliver.erydon.block.SlopeVerticalBlock;
import com.oliver.erydon.block.SlopeVerticalShallowBroadBlock;
import com.oliver.erydon.block.SlopeVerticalShallowNarrowBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.properties.Half;

/** A stepped steep face may raycast as a side; still cap the clicked slope. */
public final class CopingItem extends ErydonBlockItem {
    public CopingItem(Block block, Properties settings) { super(block, settings); }

    public record Target(BlockPos pos, boolean offset) { }
    public static Target target(BlockGetter world,BlockPos clicked) {
        var state=world.getBlockState(clicked);
        BlockPos target=clicked.above();
        if (world.getBlockState(target).canBeReplaced()) return new Target(target,false);
        if (!(state.getBlock() instanceof SlopeSteepBlock steep) || steep.variant()!=SlopeSteepBlock.Variant.UPPER
                || state.getValue(SlopeSteepBlock.HALF)!=Half.BOTTOM) return null;
        Direction facing=state.getValue(SlopeSteepBlock.FACING);
        var obstruction=world.getBlockState(target);
        if (!(obstruction.getBlock() instanceof SlopeSteepBlock lower) || lower.variant()!=SlopeSteepBlock.Variant.LOWER
                || obstruction.getValue(SlopeSteepBlock.FACING)!=facing || obstruction.getValue(SlopeSteepBlock.HALF)!=Half.BOTTOM) return null;
        target=target.relative(facing);
        return world.getBlockState(target).canBeReplaced() ? new Target(target,true) : null;
    }

    public static final class Placement extends BlockPlaceContext {
        public final BlockPos supportPos;
        public final boolean offset;
        private final BlockPos target;
        Placement(UseOnContext original, BlockPos supportPos, BlockPos target, boolean offset) {
            super(original); this.supportPos=supportPos; this.target=target; this.offset=offset;
        }
        @Override public BlockPos getClickedPos() { return target==null ? super.getClickedPos() : target; }
        @Override public Direction getClickedFace() { return Direction.UP; }
    }

    @Override public InteractionResult useOn(UseOnContext original) {
        BlockPos clicked=original.getClickedPos();
        var state=original.getLevel().getBlockState(clicked);
        if (!fittedSupport(state)) return super.useOn(original);
        Target target=target(original.getLevel(),clicked);
        return target==null ? InteractionResult.FAIL : place(new Placement(original,clicked,target.pos(),target.offset()));
    }

    @Override public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        if (context instanceof Placement) return context;
        BlockPos clicked = context.replacingClickedOnBlock() ? context.getClickedPos()
                : context.getClickedPos().relative(context.getClickedFace().getOpposite());
        BlockState state = context.getLevel().getBlockState(clicked);
        if (fittedSupport(state)) {
            return BlockPlaceContext.at(context, clicked.above(), Direction.UP);
        }
        return context;
    }
    private static boolean fittedSupport(BlockState state) {
        Block block = state.getBlock();
        return block instanceof SlopeBlock || block instanceof ShallowSlopeBlock || block instanceof SlopeSteepBlock
                || vertical(block) || block instanceof SlabBlock || CopingBlock.hasHalfHeightTop(state);
    }
    private static boolean vertical(Block block) {
        return block instanceof SlopeVerticalBlock || block instanceof SlopeVerticalShallowBroadBlock
                || block instanceof SlopeVerticalShallowNarrowBlock;
    }
}
