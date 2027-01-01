package com.oliver.erydon.item;

import com.oliver.erydon.block.CorniceSlopePlacement;
import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;

/** Angled moulding shares front cells when necessary, never occupying the ceiling. */
public final class CorniceItem extends ErydonBlockItem {
    public CorniceItem(Block block, Properties settings) { super(block, settings); }

    public record Target(BlockPos pos, Direction outward, CorniceBlock.CorniceShape fittedShape) {
        public Target(BlockPos pos, Direction outward) { this(pos, outward, null); }
    }

    public static Target target(BlockGetter world, BlockPos support, Direction clickedSide) {
        var state = world.getBlockState(support);
        if (CorniceSlopePlacement.shapeFor(state, clickedSide) == null) return null;
        BlockPos preferred = support.relative(clickedSide);
        if (world.getBlockState(preferred).canBeReplaced()) return new Target(preferred, clickedSide);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (side != clickedSide && CorniceSlopePlacement.shapeFor(state, side) != null
                    && world.getBlockState(support.relative(side)).canBeReplaced())
                return new Target(support.relative(side), side);
        }
        return null;
    }

    public static Target target(BlockGetter world, BlockPos support, Direction clickedSide, BlockState cornice) {
        var slope = world.getBlockState(support);
        if (CorniceSlopePlacement.shapeFor(slope, clickedSide) == null) return null;
        // Prefer the clicked side even when it already holds another attachment.
        // The physical supporting edge, rather than the owner cell, is unique.
        Direction[] candidates = {clickedSide, clickedSide.getClockWise(),
                clickedSide.getOpposite(), clickedSide.getCounterClockWise()};
        for (Direction outward : candidates) {
            var shape = CorniceSlopePlacement.shapeFor(slope, outward);
            if (shape == null) continue;
            BlockPos owner = support.relative(outward);
            BlockState part = cornice.setValue(CorniceBlock.FACING, CorniceSlopePlacement.facing(slope, outward, shape))
                    .setValue(CorniceBlock.SHAPE, shape);
            if (CorniceAssembly.canAdd(world, owner, part)) return new Target(owner, outward, shape);
        }
        return null;
    }

    public static Target target(BlockGetter world, BlockPos support, Direction clickedSide, BlockState cornice, Vec3 hit) {
        BlockState state = world.getBlockState(support);
        var shape = CorniceSlopePlacement.shapeForHit(state, clickedSide, hit.subtract(Vec3.atLowerCornerOf(support)));
        if (shape == null) return null;
        if (!shape.isHalfSupport()) return target(world, support, clickedSide, cornice);
        BlockPos owner = support.relative(clickedSide);
        BlockState part = cornice.setValue(CorniceBlock.FACING, CorniceSlopePlacement.facing(state, clickedSide, shape))
                .setValue(CorniceBlock.SHAPE, shape);
        return CorniceAssembly.canAdd(world, owner, part) ? new Target(owner, clickedSide, shape) : null;
    }

    public static final class Placement extends BlockPlaceContext {
        private final Target target;
        public Placement(UseOnContext original, Target target) {
            super(original);
            this.target = target;
        }
        public CorniceBlock.CorniceShape fittedShape() { return target == null ? null : target.fittedShape(); }
        @Override public BlockPos getClickedPos() { return target == null ? super.getClickedPos() : target.pos(); }
        @Override public Direction getClickedFace() { return target == null ? super.getClickedFace() : target.outward(); }
    }

    @Override public InteractionResult useOn(UseOnContext context) {
        var source = context.getLevel().getBlockState(context.getClickedPos());
        if (CorniceSlopePlacement.shapeFor(source, context.getClickedFace()) == null
                && com.oliver.erydon.block.CorniceHalfSupports.hit(source, context.getClickedFace(),
                context.getClickLocation().subtract(Vec3.atLowerCornerOf(context.getClickedPos()))) == null) {
            // A thin ceiling cover may be the first ray hit. Attach within its
            // cell using the player's preferred wall, just as ordinary placement.
            if (CorniceAssemblyPlacement.sharedHost(source)) {
                var placement = new Placement(context, new Target(context.getClickedPos(), context.getClickedFace()));
                BlockState part = ((CorniceBlock) getBlock()).getStateForPlacement(placement);
                if (part != null && CorniceAssembly.canAdd(context.getLevel(), context.getClickedPos(), part)) {
                    return CorniceAssemblyPlacement.add(placement, part);
                }
            }
            BlockPos adjacent = context.getClickedPos().relative(context.getClickedFace());
            if (CorniceAssemblyPlacement.sharedHost(context.getLevel().getBlockState(adjacent))) {
                return place(new Placement(context, new Target(adjacent, context.getClickedFace())));
            }
            return super.useOn(context);
        }
        Target target = target(context.getLevel(), context.getClickedPos(), context.getClickedFace(), getBlock().defaultBlockState(), context.getClickLocation());
        return target == null ? InteractionResult.FAIL : place(new Placement(context, target));
    }

    @Override public InteractionResult place(BlockPlaceContext context) {
        if (CorniceAssemblyPlacement.sharedHost(context.getLevel().getBlockState(context.getClickedPos()))) {
            return CorniceAssemblyPlacement.add(context, ((CorniceBlock) getBlock()).getStateForPlacement(context));
        }
        return super.place(context);
    }

    @Override public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        return context instanceof Placement ? context : super.updatePlacementContext(context);
    }
}
