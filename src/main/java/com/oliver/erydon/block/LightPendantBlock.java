package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.ErydonConfig;
import com.oliver.erydon.ModBlocks;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.network.chat.Component;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class LightPendantBlock extends Block implements ClusterRebuildableBlock, ConfigurableLuminance {
    public static final EnumProperty<LightBlock.Frame> FRAME = LightBlock.FRAME;
    public static final BooleanProperty LIT = LightBlock.LIT;
    public static final EnumProperty<Body> BODY = EnumProperty.create("body", Body.class);
    public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

    private static final ThreadLocal<Boolean> REFLOWING = ThreadLocal.withInitial(() -> false);

    private static final VoxelShape ROSE_SHAPE = model("rose");
    private static final VoxelShape ROD_SHAPE = model("rod");
    private static final VoxelShape SMALL_BODY_SHAPE = model("small");
    private static final VoxelShape LARGE_BODY_SHAPE = model("large");
    private static final VoxelShape SMALL_SINGLE_SHAPE = Shapes.or(ROSE_SHAPE, SMALL_BODY_SHAPE);
    private static final VoxelShape LARGE_SINGLE_SHAPE = Shapes.or(ROSE_SHAPE, LARGE_BODY_SHAPE);
    private static final VoxelShape TOP_SHAPE = Shapes.or(ROSE_SHAPE, ROD_SHAPE);
    private static final VoxelShape[][] CULLING = cullingShapes();

    private static VoxelShape[][] cullingShapes() {
        VoxelShape rose = Block.box(3, 14, 3, 13, 16, 13);
        VoxelShape rod = Block.box(7.5, 0, 7.5, 8.5, 16, 8.5);
        VoxelShape[][] result = new VoxelShape[Body.values().length][Part.values().length];
        for (Body size : Body.values()) {
            VoxelShape body = size == Body.LARGE ? Block.box(.5, 0, .5, 15.5, 13.5, 15.5)
                    : Block.box(2, 0, 2, 14, 13, 14);
            result[size.ordinal()][Part.SINGLE.ordinal()] = Shapes.or(rose, body);
            result[size.ordinal()][Part.TOP.ordinal()] = Shapes.or(rose, rod);
            result[size.ordinal()][Part.ROD.ordinal()] = rod;
            result[size.ordinal()][Part.BOTTOM.ordinal()] = body;
        }
        return result;
    }

    private static VoxelShape model(String component) {
        return AuthoredModelShape.load("light/pendant/light_pendant_" + component, element -> true);
    }

    public LightPendantBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.getStateDefinition().any()
                .setValue(FRAME, LightBlock.Frame.BRONZE)
                .setValue(BODY, Body.SMALL)
                .setValue(PART, Part.SINGLE)
                .setValue(LIT, true));
    }

    public static int luminance(BlockState state) {
        Part part = state.getValue(PART);
        return state.getValue(LIT) && (part == Part.SINGLE || part == Part.BOTTOM)
                ? ErydonConfig.pendantLightLevel() : 0;
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FRAME, BODY, PART, LIT);
    }

    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext ctx) {
        BlockState source = findPendantSource(ctx.getLevel(), ctx.getClickedPos());

        LightBlock.Frame frame = source == null ? LightBlock.Frame.BRONZE : source.getValue(FRAME);
        Body body = source == null ? Body.SMALL : source.getValue(BODY);
        boolean lit = source == null || source.getValue(LIT);

        BlockState placed = this.defaultBlockState()
                .setValue(FRAME, frame)
                .setValue(BODY, body)
                .setValue(LIT, lit);

        return placed.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? placed : null;
    }

    @Override
    public void setPlacedBy(Level world, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack itemStack) {
        super.setPlacedBy(world, pos, state, placer, itemStack);
        if (!world.isClientSide && !REFLOWING.get()) {
            reflowCluster(world, pos, state);
        }
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && !REFLOWING.get() && !newState.is(this)) {
            reflowCluster(world, pos.above());
            reflowCluster(world, pos.below());
            cleanupUnsupportedHalosAround(world, pos);
        }
        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world.isClientSide || REFLOWING.get() || !oldState.is(this)) {
            return;
        }

        boolean changed = state.getValue(FRAME) != oldState.getValue(FRAME)
                || state.getValue(BODY) != oldState.getValue(BODY)
                || state.getValue(PART) != oldState.getValue(PART)
                || state.getValue(LIT) != oldState.getValue(LIT);
        if (changed) {
            reflowCluster(world, pos, state);
        }
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        BlockPos supportPos = pos.above();
        BlockState support = world.getBlockState(supportPos);
        return support.is(this) || support.isFaceSturdy(world, supportPos, Direction.DOWN);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (direction == Direction.UP && !state.canSurvive(world, pos)) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }
        return state;
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        var lightItem = asItem();
        if (hand == InteractionHand.MAIN_HAND && held.isEmpty() && player.getItemInHand(InteractionHand.OFF_HAND).is(lightItem)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        boolean resize = held.is(lightItem);
        if (resize ? player.isSecondaryUseActive()
                : !OptionPolicy.primary(state, player, hand) || hit.getDirection().getAxis().isVertical())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        if (!(player instanceof ServerPlayer server)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        // Claim a matching-item resize even if blocked, so vanilla cannot place a spare lamp.
        boolean changed = OptionPolicy.apply(server, pos, state, resize ? state.cycle(BODY) : state.cycle(LIT));
        return changed || resize ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        boolean large = state.getValue(BODY) == Body.LARGE;
        return switch (state.getValue(PART)) {
            case SINGLE -> large ? LARGE_SINGLE_SHAPE : SMALL_SINGLE_SHAPE;
            case TOP -> TOP_SHAPE;
            case ROD -> ROD_SHAPE;
            case BOTTOM -> large ? LARGE_BODY_SHAPE : SMALL_BODY_SHAPE;
        };
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return CULLING[state.getValue(BODY).ordinal()][state.getValue(PART).ordinal()];
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState anchor = world.getBlockState(seed);
        if (!anchor.is(this)) {
            return ClusterRecalcResult.none();
        }

        BlockPos bottom = findClusterBottom(world, seed);
        BlockPos top = findClusterTop(world, seed);
        Set<BlockPos> positions = new LinkedHashSet<>();
        for (int y = bottom.getY(); y <= top.getY(); y++) {
            if (ClusterRecalcSafety.isActive()
                    && positions.size() >= ClusterRecalcSafety.MAX_PENDANT_BLOCKS) {
                ClusterRecalcSafety.markTooLarge();
                break;
            }
            BlockPos pos = new BlockPos(seed.getX(), y, seed.getZ());
            if (!ClusterRecalcSafety.claim(pos)) {
                break;
            }
            positions.add(pos);
        }

        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(positions);
        if (unsafe != null) {
            return unsafe;
        }

        reflowCluster(world, seed, anchor);
        return new ClusterRecalcResult(positions, true);
    }

    private void reflowCluster(Level world, BlockPos seed) {
        BlockState anchor = world.getBlockState(seed);
        if (anchor.is(this)) {
            reflowCluster(world, seed, anchor);
        }
    }

    private void reflowCluster(Level world, BlockPos seed, BlockState source) {
        if (REFLOWING.get() || !source.is(this)) {
            return;
        }
        reflowCluster(world, findClusterBottom(world, seed), findClusterTop(world, seed), source);
    }

    public boolean applyOptions(ServerPlayer player, BlockPos pos, BlockState desired) {
        var world = player.serverLevel();
        if (REFLOWING.get() || ClusterRecalcSafety.unsafeResult(java.util.Set.of(pos)) != null) return false;
        var bottom = findClusterBottom(world, pos);
        var top = findClusterTop(world, pos);
        boolean large = desired.getValue(BODY) == Body.LARGE;
        if (large && (world.getBlockState(bottom).getValue(BODY) != Body.LARGE || desired.getValue(LIT))
                && !checkLargeBodyClearance(world, bottom, player)) return false;
        for (var center : BlockPos.betweenClosed(bottom, top)) {
            if (!OptionPolicy.editable(player, center)) return false;
            for (var halo : haloPositions(center)) {
                if ((center.equals(bottom) && large && desired.getValue(LIT)
                        || world.getBlockState(halo).is(ModBlocks.LIGHT_PENDANT_HALO))
                        && !OptionPolicy.editable(player, halo)) return false;
            }
        }
        reflowCluster(world, bottom, top, desired);
        return true;
    }

    private void reflowCluster(Level world, BlockPos bottom, BlockPos top, BlockState source) {
        int height = top.getY() - bottom.getY() + 1;

        REFLOWING.set(true);
        try {
            for (int y = bottom.getY(); y <= top.getY(); y++) {
                BlockPos currentPos = new BlockPos(bottom.getX(), y, bottom.getZ());
                BlockState currentState = world.getBlockState(currentPos);
                if (!currentState.is(this)) {
                    continue;
                }

                int indexFromBottom = y - bottom.getY();
                BlockState updated = currentState
                        .setValue(FRAME, source.getValue(FRAME))
                        .setValue(BODY, source.getValue(BODY))
                        .setValue(LIT, source.getValue(LIT))
                        .setValue(PART, resolvePart(indexFromBottom, height));

                if (updated != currentState) {
                    world.setBlock(currentPos, updated,
                            ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
                }
            }
        } finally {
            REFLOWING.set(false);
        }

        syncHalosForCluster(world, bottom, top);
    }

    private BlockPos findClusterBottom(LevelAccessor world, BlockPos seed) {
        BlockPos current = seed;
        while (world.getBlockState(current.below()).is(this)) {
            current = current.below();
        }
        return current;
    }

    private BlockPos findClusterTop(LevelAccessor world, BlockPos seed) {
        BlockPos current = seed;
        while (world.getBlockState(current.above()).is(this)) {
            current = current.above();
        }
        return current;
    }

    @Nullable
    private static BlockState findPendantSource(LevelAccessor world, BlockPos pos) {
        BlockState above = world.getBlockState(pos.above());
        if (above.getBlock() instanceof LightPendantBlock) {
            return above;
        }

        BlockState below = world.getBlockState(pos.below());
        if (below.getBlock() instanceof LightPendantBlock) {
            return below;
        }

        return null;
    }

    private static Part resolvePart(int indexFromBottom, int height) {
        if (height <= 1) {
            return Part.SINGLE;
        }
        if (indexFromBottom == 0) {
            return Part.BOTTOM;
        }
        if (indexFromBottom == height - 1) {
            return Part.TOP;
        }
        return Part.ROD;
    }

    private void syncHalosForCluster(Level world, BlockPos bottom, BlockPos top) {
        for (int y = bottom.getY(); y <= top.getY(); y++) {
            BlockPos currentPos = new BlockPos(bottom.getX(), y, bottom.getZ());
            BlockState currentState = world.getBlockState(currentPos);
            if (currentState.is(this)) {
                syncHaloForBlock(world, currentPos, currentState);
            }
        }
    }

    private void syncHaloForBlock(Level world, BlockPos center, BlockState state) {
        boolean shouldHaveHalo = shouldHaveHalo(state);

        for (BlockPos haloPos : haloPositions(center)) {
            if (shouldHaveHalo) {
                BlockState existing = world.getBlockState(haloPos);
                if (existing.is(ModBlocks.LIGHT_PENDANT_HALO)) {
                    continue;
                }
                if (existing.isAir() || existing.canBeReplaced()) {
                    world.setBlock(haloPos, ModBlocks.LIGHT_PENDANT_HALO.defaultBlockState(),
                            ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
                }
            } else {
                removeUnsupportedHalo(world, haloPos);
            }
        }
    }

    private static void cleanupUnsupportedHalosAround(Level world, BlockPos center) {
        for (BlockPos haloPos : haloPositions(center)) {
            removeUnsupportedHalo(world, haloPos);
        }
    }

    private static void removeUnsupportedHalo(Level world, BlockPos haloPos) {
        BlockState state = world.getBlockState(haloPos);
        if (state.is(ModBlocks.LIGHT_PENDANT_HALO) && !isSupportedHalo(world, haloPos)) {
            world.setBlock(haloPos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                    ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        }
    }

    private static boolean isSupportedHalo(LevelAccessor world, BlockPos haloPos) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }

                BlockPos center = haloPos.offset(dx, 0, dz);
                BlockState centerState = world.getBlockState(center);
                if (centerState.getBlock() instanceof LightPendantBlock && shouldHaveHalo(centerState)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean checkLargeBodyClearance(Level world, BlockPos bodyPos, Player player) {
        for (BlockPos haloPos : haloPositions(bodyPos)) {
            BlockState existing = world.getBlockState(haloPos);
            if (!existing.isAir() && !existing.canBeReplaced() && !existing.is(ModBlocks.LIGHT_PENDANT_HALO)) {
                if (!world.isClientSide) {
                    player.displayClientMessage(Component.literal("Pendant needs empty space around the lamp body before it can become large."), false);
                }
                return false;
            }
        }
        return true;
    }

    private static List<BlockPos> haloPositions(BlockPos center) {
        List<BlockPos> positions = new ArrayList<>(8);
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) {
                    continue;
                }
                positions.add(center.offset(dx, 0, dz));
            }
        }
        return positions;
    }

    private static boolean shouldHaveHalo(BlockState state) {
        if (!state.getValue(LIT) || state.getValue(BODY) != Body.LARGE) {
            return false;
        }

        Part part = state.getValue(PART);
        return part == Part.SINGLE || part == Part.BOTTOM;
    }

    public enum Body implements StringRepresentable {
        SMALL("small"),
        LARGE("large");

        private final String id;

        Body(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public enum Part implements StringRepresentable {
        SINGLE("single"),
        TOP("top"),
        ROD("rod"),
        BOTTOM("bottom");

        private final String id;

        Part(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }
}
