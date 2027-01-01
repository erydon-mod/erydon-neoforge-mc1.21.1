package com.oliver.erydon.block;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.oliver.erydon.block.entity.CorniceAssemblyBlockEntity;
import com.oliver.erydon.block.entity.ModBlockEntities;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachedBlockView;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

/** Paid, cell-local parts. Geometry and neighbouring joins are derived, never saved as extra items. */
public final class CorniceAssembly {
    public static final int MAX_CORNICES = 4;
    public static final Contents EMPTY = new Contents(List.of(), null);
    private static final Cache<BlockState, Contents> SINGLE = CacheBuilder.newBuilder().maximumSize(1024).build();
    private static final ThreadLocal<Boolean> REFRESHING_COVER = ThreadLocal.withInitial(() -> false);

    private CorniceAssembly() { }

    public static final class Contents {
        private final List<BlockState> cornices;
        private final @Nullable BlockState cover;
        private final List<BlockState> parts;

        public Contents(List<BlockState> cornices, @Nullable BlockState cover) {
            this.cornices = List.copyOf(cornices);
            this.cover = cover;
            if (cornices.size() > MAX_CORNICES || cornices.stream().anyMatch(s -> !(s.getBlock() instanceof CorniceBlock))
                    || cover != null && !(cover.getBlock() instanceof CoverBlock)) {
                throw new IllegalArgumentException("Invalid cornice assembly parts");
            }
            if (cover == null) parts = this.cornices;
            else {
                List<BlockState> all = new ArrayList<>(this.cornices);
                all.add(cover);
                parts = List.copyOf(all);
            }
        }

        public List<BlockState> cornices() { return cornices; }
        public @Nullable BlockState cover() { return cover; }
        public List<BlockState> parts() { return parts; }

        public boolean isEmpty() { return cornices.isEmpty() && cover == null; }
        public int size() { return cornices.size() + (cover == null ? 0 : 1); }
        @Override public boolean equals(Object other) {
            return other instanceof Contents contents && cornices.equals(contents.cornices)
                    && java.util.Objects.equals(cover, contents.cover);
        }
        @Override public int hashCode() { return 31 * cornices.hashCode() + java.util.Objects.hashCode(cover); }
        @Override public String toString() { return "Contents[cornices=" + cornices + ", cover=" + cover + "]"; }
    }

    /** Render workers read the immutable attachment, rather than a mutable live entity. */
    public static Contents contents(BlockGetter world, BlockPos pos) {
        return contents(world, pos, world.getBlockState(pos));
    }

    /** Reuse a caller's cached state; a part-render proxy can still expose its shared immutable attachment. */
    public static Contents contents(BlockGetter world, BlockPos pos, BlockState state) {
        if ((state.getBlock() instanceof CorniceAssemblyBlock || state.getBlock() instanceof CorniceBlock || state.getBlock() instanceof CoverBlock)
                && !(world instanceof Level) && !(world instanceof LoadedInteractionView)
                && world instanceof RenderAttachedBlockView attached) {
            Object attachment = attached.getBlockEntityRenderAttachment(pos);
            if (attachment instanceof Contents snapshot) return snapshot;
            // A render snapshot may contain the carrier state before its entity
            // payload. Never fall through to a mutable entity on that worker.
            if (state.getBlock() instanceof CorniceAssemblyBlock) return EMPTY;
        }
        if (state.getBlock() instanceof CorniceAssemblyBlock) {
            if (world.getBlockEntity(pos) instanceof CorniceAssemblyBlockEntity entity) return entity.worldContents(entity.getBlockState());
            return EMPTY;
        }
        if (!(state.getBlock() instanceof CorniceBlock || state.getBlock() instanceof CoverBlock)) return EMPTY;
        Contents cached = SINGLE.getIfPresent(state);
        if (cached != null) return cached;
        Contents single = state.getBlock() instanceof CorniceBlock ? new Contents(List.of(state), null) : new Contents(List.of(), state);
        SINGLE.put(state, single);
        return single;
    }

    public static boolean isOwner(BlockState state) {
        return state.getBlock() instanceof CorniceBlock || state.getBlock() instanceof CorniceAssemblyBlock;
    }

    public static boolean hasAngled(BlockGetter world, BlockPos pos) {
        return contents(world, pos).cornices.stream().anyMatch(s -> s.getValue(CorniceBlock.SHAPE).isAngled());
    }

    public static boolean canAdd(BlockGetter world, BlockPos pos, BlockState part) {
        BlockState owner = world.getBlockState(pos);
        if (!isOwner(owner) && !(owner.getBlock() instanceof CoverBlock) && !owner.canBeReplaced()) return false;
        if (!supported(world, pos, part)) return false;
        Contents current = contents(world, pos);
        if (part.getBlock() instanceof CoverBlock) return current.cover == null;
        if (!(part.getBlock() instanceof CorniceBlock) || current.cornices.size() >= MAX_CORNICES) return false;
        for (BlockState other : current.cornices) if (sameAttachment(part, other, pos, pos)) return false;
        if (part.getValue(CorniceBlock.SHAPE).isAngled()) {
            BlockPos support = CorniceSlopePlacement.supportPos(part, pos);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos alternative = support.relative(side);
                if (alternative.equals(pos)) continue;
                for (BlockState other : contents(world, alternative).cornices) {
                    if (sameAttachment(part, other, pos, alternative)) return false;
                }
            }
        }
        return true;
    }

    /** Material-independent support identity prevents duplicate mouldings across the two front cells. */
    public static boolean sameAttachment(BlockState a, BlockState b, BlockPos aOwner, BlockPos bOwner) {
        if (a.getValue(CorniceBlock.SHAPE).isAngled() || b.getValue(CorniceBlock.SHAPE).isAngled()) {
            if (!a.getValue(CorniceBlock.SHAPE).isAngled() || !b.getValue(CorniceBlock.SHAPE).isAngled()) return false;
            if (!CorniceSlopePlacement.supportPos(a, aOwner).equals(CorniceSlopePlacement.supportPos(b, bOwner))) return false;
            CorniceRun first = CorniceSlopePlacement.run(a).translated(aOwner.getX(), aOwner.getZ());
            CorniceRun second = CorniceSlopePlacement.run(b).translated(bOwner.getX(), bOwner.getZ());
            return Math.hypot(first.a().x() - second.a().x(), first.a().z() - second.a().z()) < .000001
                    && Math.hypot(first.b().x() - second.b().x(), first.b().z() - second.b().z()) < .000001;
        }
        if (!aOwner.equals(bOwner)) return false;
        for (Direction side : walls(a)) if (walls(b).contains(side)) return true;
        return false;
    }

    private static List<Direction> walls(BlockState state) {
        Direction facing = state.getValue(CorniceBlock.FACING);
        return state.getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.STRAIGHT ? List.of(facing)
                : List.of(facing, facing.getCounterClockWise());
    }

    public static boolean supported(BlockGetter world, BlockPos pos, BlockState part) {
        world = LoadedInteractionView.of(world);
        if (part.getBlock() instanceof CorniceBlock cornice) return cornice.isSupported(part, world, pos);
        if (part.getBlock() instanceof CoverBlock) {
            Direction attach = part.getValue(CoverBlock.ATTACH);
            BlockPos support = pos.relative(attach);
            BlockState state = world.getBlockState(support);
            return !isOwner(state) && state.isFaceSturdy(world, support, attach.getOpposite());
        }
        return false;
    }

    public static boolean add(Level world, BlockPos pos, BlockState part) {
        if (world.isClientSide || !canAdd(world, pos, part)) return false;
        Contents current = contents(world, pos);
        List<BlockState> cornices = new ArrayList<>(current.cornices);
        BlockState cover = current.cover;
        if (part.getBlock() instanceof CoverBlock) cover = part; else cornices.add(part);
        return replace(world, pos, new Contents(cornices, cover));
    }

    public static boolean replacePart(Level world, BlockPos pos, int index, BlockState part) {
        Contents current = contents(world, pos);
        if (index < 0 || index >= current.size() || !supported(world, pos, part)) return false;
        List<BlockState> cornices = new ArrayList<>(current.cornices);
        if (index < cornices.size()) {
            if (!(part.getBlock() instanceof CorniceBlock)) return false;
            for (int other = 0; other < cornices.size(); other++) {
                if (other != index && sameAttachment(part, cornices.get(other), pos, pos)) return false;
            }
            if (part.getValue(CorniceBlock.SHAPE).isAngled()) {
                BlockPos support = CorniceSlopePlacement.supportPos(part, pos);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos alternative = support.relative(side);
                    if (alternative.equals(pos)) continue;
                    for (BlockState other : contents(world, alternative).cornices) {
                        if (sameAttachment(part, other, pos, alternative)) return false;
                    }
                }
            }
            cornices.set(index, part);
        } else if (!(part.getBlock() instanceof CoverBlock)) return false;
        return replace(world, pos, new Contents(cornices, index == cornices.size() ? part : current.cover));
    }

    public static @Nullable BlockState removePart(Level world, BlockPos pos, int index) {
        Contents current = contents(world, pos);
        if (world.isClientSide || index < 0 || index >= current.size()) return null;
        List<BlockState> cornices = new ArrayList<>(current.cornices);
        BlockState removed = index < cornices.size() ? cornices.remove(index) : current.cover;
        return replace(world, pos, new Contents(cornices, index < current.cornices.size() ? current.cover : null)) ? removed : null;
    }

    /** Contents are installed before neighbours are notified; no observer sees a half-converted owner. */
    public static boolean replace(Level world, BlockPos pos, Contents desired) {
        if (world.isClientSide) return false;
        BlockState previous = world.getBlockState(pos);
        BlockState previousCover = contents(world, pos).cover;
        boolean water = world.getFluidState(pos).is(Fluids.WATER);
        if (desired.isEmpty()) {
            boolean changed = world.setBlock(pos, (water ? Blocks.WATER : Blocks.AIR).defaultBlockState(), ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            refreshCover(world, pos, previousCover);
            return changed;
        }
        if (desired.size() == 1 && (desired.cover != null || !water)) {
            BlockState single = desired.parts().get(0);
            if (single.getBlock() instanceof CoverBlock) single = single.setValue(CoverBlock.WATERLOGGED, water);
            boolean changed = world.setBlock(pos, single, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            refreshCover(world, pos, previousCover);
            redraw(world, pos);
            return changed || previous == single;
        }
        CorniceAssemblyBlock carrier = ModBlockEntities.corniceAssemblyBlock();
        BlockState state = previous.getBlock() instanceof CorniceAssemblyBlock ? previous : carrier.defaultBlockState();
        state = state.setValue(CorniceAssemblyBlock.WATERLOGGED, water)
                .setValue(CorniceAssemblyBlock.LIGHT, CorniceAssemblyBlock.Light.ofCover(desired.cover));
        // Listener-only conversion prevents support callbacks observing an empty new entity.
        if (previous != state && !world.setBlock(pos, state, Block.UPDATE_CLIENTS)) return false;
        if (!(world.getBlockEntity(pos) instanceof CorniceAssemblyBlockEntity entity)) {
            throw new IllegalStateException("Cornice assembly entity missing after conversion at " + pos);
        }
        entity.setContents(desired);
        CorniceBlock.refreshAroundAssembly(world, pos);
        if (!ClusterRecalcSafety.isActive()) world.blockUpdated(pos, state.getBlock());
        refreshCover(world, pos, previousCover);
        redraw(world, pos);
        return true;
    }

    static void refreshCover(Level world, BlockPos pos, @Nullable BlockState previousCover) {
        if (REFRESHING_COVER.get()) return;
        REFRESHING_COVER.set(true);
        try {
            CoverBlock.refreshSharedCover(world, pos);
            BlockState currentCover = contents(world, pos).cover;
            if (previousCover != null && (currentCover == null || previousCover.getBlock() != currentCover.getBlock()
                    || previousCover.getValue(CoverBlock.ATTACH) != currentCover.getValue(CoverBlock.ATTACH))) {
                ((CoverBlock) previousCover.getBlock()).updateNeighboursInPlane(world, pos, previousCover.getValue(CoverBlock.ATTACH));
            }
        } finally { REFRESHING_COVER.remove(); }
    }

    public static int partIndexAt(BlockGetter world, BlockPos pos, Vec3 start, Vec3 end) {
        List<BlockState> parts = contents(world, pos).parts();
        int best = -1;
        double distance = Double.POSITIVE_INFINITY;
        for (int index = 0; index < parts.size(); index++) {
            var hit = parts.get(index).getShape(world, pos, CollisionContext.empty()).clip(start, end, pos);
            if (hit != null && hit.getLocation().distanceToSqr(start) < distance) {
                best = index;
                distance = hit.getLocation().distanceToSqr(start);
            }
        }
        return best;
    }

    public static ItemStack stackFor(BlockState part) {
        ItemStack stack = new ItemStack(part.getBlock());
        var properties = net.minecraft.world.item.component.BlockItemStateProperties.EMPTY;
        for (var property : part.getProperties()) properties = properties.with(property, part);
        stack.set(net.minecraft.core.component.DataComponents.BLOCK_STATE, properties);
        return stack;
    }

    public static Contents toWorld(Contents local, BlockState basis) {
        if (basis.getValue(CorniceAssemblyBlock.FACING) == Direction.NORTH && !basis.getValue(CorniceAssemblyBlock.MIRRORED)) return local;
        return transform(local, part -> {
            if (basis.getValue(CorniceAssemblyBlock.MIRRORED)) part = part.mirror(Mirror.FRONT_BACK);
            return part.rotate(rotation(basis.getValue(CorniceAssemblyBlock.FACING)));
        });
    }

    public static Contents toLocal(Contents world, BlockState basis) {
        if (basis.getValue(CorniceAssemblyBlock.FACING) == Direction.NORTH && !basis.getValue(CorniceAssemblyBlock.MIRRORED)) return world;
        return transform(world, part -> {
            Rotation inverse = switch (basis.getValue(CorniceAssemblyBlock.FACING)) {
                case EAST -> Rotation.COUNTERCLOCKWISE_90;
                case SOUTH -> Rotation.CLOCKWISE_180;
                case WEST -> Rotation.CLOCKWISE_90;
                default -> Rotation.NONE;
            };
            part = part.rotate(inverse);
            return basis.getValue(CorniceAssemblyBlock.MIRRORED) ? part.mirror(Mirror.FRONT_BACK) : part;
        });
    }

    private static Contents transform(Contents contents, java.util.function.UnaryOperator<BlockState> operation) {
        return new Contents(contents.cornices.stream().map(operation).toList(),
                contents.cover == null ? null : operation.apply(contents.cover));
    }

    private static Rotation rotation(Direction facing) {
        return switch (facing) {
            case EAST -> Rotation.CLOCKWISE_90;
            case SOUTH -> Rotation.CLOCKWISE_180;
            case WEST -> Rotation.COUNTERCLOCKWISE_90;
            default -> Rotation.NONE;
        };
    }

    public static void redraw(Level world, BlockPos pos) {
        for (int x = -4; x <= 4; x++) for (int z = -4; z <= 4; z++) {
            BlockPos owner = pos.offset(x, 0, z);
            BlockState state = world.getBlockState(owner);
            if (isOwner(state)) world.sendBlockUpdated(owner, state, state, Block.UPDATE_CLIENTS);
        }
    }
}
