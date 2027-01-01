package com.oliver.erydon.block;

import com.oliver.erydon.block.entity.ArchLayerBlockEntity;
import com.oliver.erydon.block.entity.ModBlockEntities;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.client.renderer.block.BlockModelShaper;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.EmptyBlockGetter;

import java.util.ArrayList;

import static com.oliver.erydon.block.ArchRomanesqueBlock.*;
import static com.oliver.erydon.block.DoubleColumnRepairLaunchProbe.require;
import static net.minecraft.world.level.block.state.properties.BlockStateProperties.LAYERS;

final class ArchLayerLaunchChecks {
    private ArchLayerLaunchChecks() {}

    static void fullStartup() {
        ModBlockEntities.registerArchLayers();
        int count = 0;
        for (var block : BuiltInRegistries.BLOCK) if (block instanceof ArchLayerBlock layer) {
            var id = BuiltInRegistries.BLOCK.getKey(layer);
            var original = layer.sourceState(layer.defaultBlockState(), ArchLayerBlock.Cell.SINGLE).getBlock();
            require(id.getPath().replace("_arch_layer_", "_arch_").equals(BuiltInRegistries.BLOCK.getKey(original).getPath()),
                    "Wrong source " + id);
            require(layer.getLootTable().location().getPath().equals("blocks/" + id.getPath()), "Wrong drops " + id);
            require(BuiltInRegistries.ITEM.get(id) instanceof BlockItem item && item.getBlock() == block, "Missing item " + id);
            require(ModBlockEntities.archLayer().isValid(layer.defaultBlockState()), "Unknown arch layer " + id);
            var states = layer.getStateDefinition().getPossibleStates();
            require(states.size() == 128, "Layout multiplied states " + id);
            var shared = BlockModelShaper.stateToModelLocation(layer.defaultBlockState());
            for (var state : states) {
                state.initCache();
                require(shared.equals(BlockModelShaper.stateToModelLocation(state)), "Model per pose " + id);
            }
            count++;
        }
        require(count == 648, "Incomplete stone range " + count);
        System.out.println("ERYDON_ARCH_LAYER_REGISTRY_OK items=" + count + " states=" + count * 128);
    }

    static void run(ArchRomanesqueBlock[] families) throws Exception {
        var layers = new ArrayList<ArchLayerBlock>();
        for (var family : families) for (int i = 0; i < 2; i++) {
            var id = ResourceLocation.fromNamespaceAndPath("erydon_test", "arch_layer_" + layers.size());
            var layer = Registry.register(BuiltInRegistries.BLOCK, id, new ArchLayerBlock(Block.Properties.ofFullCopy(Blocks.STONE), family));
            layer.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
            Registry.register(BuiltInRegistries.ITEM, id, new BlockItem(layer, new Item.Properties()));
            layers.add(layer);
        }
        ModBlockEntities.registerArchLayers();
        for (int i = 0; i < families.length; i++) for (var front : Direction.Plane.HORIZONTAL) {
            var first = layers.get(2*i);
            var second = layers.get(2*i+1);
            placement(first, second, front);
            for (int width = 1; width <= 7; width++) layout(families[i], first, second, front, width);
        }
        System.out.println("ERYDON_ARCH_LAYERS_OK 4 styles, 4 facings, 8 depths, mixed finishes, spans 1..7, removal, wet and mirrored NBT");
    }

    private static void placement(ArchLayerBlock layer, ArchLayerBlock other, Direction front) throws Exception {
        var world = CorniceAssemblyLaunchChecks.world();
        var pos = new BlockPos(15, 20, 15);
        var board = new LayerVerticalBlock(Block.Properties.ofFullCopy(Blocks.STONE));
        var upright = pos.above(5);
        world.states.put(upright, board.defaultBlockState().setValue(FACING, front.getOpposite()));
        use(world, new ItemStack(layer), upright, Direction.UP);
        require(world.getBlockState(upright.above()).getValue(FACING) == front, "Failed to follow vertical layer");
        var back = pos.relative(front.getOpposite());
        world.states.put(back, Blocks.STONE.defaultBlockState());
        world.states.put(pos, Blocks.WATER.defaultBlockState());
        var stack = new ItemStack(layer, 10);
        use(world, stack, back, front);
        for (int depth = 1; depth <= 8; depth++) {
            if (depth > 1) use(world, stack, pos, front);
            var state = world.getBlockState(pos);
            require(state.is(layer) && state.getValue(FACING) == front && state.getValue(LAYERS) == depth
                    && state.getValue(WATERLOGGED) && stack.getCount() == 10 - depth, "Paid wet stack lost pose at " + depth);
            var shape = state.getCollisionShape(world, pos);
            var axis = front.getAxis();
            var source = layer.sourceState(state, world, pos).getCollisionShape(EmptyBlockGetter.INSTANCE, pos);
            require(Math.abs(shape.min(axis) - ArchLayerBlock.depth(front, depth, source.min(axis))) < 1e-7
                    && Math.abs(shape.max(axis) - ArchLayerBlock.depth(front, depth, source.max(axis))) < 1e-7,
                    "Collision drifted from depth");
            if (depth == 2) {
                var player = LayerPlacementLaunchChecks.player(world);
                player.sneaking = true;
                player.held = new ItemStack(layer, 3);
                var hit = new BlockHitResult(Vec3.atCenterOf(pos), front, pos, false);
                var separate = new UseOnContext(world, player, InteractionHand.MAIN_HAND, player.held, hit);
                require(player.held.getItem().useOn(separate).consumesAction()
                        && world.getBlockState(pos) == state && world.getBlockState(pos.relative(front)).is(layer)
                        && world.getBlockState(pos.relative(front)).getValue(LAYERS) == 1 && player.held.getCount() == 2,
                        "Sneaking with the same arch should place the next arch separately");
                use(world, new ItemStack(other), pos, front.getClockWise());
                var edge = world.getBlockState(pos.relative(front.getClockWise()));
                require(edge.is(other) && edge.getValue(FACING) == front && edge.getValue(LAYERS) == 1, "Edge turned away");
                require(layer.sourceState(state, world, pos).getValue(WIDTH) == 2, "Mixed finish failed to join");
            }
        }
        use(world, stack, pos, Direction.UP);
        require(world.getBlockState(pos.above()).getValue(FACING) == front && world.getBlockState(pos).getValue(LAYERS) == 8,
                "Full stack wrapped to one");
        world.lifecycle = true;
        world.setBlock(pos.relative(front.getClockWise()), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        var state = world.getBlockState(pos);
        require(layer.sourceState(state, world, pos).getValue(WIDTH) == 1 && state.getValue(LAYERS) == 8, "Removal lost depth or width");
    }

    private static void use(CorniceAssemblyLaunchChecks.MemoryWorld world, ItemStack stack, BlockPos pos, Direction face) {
        var hit = new BlockHitResult(Vec3.atCenterOf(pos), face, pos, false);
        require(stack.getItem().useOn(new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack, hit)).consumesAction(),
                "Layer placement failed " + pos + " " + face);
    }

    private static void layout(ArchRomanesqueBlock family, ArchLayerBlock a, ArchLayerBlock b, Direction front, int width) {
        var world = CorniceAssemblyLaunchChecks.world();
        var right = family.getClusterRightDirection(front);
        var origin = new BlockPos(15, 100, 15);
        for (int x = 0; x < width; x++) for (int row = 0; row < 6; row++) {
            var block = x % 2 == 0 ? a : b;
            var pos = origin.relative(right, x).below(row);
            world.setBlock(pos, block.defaultBlockState().setValue(FACING, front).setValue(LAYERS, (x+row)%8+1), Block.UPDATE_ALL);
        }
        require(a.recalcCluster(world, origin).positions().size() == width * 6, "Disconnected layer grid");
        for (int x = 0; x < width; x++) for (int row = 0; row < 6; row++) {
            var pos = origin.relative(right, x).below(row);
            var state = world.getBlockState(pos);
            var owner = (ArchLayerBlock) state.getBlock();
            var entity = (ArchLayerBlockEntity) world.getBlockEntity(pos);
            var full = owner.sourceState(state, world, pos);
            int span = Math.min(6, width - x/6*6);
            require(full.getValue(WIDTH) == span && full.getValue(ARRANGEMENT) == family.computeArrangement(span, 6, x%6, row, StyleSet.BASE)
                    && state.getValue(LAYERS) == (x+row)%8+1 && entity.getRenderAttachmentData() == full, "Wrong fitted section");
            require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(state)) == state,
                    "State lost on save");
            if (full.getCollisionShape(world, pos).isEmpty()) {
                require(state.getCollisionShape(world, pos).isEmpty()
                        && !state.getShape(world, pos, CollisionContext.empty()).isEmpty(), "Void blocked or untargetable");
            }
            var saved = entity.saveWithoutMetadata(net.minecraft.core.RegistryAccess.EMPTY);
            var moved = state.rotate(Rotation.CLOCKWISE_90).mirror(Mirror.FRONT_BACK);
            var copy = new ArchLayerBlockEntity(pos, moved);
            copy.loadAdditional(saved, net.minecraft.core.RegistryAccess.EMPTY);
            require(copy.sourceState(moved) == full.rotate(Rotation.CLOCKWISE_90).mirror(Mirror.FRONT_BACK),
                    "Mirrored layer lost its owner " + full);
        }
    }
}
