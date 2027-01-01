package com.oliver.erydon.block;

import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;

import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import static com.oliver.erydon.block.GeorgianWallGallery.place;
import static com.oliver.erydon.block.GeorgianWallOblique.mask;

/** Real item placement and world interaction across the two empty cells of a level 2:1 span. */
final class GeorgianWallObliqueChecks {
    private GeorgianWallObliqueChecks() {}

    static int verify(ServerLevel world, DiagonalWallBlock wall, DiagonalWallBlock ashlar,
                      BiConsumer<Boolean, String> check) {
        int count = 0;
        for (Direction major : Direction.Plane.HORIZONTAL) {
            for (Direction minor : List.of(major.getClockWise(), major.getCounterClockWise())) {
                // The first half projects into the next chunk, even for the negative facings.
                BlockPos edge = new BlockPos(16 * ++count, 10, 1440);
                BlockPos a = major.getAxisDirection() == Direction.AxisDirection.POSITIVE ? edge.relative(major, -1) : edge;
                BlockPos near = a.relative(major), far = near.relative(minor);
                BlockPos b = far.relative(major), c = b.relative(major, 2).relative(minor);
                BlockPos left = a.relative(minor), right = b.relative(minor, -1);
                var run = Set.of(a, b, c);
                GeorgianWallObstructionChecks.loadNeighbours(world, run);
                for (BlockPos pos : BlockPos.betweenClosed(a, c)) {
                    world.removeBlock(pos, false);
                    world.setBlockAndUpdate(pos.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                }
                place(world, wall, a);
                place(world, ashlar, b);
                int forward = mask(world, a), reverse = mask(world, b);
                check.accept(Integer.bitCount(forward) == 1 && Integer.bitCount(reverse) == 1 && forward != reverse,
                        "missing reciprocal 2:1 arms at " + a);
                verifyVisible(world, a, check);
                verifyVisible(world, b, check);
                interaction(world, a, b, check);
                interaction(world, b, a, check);

                for (BlockPos obstacle : List.of(near, far)) {
                    world.setBlockAndUpdate(obstacle, Blocks.STONE_BRICKS.defaultBlockState());
                    check.accept(mask(world, a) == 0 && mask(world, b) == 0, "2:1 crossed masonry at " + obstacle);
                    world.removeBlock(obstacle, false);
                    check.accept(mask(world, a) == forward && mask(world, b) == reverse,
                            "2:1 failed to reconnect after clearing " + obstacle);
                }
                place(world, wall, far);
                Direction diagonal = major.getClockWise() == minor ? major : minor;
                check.accept(mask(world, a) == 0 && mask(world, b) == 0
                                && world.getBlockState(a).getValue(GeorgianWallGallery.diagonal(diagonal))
                                && world.getBlockState(b).getValue(GeorgianWallGallery.cardinal(major.getOpposite())) != WallSide.NONE,
                        "2:1 bypassed a connected 45-degree and straight run at " + a);
                world.removeBlock(far, false);

                // Two ordinary parallel walls one cell apart must not grow an X across the passage.
                place(world, wall, left);
                place(world, wall, right);
                for (BlockPos corner : List.of(a, left, b, right)) {
                    check.accept(mask(world, corner) == 0, "2:1 crossed parallel walls at " + corner);
                }
                world.removeBlock(left, false);
                world.removeBlock(right, false);
                place(world, wall, c);
                GeorgianWallObstructionChecks.recalc(world, wall, c, run, check);
                check.accept(mask(world, a) == forward && mask(world, b) == (forward | reverse) && mask(world, c) == reverse,
                        "three-wall 2:1 run broke after recalc at " + b);
                verifyVisible(world, b, check);
                check.accept(!DiagonalWallBlock.isPierSection(world.getBlockState(b)),
                        "straight 2:1 run acquired an isolated pier at " + b);
                world.removeBlock(b, false);
                check.accept(mask(world, a) == 0 && mask(world, c) == 0
                                && !collides(world, Vec3.atCenterOf(a).lerp(Vec3.atCenterOf(b), .375).add(0, .4, 0)),
                        "2:1 retained an arm after removing the centre wall at " + b);
                place(world, ashlar, b);
                check.accept(mask(world, b) == (forward | reverse), "2:1 replacement lost a neighbour at " + b);
            }
        }
        return count;
    }

    private static void verifyVisible(ServerLevel world, BlockPos pos, BiConsumer<Boolean, String> check) {
        var state = world.getBlockState(pos);
        check.accept(GeorgianWallOblique.visibleMask(world, pos, state) == mask(world, pos),
                "visible 2:1 arms differ from the clear routes at " + pos);
        var shape = state.getCollisionShape(world, pos);
        check.accept(shape == state.getCollisionShape(world, pos)
                        && shape.toAabbs().size() <= CollisionShapeBudget.MAX_BOXES,
                "2:1 collision missed the cache or exceeded the box budget at " + pos);
    }

    private static void interaction(ServerLevel world, BlockPos owner, BlockPos other, BiConsumer<Boolean, String> check) {
        var marker = new Marker(EntityType.MARKER, world);
        Vec3 delta = Vec3.atLowerCornerOf(other.subtract(owner));
        Vec3 across = new Vec3(-delta.z, 0, delta.x).normalize().scale(.4);
        // Halfway between the quarter and midpoint balusters, outside either owning block.
        Vec3 gap = Vec3.atCenterOf(owner).add(delta.scale(.375));
        var top = world.clip(new ClipContext(gap.add(0, .65, 0), gap,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        check.accept(top.getType() == HitResult.Type.BLOCK && top.getBlockPos().equals(owner) && top.getDirection() == Direction.UP,
                "2:1 handrail pick missed its owner at " + owner);
        Vec3 post = Vec3.atCenterOf(owner).add(delta.scale(.25));
        var baluster = world.clip(new ClipContext(post.add(across), post.subtract(across),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        check.accept(baluster.getType() == HitResult.Type.BLOCK && baluster.getBlockPos().equals(owner),
                "2:1 baluster pick missed its owner at " + owner);
        var through = world.clip(new ClipContext(gap.add(across), gap.subtract(across),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
        check.accept(through.getType() == HitResult.Type.MISS, "2:1 closed the baluster gap at " + owner);
        check.accept(collides(world, gap.add(0, -.45, 0)) && collides(world, gap.add(0, .4, 0)),
                "2:1 movement missed the base or handrail at " + owner);
    }

    private static boolean collides(ServerLevel world, Vec3 point) {
        return world.getBlockCollisions(null, AABB.ofSize(point, .02, .02, .02)).iterator().hasNext();
    }
}
