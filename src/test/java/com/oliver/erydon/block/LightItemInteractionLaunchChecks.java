package com.oliver.erydon.block;

import com.oliver.erydon.ModBlocks;
import com.oliver.erydon.item.ErydonBlockItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.Level;

import java.util.List;
import java.util.Map;
import java.util.Set;

/** Exercises the real block interactions with registered items and the pendant halo. */
final class LightItemInteractionLaunchChecks {
    private static final String NAMESPACE = "erydon_light_use_probe";
    private static final List<LightPendantBlock.Part> PENDANT_PARTS = List.of(
            LightPendantBlock.Part.BOTTOM, LightPendantBlock.Part.ROD, LightPendantBlock.Part.TOP);

    private LightItemInteractionLaunchChecks() { }

    static void run() throws Exception {
        var world = CorniceAssemblyLaunchChecks.world();
        ProbePlayer player = DoubleColumnRepairLaunchProbe.allocate(ProbePlayer.class);
        player.world = world;
        wall(world, player);
        world.states.clear();
        world.writes.clear();
        Block savedHalo = ModBlocks.LIGHT_PENDANT_HALO;
        if (savedHalo == null) {
            ModBlocks.LIGHT_PENDANT_HALO = registerBlock("light_pendant_halo",
                    new LightPendantHaloBlock(Block.Properties.ofFullCopy(Blocks.LIGHT).noOcclusion().noCollission()
                            .noLootTable().lightLevel(LightPendantHaloBlock::luminance)));
        }
        try {
            pendant(world, player);
        } finally {
            ModBlocks.LIGHT_PENDANT_HALO = savedHalo;
        }
        System.out.println("ERYDON_LIGHT_ITEM_INTERACTION_OK wall=local+offset pendant=cluster+sixFaces"
                + " preservation=state+stack controls=power+sneak+debug+offhandPrecedence clearance=bottom halos=litOnly");
    }

    private static void wall(CorniceAssemblyLaunchChecks.MemoryWorld world, ProbePlayer player) {
        var wall = registerFixture("first_light_wall", new WallLightBlock(settings()));
        var otherWall = registerFixture("second_light_wall", new WallLightBlock(settings()));
        var layer = registerBlock("layer_vertical", new LayerVerticalBlock(settings()));
        var owner = new BlockPos(15, 6, 15);
        var next = owner.above();
        var initial = wall.defaultBlockState().setValue(LightBlock.FRAME, LightBlock.Frame.SILVER)
                .setValue(LightBlock.FACING, Direction.EAST).setValue(LightBlock.LIT, false);
        world.states.put(owner, initial);
        world.states.put(next, initial);
        world.states.put(owner.east(), layer.defaultBlockState().setValue(LayerVerticalBlock.FACING, Direction.EAST)
                .setValue(LayerVerticalBlock.LAYERS, 3));
        world.states.put(next.east(), Blocks.STONE.defaultBlockState());
        var mount = WallLightSupport.offset(world, owner, initial);
        require(mount != WallLightMount.NONE && initial.canSurvive(world, owner),
                "The wall fixture must be valid and visibly offset into the layer cell");

        var matching = new ItemStack(wall.asItem(), 4);
        var rayStart = Vec3.atLowerCornerOf(owner).add(.5, .625, .5);
        var rayEnd = rayStart.add(1.5, 0, 0);
        var mountedHit = initial.getShape(world, owner).clip(rayStart, rayEnd, owner);
        require(mountedHit != null && mountedHit.getLocation().x > owner.getX() + 1,
                "The interaction hit did not land on the shifted fixture in the neighbouring cell");
        require(use(world, player, mountedHit, InteractionHand.MAIN_HAND, matching, false).consumesAction(),
                "Matching Wall Light item did not change shade style");
        var doubleShade = initial.setValue(LightBlock.STYLE, LightBlock.Style.DOUBLE);
        require(world.getBlockState(owner) == doubleShade && world.getBlockState(next) == initial
                        && WallLightSupport.offset(world, owner, doubleShade) == mount
                        && world.writes.equals(Set.of(owner)) && matching.getCount() == 4,
                "Wall style change altered power, neighbour, mounting, facing, frame or held stack");
        world.writes.clear();
        require(use(world, player, owner, Direction.WEST, InteractionHand.MAIN_HAND, matching, true) == InteractionResult.PASS
                        && use(world, player, owner, Direction.WEST, InteractionHand.MAIN_HAND, Items.DEBUG_STICK.getDefaultInstance(), false)
                        == InteractionResult.PASS && world.writes.isEmpty(),
                "Wall interaction swallowed ordinary sneak placement or the Debug Stick");
        require(useOffHandAfterEmptyMain(world, player, owner, Direction.WEST, matching).consumesAction()
                        && world.getBlockState(owner) == initial && world.writes.equals(Set.of(owner))
                        && world.getBlockState(next) == initial && matching.getCount() == 4,
                "Matching Wall Light did not wrap from Double back to Single on the clicked block");

        require(use(world, player, owner, Direction.WEST, InteractionHand.MAIN_HAND, ItemStack.EMPTY, false).consumesAction()
                        && world.getBlockState(owner) == initial.setValue(LightBlock.LIT, true)
                        && world.getBlockState(next) == initial.setValue(LightBlock.LIT, true),
                "Ordinary wall interaction stopped powering its existing fixture run");
        var mismatched = new ItemStack(otherWall.asItem(), 3);
        require(use(world, player, owner, Direction.WEST, InteractionHand.MAIN_HAND, mismatched, false).consumesAction()
                        && world.getBlockState(owner) == initial && world.getBlockState(next) == initial
                        && mismatched.getCount() == 3,
                "A different Wall Light material changed style instead of using the old power control");
    }

    private static void pendant(CorniceAssemblyLaunchChecks.MemoryWorld world, ProbePlayer player) {
        var pendant = registerFixture("first_light_pendant", new LightPendantBlock(settings()));
        var bottom = new BlockPos(22, 6, 22);
        var middle = bottom.above();
        var top = bottom.above(2);
        var initial = pendant.defaultBlockState().setValue(LightPendantBlock.FRAME, LightBlock.Frame.SILVER);
        for (int i = 0; i < PENDANT_PARTS.size(); i++) {
            world.states.put(bottom.above(i), initial.setValue(LightPendantBlock.PART, PENDANT_PARTS.get(i)));
        }
        world.states.put(top.above(), Blocks.STONE.defaultBlockState());
        var matching = new ItemStack(pendant.asItem(), 4);
        var large = initial.setValue(LightPendantBlock.BODY, LightPendantBlock.Body.LARGE);
        for (Direction face : Direction.values()) {
            require(use(world, player, middle, face, InteractionHand.MAIN_HAND, matching, false).consumesAction(),
                    "Matching Pendant item did not enlarge on " + face);
            assertPendant(world, bottom, large, true);
            require(use(world, player, top, face, InteractionHand.OFF_HAND, matching, false).consumesAction(),
                    "Matching Pendant item did not shrink on " + face);
            assertPendant(world, bottom, initial, false);
            require(matching.getCount() == 4, "Pendant size changes consumed the matching item");
        }

        var obstruction = bottom.offset(1, 0, 1);
        world.states.put(obstruction, Blocks.STONE.defaultBlockState());
        var beforeBlocked = Map.copyOf(world.states);
        world.writes.clear();
        require(use(world, player, top, Direction.EAST, InteractionHand.MAIN_HAND, matching, true) == InteractionResult.PASS
                        && use(world, player, top, Direction.EAST, InteractionHand.MAIN_HAND, Items.DEBUG_STICK.getDefaultInstance(), false)
                        == InteractionResult.PASS && world.writes.isEmpty(),
                "Pendant interaction swallowed ordinary sneak placement or the Debug Stick");
        require(use(world, player, top, Direction.EAST, InteractionHand.MAIN_HAND, matching, false).consumesAction()
                        && world.writes.isEmpty() && world.states.equals(beforeBlocked) && matching.getCount() == 4,
                "Obstruction at the bottom of the lamp changed the body, power, world or item");
        world.states.remove(obstruction);

        require(use(world, player, middle, Direction.EAST, InteractionHand.MAIN_HAND, ItemStack.EMPTY, false).consumesAction(),
                "Empty-hand side click did not power down the pendant");
        var unlit = initial.setValue(LightPendantBlock.LIT, false);
        assertPendant(world, bottom, unlit, false);
        require(useOffHandAfterEmptyMain(world, player, top, Direction.EAST, matching).consumesAction(),
                "Matching offhand item could not enlarge the switched-off pendant");
        var unlitLarge = large.setValue(LightPendantBlock.LIT, false);
        assertPendant(world, bottom, unlitLarge, false);

        world.writes.clear();
        for (Direction vertical : List.of(Direction.UP, Direction.DOWN)) {
            require(use(world, player, bottom, vertical, InteractionHand.MAIN_HAND, ItemStack.EMPTY, false) == InteractionResult.PASS
                            && world.writes.isEmpty(),
                    "Empty-hand vertical click intercepted placement or changed pendant state");
        }
        require(use(world, player, top, Direction.NORTH, InteractionHand.MAIN_HAND, ItemStack.EMPTY, false).consumesAction(),
                "Ordinary side click did not turn the enlarged pendant back on");
        assertPendant(world, bottom, large, true);
        require(matching.getCount() == 4, "Pendant control changed the held item count");
    }

    private static void assertPendant(CorniceAssemblyLaunchChecks.MemoryWorld world, BlockPos bottom,
                                      BlockState expected, boolean hasHalo) {
        for (int i = 0; i < PENDANT_PARTS.size(); i++) {
            BlockPos center = bottom.above(i);
            require(world.getBlockState(center) == expected.setValue(LightPendantBlock.PART, PENDANT_PARTS.get(i)),
                    "Pendant size changed the frame, power or part at " + center);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
                if (dx == 0 && dz == 0) continue;
                var state = world.getBlockState(center.offset(dx, 0, dz));
                require((i == 0 && hasHalo) ? state.is(ModBlocks.LIGHT_PENDANT_HALO) && state.getValue(LightPendantHaloBlock.LIT)
                                : state.isAir(), "Incorrect halo around " + center);
            }
        }
    }

    private static InteractionResult use(CorniceAssemblyLaunchChecks.MemoryWorld world, ProbePlayer player,
                                    BlockPos pos, Direction face, InteractionHand hand, ItemStack held, boolean sneaking) {
        return use(world, player, hit(pos, face), hand, held, sneaking);
    }

    private static InteractionResult use(CorniceAssemblyLaunchChecks.MemoryWorld world, ProbePlayer player,
                                    BlockHitResult hit, InteractionHand hand, ItemStack held, boolean sneaking) {
        player.sneaking = sneaking;
        player.mainHand = hand == InteractionHand.MAIN_HAND ? held : ItemStack.EMPTY;
        player.offHand = hand == InteractionHand.OFF_HAND ? held : ItemStack.EMPTY;
        return world.getBlockState(hit.getBlockPos()).useItemOn(player.getItemInHand(hand), world, player, hand, hit).result();
    }

    private static InteractionResult useOffHandAfterEmptyMain(CorniceAssemblyLaunchChecks.MemoryWorld world,
                                                        ProbePlayer player, BlockPos pos, Direction face, ItemStack matching) {
        player.sneaking = false;
        player.mainHand = ItemStack.EMPTY;
        player.offHand = matching;
        BlockHitResult hit = hit(pos, face);
        var before = Map.copyOf(world.states);
        int count = matching.getCount();
        world.writes.clear();
        require(world.getBlockState(pos).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit).result() == InteractionResult.PASS
                        && world.writes.isEmpty() && world.states.equals(before) && matching.getCount() == count,
                "The empty main hand changed the fixture or blocked the matching offhand item");
        return world.getBlockState(pos).useItemOn(player.getItemInHand(InteractionHand.OFF_HAND), world, player, InteractionHand.OFF_HAND, hit).result();
    }

    private static BlockHitResult hit(BlockPos pos, Direction face) {
        var point = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getNormal()).scale(.5));
        return new BlockHitResult(point, face, pos, false);
    }

    private static <T extends Block> T registerFixture(String name, T block) {
        registerBlock(name, block);
        Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath(NAMESPACE, name), new ErydonBlockItem(block, new Item.Properties()));
        return block;
    }

    private static <T extends Block> T registerBlock(String name, T block) {
        Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath(NAMESPACE, name), block);
        block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        return block;
    }

    private static Block.Properties settings() { return Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion(); }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class ProbePlayer extends net.minecraft.server.level.ServerPlayer {
        Level world;
        ItemStack mainHand;
        ItemStack offHand;
        boolean sneaking;

        private ProbePlayer() { super(null, null, null, null); }
        @Override public net.minecraft.server.level.ServerLevel serverLevel() {
            return (net.minecraft.server.level.ServerLevel) world;
        }
        @Override public boolean mayBuild() { return true; }
        @Override public Level level() { return world; }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return hand == InteractionHand.MAIN_HAND ? mainHand : offHand; }
        @Override public boolean isCreative() { return false; }
        @Override public boolean isSpectator() { return false; }
        @Override public boolean isShiftKeyDown() { return sneaking; }
        @Override public boolean isSecondaryUseActive() { return sneaking; }
        @Override public void displayClientMessage(Component message, boolean actionBar) { }
    }
}
