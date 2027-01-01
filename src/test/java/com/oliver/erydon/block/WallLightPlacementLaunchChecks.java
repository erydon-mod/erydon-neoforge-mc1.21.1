package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.ClipContext;

/** Actual paid placement, saved states, collision and mixed-in rays at every eighth-depth support. */
public final class WallLightPlacementLaunchChecks {
    private WallLightPlacementLaunchChecks() { }

    public static void run() {
        WallLightBlock light = new WallLightBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion());
        ResourceLocation id = ResourceLocation.fromNamespaceAndPath("erydon_wall_light_probe", "light_wall");
        Registry.register(BuiltInRegistries.BLOCK, id, light);
        BlockItem item = Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(light, new Item.Properties()));
        Block[] layers = {new LayerVerticalBlock(Block.Properties.ofFullCopy(Blocks.STONE)),
                new LayerVerticalTranslucentBlock(Block.Properties.ofFullCopy(Blocks.GLASS)),
                new LayerMultifaceBlock(Block.Properties.ofFullCopy(Blocks.STONE))};
        for (int i = 0; i < layers.length; i++) Registry.register(BuiltInRegistries.BLOCK,
                ResourceLocation.fromNamespaceAndPath("erydon_wall_light_probe", "layer_" + i), layers[i]);
        light.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        for (Block layer : layers) layer.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        require(light.getStateDefinition().getPossibleStates().size() == 32, "Published compact wall-light state schema changed");
        Marker entity = new Marker(EntityType.MARKER, null);
        int placements = 0, rays = 0, collisions = 0;
        BlockPos supportPos = new BlockPos(15, 6, 15);
        for (Block layer : layers) for (Direction layerFacing : Direction.Plane.HORIZONTAL)
            for (int count = 1; count <= 8; count++) for (Direction outward : Direction.Plane.HORIZONTAL)
                for (LightBlock.Style style : LightBlock.Style.values()) for (LightBlock.Frame frame : LightBlock.Frame.values())
                    for (boolean lit : new boolean[]{false, true}) {
                        var world = CorniceAssemblyLaunchChecks.world();
                        BlockState support = singleFace(layer, layerFacing, count);
                        world.states.put(supportPos, support);
                        BlockPos owner = supportPos.relative(outward);
                        BlockState inherited = light.defaultBlockState().setValue(LightBlock.FACING, outward.getOpposite())
                                .setValue(LightBlock.STYLE, style).setValue(LightBlock.FRAME, frame).setValue(LightBlock.LIT, lit);
                        world.states.put(owner.below(), inherited);
                        AABB bounds = support.getCollisionShape(world, supportPos).bounds();
                        Vec3 local = faceCentre(bounds, outward);
                        Vec3 hitPos = Vec3.atLowerCornerOf(supportPos).add(local.x, .625, local.z);
                        ItemStack stack = new ItemStack(item, 2);
                        var use = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                                new BlockHitResult(hitPos, outward, supportPos, false));
                        require(item.useOn(use).consumesAction() && stack.getCount() == 1,
                                "Paid wall light failed an exposed vertical layer face: " + support + " " + outward);
                        BlockState placed = world.getBlockState(owner);
                        require(placed == inherited && world.getBlockState(supportPos) == support,
                                "Placement changed frame/style/lit/facing or overwrote its support");
                        require(world.writes.stream().allMatch(owner::equals), "Placement wrote outside the adjacent owner cell");
                        require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(placed)) == placed,
                                "Layer mounting changed saved block states");
                        require(placed.hasLargeCollisionShape(), "Dynamic layer mounting lost native overhang collision admission");
                        checkTranslatedShapes(world, owner, placed, supportPos, local, outward);
                        for (double transverse : new double[]{-.15, 0, .15}) {
                            Vec3 target = Vec3.atLowerCornerOf(supportPos).add(local.x, transverse == 0 ? .625 : .875, local.z)
                                    .add(-outward.getStepZ() * transverse, 0, outward.getStepX() * transverse);
                            Vec3 start = target.add(outward.getStepX() * .75, 0, outward.getStepZ() * .75);
                            Vec3 end = target.add(-outward.getStepX() * .05, 0, -outward.getStepZ() * .05);
                            var hit = world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                                    ClipContext.Fluid.NONE, entity));
                            require(hit.getBlockPos().equals(owner), "Actual world ray lost a translated or diagonal fixture: " + support + " " + outward);
                            rays++;
                            if (transverse != 0) {
                                Vec3 overhang = target.add(outward.getStepX() * .1875, 0, outward.getStepZ() * .1875);
                                require(collisionOwner(world, owner, overhang), "Actual collision skipped a diagonal shade overhang");
                                collisions++;
                            }
                        }
                        var physical = placed.getCollisionShape(world, owner, CollisionContext.empty());
                        var box = physical.toAabbs().get(physical.toAabbs().size() - 1);
                        Vec3 point = Vec3.atLowerCornerOf(owner).add(box.getCenter());
                        require(collisionOwner(world, owner, point), "Actual engine collision skipped a translated fixture owner");
                        collisions++;
                        BlockState resized = support.setValue(LayerVerticalBlock.LAYERS, 9 - count);
                        world.states.put(supportPos, resized);
                        require(light.updateShape(placed, outward.getOpposite(), resized, world, owner, supportPos) == placed,
                                "Layer resizing dropped a valid light or rewrote its saved state");
                        require(WallLightSupport.offset(world, owner, placed) == WallLightMount.forLayer(outward.getOpposite(), layerFacing, 9 - count),
                                "Resized support left a stale fixture translation");
                        world.states.put(supportPos, Blocks.AIR.defaultBlockState());
                        require(light.updateShape(placed, outward.getOpposite(), Blocks.AIR.defaultBlockState(),
                                world, owner, supportPos).isAir(), "Removed layer retained a floating fixture");
                        placements++;
                    }
        System.out.println("ERYDON_WALL_LIGHT_LAYERS_OK placements=" + placements + " rays=" + rays
                + " collisions=" + collisions + " depth=1..8 types=solid+translucent+multiface savedStates=32 unchanged=true");
        WallLightShapeSafetyLaunchChecks.run(light, layers);

        ResourceLocation modernId = ResourceLocation.fromNamespaceAndPath("erydon_wall_light_probe", "light_modern");
        LightBlock modern = Registry.register(BuiltInRegistries.BLOCK, modernId,
                new LightBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion()));
        BlockItem modernItem = Registry.register(BuiltInRegistries.ITEM, modernId, new BlockItem(modern, new Item.Properties()));
        modern.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        require(modern.getStateDefinition().getPossibleStates().size() == 512, "Published Modern light state schema changed");
        checkModernPlacement(modern, modernItem, layers, entity, supportPos);
        checkModernStack(modern, modernItem, layers[0], layers[2], supportPos);
        checkIneligibleMultiface(light, modern, layers[2], supportPos);
        checkMultifacePost(light, modern, layers[2], entity, supportPos);
        WallLightShapeSafetyLaunchChecks.run(modern, layers);
        AxiomBuilderRaycastLaunchChecks.run(light, modern, layers);
    }

    private static void checkModernPlacement(LightBlock modern, BlockItem item, Block[] layers,
                                             Marker entity, BlockPos supportPos) {
        int placements = 0;
        for (Block layer : layers) for (Direction layerFacing : Direction.Plane.HORIZONTAL)
            for (int count = 1; count <= 8; count++) for (Direction outward : Direction.Plane.HORIZONTAL) {
                var world = CorniceAssemblyLaunchChecks.world();
                BlockState support = singleFace(layer, layerFacing, count);
                world.states.put(supportPos, support);
                BlockPos owner = supportPos.relative(outward);
                Vec3 local = faceCentre(support.getCollisionShape(world, supportPos).bounds(), outward);
                Vec3 hitPos = Vec3.atLowerCornerOf(supportPos).add(local.x, .625, local.z);
                ItemStack stack = new ItemStack(item, 2);
                var use = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                        new BlockHitResult(hitPos, outward, supportPos, false));
                require(item.useOn(use).consumesAction() && stack.getCount() == 1,
                        "Paid Modern light failed an exposed vertical layer face: " + support + " " + outward);
                BlockState placed = world.getBlockState(owner);
                require(placed == modern.defaultBlockState().setValue(LightBlock.FACING, outward.getOpposite())
                                && world.getBlockState(supportPos) == support && world.writes.stream().allMatch(owner::equals),
                        "Modern placement changed its supported state or wrote outside its owner cell");
                require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(placed)) == placed,
                        "Layer mounting changed saved Modern light states");
                require(placed.hasLargeCollisionShape(), "Dynamic Modern mounting lost native overhang collision admission");
                checkTranslatedShapes(world, owner, placed, supportPos, local, outward);

                Vec3 start = hitPos.add(outward.getStepX() * .75, 0, outward.getStepZ() * .75);
                Vec3 end = hitPos.add(-outward.getStepX() * .05, 0, -outward.getStepZ() * .05);
                var hit = world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                        ClipContext.Fluid.NONE, entity));
                require(hit.getBlockPos().equals(owner), "Actual world ray lost a mounted Modern light: " + support + " " + outward);

                for (LightBlock.Part part : LightBlock.Part.values()) for (LightBlock.Bracket bracket : LightBlock.Bracket.values()) {
                    BlockState variant = placed.setValue(LightBlock.PART, part).setValue(LightBlock.BRACKET, bracket);
                    checkTranslatedShapes(world, owner, variant, supportPos, local, outward);
                }

                var boxes = placed.getCollisionShape(world, owner).toAabbs();
                Vec3 point = Vec3.atLowerCornerOf(owner).add(boxes.get(boxes.size() - 1).getCenter());
                require(collisionOwner(world, owner, point), "Actual engine collision skipped the Modern fixture owner");

                BlockState resized = singleFace(layer, layerFacing, 9 - count);
                world.states.put(supportPos, resized);
                require(modern.updateShape(placed, outward.getOpposite(), resized, world, owner, supportPos) == placed,
                        "Layer resizing dropped a valid Modern light or rewrote its saved state");
                Vec3 resizedFace = faceCentre(resized.getCollisionShape(world, supportPos).bounds(), outward);
                checkTranslatedShapes(world, owner, placed, supportPos, resizedFace, outward);
                world.states.put(supportPos, Blocks.AIR.defaultBlockState());
                require(modern.updateShape(placed, outward.getOpposite(), Blocks.AIR.defaultBlockState(),
                        world, owner, supportPos).isAir(), "Removed layer retained a floating Modern light");
                placements++;
            }
        System.out.println("ERYDON_MODERN_LIGHT_LAYERS_OK placements=" + placements
                + " depth=1..8 types=solid+translucent+multiface savedStates=512 unchanged=true");
    }

    private static void checkTranslatedShapes(BlockGetter world, BlockPos owner, BlockState state,
                                              BlockPos support, Vec3 face, Direction outward) {
        double x = support.getX() + face.x - owner.getX() - (1 - outward.getStepX()) / 2.0;
        double z = support.getZ() + face.z - owner.getZ() - (1 - outward.getStepZ()) / 2.0;
        VoxelShape unmounted = state.getShape(EmptyBlockGetter.INSTANCE, owner);
        VoxelShape expected = unmounted.move(x, 0, z);
        VoxelShape mounted = state.getShape(world, owner);
        require(sameShape(expected, mounted),
                "Fixture outline did not meet the real support plane: " + state);
        require(state.getInteractionShape(world, owner) == mounted && state.getCollisionShape(world, owner) == mounted,
                "Fixture targeting and collision did not reuse the mounted outline: " + state);
        require(state.cycle(LightBlock.FRAME).cycle(LightBlock.LIT).getShape(world, owner) == mounted,
                "An equivalent frame or light level rebuilt the mounted outline: " + state);
    }

    private static boolean sameShape(VoxelShape first, VoxelShape second) {
        return !Shapes.joinIsNotEmpty(first, second, BooleanOp.NOT_SAME);
    }

    private static void checkModernStack(LightBlock modern, BlockItem item, Block vertical, Block multiface, BlockPos supportPos) {
        var world = CorniceAssemblyLaunchChecks.world();
        BlockPos upperSupport = supportPos.above();
        BlockPos bottom = supportPos.south();
        BlockPos top = bottom.above();
        BlockState matchingSupport = singleFace(multiface, Direction.NORTH, 2);
        world.states.put(supportPos, singleFace(vertical, Direction.NORTH, 2));
        world.states.put(upperSupport, matchingSupport);
        for (BlockPos support : new BlockPos[]{supportPos, upperSupport}) {
            ItemStack stack = new ItemStack(item, 2);
            var use = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                    new BlockHitResult(Vec3.atLowerCornerOf(support).add(.5, .625, .25), Direction.SOUTH, support, false));
            require(item.useOn(use).consumesAction() && stack.getCount() == 1, "Modern light stack missed a paid placement");
        }
        checkModernParts(world, bottom, top, true);

        world.states.put(upperSupport, matchingSupport.setValue(LayerMultifaceBlock.LAYERS, 4));
        modern.neighborChanged(world.getBlockState(top), world, top, multiface, upperSupport, false);
        checkModernParts(world, bottom, top, false);

        world.states.put(upperSupport, matchingSupport);
        modern.neighborChanged(world.getBlockState(top), world, top, multiface, upperSupport, false);
        checkModernParts(world, bottom, top, true);
    }

    private static void checkModernParts(BlockGetter world, BlockPos bottom, BlockPos top, boolean joined) {
        BlockState lower = world.getBlockState(bottom);
        BlockState upper = world.getBlockState(top);
        require(lower.getValue(LightBlock.PART) == (joined ? LightBlock.Part.BOTTOM : LightBlock.Part.SINGLE)
                        && upper.getValue(LightBlock.PART) == (joined ? LightBlock.Part.TOP : LightBlock.Part.SINGLE),
                "Modern lights must join only when their support offsets agree");
        require(lower.getValue(LightBlock.BRACKET) == (joined ? LightBlock.Bracket.HALF_TOP : LightBlock.Bracket.FULL)
                        && upper.getValue(LightBlock.BRACKET) == (joined ? LightBlock.Bracket.HALF_BOTTOM : LightBlock.Bracket.FULL),
                "Modern mounting brackets did not follow the updated stack");
    }

    private static void checkIneligibleMultiface(LightBlock wall, LightBlock modern, Block layer, BlockPos supportPos) {
        LightBlock[] lights = {wall, modern};
        for (int count = 1; count <= 8; count++) {
            BlockState empty = layer.defaultBlockState().setValue(LayerMultifaceBlock.LAYERS, count);
            BlockState north = singleFace(layer, Direction.NORTH, count);
            BlockState[] supports = {empty, empty.setValue(LayerMultifaceBlock.UP, true), empty.setValue(LayerMultifaceBlock.DOWN, true),
                    north.setValue(LayerMultifaceBlock.SOUTH, true), north.setValue(LayerMultifaceBlock.EAST, true),
                    north.setValue(LayerMultifaceBlock.UP, true), north.setValue(LayerMultifaceBlock.DOWN, true)};
            for (BlockState support : supports) for (Direction outward : Direction.Plane.HORIZONTAL) {
                var world = CorniceAssemblyLaunchChecks.world();
                world.states.put(supportPos, support);
                BlockPos owner = supportPos.relative(outward);
                boolean ordinarySupport = support.isFaceSturdy(world, supportPos, outward);
                for (LightBlock light : lights) {
                    BlockState state = light.defaultBlockState().setValue(LightBlock.FACING, outward.getOpposite());
                    require(state.canSurvive(world, owner) == ordinarySupport, "An ineligible multiface layer gained mounting support");
                    require(WallLightSupport.offset(world, owner, state) == WallLightMount.NONE,
                            "An ineligible multiface layer gained a displaced mounting plane: " + support);
                }
            }
        }
    }

    private static void checkMultifacePost(LightBlock wall, LightBlock modern, Block layer,
                                           Marker entity, BlockPos supportPos) {
        var world = CorniceAssemblyLaunchChecks.world();
        world.states.put(supportPos, singleFace(layer, Direction.NORTH, 1));
        BlockPos owner = supportPos.south();
        Vec3 start = Vec3.atLowerCornerOf(supportPos).add(.5, .625, 1.75);
        Vec3 end = Vec3.atLowerCornerOf(supportPos).add(.5, .625, .05);
        var ray = new ClipContext(start, end, ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, entity);
        var target = world.clip(ray);
        require(target.getBlockPos().equals(supportPos) && target.getLocation().z > supportPos.getZ() + .5,
                "The multiface edit post is no longer targetable where the fixture is absent");
        for (LightBlock light : new LightBlock[]{wall, modern}) {
            world.states.put(owner, light.defaultBlockState().setValue(LightBlock.FACING, Direction.NORTH));
            require(world.clip(ray).getBlockPos().equals(owner), "The virtual multiface post hid a mounted fixture");
            world.states.put(owner, Blocks.AIR.defaultBlockState());
        }
        // From the opposite side the real veneer comes before the fixture and must remain selectable.
        var rear = new ClipContext(Vec3.atLowerCornerOf(supportPos).add(.5, .625, -.25), start,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity);
        world.states.put(owner, modern.defaultBlockState().setValue(LightBlock.FACING, Direction.NORTH));
        require(world.clip(rear).getBlockPos().equals(supportPos), "Mounted light bypassed the real layer face");
    }

    static BlockState singleFace(Block layer, Direction layerFacing, int count) {
        BlockState state = layer.defaultBlockState().setValue(LayerVerticalBlock.LAYERS, count);
        if (!(layer instanceof LayerMultifaceBlock)) return state.setValue(LayerVerticalBlock.FACING, layerFacing);
        return state.setValue(switch (layerFacing) {
            case NORTH -> LayerMultifaceBlock.NORTH;
            case SOUTH -> LayerMultifaceBlock.SOUTH;
            case EAST -> LayerMultifaceBlock.EAST;
            case WEST -> LayerMultifaceBlock.WEST;
            default -> throw new IllegalArgumentException("A single vertical face must be horizontal");
        }, true);
    }

    private static Vec3 faceCentre(AABB bounds, Direction side) {
        return new Vec3(side == Direction.WEST ? bounds.minX : side == Direction.EAST ? bounds.maxX : (bounds.minX + bounds.maxX) / 2,
                0, side == Direction.NORTH ? bounds.minZ : side == Direction.SOUTH ? bounds.maxZ : (bounds.minZ + bounds.maxZ) / 2);
    }

    private static boolean collisionOwner(CorniceAssemblyLaunchChecks.MemoryWorld world, BlockPos owner, Vec3 point) {
        AABB query = new AABB(point.x - .001, point.y - .001, point.z - .001,
                point.x + .001, point.y + .001, point.z + .001);
        var collision = new BlockCollisions<BlockPos>(world, null, query, false, (pos, shape) -> pos.immutable());
        boolean found = false;
        while (collision.hasNext()) found |= collision.next().equals(owner);
        return found;
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
