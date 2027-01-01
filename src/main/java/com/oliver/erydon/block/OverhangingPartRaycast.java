package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import java.util.function.Predicate;

/** Vanilla visits one cell at a time. Admit only actual surfaces in that cell, retaining their owning block. */
public final class OverhangingPartRaycast {
    private static final double EPS = 1.0e-7;

    private OverhangingPartRaycast() { }

    public static BlockHitResult closest(BlockGetter view, ClipContext context, BlockPos cell,
                                         BlockState state, BlockHitResult prior) {
        view = LoadedInteractionView.of(view);
        if (view == net.minecraft.world.level.EmptyBlockGetter.INSTANCE) return prior;
        if (prior != null && prior.getBlockPos().equals(cell) && canReach(state, 0, 0, 0)
                && !contains(cell, prior.getLocation())) prior = null;
        int x = cell.getX(), y = cell.getY(), z = cell.getZ();
        if (!(view instanceof Level world)) {
            // Server picks use only completed chunks. Snapshots also restrict their own data.
            var owner = new BlockPos.MutableBlockPos();
            for (int i = x - 1; i <= x + 1; i++) for (int k = z - 1; k <= z + 1; k++) for (int j = y - 1; j <= y + 1; j++) {
                if (i == x && j == y && k == z) continue;
                owner.set(i, j, k);
                prior = nearer(view, context, cell, owner, view.getBlockState(owner), prior);
            }
            return prior;
        }
        // Most sections have no relevant owner. Never generate a neighbouring chunk for a pick.
        SectionProbe probe = null;
        for (int cx = (x - 1) >> 4; cx <= (x + 1) >> 4; cx++) for (int cz = (z - 1) >> 4; cz <= (z + 1) >> 4; cz++) {
            var chunk = world.getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            for (int cy = (y - 1) >> 4; cy <= (y + 1) >> 4; cy++) {
                int index = world.getSectionIndexFromSectionY(cy);
                if (index < 0 || index >= chunk.getSections().length) continue;
                LevelChunkSection section = chunk.getSection(index);
                if (section.hasOnlyAir()) continue;
                int minX = Math.max(x - 1, cx << 4), maxX = Math.min(x + 1, (cx << 4) + 15);
                int minY = Math.max(y - 1, cy << 4), maxY = Math.min(y + 1, (cy << 4) + 15);
                int minZ = Math.max(z - 1, cz << 4), maxZ = Math.min(z + 1, (cz << 4) + 15);
                int volume = (1 + maxX - minX) * (1 + maxY - minY) * (1 + maxZ - minZ);
                if (probe == null) probe = new SectionProbe();
                if (volume > SectionProbe.LIMIT && !probe.mayContainOwner(section)) continue;
                for (int i = minX; i <= maxX; i++)
                    for (int j = minY; j <= maxY; j++)
                        for (int k = minZ; k <= maxZ; k++) {
                            if (i == x && j == y && k == z) continue;
                            probe.set(i, j, k);
                            prior = nearer(view, context, cell, probe, section.getBlockState(i & 15, j & 15, k & 15), prior);
                        }
            }
        }
        return prior;
    }

    /** Cap the palette check. Richly populated sections cost a bounded local scan and
     * small ordinary palettes short-circuit without 26 lookups. Never retain world state across a ray. */
    private static final class SectionProbe extends BlockPos.MutableBlockPos implements Predicate<BlockState> {
        static final int LIMIT = 8;
        private int remaining;

        boolean mayContainOwner(LevelChunkSection section) {
            remaining = LIMIT;
            return section.maybeHas(this);
        }

        @Override public boolean test(BlockState state) {
            return --remaining == 0 || canReach(state, 0, 0, 0);
        }
    }
    /** These families have measured occupied geometry in two neighbouring axes. */
    public static boolean mayCollideDiagonally(BlockState state) {
        return state.getBlock() instanceof DiagonalWallBlock
                || largePendantBody(state)
                || ArchitecturalPartRaycast.mayCollideAtEdge(state)
                || state.getBlock() instanceof StairsSpiralLargeBlock
                && state.getValue(StairsSpiralLargeBlock.PART) == StairsSpiralLargeBlock.Part.B;
    }

    private static boolean largePendantBody(BlockState state) {
        if (!(state.getBlock() instanceof LightPendantBlock) || state.getValue(LightPendantBlock.BODY) != LightPendantBlock.Body.LARGE) return false;
        var part = state.getValue(LightPendantBlock.PART);
        return part == LightPendantBlock.Part.SINGLE || part == LightPendantBlock.Part.BOTTOM;
    }

    /** Stock alcove crests reach 18.112 model pixels above the origin. A lower
     * Romanesque arch corner reaches eight pixels below its origin across both horizontal axes. */
    public static boolean withinCornerHeight(int ownerY, AABB box) {
        double above = box.minY - ownerY, below = ownerY - box.maxY;
        return (above >= 1 - EPS && above <= 18.12 / 16 + EPS)
                || (below >= -EPS && below <= .5 + EPS);
    }

    static boolean canReach(BlockState state, int dx, int dy, int dz) {
        var block = state.getBlock();
        if (block instanceof StairsSpiralLargeBlock) return dy >= 0 && state.getValue(StairsSpiralLargeBlock.PART) == StairsSpiralLargeBlock.Part.B;
        if (block instanceof DiagonalWallBlock) return true; // Incline and junction selection also depends on supports.
        if (block instanceof LightBlock) return dy == 0;
        if (block instanceof GlazingVerticalSlopeBlock) return dy == 0 && (dx == 0 || dz == 0);
        if (block instanceof GlazingFramedBlock)
            return Math.abs(dx) + Math.abs(dy) + Math.abs(dz) <= 1 && GlazingFramedBlock.mayOverhang(state);
        if (block instanceof LightPendantBlock) return dy == 0 && largePendantBody(state);
        if (block instanceof OilBurnerBlock) return dy >= 0 && (dx == 0 || dz == 0);
        if (block instanceof BrazierBlock) return dy >= 0 && dx == 0 && dz == 0;
        if (block instanceof ChimneyBlock) return dy == 0 && dz == 0;
        if (block instanceof CeilingBlock) return CeilingBlock.mayOverhang(state);
        return ArchitecturalPartRaycast.canReach(state, dx, dy, dz);
    }

    private static BlockHitResult nearer(BlockGetter view, ClipContext context, BlockPos cell, BlockPos owner,
                                         BlockState state, BlockHitResult best) {
        if (!canReach(state, cell.getX() - owner.getX(), cell.getY() - owner.getY(), cell.getZ() - owner.getZ())) return best;
        return nearerShape(view, context.getFrom(), context.getTo(), cell, owner, state,
                context.getBlockShape(state, view, owner), best);
    }

    static BlockHitResult nearerShape(BlockGetter view, Vec3 start, Vec3 end, BlockPos cell, BlockPos owner,
                                       BlockState state, VoxelShape shape, BlockHitResult best) {
        BlockHitResult hit = shape.clip(start, end, owner);
        if (hit == null || !contains(cell, hit.getLocation())) return best;
        if (best != null && hit.getLocation().distanceToSqr(start) >= best.getLocation().distanceToSqr(start)
                && !canSelectThroughTargetPost(view, cell, owner, state, best, hit, start, end)) return best;
        // Mirror vanilla's side-only override. A different ray mode may select a different shape.
        var sides = state.getInteractionShape(view, owner);
        if (sides != shape) {
            var side = sides.clip(start, end, owner);
            if (side != null && side.getLocation().distanceToSqr(start) < hit.getLocation().distanceToSqr(start))
                hit = hit.withDirection(side.getDirection());
        }
        return new BlockHitResult(hit.getLocation(), hit.getDirection(), owner.immutable(), hit.isInside());
    }

    private static boolean canSelectThroughTargetPost(BlockGetter view, BlockPos cell, BlockPos owner, BlockState state,
                                                       BlockHitResult prior, BlockHitResult partHit, Vec3 start, Vec3 end) {
        if (!prior.getBlockPos().equals(cell)) return false;
        boolean light = state.getBlock() instanceof LightBlock && owner.relative(state.getValue(LightBlock.FACING)).equals(cell);
        boolean cap = state.getBlock() instanceof CopingBlock && state.getValue(CopingBlock.SURFACE) == CopingBlock.Surface.FLAT_HALF
                && CopingBlock.supportPos(state, owner).equals(cell);
        if (!light && !cap) return false;
        BlockState support = view.getBlockState(cell);
        if (!(support.getBlock() instanceof LayerMultifaceBlock)
                || (light && LayerMultifaceBlock.singleVerticalFace(support) == null)) return false;
        // The editing post belongs to the layer's outline only. An actual layer surface still blocks the ray.
        var physicalHit = support.getCollisionShape(view, cell).clip(start, end, cell);
        return physicalHit == null || partHit.getLocation().distanceToSqr(start) < physicalHit.getLocation().distanceToSqr(start);
    }

    static boolean contains(BlockPos cell, Vec3 p) {
        return p.x >= cell.getX() - EPS && p.x <= cell.getX() + 1 + EPS
                && p.y >= cell.getY() - EPS && p.y <= cell.getY() + 1 + EPS
                && p.z >= cell.getZ() - EPS && p.z <= cell.getZ() + 1 + EPS;
    }
}
