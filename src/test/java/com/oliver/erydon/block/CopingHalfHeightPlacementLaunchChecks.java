package com.oliver.erydon.block;

import com.oliver.erydon.item.CopingItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.LevelAccessor;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Real placement contexts and mixed-in rays must agree on the saved half-height owner. */
final class CopingHalfHeightPlacementLaunchChecks {
    static void run(CopingBlock coping) throws Exception {
        SlabBlock modSlab = (SlabBlock) block("glacium_slab");
        LayerBlock layer = (LayerBlock) block("glacium_layer");
        LayerMultifaceBlock multiface = (LayerMultifaceBlock) block("glacium_layer_multiface");
        BlockState bottomLayer = layer.defaultBlockState().setValue(LayerBlock.LAYERS, 4).setValue(LayerBlock.TOP, false);
        BlockState horizontal = horizontal(multiface, 4, false);
        List<BlockState> lowered = List.of(
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM),
                modSlab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.BOTTOM), bottomLayer, horizontal);
        List<BlockState> full = List.of(
                Blocks.STONE.defaultBlockState(),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP),
                Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                modSlab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.TOP),
                modSlab.defaultBlockState().setValue(SlabBlock.TYPE, SlabType.DOUBLE),
                bottomLayer.setValue(LayerBlock.TOP, true), bottomLayer.setValue(LayerBlock.LAYERS, 8),
                horizontal(multiface, 8, false), horizontal(multiface, 4, true),
                Blocks.STONE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.HALF, Half.TOP));
        int placements = 0;
        for (BlockState support : lowered) placements += placements(coping, support, true);
        for (BlockState support : full) placements += placements(coping, support, false);
        int rejected = rejectedHalfProfiles(layer, multiface);
        int shapes = shapesAndAttachment(coping);
        int rays = rays(coping, lowered) + occludedRays(coping);
        refitAndRemoval(coping, bottomLayer);
        System.out.println("ERYDON_COPING_HALF_HEIGHT_OK placements=" + placements + " rejectedProfiles=" + rejected
                + " translatedShapes=" + shapes + " ownedRays=" + rays);
    }

    private static int placements(CopingBlock coping, BlockState support, boolean half) throws Exception {
        var item = (CopingItem) coping.asItem();
        int checked = 0;
        Direction[] faces = support.getBlock() instanceof SlabBlock || half
                ? Direction.values() : new Direction[]{Direction.UP};
        for (Direction facing : Direction.Plane.HORIZONTAL) for (Direction face : faces) {
            for (boolean water : new boolean[]{false, true}) {
                TestWorld world = DoubleColumnRepairLaunchProbe.allocate(TestWorld.class);
                world.states = new HashMap<>();
                world.states.put(BlockPos.ZERO, support);
                if (water) world.states.put(BlockPos.ZERO.above(), Blocks.WATER.defaultBlockState());
                Map<BlockPos, BlockState> before = Map.copyOf(world.states);
                var original = new BlockPlaceContext(world, null, InteractionHand.MAIN_HAND, new ItemStack(item),
                        new BlockHitResult(Vec3.atCenterOf(BlockPos.ZERO), face, BlockPos.ZERO, false)) {
                    @Override public Direction getHorizontalDirection() { return facing; }
                };
                BlockPlaceContext context = item.updatePlacementContext(original);
                require(context != null && context.getClickedPos().equals(BlockPos.ZERO.above()),
                        "Partial support lost its above-cell owner: " + support + " " + face);
                BlockState placed = coping.getStateForPlacement(context);
                require(placed != null && placed.getValue(CopingBlock.SURFACE)
                                == (half ? CopingBlock.Surface.FLAT_HALF : CopingBlock.Surface.FLAT),
                        "Wrong horizontal coping profile: " + support + " " + face);
                require(placed.getValue(CopingBlock.WATERLOGGED) == water, "Owner-cell waterlogging was lost");
                require(CopingBlock.supportPos(placed, context.getClickedPos()).equals(BlockPos.ZERO),
                        "Horizontal coping changed support ownership");
                require(world.states.equals(before), "Placement context overwrote the support");
                var target = CopingItem.target(world, BlockPos.ZERO);
                require(target != null && target.pos().equals(BlockPos.ZERO.above()) && !target.offset(),
                        "Horizontal support received a pitched offset target");
                world.states.put(BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState());
                require(CopingItem.target(world, BlockPos.ZERO) == null, "Occupied owner cell was replaced");
                checked++;
            }
        }
        return checked;
    }

    private static int rejectedHalfProfiles(LayerBlock layer, LayerMultifaceBlock multiface) {
        int checked = 0;
        for (int layers = 1; layers <= 8; layers++) for (boolean top : new boolean[]{false, true}) {
            BlockState state = layer.defaultBlockState().setValue(LayerBlock.LAYERS, layers).setValue(LayerBlock.TOP, top);
            require(CopingBlock.hasHalfHeightTop(state) == (layers == 4 && !top),
                    "An unsupported layer thickness was treated as a bottom slab");
            checked++;
        }
        for (int layers = 1; layers <= 8; layers++) for (int mask = 0; mask < 64; mask++) {
            BlockState state = multiface.defaultBlockState().setValue(LayerMultifaceBlock.LAYERS, layers);
            var properties = List.of(LayerMultifaceBlock.DOWN, LayerMultifaceBlock.UP, LayerMultifaceBlock.NORTH,
                    LayerMultifaceBlock.SOUTH, LayerMultifaceBlock.EAST, LayerMultifaceBlock.WEST);
            for (int face = 0; face < properties.size(); face++) state = state.setValue(properties.get(face), (mask & 1 << face) != 0);
            require(CopingBlock.hasHalfHeightTop(state) == (layers == 4 && mask == 1),
                    "A vertical, upper or mixed-face layer was treated as a bottom slab");
            checked++;
        }
        return checked;
    }

    private static int shapesAndAttachment(CopingBlock coping) {
        int checked = 0;
        BlockGetter empty = CopingPlacementLaunchProbe.view(Map.of());
        for (Direction facing : Direction.Plane.HORIZONTAL) for (boolean offset : new boolean[]{false, true}) {
            for (boolean water : new boolean[]{false, true}) {
                BlockState full = coping.defaultBlockState().setValue(CopingBlock.FACING, facing)
                        .setValue(CopingBlock.OFFSET, offset).setValue(CopingBlock.WATERLOGGED, water);
                BlockState half = full.setValue(CopingBlock.SURFACE, CopingBlock.Surface.FLAT_HALF);
                var expected = full.getShape(empty, BlockPos.ZERO).move(0, -.5, 0);
                var actual = half.getShape(empty, BlockPos.ZERO);
                require(!Shapes.joinIsNotEmpty(expected, actual, BooleanOp.NOT_SAME),
                        "Half-height outline is not the exact translated full profile");
                CollisionShapeChecks.check(actual, half.getCollisionShape(empty, BlockPos.ZERO));
                require(!Shapes.joinIsNotEmpty(coping.getBreakParticleShape(full).move(0, -.5, 0),
                                coping.getBreakParticleShape(half), BooleanOp.NOT_SAME),
                        "Break-particle bounds did not follow the lowered cap");
                var a = CopingBlock.attachmentPose(full);
                var b = CopingBlock.attachmentPose(half);
                require(Math.abs(a.topCentreY() - .5 - b.topCentreY()) < 1e-8
                                && a.centreX() == b.centreX() && a.centreZ() == b.centreZ()
                                && a.yawRadians() == b.yawRadians() && a.gradientX() == b.gradientX()
                                && a.gradientZ() == b.gradientZ() && a.runLength() == b.runLength() && a.width() == b.width(),
                        "Family attachment pose did not follow the exact half-height translation");
                checked++;
            }
        }
        return checked;
    }

    private static int rays(CopingBlock coping, List<BlockState> supports) {
        int checked = 0;
        var entity = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, null);
        double y = .5 + CopingBlock.THICKNESS / 2;
        for (BlockState support : supports) for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos owner = BlockPos.ZERO.above();
            BlockState cap = coping.forSupport(support, CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO, support)),
                    BlockPos.ZERO, false, false).setValue(CopingBlock.FACING, facing);
            BlockGetter view = CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO, support, owner, cap));
            Vec3[][] rays = {
                    {new Vec3(.5, 3, .5), new Vec3(.5, -1, .5)},
                    {new Vec3(-2, y, .5), new Vec3(2, y, .5)},
                    {new Vec3(.5, y, -2), new Vec3(.5, y, 2)},
                    {new Vec3(-2, y, -.08), new Vec3(2, y, -.08)},
                    {new Vec3(1.08, y, -2), new Vec3(1.08, y, 2)}
            };
            for (Vec3[] ray : rays) {
                var hit = view.clip(new ClipContext(ray[0], ray[1], ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, entity));
                require(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(owner),
                        "Half-height cap or its overhang cannot be selected at its owning cell: support=" + support
                                + ", facing=" + facing + ", ray=" + ray[0] + " to " + ray[1] + ", hit=" + hit.getBlockPos()
                                + " at " + hit.getLocation());
                checked++;
            }
        }
        return checked;
    }

    private static int occludedRays(CopingBlock coping) {
        var entity = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, null);
        double y = .5 + CopingBlock.THICKNESS / 2;
        BlockPos owner = new BlockPos(1, 1, 1), wall = new BlockPos(1, 0, 0);
        Vec3 start = new Vec3(.5, y, .2), end = new Vec3(2.5, y, 2.2);
        Direction facing = Direction.EAST;
        for (int turn = 0; turn < 4; turn++) {
            BlockState cap = coping.defaultBlockState().setValue(CopingBlock.SURFACE, CopingBlock.Surface.FLAT_HALF)
                    .setValue(CopingBlock.FACING, facing);
            BlockGetter view = CopingPlacementLaunchProbe.view(Map.of(owner, cap, wall, Blocks.STONE.defaultBlockState(),
                    owner.below(), Blocks.STONE_SLAB.defaultBlockState()));
            var hit = view.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, entity));
            require(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(wall),
                    "A neighbouring half-height cap was selected through an opaque wall");
            owner = new BlockPos(-owner.getZ(), owner.getY(), owner.getX());
            wall = new BlockPos(-wall.getZ(), wall.getY(), wall.getX());
            start = new Vec3(1 - start.z, start.y, start.x);
            end = new Vec3(1 - end.z, end.y, end.x);
            facing = facing.getClockWise();
        }
        return 4;
    }

    private static void refitAndRemoval(CopingBlock coping, BlockState halfSupport) {
        BlockPos owner = BlockPos.ZERO.above();
        BlockState half = coping.defaultBlockState().setValue(CopingBlock.SURFACE, CopingBlock.Surface.FLAT_HALF)
                .setValue(CopingBlock.WATERLOGGED, true);
        for (BlockState support : List.of(Blocks.STONE.defaultBlockState(), halfSupport, Blocks.AIR.defaultBlockState())) {
            LevelAccessor world = access(Map.of(BlockPos.ZERO, support));
            BlockState result = coping.updateShape(half, Direction.DOWN, support, world, owner, BlockPos.ZERO);
            require(result.getValue(CopingBlock.WATERLOGGED), "Support refit lost saved waterlogging");
            require(result.getValue(CopingBlock.SURFACE) == (support.is(Blocks.STONE)
                    ? CopingBlock.Surface.FLAT : CopingBlock.Surface.FLAT_HALF), "Support refit chose the wrong height");
            if (support.isAir()) require(result == half, "Removed support changed the saved half-height pose");
        }
    }

    private static BlockState horizontal(LayerMultifaceBlock block, int layers, boolean upper) {
        return block.defaultBlockState().setValue(LayerMultifaceBlock.LAYERS, layers)
                .setValue(LayerMultifaceBlock.DOWN, !upper).setValue(LayerMultifaceBlock.UP, upper)
                .setValue(LayerMultifaceBlock.NORTH, false).setValue(LayerMultifaceBlock.SOUTH, false)
                .setValue(LayerMultifaceBlock.EAST, false).setValue(LayerMultifaceBlock.WEST, false);
    }

    private static Block block(String path) {
        Block block = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon_coping_placement_probe", path));
        require(block != Blocks.AIR, "Missing half-height support fixture " + path);
        return block;
    }

    private static LevelAccessor access(Map<BlockPos, BlockState> states) {
        return (LevelAccessor) Proxy.newProxyInstance(LevelAccessor.class.getClassLoader(), new Class[]{LevelAccessor.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState" -> states.getOrDefault(args[0], Blocks.AIR.defaultBlockState());
                    case "scheduleTick" -> null;
                    default -> {
                        if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy, method, args);
                        throw new UnsupportedOperationException(method.toString());
                    }
                });
    }

    /** Constructor bypass is limited to the placement context's block/fluid reads. */
    private static final class TestWorld extends ServerLevel {
        Map<BlockPos, BlockState> states;
        private TestWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
