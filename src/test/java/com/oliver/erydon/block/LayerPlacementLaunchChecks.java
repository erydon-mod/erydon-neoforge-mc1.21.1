package com.oliver.erydon.block;

import com.mojang.authlib.GameProfile;
import com.oliver.erydon.item.ErydonBlockItem;
import com.oliver.erydon.item.ErydonLayerItem;
import com.oliver.erydon.item.PickedBlockProperties;
import com.oliver.erydon.client.ErydonBlockPick;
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
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.util.List;

/** Exercises the same block-first and sneak item-only paths as a paid placement. */
public final class LayerPlacementLaunchChecks {
    private LayerPlacementLaunchChecks() { }

    private static void verifyMultifaceTargetShapes(Block block) {
        var targetPost = Block.box(6, 0, 6, 10, 16, 10);
        var view = EmptyBlockGetter.INSTANCE;
        var pos = BlockPos.ZERO;
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            var expected = Shapes.or(state.getCollisionShape(view, pos), targetPost);
            var outline = state.getShape(view, pos);
            require(!Shapes.joinIsNotEmpty(expected, outline, BooleanOp.NOT_SAME),
                    "A multiface targeting outline changed: " + state);
            require(outline == state.getInteractionShape(view, pos)
                            && outline == state.cycle(BlockStateProperties.WATERLOGGED).getShape(view, pos),
                    "A multiface targeting shape was rebuilt per query");
        }
        System.out.println("ERYDON_MULTIFACE_TARGET_SHAPES_OK states=" + block.getStateDefinition().getPossibleStates().size());
    }

    public static void run() throws Exception {
        List<Block> blocks = List.of(new HorizontalSliceBlock(Block.Properties.ofFullCopy(Blocks.STONE)),
                new VerticalSliceBlock(Block.Properties.ofFullCopy(Blocks.STONE)),
                new PostBlock(Block.Properties.ofFullCopy(Blocks.STONE)),
                new LayerBlock(Block.Properties.ofFullCopy(Blocks.STONE)),
                new LayerVerticalBlock(Block.Properties.ofFullCopy(Blocks.STONE)),
                new LayerVerticalTranslucentBlock(Block.Properties.ofFullCopy(Blocks.GLASS)),
                new LayerMultifaceBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
        int index = 0;
        for (Block block : blocks) {
            // The copied-state placement hook checks the ERYDON namespace.
            ResourceLocation id = ResourceLocation.fromNamespaceAndPath("erydon", "layer_placement_probe_piece_" + index++);
            Registry.register(BuiltInRegistries.BLOCK, id, block);
            Registry.register(BuiltInRegistries.ITEM, id, block instanceof LayerBlock
                    ? new ErydonLayerItem(block, new Item.Properties())
                    : new ErydonBlockItem(block, new Item.Properties()));
            block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
            if (block instanceof LayerMultifaceBlock && Boolean.parseBoolean(System.getProperty("erydon.perf.share_light_layer_shapes", "true"))) {
                verifyMultifaceTargetShapes(block);
            }
        }
        var world = CorniceAssemblyLaunchChecks.world();
        TestPlayer player = player(world);
        BlockPos owner = new BlockPos(15, 6, 15);
        int placements = 0, adjacent = 0, stacked = 0, facesAdded = 0, controls = 0;
        for (Block block : blocks) for (BlockState source : block.getStateDefinition().getPossibleStates()) {
            for (Direction side : Direction.values()) for (boolean sneak : new boolean[]{false, true}) {
                reset(world);
                player.sneaking = sneak;
                player.held = new ItemStack(block.asItem(), 3);
                world.states.put(owner, source);
                BlockPos neighbour = owner.relative(side);
                boolean water = source.getValue(BlockStateProperties.WATERLOGGED);
                if (water) world.states.put(neighbour, Blocks.WATER.defaultBlockState());
                BlockHitResult hit = block instanceof HorizontalSliceBlock || block instanceof VerticalSliceBlock
                        || block instanceof PostBlock ? hitPieceSurface(source, owner, side) : hit(owner, side);
                boolean increment = source.getValue(BlockStateProperties.LAYERS) < 8
                        && (sneak ? block instanceof LayerMultifaceBlock : stacksOnOrdinaryClick(source, side));
                boolean addFace = block instanceof LayerMultifaceBlock && !sneak && !hasFace(source, side);
                InteractionResult result = interact(world, player, InteractionHand.MAIN_HAND, hit);
                require(result.consumesAction(), "Layer placement failed: " + source + " " + side + " sneak=" + sneak);
                require(player.held.getCount() == 2, "Placement consumed other than one paid piece");
                if (increment) {
                    require(world.getBlockState(owner) == source.setValue(BlockStateProperties.LAYERS, source.getValue(BlockStateProperties.LAYERS) + 1),
                            "Stacking lost orientation, faces or waterlogging: " + source + " " + side);
                    require(world.writes.equals(java.util.Set.of(owner)), "In-place stack wrote another cell");
                    stacked++;
                } else if (addFace) {
                    BlockState placed = world.getBlockState(owner);
                    require(placed == source.setValue(faceProperty(side), true)
                                    && world.writes.equals(java.util.Set.of(owner)),
                            "Multiface face addition changed thickness, water or another face: " + source + " " + side);
                    facesAdded++;
                } else {
                    require(world.getBlockState(owner) == source, "Adjacent placement changed the original piece");
                    BlockState placed = world.getBlockState(neighbour);
                    require(placed.is(block) && placed.getValue(BlockStateProperties.LAYERS) == 1
                                    && placed.getValue(BlockStateProperties.WATERLOGGED) == water,
                            "Adjacent placement failed to create a new single piece with its target water state");
                    require(world.writes.equals(java.util.Set.of(neighbour)), "Adjacent placement wrote another cell");
                    adjacent++;
                }
                placements++;
            }
            // A different held block must not thicken any of these families.
            for (boolean sneak : new boolean[]{false, true}) {
                player.sneaking = sneak;
                player.held = new ItemStack(Blocks.DIRT);
                reset(world);
                world.states.put(owner, source);
                require(!source.canBeReplaced(new BlockPlaceContext(world, player, InteractionHand.MAIN_HAND,
                        player.held, hit(owner, Direction.UP))), "An unrelated item could replace a layered piece");
                controls++;
            }
        }
        for (Block block : blocks) {
            reset(world);
            player.sneaking = true;
            player.held = new ItemStack(block.asItem(), 3);
            BlockState original = block.defaultBlockState().setValue(BlockStateProperties.LAYERS, 8);
            world.states.put(owner, original);
            world.states.put(owner.east(), Blocks.STONE.defaultBlockState());
            var use = new UseOnContext(world, player, InteractionHand.MAIN_HAND, player.held, hit(owner, Direction.EAST));
            require(!((BlockItem) block.asItem()).useOn(use).consumesAction() && world.writes.isEmpty()
                            && world.getBlockState(owner) == original && player.held.getCount() == 3,
                    "A full piece overwrote its occupied neighbour or consumed the item");
            controls++;
        }
        for (Block block : blocks) {
            reset(world);
            player.sneaking = block instanceof LayerMultifaceBlock;
            player.held = new ItemStack(block.asItem(), 3);
            var copied = new java.util.HashMap<String, String>();
            copied.put("layers", "1");
            copied.put("waterlogged", "false");
            copied.put("facing", "south");
            copied.put("axis", "x");
            copied.put("top", "false");
            copied.put("north", "false");
            copied.put("east", "true");
            player.held.set(net.minecraft.core.component.DataComponents.BLOCK_STATE, new net.minecraft.world.item.component.BlockItemStateProperties(copied));
            BlockState original = block.defaultBlockState().setValue(BlockStateProperties.LAYERS, 3)
                    .setValue(BlockStateProperties.WATERLOGGED, true);
            if (block instanceof LayerMultifaceBlock) original = original.setValue(LayerMultifaceBlock.NORTH, true);
            if (block instanceof LayerBlock) original = original.setValue(LayerBlock.TOP, true);
            if (block instanceof HorizontalSliceBlock) original = original.setValue(HorizontalSliceBlock.TOP, true);
            world.states.put(owner, original);
            BlockHitResult hit = hit(owner, Direction.UP);
            InteractionResult result = interact(world, player, InteractionHand.MAIN_HAND, hit);
            require(result.consumesAction() && world.getBlockState(owner) == original.setValue(BlockStateProperties.LAYERS, 4)
                            && player.held.getCount() == 2,
                    "A copied item state reset the count or waterlogging while stacking");
            controls++;
            for (boolean sneak : new boolean[]{false, true}) {
                reset(world);
                player.sneaking = sneak;
                player.abilities.instabuild = true;
                player.held = new ItemStack(block.asItem(), 3);
                world.states.put(owner, original);
                result = interact(world, player, InteractionHand.MAIN_HAND, hit);
                require(result.consumesAction() && player.held.getCount() == 3,
                        "Creative placement consumed a piece");
                if (sneak && !(block instanceof LayerMultifaceBlock)) {
                    require(world.getBlockState(owner) == original && world.getBlockState(owner.above()).is(block),
                            "Creative sneak placement changed thickness");
                }
                controls++;
            }
            player.abilities.instabuild = false;
            controls += verifySneakTargets(world, player, owner, original);
        }
        for (Block block : blocks) {
            reset(world);
            BlockState picked = block.defaultBlockState().setValue(BlockStateProperties.LAYERS, 5).setValue(BlockStateProperties.WATERLOGGED, true);
            if (block instanceof LayerMultifaceBlock) {
                picked = picked.setValue(LayerMultifaceBlock.NORTH, true).setValue(LayerMultifaceBlock.EAST, true);
            } else if (block instanceof LayerBlock) {
                picked = picked.setValue(LayerBlock.TOP, true);
            } else if (block instanceof PostBlock) {
                picked = picked.setValue(PostBlock.AXIS, PostBlock.AxisMode.HORIZONTAL_X);
            } else {
                picked = picked.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
                if (block instanceof HorizontalSliceBlock) picked = picked.setValue(HorizontalSliceBlock.TOP, true);
            }
            ItemStack plain = PickedBlockProperties.stackFor(world, owner, picked, false);
            require(plain.is(block.asItem()) && !plain.has(net.minecraft.core.component.DataComponents.BLOCK_STATE), "Plain pick retained layer settings");
            player.held = PickedBlockProperties.stackFor(world, owner, picked, true);
            player.sneaking = false;
            player.abilities.instabuild = true;
            world.states.put(owner, Blocks.STONE.defaultBlockState());
            var use = new UseOnContext(world, player, InteractionHand.MAIN_HAND, player.held, hit(owner, Direction.UP));
            require(((BlockItem) block.asItem()).useOn(use).consumesAction() && world.getBlockState(owner.above()) == picked,
                    "Property pick lost layer settings on fresh placement: " + picked);
            BlockState target = block.defaultBlockState().setValue(BlockStateProperties.LAYERS, 3);
            if (block instanceof LayerMultifaceBlock) target = target.setValue(LayerMultifaceBlock.DOWN, true);
            world.states.put(owner.above(), target);
            var existingHit = hit(owner.above(), Direction.UP);
            player.sneaking = block instanceof LayerMultifaceBlock;
            InteractionResult added = interact(world, player, InteractionHand.MAIN_HAND, existingHit);
            require(added.consumesAction() && world.getBlockState(owner.above()) == target.setValue(BlockStateProperties.LAYERS, 4),
                    "Property pick replaced the destination settings while thickening an existing piece: " + target);
            if (block instanceof LayerMultifaceBlock) {
                player.sneaking = false;
                // Click the neighbouring support, at a corner. The new veneer covers its touching face.
                for (Direction face : Direction.values()) {
                    reset(world);
                    var existing = block.defaultBlockState().setValue(BlockStateProperties.LAYERS, 6)
                            .setValue(faceProperty(face), true).setValue(BlockStateProperties.WATERLOGGED, true);
                    var layerPos = owner.relative(face);
                    world.states.put(owner, Blocks.STONE.defaultBlockState());
                    world.states.put(layerPos, existing);
                    var supportHit = new BlockHitResult(corner(owner, face), face, owner, false);
                    require(interact(world, player, InteractionHand.MAIN_HAND, supportHit).consumesAction()
                                    && world.getBlockState(layerPos) == existing.setValue(faceProperty(face.getOpposite()), true)
                                    && world.writes.equals(java.util.Set.of(layerPos)),
                            "A copied multiface piece changed the wrong face at a support edge: " + face);
                    controls++;
                }
            }
            player.abilities.instabuild = false;
            controls += 3;
        }
        int copiedFaces = 0;
        for (Block block : blocks) {
            for (BlockState source : block.getStateDefinition().getPossibleStates()) {
                if (source.getValue(BlockStateProperties.LAYERS) != 2 || source.getValue(BlockStateProperties.WATERLOGGED)) continue;
                if (block instanceof LayerMultifaceBlock && source.getCollisionShape(world, owner).isEmpty()) continue;
                for (Direction clickedFace : Direction.values()) {
                    reset(world);
                    BlockPos original = owner.offset(4, 0, 0);
                    world.states.put(original, source);
                    world.states.put(owner, Blocks.STONE.defaultBlockState());
                    player.sneaking = false;
                    player.abilities.instabuild = true;
                    player.held = ErydonBlockPick.pick(world, original, world.getBlockState(original), true);
                    require(interact(world, player, InteractionHand.MAIN_HAND, hit(owner, clickedFace)).consumesAction()
                                    && world.getBlockState(owner.relative(clickedFace)) == source,
                            "Configured layer changed facing after placement on " + clickedFace + ": " + source);
                    copiedFaces++;
                }
            }
        }
        player.abilities.instabuild = false;
        // Ordinary clicks retain the horizontal layer item's ceiling shortcut.
        LayerBlock layer = (LayerBlock) blocks.get(3);
        reset(world);
        player.sneaking = false;
        player.held = new ItemStack(layer.asItem(), 3);
        world.states.put(owner, Blocks.STONE.defaultBlockState());
        BlockState below = layer.defaultBlockState().setValue(BlockStateProperties.LAYERS, 3);
        world.states.put(owner.below(), below);
        require(interact(world, player, InteractionHand.MAIN_HAND, hit(owner, Direction.DOWN)).consumesAction()
                        && world.getBlockState(owner.below()) == below.setValue(BlockStateProperties.LAYERS, 4)
                        && world.writes.equals(java.util.Set.of(owner.below())) && player.held.getCount() == 2,
                "Ordinary underside placement lost the existing stack below the ceiling");
        controls++;
        System.out.println("ERYDON_LAYER_PLACEMENT_OK: paidPlacements=" + placements + " adjacent=" + adjacent
                + " stacked=" + stacked + " multifaceAdds=" + facesAdded + " controls=" + controls + " copiedFaces=" + copiedFaces
                + " families=7 faces=6 layers=1..8 water=both sneak=both originalSettings=preserved");
    }

    private static void reset(CorniceAssemblyLaunchChecks.MemoryWorld world) {
        world.states.clear(); world.entities.clear(); world.writes.clear();
    }

    private static BlockHitResult hit(BlockPos owner, Direction side) {
        Vec3 point = Vec3.atCenterOf(owner).add(side.getStepX() * .5, side.getStepY() * .5, side.getStepZ() * .5);
        return new BlockHitResult(point, side, owner, false);
    }

    private static BlockHitResult hitPieceSurface(BlockState state, BlockPos owner, Direction side) {
        var outline = state.getShape(EmptyBlockGetter.INSTANCE, owner);
        Vec3 centre = outline.bounds().move(owner).getCenter();
        var hit = outline.clip(centre.add(Vec3.atLowerCornerOf(side.getNormal()).scale(2)), centre, owner);
        require(hit != null && hit.getDirection() == side, "Could not target the " + side + " face of " + state);
        return hit;
    }

    private static Vec3 corner(BlockPos owner, Direction side) {
        return Vec3.atLowerCornerOf(owner).add(side == Direction.WEST ? 0 : 1, side == Direction.DOWN ? 0 : 1,
                side == Direction.NORTH ? 0 : 1);
    }

    private static InteractionResult interact(CorniceAssemblyLaunchChecks.MemoryWorld world, TestPlayer player,
                                         InteractionHand hand, BlockHitResult hit) {
        // Vanilla bypasses the target's onUse when sneaking with an item in hand.
        if (!player.sneaking) {
            InteractionResult result = world.getBlockState(hit.getBlockPos()).useItemOn(player.getItemInHand(hand), world, player, hand, hit).result();
            if (result.consumesAction()) return result;
        }
        ItemStack held = player.getItemInHand(hand);
        return held.getItem().useOn(new UseOnContext(world, player, hand, held, hit));
    }

    private static boolean stacksOnOrdinaryClick(BlockState source, Direction side) {
        Block block = source.getBlock();
        if (block instanceof LayerMultifaceBlock) return false;
        if (side.getAxis() == Direction.Axis.Y || block instanceof PostBlock) return true;
        return (block instanceof LayerVerticalBlock || block instanceof LayerVerticalTranslucentBlock)
                && source.getValue(BlockStateProperties.HORIZONTAL_FACING) == side.getOpposite();
    }

    private static int verifySneakTargets(CorniceAssemblyLaunchChecks.MemoryWorld world, TestPlayer player,
                                           BlockPos owner, BlockState source) {
        int checks = 0;
        player.sneaking = true;
        for (Direction side : Direction.values()) {
            // An edge shared by three faces and a recessed hit such as the multiface targeting post.
            Vec3 inside = Vec3.atCenterOf(owner).add(Vec3.atLowerCornerOf(side.getNormal()).scale(.125));
            for (Vec3 point : List.of(corner(owner, side), inside)) {
                reset(world);
                world.states.put(owner, source);
                world.states.put(owner.relative(side), Blocks.STONE.defaultBlockState());
                player.held = new ItemStack(Blocks.DIRT, 3);
                player.offHand = new ItemStack(source.getBlock(), 3);
                var hit = new BlockHitResult(point, side, owner, false);
                boolean thickens = source.getBlock() instanceof LayerMultifaceBlock;
                require(interact(world, player, InteractionHand.OFF_HAND, hit).consumesAction() == thickens
                                && world.getBlockState(owner) == (thickens ? source.setValue(BlockStateProperties.LAYERS, 4) : source)
                                && world.writes.equals(thickens ? java.util.Set.of(owner) : java.util.Set.of())
                                && player.held.getCount() == 3 && player.offHand.getCount() == (thickens ? 2 : 3),
                        "Offhand sneak click changed a blocked layer: " + source + " " + hit);
                if (!thickens) {
                    world.states.remove(owner.relative(side));
                    require(interact(world, player, InteractionHand.OFF_HAND, hit).consumesAction()
                                    && world.getBlockState(owner) == source
                                    && world.getBlockState(owner.relative(side)).is(source.getBlock())
                                    && player.offHand.getCount() == 2,
                            "Offhand sneak click failed to place separately: " + source + " " + hit);
                }
                checks++;
            }
            reset(world);
            world.states.put(owner, Blocks.STONE.defaultBlockState());
            world.states.put(owner.relative(side), source);
            player.held = new ItemStack(source.getBlock(), 3);
            require(!interact(world, player, InteractionHand.MAIN_HAND, hit(owner, side)).consumesAction()
                            && world.writes.isEmpty() && player.held.getCount() == 3,
                    "Sneaking through a different target thickened a neighbouring layer: " + source + " " + side);
            checks++;
        }
        player.offHand = ItemStack.EMPTY;
        return checks;
    }

    private static boolean hasFace(BlockState state, Direction face) {
        return state.getValue(faceProperty(face));
    }

    private static BooleanProperty faceProperty(Direction face) {
        return switch (face) {
            case NORTH -> LayerMultifaceBlock.NORTH;
            case SOUTH -> LayerMultifaceBlock.SOUTH;
            case WEST -> LayerMultifaceBlock.WEST;
            case EAST -> LayerMultifaceBlock.EAST;
            case UP -> LayerMultifaceBlock.UP;
            case DOWN -> LayerMultifaceBlock.DOWN;
        };
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static TestPlayer player(Level world) throws Exception {
        TestPlayer player = DoubleColumnRepairLaunchProbe.allocate(TestPlayer.class);
        player.fixture = world;
        player.abilities = new Abilities();
        // ItemStack.decrementUnlessCreative reads the underlying player abilities in 1.21.1.
        Field abilities = Player.class.getDeclaredField("abilities");
        abilities.setAccessible(true);
        abilities.set(player, player.abilities);
        player.offHand = ItemStack.EMPTY;
        Field pos = Entity.class.getDeclaredField("position");
        pos.setAccessible(true);
        pos.set(player, new Vec3(4, 4, 4));
        return player;
    }

    static final class TestPlayer extends Player {
        Level fixture;
        ItemStack held;
        ItemStack offHand;
        boolean sneaking;
        Abilities abilities;
        private TestPlayer() { super(null, BlockPos.ZERO, 0, new GameProfile(java.util.UUID.randomUUID(), "fixture")); }
        @Override public Level level() { return fixture; }
        @Override public ItemStack getItemInHand(InteractionHand hand) { return hand == InteractionHand.MAIN_HAND ? held : offHand; }
        @Override public ItemStack getMainHandItem() { return held; }
        @Override public boolean isShiftKeyDown() { return sneaking; }
        @Override public boolean isDescending() { return false; }
        @Override public Direction getDirection() { return Direction.NORTH; }
        @Override public Abilities getAbilities() { return abilities; }
        @Override public boolean isCreative() { return abilities.instabuild; }
        @Override public boolean isSpectator() { return false; }
    }
}
