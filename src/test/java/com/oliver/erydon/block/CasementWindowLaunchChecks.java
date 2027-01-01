package com.oliver.erydon.block;

import com.oliver.erydon.block.CasementWindowBlock.Style;
import com.oliver.erydon.block.WindowArchBlock.Glass;
import com.oliver.erydon.block.WindowFrenchGeorgianBlock.SillSide;
import com.oliver.erydon.client.model.CasementWindowRenderingChecks;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import static com.oliver.erydon.block.WindowGothicBlock.*;
import static com.oliver.erydon.block.WindowGothicLaunchChecks.contains;

public final class CasementWindowLaunchChecks {
    private CasementWindowLaunchChecks() {}

    public static void run() throws Exception {
        for (Style style : Style.values()) {
            var block = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "test" + style.suffix),
                    new CasementWindowBlock(BlockBehaviour.Properties.of().noOcclusion().dynamicShape(), style));
            require(block.getStateDefinition().getPossibleStates().size() == 288, "Unexpected casement state count");
            checkSillOutlines(block);
            for (Direction face : Direction.Plane.HORIZONTAL) {
                for (int width : new int[]{1, 2, 3, 4, 5}) {
                    var view = WindowFrenchGeorgianLaunchProbe.world();
                    var origin = new BlockPos(15, 63, 15);
                    Direction right = face.getClockWise();
                    var state = block.defaultBlockState().setValue(FACING, face);
                    for (int x = width-1; x >= 0; x--) for (int y = 0; y < 3; y++) {
                        var pos = origin.relative(right, x).above(y);
                        view.states.put(pos, state);
                        block.setPlacedBy(view, pos, state, null, ItemStack.EMPTY);
                    }
                    for (int x = 0; x < width; x++) {
                        var pos = origin.relative(right, x).above(2);
                        var head = view.getBlockState(pos);
                        require(layout(head, view, pos).top(), "Missing fixed head");
                        require(head.getValue(JOIN) == state.getValue(JOIN), "Placement changed a neighbouring hinge");
                        for (Mirror mirror : Mirror.values()) {
                            require(block.mirror(block.mirror(head, mirror), mirror) == head, "Unstable mirror");
                        }
                    }
                    view.states.put(origin, view.getBlockState(origin).setValue(OPEN, true)
                            .setValue(GLASS, Glass.TWO_WAY_REVERSED).setValue(SILL_SIDE, SillSide.INWARD));
                    var result = ClusterRecalcSafety.run(view, () -> block.recalcCluster(view, origin));
                    require(result.recalculated() && result.positions().size() == width*3, "Missed cluster cells");
                    for (var p : result.positions()) {
                        var s = view.getBlockState(p);
                        require(s.getValue(OPEN) && s.getValue(GLASS) == Glass.TWO_WAY_REVERSED
                                && s.getValue(SILL_SIDE) == SillSide.INWARD, "Lost a synchronised control");
                        require(s.getValue(JOIN) == state.getValue(JOIN), "Recalc regrouped independent columns");
                        var row = layout(s, view, p);
                        if (!row.top()) require((row.wing() == Wing.NONE) == (!p.equals(origin.above(p.getY()-63))
                                        && !p.equals(origin.relative(right, width-1).above(p.getY()-63))),
                                "Only outer casements should remain in an open run");
                    }
                    if (width == 2 && style == Style.BYZANTINE) {
                        var shortColumn = origin.relative(right).above();
                        view.states.remove(shortColumn.above());
                        for (var pos : new BlockPos[]{origin.above(2), shortColumn})
                            require(layout(view.getBlockState(pos), view, pos).top(), "Missing stepped fan");
                    }
                }
            }
            CasementWindowRenderingChecks.run(block);
        }
        System.out.println("ERYDON_CASEMENTS_OK styles=3 states=864 facings=4 widths=1..5 glazing=crystal sillOutlines=raised");
    }

    private static void checkSillOutlines(CasementWindowBlock block) throws Exception {
        var view = WindowFrenchGeorgianLaunchProbe.world();
        var pos = new BlockPos(15, 64, 15);
        var context = CollisionContext.empty();
        double reach = switch (block.style()) {
            case MODERN -> 2.27;
            case ROMANESQUE -> 2.40;
            case BYZANTINE -> 2.29;
        };
        for (var state : block.getStateDefinition().getPossibleStates()) {
            if (state.getValue(GLASS) != Glass.NORMAL) continue;
            var face = state.getValue(FACING);
            var turn = secondaryFacing(state);
            // Isolated head, bottom leaf, open centre or post, and middle row.
            for (int row = 0; row < 4; row++) {
                view.states.clear();
                view.states.put(pos, state);
                if (row > 0) view.states.put(pos.above(), state);
                if (row == 2) {
                    view.states.put(pos.relative(face.getClockWise()), state);
                    view.states.put(pos.relative(face.getCounterClockWise()), state);
                }
                if (row == 3) view.states.put(pos.below(), state);
                var outline = block.getShape(state, view, pos, context);
                var collision = block.getCollisionShape(state, view, pos, context);
                require(outline == block.getShape(state, view, pos, context), "Rebuilt a casement outline");
                for (var arm : new Direction[]{face, turn}) {
                    if (arm == null) continue;
                    for (var side : new SillSide[]{SillSide.INWARD, SillSide.OUTWARD}) {
                        boolean shown = row != 3 && state.getValue(SILL_SIDE) == side;
                        double end = side == SillSide.INWARD ? 4+reach : -reach;
                        double step = side == SillSide.INWARD ? .005 : -.005;
                        require(contains(outline, arm, 8, .01, end-step) == shown
                                        && contains(outline, arm, 8, 1.49, end-step) == shown,
                                "Wrong casement nose position " + state);
                        require(!contains(outline, arm, 8, .5, end+step)
                                        && !contains(outline, arm, 8, -.01, end-step)
                                        && !contains(outline, arm, 8, 1.51, end-step),
                                "Casement outline extends beyond the sill");
                        require(!contains(collision, arm, 8, .5, end-step), "Sill projection changed collision");
                    }
                }
            }
        }
    }

    private static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }
}
