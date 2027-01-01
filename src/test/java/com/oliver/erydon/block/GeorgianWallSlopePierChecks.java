package com.oliver.erydon.block;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/** Operates the actual side-click pier control on placed flights and checks the pier at the handoff itself. */
final class GeorgianWallSlopePierChecks {
    private enum Support { STAIRS_45, STAIRS_SHALLOW, SLABS, RAMP_45, RAMP_SHALLOW, GLASS_45, GLASS_SHALLOW }
    private enum Landing { STRAIGHT, SIDE, DIAGONAL, OPEN }

    static int verify(ServerLevel world, DiagonalWallBlock wall, BiConsumer<Boolean, String> check) {
        GeorgianWallJointPierShapeChecks.check(check);
        int count = 0;
        for (Support surface : Support.values()) {
            for (Landing landing : Landing.values()) {
                for (Direction uphill : Direction.Plane.HORIZONTAL) {
                    BlockPos base = new BlockPos(16 + 18 * (count % 14), 10, 1210 + 16 * (count / 14));
                    flight(world, wall, base, uphill, surface, landing, check);
                    count++;
                }
            }
        }
        for (int i = 0; i < 2; i++) {
            sharedLanding(world, wall, new BlockPos(16 + 18 * i, 10, 1354), i == 1, check);
        }
        return count + 2;
    }

    private static void flight(ServerLevel world, DiagonalWallBlock wall, BlockPos base, Direction uphill,
                               Support surface, Landing landing, BiConsumer<Boolean, String> check) {
        boolean shallow = surface != Support.STAIRS_45 && surface != Support.RAMP_45 && surface != Support.GLASS_45;
        Map<BlockPos, BlockState> supports = new LinkedHashMap<>();
        BlockPos[] run = GeorgianWallGallery.flight(supports, base, uphill, shallow, surface == Support.SLABS);
        for (int i = 1; i < run.length; i++) {
            switch (surface) {
                case RAMP_45, RAMP_SHALLOW -> supports.put(run[i], GeorgianWallSmoothSlopeChecks.ramp(shallow, i, uphill));
                case GLASS_45, GLASS_SHALLOW -> supports.put(run[i], GeorgianWallGlazingChecks.pane(shallow, i,
                        "bronze", uphill, StairsShape.STRAIGHT, Half.BOTTOM));
            }
        }
        BlockPos lowFlat = extendLanding(supports, run[0], uphill.getOpposite(), uphill.getClockWise(), landing);
        BlockPos highFlat = extendLanding(supports, run[3], uphill, uphill.getCounterClockWise(), landing);
        if (shallow && landing == Landing.STRAIGHT) {
            // The high flat wall may occupy the upper half of the last shallow stair or smooth wedge.
            supports.put(highFlat, supports.get(run[2]));
        }
        if (landing == Landing.OPEN) {
            // Masonry on the low or high deck must never masquerade as a real level rail.
            world.setBlock(run[0].relative(uphill.getOpposite()), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
            world.setBlock(run[3].relative(uphill), Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
            // This side branch meets the centre of an otherwise continuous flight.
            extendLanding(supports, run[2], uphill, uphill.getClockWise(), Landing.SIDE);
        }
        GeorgianWallGallery.placeLayout(world, wall, supports, false);
        GeorgianWallObstructionChecks.loadNeighbours(world, supports.keySet());
        wall.tick(world.getBlockState(base), world, base, world.getRandom());
        for (BlockPos end : List.of(run[0], run[3])) {
            checkPier(world, end, landing != Landing.OPEN, "placed " + surface + " " + landing, check);
            if (landing == Landing.STRAIGHT) {
                // Deserialized 2.0.10 inclined sections carry UP=true, even at a true joint.
                BlockState old = world.getBlockState(end).setValue(BlockStateProperties.UP, true);
                world.setBlock(end, old, Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
            }
        }
        if (landing == Landing.STRAIGHT) {
            // Older builds also placed the joint pier one block beyond a straight transition.
            for (BlockPos flat : List.of(lowFlat, highFlat)) {
                Direction towardFlight = flat.equals(lowFlat) ? uphill : uphill.getOpposite();
                BlockState old = world.getBlockState(flat).setValue(BlockStateProperties.UP, true)
                        .setValue(GeorgianWallGallery.cardinal(towardFlight), WallSide.TALL);
                world.setBlock(flat, old, Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_CLIENTS);
                checkPier(world, flat, true, "old flat pier marker before recalc", check);
            }
        }
        GeorgianWallObstructionChecks.recalc(world, wall, base, supports.keySet(), check);
        GeorgianWallPierSpacing spacing = GeorgianWallPierSpacing.EVERY_4;
        do {
            boolean enabled = spacing.piersEnabled();
            String label = surface + " " + uphill + " " + landing + " " + spacing;
            for (int i = 0; i < run.length; i++) {
                boolean end = i == 0 || i == 3;
                boolean joint = landing == Landing.OPEN ? i == 2 : end;
                checkPier(world, run[i], enabled && joint, label, check);
                if (landingProbe(landing, i, spacing)) {
                    VoxelShape outline = world.getBlockState(run[i]).getShape(world, run[i]);
                    check.accept(hasPierCap(outline) == enabled, "joint selection width " + label + " at " + run[i]);
                }
            }
            if (landing != Landing.OPEN) {
                checkPier(world, lowFlat, false, "first flat after " + label, check);
                checkPier(world, highFlat, false, "first flat after " + label, check);
            }
            click(world, wall, base, check);
            spacing = spacing.next();
        } while (spacing != GeorgianWallPierSpacing.EVERY_4);
    }

    private static boolean landingProbe(Landing landing, int section, GeorgianWallPierSpacing spacing) {
        return landing == Landing.STRAIGHT && (section == 0 || section == 3)
                && (spacing == GeorgianWallPierSpacing.JOINTS_ONLY || spacing == GeorgianWallPierSpacing.NONE);
    }

    private static BlockPos extendLanding(Map<BlockPos, BlockState> supports, BlockPos end, Direction forward,
                                          Direction side, Landing landing) {
        BlockPos first = end;
        for (int i = 1; i <= 3 && landing != Landing.OPEN; i++) {
            BlockPos pos = end;
            if (landing != Landing.STRAIGHT) pos = pos.relative(side, i);
            if (landing != Landing.SIDE) pos = pos.relative(forward, i);
            if (i == 1) first = pos;
            supports.put(pos, Blocks.SMOOTH_STONE.defaultBlockState());
        }
        return first;
    }

    private static void sharedLanding(ServerLevel world, DiagonalWallBlock wall, BlockPos hub, boolean hasFlat,
                                      BiConsumer<Boolean, String> check) {
        Map<BlockPos, BlockState> supports = new LinkedHashMap<>();
        GeorgianWallGallery.flight(supports, hub, Direction.EAST, true, false);
        for (int i = 1; i <= 2; i++) {
            supports.put(hub.north(i).above(i), GeorgianWallSmoothSlopeChecks.ramp(false, i, Direction.NORTH));
        }
        if (hasFlat) extendLanding(supports, hub, Direction.SOUTH, Direction.WEST, Landing.STRAIGHT);
        GeorgianWallGallery.placeLayout(world, wall, supports, false);
        GeorgianWallObstructionChecks.recalc(world, wall, hub, supports.keySet(), check);
        check.accept(GeorgianWallSlopeResolver.resolve(world, world.getBlockState(hub), hub).isJunction(),
                "shared slope pier fixture missing two flights at " + hub);
        click(world, wall, hub, check); // every five
        click(world, wall, hub, check); // joints only
        checkPier(world, hub, hasFlat, "two flights with level exit=" + hasFlat, check);
        click(world, wall, hub, check); // none
        checkPier(world, hub, false, "two flights, piers disabled", check);
    }

    private static void checkPier(ServerLevel world, BlockPos pos, boolean expected, String label,
                                  BiConsumer<Boolean, String> check) {
        BlockState state = world.getBlockState(pos);
        var mode = GeorgianWallSlopeResolver.resolve(world, state, pos);
        boolean pier = mode.isSlope() ? GeorgianWallJunction.hasPier(state, mode) : DiagonalWallBlock.isPierSection(state);
        check.accept(pier == expected, label + " expected pier=" + expected + " at " + pos + " (" + mode + ")");
    }

    private static boolean hasPierCap(VoxelShape shape) {
        // All four corners sit inside the authored pier cap and outside the ordinary post.
        for (double x : new double[]{3.5, 12.5}) for (double z : new double[]{3.5, 12.5}) {
            if (shape.clip(new Vec3(x / 16, 15.0 / 16, z / 16),
                    new Vec3(x / 16, 14.5 / 16, z / 16), BlockPos.ZERO) == null) return false;
        }
        return true;
    }

    static void click(ServerLevel world, DiagonalWallBlock wall, BlockPos pos, BiConsumer<Boolean, String> check) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), Direction.EAST, pos, false);
        var player = FakePlayer.get(world);
        check.accept(world.getBlockState(pos).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND),
                        world, player, InteractionHand.MAIN_HAND, hit).result().consumesAction(),
                "pier control failed at " + pos);
    }
}
