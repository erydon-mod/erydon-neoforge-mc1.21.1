package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;

import java.util.Map;

final class InteractionRayChecks {
    private InteractionRayChecks() {}

    static void run(CopingBlock coping, Entity entity) {
        var origin = BlockPos.ZERO;
        var solid = Blocks.STONE.defaultBlockState();
        var cap = coping.defaultBlockState().setValue(CopingBlock.SURFACE, CopingBlock.Surface.FLAT)
                .setValue(CopingBlock.FACING, Direction.EAST).setValue(CopingBlock.OFFSET, false);
        var view = CopingPlacementLaunchProbe.view(Map.of(origin.east(2), cap, origin.east(), solid));
        var hit = view.clip(ray(new Vec3(.5, .1, .5), new Vec3(3, .1, .5), entity));
        require(hit.getBlockPos().equals(origin.east()), "A cap behind a stone wall stole its hit");

        var fixture = new LightPendantBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion());
        var rod = fixture.defaultBlockState().setValue(LightPendantBlock.PART, LightPendantBlock.Part.ROD);
        view = CopingPlacementLaunchProbe.view(Map.of(origin, rod));
        hit = view.clip(ray(new Vec3(.25, 1.25, .5), new Vec3(.625, .5, .5), entity));
        require(hit.getType() == HitResult.Type.BLOCK && hit.getDirection() == Direction.WEST, "Pendant rod lost its side click");
        var lamp = rod.setValue(LightPendantBlock.PART, LightPendantBlock.Part.BOTTOM)
                .setValue(LightPendantBlock.BODY, LightPendantBlock.Body.LARGE);
        view = CopingPlacementLaunchProbe.view(Map.of(origin, lamp));
        // A west arm from the native large body has x=-9.48 and z=8.04 model pixels.
        hit = view.clip(ray(new Vec3(-9.48 / 16, 2, 8.04 / 16), new Vec3(-9.48 / 16, -1, 8.04 / 16), entity));
        require(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(origin), "Pendant arm was lost in its halo cell");

        var chimney = new ChimneyBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion());
        var upper = chimney.defaultBlockState().setValue(ChimneyBlock.PART, ChimneyBlock.ChimneyPart.LARGE_UPPER);
        view = CopingPlacementLaunchProbe.view(Map.of(origin, upper));
        var rim = view.clip(ray(new Vec3(.08, .5, .5), new Vec3(.3, .5, .5), entity));
        require(rim.getType() == HitResult.Type.BLOCK, "Circular chimney wall missing");
        require(view.clip(ray(new Vec3(.5, 2, .5), new Vec3(.5, -1, .5), entity)).getType() == HitResult.Type.MISS,
                "Chimney flue closed");
        require(upper.getCollisionShape(view, origin).isEmpty(), "Chimney lost walk-through behaviour");

        var dynamic = new Block(Block.Properties.ofFullCopy(Blocks.STONE).dynamicShape()) {
            @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
                return world.getBlockState(pos.below()).is(Blocks.STONE) ? Shapes.block() : Shapes.empty();
            }
        };
        var cover = new CoverBlock(Block.Properties.ofFullCopy(Blocks.STONE)).defaultBlockState().setValue(CoverBlock.ATTACH, Direction.DOWN);
        view = CopingPlacementLaunchProbe.view(Map.of(origin.below(), dynamic.defaultBlockState(), origin.below(2), solid));
        require(CorniceAssembly.supported(view, origin, cover), "Shared cover ignored its dynamic support");
        view = CopingPlacementLaunchProbe.view(Map.of(origin.below(), dynamic.defaultBlockState()));
        require(!CorniceAssembly.supported(view, origin, cover), "Shared cover accepted a missing support face");
        chunkBoundary(cover, rod, entity);
    }

    private static void chunkBoundary(BlockState cover, BlockState rod, Entity entity) {
        var world = CorniceAssemblyLaunchChecks.world();
        var edge = new BlockPos(15, 1, 15);
        var neighbour = edge.east();
        // A compatibility hook may inspect blocks, fluids and entities from inside a shape query.
        var support = new Block(Block.Properties.ofFullCopy(Blocks.STONE).dynamicShape()) {
            @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter view, BlockPos pos, CollisionContext context) {
                require(view.getBlockEntity(neighbour) == null && view.getFluidState(neighbour).isEmpty(), "Unexpected neighbour");
                return view.getBlockState(neighbour).is(Blocks.STONE) ? Shapes.block() : Shapes.empty();
            }
        };
        world.states.put(edge.below(), support.defaultBlockState());
        world.states.put(neighbour, Blocks.STONE.defaultBlockState());
        world.states.put(edge, rod);
        require(CorniceAssembly.supported(world, edge, cover), "Ready neighbour was hidden from a dynamic support");
        require(GeorgianWallSlopeResolver.partForSupport(world, edge.below()) == GeorgianWallSlopeResolver.Part.LOWER,
                "Georgian rail lost the loaded full-height support");
        world.unloadedChunks.add(net.minecraft.world.level.ChunkPos.asLong(neighbour));
        require(!CorniceAssembly.supported(world, edge, cover), "Shape hook read the pending chunk");
        require(GeorgianWallSlopeResolver.partForSupport(world, edge.below()) == GeorgianWallSlopeResolver.Part.NONE,
                "Georgian rail read through the pending chunk");
        var context = ray(Vec3.atCenterOf(edge).add(-.9, 0, 0), Vec3.atCenterOf(edge), entity);
        require(OverhangingPartRaycast.closest(world, context, edge, rod, null) == null, "Unavailable owner generated a hit");
        int reads = world.reads, entityReads = world.entityReads;
        try {
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                require(OverhangingPartRaycast.closest(world, context, edge, rod, null) == null, "Worker picked an owner");
                require(!CorniceAssembly.supported(world, edge, cover), "Worker read a support");
            }).get(5, java.util.concurrent.TimeUnit.SECONDS);
        } catch (Exception failure) { throw new AssertionError("Shape queried or waited for a server chunk", failure); }
        require(reads == world.reads && entityReads == world.entityReads, "Worker accessed server-owned data");
        var cornice = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_modern"))
                .defaultBlockState().setValue(CorniceBlock.SHAPE, CorniceBlock.CorniceShape.DIAGONAL_PRIMARY);
        var moulding = new BlockPos(13, 1, 13);
        world.states.put(moulding, cornice);
        int returns = 0;
        for (Direction face : Direction.Plane.HORIZONTAL) {
            var mount = moulding.relative(face);
            world.unloadedChunks.clear();
            world.states.put(mount, Blocks.STONE.defaultBlockState());
            var withStone = CorniceConnections.placedComponents(world, cornice, moulding);
            world.states.put(mount, support.defaultBlockState());
            require(CorniceConnections.placedComponents(world, cornice, moulding).equals(withStone), "Loaded dynamic wall lost its cornice return");
            if (withStone.size() > 1) returns++;
            world.unloadedChunks.add(net.minecraft.world.level.ChunkPos.asLong(neighbour));
            require(CorniceConnections.placedComponents(world, cornice, moulding).size() == 1, "Unpublished support created a return");
            world.states.remove(mount);
        }
        require(returns > 0, "Fixture missed all cornice returns");
        System.out.println("ERYDON_INTERACTION_CHUNK_BOUNDARY_OK");
    }

    private static ClipContext ray(Vec3 start, Vec3 end, Entity entity) {
        return new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity);
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
