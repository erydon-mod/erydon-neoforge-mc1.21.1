package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.state.ClusterManualLockState;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * WindowArchBlock
 *
 * New simplified arch window system driven by cluster/rect layout logic (similar to WindowFrenchGeorgianBlock),
 * but with a smaller piece set. Rendering is expected to be built from parent models + multipart entries,
 * including optional 180Â° Y-rotated parts and 'void' (empty) parts for the open state.
 */
public class WindowArchBlock extends Block implements ClusterRebuildableBlock {

    private static final String MANUAL_LOCK_SCOPE = ClusterManualLockState.WINDOW_ARCH_SCOPE;

    // --- Properties (kept close to the French Georgian system) ---
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty OPEN = BlockStateProperties.OPEN;

    public static final EnumProperty<Piece> PIECE = EnumProperty.create("piece", Piece.class);
    public static final BooleanProperty SILL = BooleanProperty.create("sill");
    public static final BooleanProperty SILL_ENABLED = BooleanProperty.create("sill_enabled");
    public static final EnumProperty<Glass> GLASS = EnumProperty.create("glass", Glass.class);

    // --- Sync guard (prevents feedback loops while we setBlockState across clusters) ---
    private static final ThreadLocal<Integer> SYNC_DEPTH = ThreadLocal.withInitial(() -> 0);
    private static boolean beginSync() {
        int d = SYNC_DEPTH.get();
        SYNC_DEPTH.set(d + 1);
        return d == 0;
    }
    private static void endSync(boolean started) {
        int d = SYNC_DEPTH.get();
        SYNC_DEPTH.set(Math.max(0, d - 1));
    }
    private static boolean isSyncing() {
        return SYNC_DEPTH.get() > 0;
    }

    public WindowArchBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.getStateDefinition().any()
                .setValue(FACING, Direction.NORTH)
                .setValue(OPEN, false)
                .setValue(PIECE, Piece.LOWER_SINGLE)
                .setValue(SILL, false)
                .setValue(SILL_ENABLED, true)
                .setValue(GLASS, Glass.NORMAL)
        );
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, OPEN, PIECE, SILL, SILL_ENABLED, GLASS);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        Level world = ctx.getLevel();
        BlockPos pos = ctx.getClickedPos();

        // Default: player-based
        Direction facing = ctx.getHorizontalDirection().getOpposite();
        boolean open = world.hasNeighborSignal(pos);

        // If we are placing against an existing arch window, inherit its cluster identity.
        BlockPos clickedPos = pos.relative(ctx.getClickedFace().getOpposite());
        BlockState clicked = world.getBlockState(clickedPos);

        BlockState inherit = null;
        if (clicked.is(this)) {
            inherit = clicked;
        } else {
            // Fallback: any adjacent arch window
            for (Direction d : Direction.values()) {
                BlockState n = world.getBlockState(pos.relative(d));
                if (n.is(this)) {
                    inherit = n;
                    break;
                }
            }
        }

        if (inherit != null) {
            facing = inherit.getValue(FACING);
            open = inherit.getValue(OPEN);
        }

        return this.defaultBlockState()
                .setValue(FACING, facing)
                .setValue(OPEN, open)
                .setValue(SILL_ENABLED, inherit == null || inherit.getValue(SILL_ENABLED))
                .setValue(GLASS, inherit == null ? Glass.NORMAL : inherit.getValue(GLASS));

    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (world.isClientSide()) return;

        clearManualLock(world, pos);
        reflowConnectedAutoComponent(world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        super.onRemove(state, world, pos, newState, moved);
        if (world.isClientSide()) return;

        if (!state.is(newState.getBlock())) {
            clearManualLock(world, pos);
            Set<BlockPos> processed = new HashSet<>();
            for (BlockPos n : planeNeighbours(pos, state.getValue(FACING))) {
                if (processed.contains(n)) continue;
                BlockState ns = world.getBlockState(n);
                if (ns.is(this)) {
                    Set<BlockPos> component = collectPlaneComponent(world, n, ns.getValue(FACING));
                    processed.addAll(component);
                    reflowConnectedAutoComponent(world, n, component);
                }
            }
        }
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world.isClientSide()) return;

        // Placement is handled in onPlaced(); this hook is mainly for single-block state edits (e.g. debug stick).
        if (!oldState.is(this)) return;
        if (isSyncing()) return;

        boolean openChanged = state.getValue(OPEN) != oldState.getValue(OPEN);
        boolean glassChanged = state.getValue(GLASS) != oldState.getValue(GLASS);
        boolean sillEnabledChanged = state.getValue(SILL_ENABLED) != oldState.getValue(SILL_ENABLED);
        if (!openChanged && !glassChanged && !sillEnabledChanged) {
            return;
        }

        boolean started = beginSync();
        try {
            if (openChanged) {
                applyOpenToCluster(world, pos, state.getValue(OPEN));
            }
            if (glassChanged) {
                applyGlassToCluster(world, pos, state.getValue(GLASS));
            }
            if (sillEnabledChanged) {
                applySillEnabledToCluster(world, pos, state.getValue(SILL_ENABLED));
            }
        } finally {
            endSync(started);
        }
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                             Player player, InteractionHand hand, BlockHitResult hit) {

        // Matching items use normal placement, including collision checks and consumption.
        if (!OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis().isVertical())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

        // Normal side-click interaction: toggle OPEN across the connected component.
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;

        boolean newOpen = !state.getValue(OPEN);
        if (!(player instanceof ServerPlayer server)
                || !OptionPolicy.apply(server, pos, state, state.setValue(OPEN, newOpen))) return ItemInteractionResult.FAIL;

        world.playSound(null, pos, newOpen ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE,
                SoundSource.BLOCKS, 1.0F, world.random.nextFloat() * 0.1F + 0.9F);

        world.gameEvent(player, newOpen ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
        return ItemInteractionResult.CONSUME;
    }

    @Override
    public void neighborChanged(BlockState state, Level world, BlockPos pos,
                               Block block, BlockPos fromPos, boolean notify) {
        if (world.isClientSide()) return;

        // Match existing one-way behavior: power can force open, but dropping power does not force-close.
        if (world.hasNeighborSignal(pos) && !state.getValue(OPEN)) {
            applyOpenToCluster(world, pos, true);
        }
    }

    // --- Collision/outline/raycast ---
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getWindowShape(state);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getWindowShape(state);
    }

    private VoxelShape getWindowShape(BlockState state) {
        return WindowArchShapes.shapeFor(state.getValue(PIECE), state.getValue(OPEN), hasSill(state), state.getValue(FACING));
    }

    public VoxelShape getBreakParticleShape(BlockState state) {
        return WindowArchShapes.particleShapeFor(state.getValue(PIECE), state.getValue(OPEN), hasSill(state), state.getValue(FACING));
    }

    public static boolean hasSill(BlockState state) {
        return state.getValue(SILL) && state.getValue(SILL_ENABLED);
    }

    // --- Cluster sync operations (AUTO must self-heal) ---
    private void applyOpenToCluster(Level world, BlockPos anchor, boolean open) {
        boolean started = beginSync();
        try {
            BlockState anchorState = world.getBlockState(anchor);
            if (!anchorState.is(this)) return;

            Direction facing = anchorState.getValue(FACING);

            // Open/closed is cluster-level (door-like), even if some blocks are MANUAL.
            Set<BlockPos> component = collectPlaneComponentAnyMode(world, anchor, facing);

            for (BlockPos p : component) {
                BlockState s = world.getBlockState(p);
                if (!s.is(this)) continue;
                if (s.getValue(FACING) != facing) continue;

                BlockState ns = s.setValue(OPEN, open);
                if (!Objects.equals(ns, s)) {
                    world.setBlock(p, ns, Block.UPDATE_ALL);
                }
            }
        } finally {
            endSync(started);
        }
    }

    // --- Auto layout: collect component (AUTO only), partition to rects, apply layout per rect ---
    private void applyGlassToCluster(Level world, BlockPos anchor, Glass glass) {
        boolean started = beginSync();
        try {
            BlockState anchorState = world.getBlockState(anchor);
            if (!anchorState.is(this)) return;
            Direction facing = anchorState.getValue(FACING);
            for (BlockPos p : collectPlaneComponentAnyMode(world, anchor, facing)) {
                BlockState state = world.getBlockState(p);
                if (state.is(this) && state.getValue(FACING) == facing && state.getValue(GLASS) != glass) {
                    world.setBlock(p, state.setValue(GLASS, glass), Block.UPDATE_CLIENTS);
                }
            }
        } finally {
            endSync(started);
        }
    }

    private void applySillEnabledToCluster(Level world, BlockPos anchor, boolean enabled) {
        BlockState anchorState = world.getBlockState(anchor);
        if (!anchorState.is(this)) return;
        Direction facing = anchorState.getValue(FACING);
        for (BlockPos pos : collectPlaneComponentAnyMode(world, anchor, facing)) {
            BlockState state = world.getBlockState(pos);
            if (state.is(this) && state.getValue(SILL_ENABLED) != enabled) {
                world.setBlock(pos, state.setValue(SILL_ENABLED, enabled), Block.UPDATE_CLIENTS);
            }
        }
    }

    private void reflowConnectedAutoComponent(Level world, BlockPos seed) {
        reflowConnectedAutoComponent(world, seed, null);
    }

    private void reflowConnectedAutoComponent(Level world, BlockPos seed, Set<BlockPos> component) {
        boolean started = beginSync();
        try {
            ClusterPartition partition = partitionComponent(world, seed, component);
            for (Rect rect : partition.rects) {
                applyRectLayout(world, rect);
            }
        } finally {
            endSync(started);
        }
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Direction facing = seedState.getValue(FACING);
        if (isManualLocked(world, seed)) {
            Set<BlockPos> lockedComponent = collectPlaneComponentWithLock(world, seed, facing, true);
            if (lockedComponent.isEmpty()) {
                return ClusterRecalcResult.none();
            }
            ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(lockedComponent);
            if (unsafe != null) {
                return unsafe;
            }
            return new ClusterRecalcResult(lockedComponent, false);
        }

        Set<BlockPos> component = collectPlaneComponentWithLock(world, seed, facing, false);
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        reflowConnectedAutoComponent(world, seed, component);
        unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }
        return new ClusterRecalcResult(component, true);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        Direction facing = state.getValue(FACING);
        Piece piece = state.getValue(PIECE);

        // Reflection reverses local handedness even when it also reverses FACING.
        if (mirror != Mirror.NONE) {
            piece = piece.mirrored();
        }

        return rotate(state, mirror.getRotation(facing)).setValue(PIECE, piece);
    }

    private void applyRectLayout(Level world, Rect rect) {
        BlockState seedState = world.getBlockState(rect.bottomLeft);
        if (!seedState.is(this)) return;

        boolean open = seedState.getValue(OPEN);
        Glass glass = seedState.getValue(GLASS);

        int w = rect.width;
        int h = rect.height;

        for (int dy = 0; dy < h; dy++) {
            int y = rect.bottomLeft.getY() + dy;
            boolean isBottom = dy == 0;
            boolean isTop = dy == (h - 1);

            for (int dx = 0; dx < w; dx++) {
                BlockPos p = rect.bottomLeft.relative(rect.rightDir, dx).atY(y);

                BlockState s = world.getBlockState(p);
                if (!s.is(this)) continue;

                Piece piece = computePiece(w, isTop, dx);

                BlockState ns = s
                        .setValue(OPEN, open)
                        .setValue(GLASS, glass)
                        .setValue(PIECE, piece)
                        .setValue(SILL, isBottom)
                        .setValue(FACING, rect.facing);

                if (!Objects.equals(ns, s)) {
                    world.setBlock(p, ns, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
                }
            }
        }
    }

    /**
     * Table-driven piece computation:
     * - top row: single_upper (w=1), else multi_upper at edges + mid_upper in middle columns
     * - lower rows: wall+glass combinations; open state renders void in lower mid columns via blockstates
     */
    private Piece computePiece(int width, boolean isTop, int col) {
        if (isTop) {
            if (width == 1) return Piece.UPPER_SINGLE;
            if (col == 0) return Piece.UPPER_LEFT;
            if (col == width - 1) return Piece.UPPER_RIGHT;
            return Piece.UPPER_MID;
        }

        // Not top row
        if (width == 1) return Piece.LOWER_SINGLE;
        if (col == 0) return Piece.LOWER_LEFT;
        if (col == width - 1) return Piece.LOWER_RIGHT;
        return Piece.LOWER_GLASS;
    }

    // --- Component collection ---
    private Set<BlockPos> collectPlaneComponent(Level world, BlockPos start, Direction facing) {
        return collectPlaneComponentWithLock(world, start, facing, false);
    }

    private Set<BlockPos> collectPlaneComponentAnyMode(Level world, BlockPos start, Direction facing) {
        Set<BlockPos> out = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();

        BlockState startState = ClusterRecalcSafety.getBlockState(world, start);
        if (!startState.is(this)) return out;
        if (startState.getValue(FACING) != facing) return out;

        if (!ClusterRecalcSafety.claim(start)) return out;
        out.add(start);
        q.add(start);

        while (!q.isEmpty()) {
            BlockPos p = q.removeFirst();
            for (BlockPos n : planeNeighbours(p, facing)) {
                if (out.contains(n)) continue;
                BlockState s = ClusterRecalcSafety.getBlockState(world, n);
                if (!s.is(this)) continue;
                if (s.getValue(FACING) != facing) continue;
                if (!ClusterRecalcSafety.claim(n)) return out;
                out.add(n);
                q.add(n);
            }
        }

        return out;
    }

    private Set<BlockPos> collectPlaneComponentWithLock(Level world, BlockPos start, Direction facing, boolean locked) {
        Set<BlockPos> out = new HashSet<>();
        ArrayDeque<BlockPos> q = new ArrayDeque<>();

        BlockState startState = ClusterRecalcSafety.getBlockState(world, start);
        if (!startState.is(this)) return out;
        if (startState.getValue(FACING) != facing) return out;
        if (isManualLocked(world, start) != locked) return out;

        if (!ClusterRecalcSafety.claim(start)) return out;
        out.add(start);
        q.add(start);

        while (!q.isEmpty()) {
            BlockPos p = q.removeFirst();
            for (BlockPos n : planeNeighbours(p, facing)) {
                if (out.contains(n)) continue;
                BlockState s = ClusterRecalcSafety.getBlockState(world, n);
                if (!s.is(this)) continue;
                if (s.getValue(FACING) != facing) continue;
                if (isManualLocked(world, n) != locked) continue;
                if (!ClusterRecalcSafety.claim(n)) return out;
                out.add(n);
                q.add(n);
            }
        }

        return out;
    }

    private static List<BlockPos> planeNeighbours(BlockPos pos, Direction facing) {
        Direction right = facing.getCounterClockWise();
        Direction left = right.getOpposite();

        return List.of(
                pos.above(),
                pos.below(),
                pos.relative(left),
                pos.relative(right)
        );
    }

    // --- Rectangle partitioning (same approach as WindowFrenchGeorgianBlock) ---
    private static final class Rect {
        final BlockPos bottomLeft;
        final int width;
        final int height;
        final Direction facing;
        final Direction rightDir;

        Rect(BlockPos bottomLeft, int width, int height, Direction facing) {
            this.bottomLeft = bottomLeft;
            this.width = width;
            this.height = height;
            this.facing = facing;
            this.rightDir = facing.getCounterClockWise();
        }
    }

    private static final class ClusterPartition {
        final List<Rect> rects;
        final Direction facing;
        ClusterPartition(List<Rect> rects, Direction facing) {
            this.rects = rects;
            this.facing = facing;
        }
    }

    private ClusterPartition partitionComponent(Level world, BlockPos seed) {
        return partitionComponent(world, seed, null);
    }

    private ClusterPartition partitionComponent(Level world, BlockPos seed, Set<BlockPos> discoveredComponent) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) return new ClusterPartition(List.of(), Direction.NORTH);

        Direction facing   = seedState.getValue(FACING);
        Direction rightDir = facing.getCounterClockWise();

        Set<BlockPos> component = discoveredComponent == null
                ? collectPlaneComponent(world, seed, facing)
                : discoveredComponent;
        if (component.isEmpty()) {
            return new ClusterPartition(List.of(), facing);
        }

        // Project to a 2D grid using dot-product coords (same approach as WindowFrenchGeorgianBlock)
        int dx = rightDir.getStepX();
        int dz = rightDir.getStepZ();

        int fx = facing.getStepX();
        int fz = facing.getStepZ();

        int minY    = Integer.MAX_VALUE;
        int maxY    = Integer.MIN_VALUE;
        int minCol  = Integer.MAX_VALUE;
        int maxCol  = Integer.MIN_VALUE;
        Integer dep = null;

        for (BlockPos p : component) {
            minY = Math.min(minY, p.getY());
            maxY = Math.max(maxY, p.getY());

            int col = (p.getX() * dx) + (p.getZ() * dz);
            minCol = Math.min(minCol, col);
            maxCol = Math.max(maxCol, col);

            int d = (p.getX() * fx) + (p.getZ() * fz);
            if (dep == null) dep = d;
            else if (!dep.equals(d)) {
                // Non-planar component: fail safe (treat each block as its own cluster)
                List<Rect> singles = new ArrayList<>();
                for (BlockPos q : component) singles.add(new Rect(q, 1, 1, facing));
                return new ClusterPartition(singles, facing);
            }
        }

        int width  = (maxCol - minCol) + 1;
        int height = (maxY   - minY)   + 1;

        ClusterRecalcSafety.requireLayoutArea((long) width * height);
        if (ClusterRecalcSafety.unsafeResult(component) != null) {
            return new ClusterPartition(List.of(), facing);
        }

        BlockPos[][] grid  = new BlockPos[height][width];
        boolean[][] filled = new boolean[height][width];
        boolean[][] used   = new boolean[height][width];

        for (BlockPos p : component) {
            int col = (p.getX() * dx) + (p.getZ() * dz);
            int x   = col - minCol;
            int y   = p.getY() - minY;   // y=0 is bottom row

            if (x < 0 || x >= width || y < 0 || y >= height) continue;

            filled[y][x] = true;
            grid[y][x]   = p;
        }

        List<Rect> rects = new ArrayList<>();

        // Greedy rectangle packing: guarantees vertical growth works
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                if (!filled[y][x] || used[y][x]) continue;

                int w = 0;
                while (x + w < width && filled[y][x + w] && !used[y][x + w]) w++;

                int h = 1;
                outer:
                while (y + h < height) {
                    for (int xx = 0; xx < w; xx++) {
                        if (!filled[y + h][x + xx] || used[y + h][x + xx]) break outer;
                    }
                    h++;
                }

                for (int yy = 0; yy < h; yy++) {
                    for (int xx = 0; xx < w; xx++) {
                        used[y + yy][x + xx] = true;
                    }
                }

                BlockPos bottomLeft = grid[y][x];
                rects.add(new Rect(bottomLeft, w, h, facing));
            }
        }

        return new ClusterPartition(rects, facing);
    }
// --- Placement helper (extend cluster by placing an adjacent block on the plane) ---
    private void handleManualLockChanged(Level world, BlockPos pos, Direction facing, boolean locked) {
        if (!locked) {
            reflowConnectedAutoComponent(world, pos);
            return;
        }

        for (BlockPos neighbourPos : planeNeighbours(pos, facing)) {
            BlockState neighbourState = world.getBlockState(neighbourPos);
            if (!neighbourState.is(this) || neighbourState.getValue(FACING) != facing) {
                continue;
            }
            if (isManualLocked(world, neighbourPos)) {
                continue;
            }
            reflowConnectedAutoComponent(world, neighbourPos);
        }
    }

    private static boolean isManualLocked(Level world, BlockPos pos) {
        return ClusterManualLockState.isLocked(world, MANUAL_LOCK_SCOPE, pos);
    }

    private static boolean toggleManualLock(Level world, BlockPos pos) {
        return ClusterManualLockState.toggleLocked(world, MANUAL_LOCK_SCOPE, pos);
    }

    private static void clearManualLock(Level world, BlockPos pos) {
        if (ClusterManualLockState.isPreservedForSwap(pos)) {
            return;
        }
        ClusterManualLockState.clear(world, MANUAL_LOCK_SCOPE, pos);
    }

    // --- Enums ---
    public enum Glass implements StringRepresentable {
        NORMAL("normal"),
        TWO_WAY("two_way"),
        TWO_WAY_REVERSED("two_way_reversed");

        private final String id;

        Glass(String id) { this.id = id; }

        @Override
        public String getSerializedName() { return id; }

        public boolean isTwoWay() { return this != NORMAL; }

        /** The sill and hinge determine the pane's outside. Reversal changes only the coated face. */
        public boolean mirrorsFace(Direction outside, Direction face, int tintIndex) {
            return tintIndex == 0 && isTwoWay()
                    && face == (this == TWO_WAY_REVERSED ? outside.getOpposite() : outside);
        }
    }

    public enum Piece implements StringRepresentable {
        // Top row
        UPPER_SINGLE("upper_single"),
        UPPER_LEFT("upper_left"),
        UPPER_MID("upper_mid"),
        UPPER_RIGHT("upper_right"),

        // Lower rows
        LOWER_SINGLE("lower_single"),
        LOWER_LEFT("lower_left"),
        LOWER_GLASS("lower_glass"),
        LOWER_RIGHT("lower_right");

        private final String id;
        Piece(String id) { this.id = id; }
        public Piece mirrored() {
            return switch (this) {
                case UPPER_LEFT -> UPPER_RIGHT;
                case UPPER_RIGHT -> UPPER_LEFT;
                case LOWER_LEFT -> LOWER_RIGHT;
                case LOWER_RIGHT -> LOWER_LEFT;
                default -> this;
            };
        }
        @Override public String getSerializedName() { return id; }
    }


    public boolean applyOptions(ServerPlayer player, BlockPos pos, BlockState before, BlockState desired) {
        var world = player.serverLevel();
        var cells = collectPlaneComponentAnyMode(world, pos, before.getValue(FACING));
        if (!OptionPolicy.editable(player, cells)) return false;
        if (before.getValue(OPEN) != desired.getValue(OPEN)) applyOpenToCluster(world, pos, desired.getValue(OPEN));
        if (before.getValue(GLASS) != desired.getValue(GLASS)) applyGlassToCluster(world, pos, desired.getValue(GLASS));
        if (before.getValue(SILL_ENABLED) != desired.getValue(SILL_ENABLED))
            applySillEnabledToCluster(world, pos, desired.getValue(SILL_ENABLED));
        return true;
    }
}
