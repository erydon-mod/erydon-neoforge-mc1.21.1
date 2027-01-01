package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.ClipContext;

import static com.oliver.erydon.block.SlopeVerticalLayerBlock.*;

public final class SlopeVerticalLayerPlacementLaunchChecks {
    private SlopeVerticalLayerPlacementLaunchChecks() { }

    public static void run() {
        var layer = fixture("vertical_slope_layer_a");
        var other = fixture("vertical_slope_layer_b");
        BlockState a = layer.getBlock().defaultBlockState(), b = other.getBlock().defaultBlockState();
        require(a.getBlock().getStateDefinition().getPossibleStates().size() == 324, "Redundant slope-layer orientations were introduced");
        checkShapes(a, b);
        checkPlacement(layer, other);
        System.out.println("ERYDON_VERTICAL_SLOPE_LAYER_PLACEMENT_OK 162 poses, four placeable corners, eight paid steps per half, shared shapes and water/rotation/save checks");
    }

    private static void checkShapes(BlockState a, BlockState b) {
        var slope = new SlopeVerticalBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion());
        var view = EmptyBlockGetter.INSTANCE;
        var pos = BlockPos.ZERO;
        for (Diagonal diagonal : Diagonal.values()) for (int first = 0; first <= 8; first++) for (int second = 0; second <= 8; second++) {
            BlockState state = at(a, diagonal, first, second);
            var shape = state.getShape(view, pos);
            require(shape == at(b, diagonal, first, second).getCollisionShape(view, pos)
                            && shape == state.setValue(WATERLOGGED, true).getShape(view, pos),
                    "Geometry was duplicated between materials or water states");
            if (first == second) {
                var expected = first == 0 ? Shapes.empty() : Block.box(0, 0, 0, 16, first * 2, 16);
                require(!Shapes.joinIsNotEmpty(expected, shape, BooleanOp.NOT_SAME), "Equal halves do not form a complete slab");
            } else {
                Direction corner = first > second ? diagonal.first() : diagonal.second();
                int tall = Math.max(first, second);
                var original = slope.defaultBlockState().setValue(SlopeVerticalBlock.FACING, corner).getShape(view, pos);
                var upper = Shapes.joinUnoptimized(original, Block.box(0, 0, 0, 16, tall * 2, 16), BooleanOp.AND);
                if (Math.min(first, second) > 0) upper = Shapes.or(upper,
                        Block.box(0, 0, 0, 16, Math.min(first, second) * 2, 16));
                require(!Shapes.joinIsNotEmpty(upper, shape, BooleanOp.NOT_SAME), "Half did not follow the existing slope footprint");
            }
            for (Rotation rotation : Rotation.values()) {
                BlockState rotated = state.rotate(rotation);
                require(layersAt(rotated, rotation.rotate(diagonal.first())) == first
                                && layersAt(rotated, rotation.rotate(diagonal.second())) == second,
                        "Rotation separated a slope corner from its height");
            }
            for (Mirror mirror : Mirror.values()) {
                BlockState mirrored = state.mirror(mirror);
                require(mirrored.mirror(mirror) == state, "A slope-layer mirror was not reversible");
                require(layersAt(mirrored, reflectedCorner(diagonal.first(), mirror)) == first
                                && layersAt(mirrored, reflectedCorner(diagonal.second(), mirror)) == second,
                        "Mirror separated a slope corner from its height");
            }
            require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(state)) == state,
                    "A slope-layer state did not round-trip through saved block state NBT");
        }
    }

    private static void checkPlacement(BlockItem layer, BlockItem other) {
        var entity = new Marker(EntityType.MARKER, null);
        for (Direction first : Direction.Plane.HORIZONTAL) {
            var world = CorniceAssemblyLaunchChecks.world();
            BlockPos owner = new BlockPos(15, 8, 15);
            world.states.put(owner.below(), Blocks.STONE.defaultBlockState());
            world.states.put(owner, Blocks.WATER.defaultBlockState());
            ItemStack stack = new ItemStack(layer, 17);
            Vec3 firstCentre = centre(owner, first);
            Vec3 secondCentre = centre(owner, first.getOpposite());
            require(use(world, stack, new BlockHitResult(firstCentre, Direction.UP, owner.below(), false)), "Failed first paid slope-layer placement");
            require(layersAt(world.getBlockState(owner), first) == 1, "Initial quadrant did not select the expected triangle");
            require(world.getFluidState(owner).getType() == Fluids.WATER, "Partial layer did not preserve its water");
            BlockState initial = world.getBlockState(owner);

            ItemStack wrongMaterial = new ItemStack(other, 2);
            var emptyHalfHit = ray(world, entity, secondCentre);
            require(emptyHalfHit.getBlockPos().equals(owner.below()), "Empty diagonal half blocked the floor ray");
            require(!use(world, wrongMaterial, emptyHalfHit) && wrongMaterial.getCount() == 2 && world.getBlockState(owner) == initial,
                    "Different material was accepted into an existing cell");
            require(use(world, stack, emptyHalfHit), "Could not start the opposite half using its floor");
            for (int height = 1; height < 8; height++) {
                require(use(world, stack, ray(world, entity, firstCentre)), "A top click did not add one paid layer");
                require(layersAt(world.getBlockState(owner), first) == height + 1
                        && layersAt(world.getBlockState(owner), first.getOpposite()) == 1,
                        "Growing the first half changed the opposite half");
            }

            var diagonal = world.getBlockState(owner).getValue(DIAGONAL);
            Vec3 middle = Vec3.atCenterOf(owner);
            Vec3 from = middle.add(secondCentre.subtract(firstCentre));
            Vec3 toward = middle.add(firstCentre.subtract(secondCentre));
            var step = world.clip(new ClipContext(from, toward, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, entity));
            require(step.getBlockPos().equals(owner) && step.getDirection().getAxis().isHorizontal(), "Diagonal step ray missed its owning block");
            require(use(world, stack, step) && layersAt(world.getBlockState(owner), first.getOpposite()) == 2,
                    "Clicking the diagonal step did not grow the lower half");
            for (int height = 2; height < 8; height++) {
                require(use(world, stack, ray(world, entity, secondCentre)), "A top click did not add a paid layer to the second half");
                require(layersAt(world.getBlockState(owner), first.getOpposite()) == height + 1,
                        "Second half did not grow by exactly one eighth");
            }
            BlockState full = at(layer.getBlock().defaultBlockState(), diagonal, 8, 8);
            require(world.getBlockState(owner) == full && world.getFluidState(owner).isEmpty(), "Full paid stack did not become a dry 8/8 + 8/8 cube");
            require(full.getCollisionShape(world, owner) == Shapes.block()
                            && full.getLightBlock(world, owner) == world.getMaxLightLevel()
                            && !full.propagatesSkylightDown(world, owner)
                            && !((SlopeVerticalLayerBlock) layer.getBlock()).canPlaceLiquid(null, world, owner, full, Fluids.WATER),
                    "Full cube did not have its solid collision, light, or fluid behavior");
            require(stack.getCount() == 1 && world.writes.size() == 1 && world.writes.contains(owner),
                    "A legal full stack did not consume exactly sixteen items inside one block space");
            require(use(world, stack, ray(world, entity, firstCentre)) && world.getBlockState(owner) == full
                            && world.getBlockState(owner.above()).is(layer.getBlock()),
                    "A full half should permit starting a new layer above");

            var blocked = CorniceAssemblyLaunchChecks.world();
            blocked.states.put(owner, initial);
            blocked.placementAllowed = false;
            ItemStack paid = new ItemStack(layer, 2);
            require(!use(blocked, paid, ray(blocked, entity, firstCentre)) && paid.getCount() == 2
                            && blocked.getBlockState(owner) == initial,
                    "Blocked growth consumed the item or changed the block");
        }
    }

    private static BlockItem fixture(String name) {
        var id = ResourceLocation.fromNamespaceAndPath("erydon_vertical_layer_probe", name);
        Block block = Registry.register(BuiltInRegistries.BLOCK, id, new SlopeVerticalLayerBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion()));
        block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        return Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(block, new Item.Properties()));
    }

    private static BlockState at(BlockState state, Diagonal diagonal, int first, int second) {
        return state.setValue(DIAGONAL, diagonal).setValue(FIRST_LAYERS, first).setValue(SECOND_LAYERS, second);
    }

    private static Direction reflectedCorner(Direction corner, Mirror mirror) {
        return switch (mirror) {
            case NONE -> corner;
            case LEFT_RIGHT -> switch (corner) {
                case NORTH -> Direction.WEST;
                case SOUTH -> Direction.EAST;
                case EAST -> Direction.SOUTH;
                default -> Direction.NORTH;
            };
            case FRONT_BACK -> switch (corner) {
                case NORTH -> Direction.EAST;
                case SOUTH -> Direction.WEST;
                case EAST -> Direction.NORTH;
                default -> Direction.SOUTH;
            };
        };
    }

    private static Vec3 centre(BlockPos pos, Direction corner) {
        double x = corner == Direction.NORTH || corner == Direction.WEST ? .2 : .8;
        double z = corner == Direction.NORTH || corner == Direction.EAST ? .2 : .8;
        return Vec3.atLowerCornerOf(pos).add(x, 0, z);
    }

    private static BlockHitResult ray(CorniceAssemblyLaunchChecks.MemoryWorld world, Marker entity, Vec3 point) {
        return world.clip(new ClipContext(point.add(0, 2.5, 0), point.add(0, -1, 0),
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity));
    }

    private static boolean use(CorniceAssemblyLaunchChecks.MemoryWorld world, ItemStack stack, BlockHitResult hit) {
        return stack.getItem().useOn(new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack, hit)).consumesAction();
    }

    private static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }
}
