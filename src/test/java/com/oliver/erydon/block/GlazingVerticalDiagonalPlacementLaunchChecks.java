package com.oliver.erydon.block;

import com.mojang.authlib.GameProfile;
import com.oliver.erydon.item.GlazingVerticalDiagonalItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static com.oliver.erydon.block.GlazingVerticalSlopeBlock.FACING;
import static com.oliver.erydon.block.GlazingVerticalSlopeBlock.WATERLOGGED;

/** Real outline raycasts and paid BlockItem entrypoints, without a client or a saved world. */
public final class GlazingVerticalDiagonalPlacementLaunchChecks {
    private GlazingVerticalDiagonalPlacementLaunchChecks() { }

    public static void run() throws Exception {
        List<Block> blocks = new ArrayList<>();
        for (String finish : List.of("tinted", "silver", "crystal", "bronze")) {
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("erydon", "glazing_framed_" + finish + "_vertical_diagonal");
            if (!BuiltInRegistries.BLOCK.containsKey(id)) {
                Block block = Registry.register(BuiltInRegistries.BLOCK, id,
                        new GlazingVerticalSlopeBlock(Block.Properties.ofFullCopy(Blocks.GLASS)));
                Registry.register(BuiltInRegistries.ITEM, id, new GlazingVerticalDiagonalItem(block, new Item.Properties()));
            }
            Block block = BuiltInRegistries.BLOCK.get(id);
            require(block.asItem() instanceof GlazingVerticalDiagonalItem, "Missing diagonal glazing placement item: " + id);
            block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
            blocks.add(block);
        }
        var world = CorniceAssemblyLaunchChecks.world();
        TestPlayer player = DoubleColumnRepairLaunchProbe.allocate(TestPlayer.class);
        player.fixture = world;
        player.abilities = new Abilities();
        var abilitiesField = Player.class.getDeclaredField("abilities"); abilitiesField.setAccessible(true);
        abilitiesField.set(player, player.abilities);
        var registriesField = Level.class.getDeclaredField("registryAccess"); registriesField.setAccessible(true);
        registriesField.set(world, net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY));
        var posField = Entity.class.getDeclaredField("position"); posField.setAccessible(true);
        posField.set(player, new Vec3(4, 4, 4));
        int placements = 0, ends = 0, stacks = 0, sneakControls = 0, controls = 0;
        for (int finish = 0; finish < blocks.size(); finish++) for (int crossFinish : new int[]{0, 1}) {
            Block held = blocks.get(finish), support = blocks.get((finish + crossFinish) % blocks.size());
            for (BlockPos owner : List.of(new BlockPos(15, 6, 15), new BlockPos(-16, 6, -16))) {
                for (Direction facing : Direction.Plane.HORIZONTAL) for (Direction look : Direction.Plane.HORIZONTAL) {
                    for (boolean sourceWet : new boolean[]{false, true}) for (boolean targetWet : new boolean[]{false, true}) {
                        BlockState source = support.defaultBlockState().setValue(FACING, facing).setValue(WATERLOGGED, sourceWet);
                        for (Direction side : Direction.values()) for (boolean sneak : new boolean[]{false, true}) {
                            for (Vec3 local : edgePoints(side)) {
                                reset(world, player);
                                player.facing = look; player.sneaking = sneak; player.held = new ItemStack(held.asItem(), 3);
                                world.states.put(owner, source);
                                BlockHitResult hit = ray(source, world, owner, rotate(local, facing), rotate(side, facing));
                                BlockPos target = sneak ? owner.relative(hit.getDirection()) : extension(owner, facing, hit.getDirection());
                                if (targetWet) world.states.put(target, Blocks.WATER.defaultBlockState());
                                Direction expectedFacing = sneak ? oldFacing(hit, look) : facing;
                                UseOnContext use = new UseOnContext(world, player, InteractionHand.MAIN_HAND, player.held, hit);
                                // Exercise direct place as well as the ordinary useOnBlock entrypoint.
                                InteractionResult result = placements % 2 == 0
                                        ? ((BlockItem) held.asItem()).useOn(use)
                                        : ((BlockItem) held.asItem()).place(new BlockPlaceContext(use));
                                require(result.consumesAction(), "Edge placement failed: " + source + " " + hit.getDirection() + " sneak=" + sneak);
                                BlockState placed = world.getBlockState(target);
                                require(placed.is(held) && placed.getValue(FACING) == expectedFacing
                                                && placed.getValue(WATERLOGGED) == targetWet && world.getBlockState(owner) == source,
                                        "Edge click lost the target, finish, direction, water or source: " + source + " " + hit.getDirection());
                                require(world.writes.equals(Set.of(target)) && player.held.getCount() == 2,
                                        "Edge placement wrote another cell or consumed other than one pane");
                                if (sneak) sneakControls++;
                                else if (hit.getDirection().getAxis() == Direction.Axis.Y) stacks++;
                                else {
                                    // Both meshes must reach the exact same world-space corner.
                                    Vec3 corner = Vec3.atLowerCornerOf(owner).add(target.getX() > owner.getX() ? 1 : 0, .5,
                                            target.getZ() > owner.getZ() ? 1 : 0);
                                    require(contains(source.getShape(world, owner), corner.subtract(Vec3.atLowerCornerOf(owner)))
                                                    && contains(placed.getShape(world, target), corner.subtract(Vec3.atLowerCornerOf(target))),
                                            "Diagonal extension failed to meet the original pane's corner");
                                    ends++;
                                }
                                placements++;
                            }
                        }
                    }
                }
            }
        }

        for (Block held : blocks) for (Direction facing : Direction.Plane.HORIZONTAL) for (Direction side : Direction.values()) {
            BlockPos owner = new BlockPos(15, 6, -16);
            BlockState source = held.defaultBlockState().setValue(FACING, facing);
            reset(world, player); player.facing = Direction.SOUTH; player.held = new ItemStack(held.asItem(), 3);
            world.states.put(owner, source);
            BlockHitResult hit = ray(source, world, owner, rotate(edgePoints(side).get(0), facing), rotate(side, facing));
            BlockPos target = extension(owner, facing, hit.getDirection());
            // A blocked diagonal end must fail in place, with no cardinal fallback.
            world.states.put(target, Blocks.STONE.defaultBlockState());
            require(!place(held, world, player, hit).consumesAction() && world.writes.isEmpty() && player.held.getCount() == 3,
                    "Blocked extension overwrote a cell, fell back sideways, or consumed a pane"); controls++;
            world.states.remove(target);
            // An occupied cardinal neighbour is irrelevant to a clear diagonal end.
            if (hit.getDirection().getAxis().isHorizontal()) {
                BlockPos cardinal = owner.relative(hit.getDirection()); world.states.put(cardinal, Blocks.STONE.defaultBlockState());
                require(place(held, world, player, hit).consumesAction() && world.writes.equals(Set.of(target))
                                && world.getBlockState(cardinal).is(Blocks.STONE),
                        "Vanilla cardinal precheck prevented an unobstructed diagonal extension"); controls++;
            }
            for (int rejection = 0; rejection < 4; rejection++) {
                reset(world, player); player.held = new ItemStack(held.asItem(), 3); world.states.put(owner, source);
                if (rejection == 0) world.placementAllowed = false;
                if (rejection == 1) world.writeAllowed = false;
                if (rejection == 2) world.modificationAllowed = false;
                if (rejection == 3) player.mayPlace = false;
                require(!place(held, world, player, hit).consumesAction() && world.writes.isEmpty()
                                && player.held.getCount() == 3 && world.getBlockState(owner) == source,
                        "Rejected destination placement changed paid blocks: " + rejection); controls++;
            }
            reset(world, player); world.states.put(owner, source); player.held = new ItemStack(held.asItem(), 3);
            player.abilities.instabuild = true;
            require(place(held, world, player, hit).consumesAction() && player.held.getCount() == 3,
                    "Creative extension consumed a pane"); controls++;
        }

        for (int finish = 0; finish < blocks.size(); finish++) for (Direction facing : Direction.Plane.HORIZONTAL) {
            Block held = blocks.get(finish), support = blocks.get((finish + 1) % blocks.size());
            BlockPos owner = new BlockPos(15, 6, -16);
            BlockState source = support.defaultBlockState().setValue(FACING, facing);
            for (boolean allowed : new boolean[]{false, true}) {
                reset(world, player); world.states.put(owner, source); player.facing = Direction.NORTH;
                player.held = new ItemStack(held.asItem(), 3); player.abilities.mayBuild = false;
                var restriction = net.minecraft.advancements.critereon.BlockPredicate.Builder.block()
                        .of(allowed ? support : net.minecraft.world.level.block.Blocks.DIRT).build();
                player.held.set(net.minecraft.core.component.DataComponents.CAN_PLACE_ON,
                        new net.minecraft.world.item.AdventureModePredicate(List.of(restriction), true));
                BlockHitResult hit = ray(source, world, owner, rotate(edgePoints(Direction.EAST).get(0), facing), rotate(Direction.EAST, facing));
                BlockPos target = extension(owner, facing, hit.getDirection());
                require(place(held, world, player, hit).consumesAction() == allowed
                                && world.writes.equals(allowed ? Set.of(target) : Set.of())
                                && player.held.getCount() == (allowed ? 2 : 3),
                        "Adventure CanPlaceOn did not test the actual clicked cross-finish pane"); controls++;
            }
            for (boolean ceiling : new boolean[]{false, true}) {
                reset(world, player); player.held = new ItemStack(held.asItem(), 3); player.facing = facing;
                BlockPos edge = new BlockPos(15, ceiling ? 319 : -64, -16); world.states.put(edge, source);
                Direction side = ceiling ? Direction.UP : Direction.DOWN;
                BlockHitResult hit = ray(source, world, edge, rotate(edgePoints(side).get(0), facing), side);
                require(!place(held, world, player, hit).consumesAction() && world.writes.isEmpty() && player.held.getCount() == 3,
                        "Vertical extension escaped the build height"); controls++;
            }
            reset(world, player); player.held = new ItemStack(held.asItem(), 3); player.facing = facing;
            BlockPos edge = new BlockPos(1, 6, 1); world.states.put(edge, source);
            world.border.setCenter(0, 0); world.border.setSize(4);
            // Select the east-going end of either diagonal, just inside the x=2 border.
            Direction raySide = Direction.EAST;
            Vec3 local = facing.getAxis() == Direction.Axis.Z ? new Vec3(1, .5, .03125) : new Vec3(1, .5, .96875);
            BlockHitResult hit = ray(source, world, edge, local, raySide);
            require(!place(held, world, player, hit).consumesAction() && world.writes.isEmpty() && player.held.getCount() == 3,
                    "Diagonal extension crossed the world border"); controls++;
        }

        // Broad internal faces and fresh solid supports retain their existing yaw/quadrant controls.
        for (Block held : blocks) for (Direction look : Direction.Plane.HORIZONTAL) for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockPos owner = new BlockPos(-16, 6, 15);
            BlockState source = held.defaultBlockState().setValue(FACING, facing);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                reset(world, player); player.facing = look; player.held = new ItemStack(held.asItem(), 3);
                world.states.put(owner, source);
                BlockHitResult hit = ray(source, world, owner, new Vec3(.5, .5, .5), side);
                require(place(held, world, player, hit).consumesAction()
                                && world.writes.equals(Set.of(owner.relative(hit.getDirection())))
                                && world.getBlockState(owner.relative(hit.getDirection())).getValue(FACING) == look.getOpposite(),
                        "A broad pane face unexpectedly became an end continuation"); controls++;
            }
            for (Direction side : Direction.values()) for (double x : new double[]{.2, .8}) for (double z : new double[]{.2, .8}) {
                reset(world, player); player.facing = look; player.held = new ItemStack(held.asItem(), 3);
                world.states.put(owner, Blocks.STONE.defaultBlockState());
                Vec3 point = Vec3.atLowerCornerOf(owner).add(side == Direction.EAST ? 1 : side == Direction.WEST ? 0 : x,
                        side == Direction.UP ? 1 : side == Direction.DOWN ? 0 : .5,
                        side == Direction.SOUTH ? 1 : side == Direction.NORTH ? 0 : z);
                BlockHitResult hit = new BlockHitResult(point, side, owner, false);
                require(place(held, world, player, hit).consumesAction()
                                && world.writes.equals(Set.of(owner.relative(side)))
                                && world.getBlockState(owner.relative(side)).getValue(FACING) == oldFacing(hit, look),
                        "Fresh support placement lost the original controls"); controls++;
            }
        }
        System.out.println("ERYDON_GLAZING_VERTICAL_DIAGONAL_PLACEMENT_OK: paidPlacements=" + placements + " diagonalEnds=" + ends
                + " verticalStacks=" + stacks + " sneakVanilla=" + sneakControls + " controls=" + controls
                + " finishes=4 crossFinish=true facings=4 realOutlineRays=true negative+chunkBoundaries=true water=both");
    }

    private static InteractionResult place(Block held, CorniceAssemblyLaunchChecks.MemoryWorld world, TestPlayer player, BlockHitResult hit) {
        return ((BlockItem) held.asItem()).useOn(new UseOnContext(world, player, InteractionHand.MAIN_HAND, player.held, hit));
    }
    private static BlockHitResult ray(BlockState state, CorniceAssemblyLaunchChecks.MemoryWorld world, BlockPos owner, Vec3 local, Direction side) {
        Vec3 point = Vec3.atLowerCornerOf(owner).add(local), normal = Vec3.atLowerCornerOf(side.getNormal());
        BlockHitResult hit = state.getShape(world, owner).clip(point.add(normal.scale(2)), point.subtract(normal.scale(2)), owner);
        require(hit != null && hit.getDirection() == side && hit.getBlockPos().equals(owner), "Actual pane edge was not targetable: " + state + " " + side);
        return hit;
    }
    private static List<Vec3> edgePoints(Direction side) {
        return switch (side) {
            case NORTH -> List.of(new Vec3(.96875, .5, 0));
            case EAST -> List.of(new Vec3(1, .5, .03125));
            case SOUTH -> List.of(new Vec3(.03125, .5, 1));
            case WEST -> List.of(new Vec3(0, .5, .96875));
            case UP, DOWN -> List.of(new Vec3(.96875, side == Direction.UP ? 1 : 0, .03125),
                    new Vec3(.5, side == Direction.UP ? 1 : 0, .5),
                    new Vec3(.03125, side == Direction.UP ? 1 : 0, .96875));
        };
    }
    private static Vec3 rotate(Vec3 point, Direction facing) {
        for (int turns = (facing.get2DDataValue() - Direction.NORTH.get2DDataValue() + 4) % 4; turns > 0; turns--)
            point = new Vec3(1 - point.z, point.y, point.x);
        return point;
    }
    private static Direction rotate(Direction side, Direction facing) {
        if (side.getAxis() == Direction.Axis.Y) return side;
        for (int turns = (facing.get2DDataValue() - Direction.NORTH.get2DDataValue() + 4) % 4; turns > 0; turns--)
            side = side.getClockWise();
        return side;
    }
    private static BlockPos extension(BlockPos owner, Direction facing, Direction side) {
        if (side.getAxis() == Direction.Axis.Y) return owner.relative(side);
        int x = side.getStepX(), z = side.getStepZ();
        boolean falling = facing == Direction.NORTH || facing == Direction.SOUTH;
        return x == 0 ? owner.offset(falling ? -z : z, 0, z) : owner.offset(x, 0, falling ? -x : x);
    }
    private static Direction oldFacing(BlockHitResult hit, Direction look) {
        if (hit.getDirection().getAxis().isHorizontal()) return look.getOpposite();
        double x = hit.getLocation().x - Math.floor(hit.getLocation().x), z = hit.getLocation().z - Math.floor(hit.getLocation().z);
        return x < .5 ? (z < .5 ? Direction.NORTH : Direction.WEST) : (z < .5 ? Direction.EAST : Direction.SOUTH);
    }
    private static boolean contains(VoxelShape shape, Vec3 point) {
        return shape.toAabbs().stream().anyMatch(box -> box.inflate(.00001).contains(point));
    }
    private static void reset(CorniceAssemblyLaunchChecks.MemoryWorld world, TestPlayer player) {
        world.states.clear(); world.entities.clear(); world.writes.clear();
        world.placementAllowed = true; world.modificationAllowed = true; world.writeAllowed = true;
        world.border.setCenter(0, 0); world.border.setSize(60000000);
        player.sneaking = false; player.mayPlace = true; player.abilities.instabuild = false; player.abilities.mayBuild = true;
    }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    private static final class TestPlayer extends Player {
        Level fixture;
        ItemStack held;
        boolean sneaking, mayPlace;
        Direction facing;
        Abilities abilities;
        private TestPlayer() { super(null, BlockPos.ZERO, 0, new GameProfile(java.util.UUID.randomUUID(), "fixture")); }
        @Override public Level level() { return fixture; }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return held; }
        @Override public ItemStack getMainHandItem() { return held; }
        @Override public boolean isShiftKeyDown() { return sneaking; }
        @Override public boolean isDescending() { return false; }
        @Override public Direction getDirection() { return facing; }
        @Override public Abilities getAbilities() { return abilities; }
        @Override public boolean isCreative() { return abilities.instabuild; }
        @Override public boolean isSpectator() { return false; }
        @Override public boolean mayUseItemAt(BlockPos pos, Direction side, ItemStack stack) { return mayPlace && super.mayUseItemAt(pos, side, stack); }
    }
}
