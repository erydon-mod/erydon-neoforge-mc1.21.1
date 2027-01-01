package com.oliver.erydon.item;

import com.oliver.erydon.block.GlazingVerticalSlopeBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.InteractionResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Extend a diagonal pane through its real end, rather than into a cardinal neighbour. */
public final class GlazingVerticalDiagonalItem extends ErydonBlockItem {
    // The end rail is one model pixel long on the diagonal. Allow one 1/128
    // selection voxel on each horizontal coordinate of its projected footprint.
    private static final double END_DEPTH = Math.sqrt(2) / 16 + 2.0 / 128 + 1.e-5;
    private static final double END_WIDTH = 2.0 / 16 + 1.e-5;

    public GlazingVerticalDiagonalItem(Block block, Properties settings) { super(block, settings); }

    public static final class Placement extends BlockPlaceContext {
        private final BlockPos target;
        private final BlockPos support;
        public final Direction facing;

        private Placement(BlockPlaceContext original, BlockPos support, BlockPos target, Direction facing) {
            super(original);
            this.support = support;
            this.target = target;
            this.facing = facing;
        }

        @Override public BlockPos getClickedPos() { return target == null ? super.getClickedPos() : target; }

        @Override public boolean canPlace() {
            BlockPos pos = getClickedPos();
            return super.canPlace() && getLevel().isInWorldBounds(pos) && getLevel().getWorldBorder().isWithinBounds(pos)
                    && (getPlayer() == null || (getLevel().mayInteract(getPlayer(), pos)
                    // canPlaceOn subtracts the side to inspect the supporting block.
                    && getPlayer().mayUseItemAt(support.relative(getClickedFace()), getClickedFace(), getItemInHand())));
        }
    }

    @Override public InteractionResult place(BlockPlaceContext context) {
        // Vanilla checks canPlace before asking getPlacementContext, which would
        // reject a clear diagonal destination when its cardinal neighbour is full.
        return super.place(updatePlacementContext(context));
    }

    @Override public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        if (context instanceof Placement || (context.getPlayer() != null && context.getPlayer().isShiftKeyDown())) {
            return context;
        }
        BlockPos clicked = context.replacingClickedOnBlock() ? context.getClickedPos()
                : context.getClickedPos().relative(context.getClickedFace().getOpposite());
        BlockState source = context.getLevel().getBlockState(clicked);
        if (!(source.getBlock() instanceof GlazingVerticalSlopeBlock)) return context;

        Direction side = context.getClickedFace(), facing = source.getValue(GlazingVerticalSlopeBlock.FACING);
        if (side.getAxis() == Direction.Axis.Y) {
            return new Placement(context, clicked, clicked.relative(side), facing);
        }

        Vec3 hit = context.getClickLocation().subtract(Vec3.atLowerCornerOf(clicked));
        // North/South panes run NE-SW; East/West panes run NW-SE.
        boolean falling = facing.getAxis() == Direction.Axis.Z;
        int dx, dz;
        if (side.getAxis() == Direction.Axis.X) {
            dx = side.getStepX();
            dz = falling ? -dx : dx;
        } else {
            dz = side.getStepZ();
            dx = falling ? -dz : dz;
        }
        double endX = dx > 0 ? 1 : 0, endZ = dz > 0 ? 1 : 0;
        if (Math.abs(hit.x - endX) > END_WIDTH || Math.abs(hit.z - endZ) > END_WIDTH) return context;
        if (dx * (endX - hit.x) + dz * (endZ - hit.z) > END_DEPTH) return context;
        return new Placement(context, clicked, clicked.offset(dx, 0, dz), facing);
    }
}
