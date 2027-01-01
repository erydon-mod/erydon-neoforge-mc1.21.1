package com.oliver.erydon.item;

import com.oliver.erydon.block.CorniceAssemblyBlock;
import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceBlock;
import com.oliver.erydon.block.CoverBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** A ceiling skin may share its existing cell with moulding. */
public final class CoverItem extends ErydonBlockItem {
    public CoverItem(Block block, Properties settings) { super(block, settings); }

    @Override public InteractionResult useOn(UseOnContext context) {
        var clicked = context.getLevel().getBlockState(context.getClickedPos());
        // The moulding can hide the ceiling from the ray. Clicking it still skins
        // the ceiling immediately above, without moving either occupied cell.
        if (clicked.getBlock() instanceof CorniceBlock || clicked.getBlock() instanceof CorniceAssemblyBlock) {
            var placement = new CorniceItem.Placement(context, new CorniceItem.Target(context.getClickedPos(), Direction.DOWN));
            var part = ((CoverBlock) getBlock()).getStateForPlacement(placement);
            if (part != null && part.canSurvive(context.getLevel(), context.getClickedPos())
                    && CorniceAssembly.canAdd(context.getLevel(), context.getClickedPos(), part)) {
                return CorniceAssemblyPlacement.add(placement, part);
            }
        }
        BlockPos adjacent = context.getClickedPos().relative(context.getClickedFace());
        if (CorniceAssemblyPlacement.sharedHost(context.getLevel().getBlockState(adjacent))) {
            return place(new CorniceItem.Placement(context, new CorniceItem.Target(adjacent, context.getClickedFace())));
        }
        return super.useOn(context);
    }

    @Override public InteractionResult place(BlockPlaceContext context) {
        if (CorniceAssemblyPlacement.sharedHost(context.getLevel().getBlockState(context.getClickedPos()))) {
            return CorniceAssemblyPlacement.add(context, ((CoverBlock) getBlock()).getStateForPlacement(context));
        }
        return super.place(context);
    }

    @Override public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        return context instanceof CorniceItem.Placement ? context : super.updatePlacementContext(context);
    }
}
