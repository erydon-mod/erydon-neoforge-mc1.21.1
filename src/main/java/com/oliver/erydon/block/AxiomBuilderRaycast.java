package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;

/** Axiom's Builder Tools skip air cells and never call the normal BlockView owner hooks. */
public final class AxiomBuilderRaycast {
    private static final int MAX_STEPS = 3000;
    private final Level world;
    private final CollisionContext context;
    private final Vec3 start, direction;
    private final BlockHitResult original, target;
    private final boolean checkObstruction;
    private final BlockPos.MutableBlockPos owner = new BlockPos.MutableBlockPos();
    private final LevelChunkSection[] sections = new LevelChunkSection[8];
    private final int[] radii = new int[8];
    private int steps;

    private AxiomBuilderRaycast(Level world, CollisionContext context, Vec3 start, Vec3 direction, BlockHitResult original) {
        this.world = world;
        this.context = context;
        this.start = start;
        this.direction = direction;
        this.original = original;
        this.target = original.getType() == HitResult.Type.BLOCK ? original : null;
        // Axiom may have tested an owner's outline beyond its cell before visiting the actual surface.
        checkObstruction = target != null && !OverhangingPartRaycast.contains(target.getBlockPos(), target.getLocation())
                && candidate(world.getBlockState(target.getBlockPos()));
    }

    public static BlockHitResult correct(Level world, CollisionContext context, Vec3 start, Vec3 direction,
                                         BlockHitResult original) {
        direction = direction.normalize();
        // Match the Builder Tools entry plane when flying outside the build height.
        if (start.y < world.getMinBuildHeight() || start.y >= world.getMaxBuildHeight()) {
            boolean below = start.y < world.getMinBuildHeight();
            if (below ? direction.y <= 0 : direction.y >= 0) return original;
            double entry = below ? world.getMinBuildHeight() + .01 : world.getMaxBuildHeight() - .01;
            start = start.add(direction.scale((entry - start.y) / direction.y));
        }
        var ray = new AxiomBuilderRaycast(world, context, start, direction, original);
        // Axiom places its miss marker at 64 blocks, but searches up to 3000 cell crossings.
        // Leave enough segment to test the whole final cell behind a layer's virtual editing post.
        double length = ray.target == null ? MAX_STEPS + 2 : start.distanceTo(original.getLocation()) + 2;
        return BlockGetter.traverseBlocks(start, start.add(direction.scale(length)), ray,
                AxiomBuilderRaycast::step, r -> r.original);
    }

    private BlockHitResult step(BlockPos cell) {
        if (steps++ > MAX_STEPS || world.isOutsideBuildHeight(cell) || !world.hasChunkAt(cell)) return original;
        BlockHitResult best = target;
        // Use a short segment for the shape test. VoxelShape treats 0.1% of a long ray as inside the camera.
        Vec3 end = null;
        if (checkObstruction && steps > 1) {
            BlockState state = world.getBlockState(cell);
            if (!state.isAir() && !candidate(state)) {
                end = start.add(direction.scale(steps + 3));
                var hit = state.getShape(world, cell, context).clip(start, end, cell);
                if (hit != null && OverhangingPartRaycast.contains(cell, hit.getLocation())
                        && hit.getLocation().distanceToSqr(start) < target.getLocation().distanceToSqr(start))
                    best = hit.withPosition(cell.immutable());
            }
        }

        // Fitted caps and mitres extend up to two cells horizontally. Other owners touch at most one.
        int x = cell.getX(), y = cell.getY(), z = cell.getZ();
        for (int cx = (x - 2) >> 4; cx <= (x + 2) >> 4; cx++) for (int cz = (z - 2) >> 4; cz <= (z + 2) >> 4; cz++) {
            var chunk = world.getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            for (int cy = (y - 1) >> 4; cy <= (y + 1) >> 4; cy++) {
                int index = world.getSectionIndexFromSectionY(cy);
                if (index < 0 || index >= chunk.getSections().length) continue;
                LevelChunkSection section = chunk.getSection(index);
                int radius = radius(section, cx, cy, cz);
                if (radius == 0) continue;
                int maxX = Math.min(x + radius, (cx << 4) + 15);
                int maxY = Math.min(y + 1, (cy << 4) + 15);
                int maxZ = Math.min(z + radius, (cz << 4) + 15);
                for (int i = Math.max(x - radius, cx << 4); i <= maxX; i++)
                    for (int j = Math.max(y - 1, cy << 4); j <= maxY; j++)
                        for (int k = Math.max(z - radius, cz << 4); k <= maxZ; k++) {
                            if (steps == 1 && i == x && j == y && k == z) continue;
                            var state = section.getBlockState(i & 15, j & 15, k & 15);
                            if (state.isAir() || !canReach(state, x - i, y - j, z - k)) continue;
                            owner.set(i, j, k);
                            if (end == null) end = start.add(direction.scale(steps + 3));
                            best = OverhangingPartRaycast.nearerShape(world, start, end, cell, owner, state,
                                    state.getShape(world, owner, context), best);
                        }
            }
        }
        if (best != target) return best;
        // The top of a multiface post lies on the cell boundary. Process the support itself first.
        if (target != null && target.getBlockPos().equals(cell) && OverhangingPartRaycast.contains(cell, target.getLocation()))
            return original;
        return null;
    }

    // Adjacent sections have distinct parity along each axis. Cache only for this ray, never across edits.
    private int radius(LevelChunkSection section, int x, int y, int z) {
        if (section.hasOnlyAir()) return 0;
        int slot = (x & 1) | ((y & 1) << 1) | ((z & 1) << 2);
        if (sections[slot] != section) {
            sections[slot] = section;
            radii[slot] = section.maybeHas(s -> s.getBlock() instanceof CopingBlock || CorniceAssembly.isOwner(s))
                    ? 2 : section.maybeHas(AxiomBuilderRaycast::candidate) ? 1 : 0;
        }
        return radii[slot];
    }

    private static boolean candidate(BlockState state) {
        return canReach(state, 0, 0, 0);
    }

    private static boolean canReach(BlockState state, int dx, int dy, int dz) {
        if (state.getBlock() instanceof CopingBlock) return dy <= 0; // Includes unsupported saved offsets.
        if (CorniceAssembly.isOwner(state)) return dy == 0;
        return Math.abs(dx) <= 1 && Math.abs(dz) <= 1 && OverhangingPartRaycast.canReach(state, dx, dy, dz);
    }
}
