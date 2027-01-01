package com.oliver.erydon.block;

import net.minecraft.server.level.ServerPlayer;
import com.oliver.erydon.options.OptionPolicy;
import com.oliver.erydon.item.CoverItem;
import com.oliver.erydon.item.CorniceItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.Set;

public class CeilingBlock extends Block implements SimpleWaterloggedBlock, ClusterRebuildableBlock, ConfigurableLuminance {

    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final EnumProperty<CeilingLight> LIGHT = EnumProperty.create("light", CeilingLight.class);
    public static final EnumProperty<CeilingFinish> FINISH = EnumProperty.create("finish", CeilingFinish.class);
    public static final EnumProperty<CeilingHiddenState> UNUSED =
            EnumProperty.create("unused", CeilingHiddenState.class);

    private static final int NORTH_WALL_MASK = 1 << 0;
    private static final int EAST_WALL_MASK = 1 << 1;
    private static final int SOUTH_WALL_MASK = 1 << 2;
    private static final int WEST_WALL_MASK = 1 << 3;
    private static final int OUTER_NE_MASK = 1 << 4;
    private static final int OUTER_SE_MASK = 1 << 5;
    private static final int OUTER_SW_MASK = 1 << 6;
    private static final int OUTER_NW_MASK = 1 << 7;

    private static final VoxelShape FALLBACK_SHAPE = makeShape();
    private volatile CofferedCeilingShapes modelShapes;

    public CeilingBlock(Properties settings) {
        super(settings);
        this.registerDefaultState(this.stateDefinition.any()
                .setValue(WATERLOGGED, false)
                .setValue(LIGHT, CeilingLight.NONE)
                .setValue(FINISH, CeilingFinish.MATTE)
                .setValue(UNUSED, CeilingHiddenState.U00));
    }

    public static int luminance(BlockState state) {
        return CeilingCoverLighting.luminance(state.getValue(LIGHT).level);
    }

    @Override
    public ItemInteractionResult useItemOn(net.minecraft.world.item.ItemStack usedStack, BlockState state, Level world, BlockPos pos,
                              Player player, InteractionHand hand, BlockHitResult hit) {
        if (!OptionPolicy.primary(state, player, hand)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        var held = player.getItemInHand(hand).getItem();
        if (held instanceof CorniceItem || held instanceof CoverItem) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (world.isClientSide) return ItemInteractionResult.SUCCESS;
        return player instanceof ServerPlayer server && OptionPolicy.apply(server, pos, state, state.cycle(LIGHT))
                ? ItemInteractionResult.CONSUME : ItemInteractionResult.FAIL;
    }

    @Override
    public int configuredLuminance(BlockState state) {
        return luminance(state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext ctx) {
        FluidState fluid = ctx.getLevel().getFluidState(ctx.getClickedPos());
        BlockState placed = this.resolveAttachments(
                this.defaultBlockState().setValue(WATERLOGGED, fluid.getType() == Fluids.WATER),
                ctx.getLevel(),
                ctx.getClickedPos()
        );

        return placed.canSurvive(ctx.getLevel(), ctx.getClickedPos()) ? placed : null;
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        BlockPos supportPos = pos.above();
        BlockState support = world.getBlockState(supportPos);
        return support.isFaceSturdy(world, supportPos, Direction.DOWN);
    }

    @Override
    public BlockState updateShape(BlockState state, Direction direction, BlockState neighborState,
                                                LevelAccessor world, BlockPos pos, BlockPos neighborPos) {
        if (state.getValue(WATERLOGGED)) {
            world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        }

        if (direction == Direction.UP && !state.canSurvive(world, pos)) {
            return net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
        }

        if (direction.getAxis().isHorizontal()) {
            return this.resolveAttachments(state, world, pos);
        }

        return state;
    }

    @Override
    public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        int rotatedMask = rotateMask(state.getValue(UNUSED).mask(), rotation);
        return state.setValue(UNUSED, CeilingHiddenState.fromMask(rotatedMask));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        int mirroredMask = mirrorMask(state.getValue(UNUSED).mask(), mirror);
        return state.setValue(UNUSED, CeilingHiddenState.fromMask(mirroredMask));
    }

    @Override
    public int getLightBlock(BlockState state, BlockGetter world, BlockPos pos) {
        return 0;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return interactionShape(state);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return interactionShape(state);
    }

    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return FALLBACK_SHAPE;
    }

    public static boolean mayOverhang(BlockState state) {
        int mask = state.getValue(UNUSED).mask();
        if (mask == 0) return false;
        CofferedCeilingShapes shapes = ((CeilingBlock) state.getBlock()).modelShapes();
        return shapes != null && shapes.mayOverhang(mask);
    }

    private VoxelShape interactionShape(BlockState state) {
        CofferedCeilingShapes shapes = modelShapes();
        return shapes == null ? FALLBACK_SHAPE : shapes.shape(state.getValue(UNUSED).mask());
    }

    private CofferedCeilingShapes modelShapes() {
        CofferedCeilingShapes shapes = modelShapes;
        if (shapes == null) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(this);
            if (id != null && Erydon.MOD_ID.equals(id.getNamespace())) {
                shapes = CofferedCeilingShapes.forBlockPath(id.getPath());
                modelShapes = shapes;
            }
        }
        return shapes;
    }

    @Override
    public void onPlace(BlockState state, Level world, BlockPos pos, BlockState oldState, boolean notify) {
        super.onPlace(state, world, pos, oldState, notify);
        if (world.isClientSide || oldState.is(this)) return;

        refreshCeilingAt(world, pos);
        if (!(oldState.getBlock() instanceof CeilingBlock)) refreshNearbyCeilings(world, pos);
    }

    @Override
    public void onRemove(BlockState state, Level world, BlockPos pos, BlockState newState, boolean moved) {
        if (!world.isClientSide && !(newState.getBlock() instanceof CeilingBlock)) {
            refreshNearbyCeilings(world, pos);
        }

        super.onRemove(state, world, pos, newState, moved);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WATERLOGGED, LIGHT, FINISH, UNUSED);
    }

    public enum CeilingFinish implements StringRepresentable {
        MATTE("matte"),
        GLOSS("gloss");

        private final String id;

        CeilingFinish(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return this.id;
        }
    }

    public enum CeilingLight implements StringRepresentable {
        NONE("none", 0),
        LOW("low", 13),
        BRIGHT("bright", 15);

        private final String id;
        public final int level;

        CeilingLight(String id, int level) {
            this.id = id;
            this.level = level;
        }

        @Override
        public String getSerializedName() {
            return this.id;
        }
    }

    public enum CeilingHiddenState implements StringRepresentable {
        U00(0x00, "u00"),
        U01(0x01, "u01"),
        U02(0x02, "u02"),
        U03(0x03, "u03"),
        U04(0x04, "u04"),
        U05(0x05, "u05"),
        U06(0x06, "u06"),
        U07(0x07, "u07"),
        U08(0x08, "u08"),
        U09(0x09, "u09"),
        U0A(0x0A, "u0a"),
        U0B(0x0B, "u0b"),
        U0C(0x0C, "u0c"),
        U0D(0x0D, "u0d"),
        U0E(0x0E, "u0e"),
        U0F(0x0F, "u0f"),
        U10(0x10, "u10"),
        U13(0x13, "u13"),
        U14(0x14, "u14"),
        U17(0x17, "u17"),
        U18(0x18, "u18"),
        U1B(0x1B, "u1b"),
        U1C(0x1C, "u1c"),
        U1F(0x1F, "u1f"),
        U20(0x20, "u20"),
        U21(0x21, "u21"),
        U26(0x26, "u26"),
        U27(0x27, "u27"),
        U28(0x28, "u28"),
        U29(0x29, "u29"),
        U2E(0x2E, "u2e"),
        U2F(0x2F, "u2f"),
        U30(0x30, "u30"),
        U37(0x37, "u37"),
        U38(0x38, "u38"),
        U3F(0x3F, "u3f"),
        U40(0x40, "u40"),
        U41(0x41, "u41"),
        U42(0x42, "u42"),
        U43(0x43, "u43"),
        U4C(0x4C, "u4c"),
        U4D(0x4D, "u4d"),
        U4E(0x4E, "u4e"),
        U4F(0x4F, "u4f"),
        U50(0x50, "u50"),
        U53(0x53, "u53"),
        U5C(0x5C, "u5c"),
        U5F(0x5F, "u5f"),
        U60(0x60, "u60"),
        U61(0x61, "u61"),
        U6E(0x6E, "u6e"),
        U6F(0x6F, "u6f"),
        U70(0x70, "u70"),
        U7F(0x7F, "u7f"),
        U80(0x80, "u80"),
        U82(0x82, "u82"),
        U84(0x84, "u84"),
        U86(0x86, "u86"),
        U89(0x89, "u89"),
        U8B(0x8B, "u8b"),
        U8D(0x8D, "u8d"),
        U8F(0x8F, "u8f"),
        U90(0x90, "u90"),
        U94(0x94, "u94"),
        U9B(0x9B, "u9b"),
        U9F(0x9F, "u9f"),
        UA0(0xA0, "ua0"),
        UA6(0xA6, "ua6"),
        UA9(0xA9, "ua9"),
        UAF(0xAF, "uaf"),
        UB0(0xB0, "ub0"),
        UBF(0xBF, "ubf"),
        UC0(0xC0, "uc0"),
        UC2(0xC2, "uc2"),
        UCD(0xCD, "ucd"),
        UCF(0xCF, "ucf"),
        UD0(0xD0, "ud0"),
        UDF(0xDF, "udf"),
        UE0(0xE0, "ue0"),
        UEF(0xEF, "uef"),
        UF0(0xF0, "uf0"),
        UFF(0xFF, "uff");

        private static final CeilingHiddenState[] BY_MASK = new CeilingHiddenState[256];

        static {
            for (CeilingHiddenState state : values()) {
                BY_MASK[state.mask] = state;
            }
        }

        private final int mask;
        private final String id;

        CeilingHiddenState(int mask, String id) {
            this.mask = mask;
            this.id = id;
        }

        public static CeilingHiddenState fromMask(int mask) {
            int normalized = mask & 0xFF;
            CeilingHiddenState state = BY_MASK[normalized];
            if (state == null) {
                throw new IllegalArgumentException("Unsupported ceiling attachment mask: 0x"
                        + Integer.toHexString(normalized));
            }
            return state;
        }

        public int mask() {
            return this.mask;
        }

        @Override
        public String getSerializedName() {
            return this.id;
        }
    }

    private static VoxelShape makeShape() {
        VoxelShape shape = Shapes.empty();
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.96875, 0, 1, 1, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.875, 0.0625, 0.0625, 0.96875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0, 0.875, 0, 0.9375, 0.96875, 0.0625), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.125, 0.890625, 0.0625, 0.9375, 0.96875, 0.125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0625, 0.890625, 0.0625, 0.125, 0.96875, 0.875), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.875, 0.890625, 0.125, 0.9375, 0.96875, 0.9375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0625, 0.890625, 0.875, 0.875, 0.96875, 0.9375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0625, 0.875, 0.9375, 1, 0.96875, 1), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.9375, 0.875, 0, 1, 0.96875, 0.9375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.9375, 0.859375, 0.046875, 0.953125, 0.875, 0.9375), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.0625, 0.859375, 0.9375, 0.953125, 0.875, 0.953125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.046875, 0.859375, 0.0625, 0.0625, 0.875, 0.953125), BooleanOp.OR);
        shape = Shapes.joinUnoptimized(shape, Shapes.box(0.046875, 0.859375, 0.046875, 0.9375, 0.875, 0.0625), BooleanOp.OR);
        return shape;
    }

    private BlockState resolveAttachments(BlockState state, BlockGetter world, BlockPos pos) {
        boolean north = isCeiling(world, pos.north());
        boolean east = isCeiling(world, pos.east());
        boolean south = isCeiling(world, pos.south());
        boolean west = isCeiling(world, pos.west());

        int mask = (north ? 0 : NORTH_WALL_MASK) | (east ? 0 : EAST_WALL_MASK)
                | (south ? 0 : SOUTH_WALL_MASK) | (west ? 0 : WEST_WALL_MASK);
        // Two exposed straight mouldings already meet. Only a recess between two
        // adjoining panels needs a separate corner piece to join their runs.
        if (north && east && !isCeiling(world, pos.north().east())) mask |= OUTER_NE_MASK;
        if (east && south && !isCeiling(world, pos.south().east())) mask |= OUTER_SE_MASK;
        if (south && west && !isCeiling(world, pos.south().west())) mask |= OUTER_SW_MASK;
        if (west && north && !isCeiling(world, pos.north().west())) mask |= OUTER_NW_MASK;

        return state.setValue(UNUSED, CeilingHiddenState.fromMask(mask));
    }

    @Override
    public ClusterRecalcResult recalcCluster(Level world, BlockPos seed) {
        BlockState seedState = world.getBlockState(seed);
        if (!seedState.is(this)) {
            return ClusterRecalcResult.none();
        }

        Set<BlockPos> component = collectPlanarComponent(world, seed);
        if (component.isEmpty()) {
            return ClusterRecalcResult.none();
        }
        ClusterRecalcResult unsafe = ClusterRecalcSafety.unsafeResult(component);
        if (unsafe != null) {
            return unsafe;
        }

        for (BlockPos pos : component) {
            BlockState state = world.getBlockState(pos);
            if (state.getBlock() instanceof CeilingBlock && !state.canSurvive(world, pos)) {
                world.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(),
                        ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
            }
        }

        for (BlockPos pos : component) {
            refreshCeilingAt(world, pos);
        }
        return new ClusterRecalcResult(component, true);
    }

    private static boolean isCeiling(BlockGetter world, BlockPos pos) {
        return ClusterRecalcSafety.getBlockState(world, pos).getBlock() instanceof CeilingBlock;
    }

    private Set<BlockPos> collectPlanarComponent(LevelAccessor world, BlockPos seed) {
        Set<BlockPos> component = new LinkedHashSet<>();
        if (!ClusterRecalcSafety.getBlockState(world, seed).is(this)) {
            return component;
        }

        ArrayDeque<BlockPos> queue = new ArrayDeque<>();
        if (!ClusterRecalcSafety.claim(seed)) {
            return component;
        }
        component.add(seed);
        queue.add(seed);

        while (!queue.isEmpty()) {
            BlockPos pos = queue.removeFirst();
            for (Direction direction : Direction.Plane.HORIZONTAL) {
                BlockPos neighbor = pos.relative(direction);
                if (component.contains(neighbor) || !isCeiling(world, neighbor)) {
                    continue;
                }
                if (!ClusterRecalcSafety.claim(neighbor)) {
                    return component;
                }
                component.add(neighbor);
                queue.add(neighbor);
            }
        }

        return component;
    }

    private static void refreshNearbyCeilings(LevelAccessor world, BlockPos pos) {
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            refreshCeilingAt(world, pos.relative(direction));
        }

        refreshCeilingAt(world, pos.north().east());
        refreshCeilingAt(world, pos.east().south());
        refreshCeilingAt(world, pos.south().west());
        refreshCeilingAt(world, pos.west().north());
    }

    private static void refreshCeilingAt(LevelAccessor world, BlockPos pos) {
        BlockState current = world.getBlockState(pos);
        if (!(current.getBlock() instanceof CeilingBlock ceiling)) {
            return;
        }

        BlockState resolved = ceiling.resolveAttachments(current, world, pos);
        if (!resolved.equals(current)) {
            world.setBlock(pos, resolved, ClusterRecalcSafety.updateFlags(Block.UPDATE_ALL));
        }
    }

    private static int rotateMask(int mask, Rotation rotation) {
        int rotatedMask = 0;
        rotatedMask |= transformWallMask(mask, NORTH_WALL_MASK, Direction.NORTH, rotation);
        rotatedMask |= transformWallMask(mask, EAST_WALL_MASK, Direction.EAST, rotation);
        rotatedMask |= transformWallMask(mask, SOUTH_WALL_MASK, Direction.SOUTH, rotation);
        rotatedMask |= transformWallMask(mask, WEST_WALL_MASK, Direction.WEST, rotation);
        rotatedMask |= transformCornerMask(mask, OUTER_NE_MASK, Direction.NORTH, Direction.EAST, rotation);
        rotatedMask |= transformCornerMask(mask, OUTER_SE_MASK, Direction.SOUTH, Direction.EAST, rotation);
        rotatedMask |= transformCornerMask(mask, OUTER_SW_MASK, Direction.SOUTH, Direction.WEST, rotation);
        rotatedMask |= transformCornerMask(mask, OUTER_NW_MASK, Direction.NORTH, Direction.WEST, rotation);
        return rotatedMask;
    }

    private static int mirrorMask(int mask, Mirror mirror) {
        int mirroredMask = 0;
        mirroredMask |= transformWallMask(mask, NORTH_WALL_MASK, Direction.NORTH, mirror);
        mirroredMask |= transformWallMask(mask, EAST_WALL_MASK, Direction.EAST, mirror);
        mirroredMask |= transformWallMask(mask, SOUTH_WALL_MASK, Direction.SOUTH, mirror);
        mirroredMask |= transformWallMask(mask, WEST_WALL_MASK, Direction.WEST, mirror);
        mirroredMask |= transformCornerMask(mask, OUTER_NE_MASK, Direction.NORTH, Direction.EAST, mirror);
        mirroredMask |= transformCornerMask(mask, OUTER_SE_MASK, Direction.SOUTH, Direction.EAST, mirror);
        mirroredMask |= transformCornerMask(mask, OUTER_SW_MASK, Direction.SOUTH, Direction.WEST, mirror);
        mirroredMask |= transformCornerMask(mask, OUTER_NW_MASK, Direction.NORTH, Direction.WEST, mirror);
        return mirroredMask;
    }

    private static int transformWallMask(int mask, int sourceBit, Direction direction, Rotation rotation) {
        if ((mask & sourceBit) == 0) {
            return 0;
        }
        return wallMaskFor(rotation.rotate(direction));
    }

    private static int transformWallMask(int mask, int sourceBit, Direction direction, Mirror mirror) {
        if ((mask & sourceBit) == 0) {
            return 0;
        }
        return wallMaskFor(mirror.mirror(direction));
    }

    private static int transformCornerMask(int mask, int sourceBit, Direction first, Direction second, Rotation rotation) {
        if ((mask & sourceBit) == 0) {
            return 0;
        }
        return cornerMaskFor(rotation.rotate(first), rotation.rotate(second));
    }

    private static int transformCornerMask(int mask, int sourceBit, Direction first, Direction second, Mirror mirror) {
        if ((mask & sourceBit) == 0) {
            return 0;
        }
        return cornerMaskFor(mirror.mirror(first), mirror.mirror(second));
    }

    private static int wallMaskFor(Direction direction) {
        return switch (direction) {
            case NORTH -> NORTH_WALL_MASK;
            case EAST -> EAST_WALL_MASK;
            case SOUTH -> SOUTH_WALL_MASK;
            case WEST -> WEST_WALL_MASK;
            default -> throw new IllegalArgumentException("Unexpected wall direction: " + direction);
        };
    }

    private static int cornerMaskFor(Direction first, Direction second) {
        boolean north = first == Direction.NORTH || second == Direction.NORTH;
        boolean east = first == Direction.EAST || second == Direction.EAST;
        boolean south = first == Direction.SOUTH || second == Direction.SOUTH;
        boolean west = first == Direction.WEST || second == Direction.WEST;

        if (north && east) {
            return OUTER_NE_MASK;
        }
        if (south && east) {
            return OUTER_SE_MASK;
        }
        if (south && west) {
            return OUTER_SW_MASK;
        }
        if (north && west) {
            return OUTER_NW_MASK;
        }

        throw new IllegalArgumentException("Unexpected corner directions: " + first + ", " + second);
    }
}
