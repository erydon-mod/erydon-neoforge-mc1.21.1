package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.CollisionGetter;
import net.minecraft.world.level.border.WorldBorder;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;

/** Real engine collision and ray traversal of remote treads, gaps and the top landing. */
final class SpiralStairCollisionLaunchChecks {
    private static int states, transforms, samples, diagonal, gaps;
    private static AABB diagonalQuery;
    private static VoxelShape diagonalShape;

    private SpiralStairCollisionLaunchChecks() { }

    static void run() {
        var block = new StairsSpiralLargeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE));
        var other = new StairsSpiralLargeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.OAK_PLANKS));
        block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        other.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        for (BlockState state : block.getStateDefinition().getPossibleStates()) {
            VoxelShape outline = state.getShape(null, BlockPos.ZERO);
            VoxelShape collision = state.getCollisionShape(null, BlockPos.ZERO);
            require(state.getOcclusionShape(null, BlockPos.ZERO) == collision,
                    "Spiral culling must retain its original walkable shape");
            require(outline == state.getInteractionShape(null, BlockPos.ZERO), "Spiral raycast changed the approved outline");
            BlockState material = other.defaultBlockState().setValue(StairsSpiralLargeBlock.FACING, state.getValue(StairsSpiralLargeBlock.FACING))
                    .setValue(StairsSpiralLargeBlock.PART, state.getValue(StairsSpiralLargeBlock.PART)).setValue(StairsSpiralLargeBlock.CAP, state.getValue(StairsSpiralLargeBlock.CAP));
            require(collision == material.getCollisionShape(null, BlockPos.ZERO) && outline == material.getShape(null, BlockPos.ZERO), "Spiral material lost its shared shape");
            for (Rotation rotation : Rotation.values()) for (Mirror mirror : Mirror.values()) {
                BlockState posed = state.rotate(rotation).mirror(mirror);
                require(posed.getValue(StairsSpiralLargeBlock.PART) == state.getValue(StairsSpiralLargeBlock.PART)
                                && posed.getValue(StairsSpiralLargeBlock.CAP) == state.getValue(StairsSpiralLargeBlock.CAP),
                        "Spiral transform changed published part/cap properties");
                require(posed.getInteractionShape(null, BlockPos.ZERO) == posed.getShape(null, BlockPos.ZERO),
                        "Rotated/mirrored targeting diverged from outline");
                transforms++;
            }
            for (BlockPos owner : new BlockPos[]{BlockPos.ZERO, new BlockPos(16, -2, 16), new BlockPos(-17, 3, -17)}) {
                Fixture fixture = new Fixture(Map.of(owner, state));
                VoxelShape worldShape = collision.move(owner.getX(), owner.getY(), owner.getZ());
                for (AABB box : collision.toAabbs()) {
                    AABB query = around(owner, (box.minX + box.maxX) * .5, (box.minY + box.maxY) * .5, (box.minZ + box.maxZ) * .5);
                    requireCollision(fixture, owner, query, worldShape);
                    // The player's swept foot/body must also find the owner on an exposed tread.
                    double x = owner.getX() + (box.minX + box.maxX) * .5, z = owner.getZ() + (box.minZ + box.maxZ) * .5;
                    AABB foot = new AABB(x - .3, owner.getY() + box.maxY - .001, z - .3,
                            x + .3, owner.getY() + box.maxY + 1.8, z + .3);
                    requireCollision(fixture, owner, foot, worldShape);
                }
                for (double x : new double[]{-.75, -.25, .25, .75, 1.25, 1.75})
                    for (double z : new double[]{-.75, -.25, .25, .75, 1.25, 1.75})
                        for (double y : new double[]{.125, .375, .625, .875}) {
                            AABB query = around(owner, x, y, z);
                            if (overlap(worldShape, query)) requireCollision(fixture, owner, query, worldShape);
                            else { require(owners(fixture, query).isEmpty(), "Spiral collision filled an outline gap"); gaps++; }
                        }
            }
            states++;
        }
        remotePicks(block);
        diagonalWallDiscovery();
        strictNonSpiralControl();
        ordinaryReadBudget();
        require(states == 32 && transforms == 384 && diagonal > 0 && gaps > 1000,
                "Incomplete spiral saved-state/transform/diagonal/gap coverage");
        System.out.println("ERYDON_SPIRAL_ENGINE_COLLISION_OK states=" + states + " transforms=" + transforms
                + " samples=" + samples + " diagonalPivotQueries=" + diagonal + " gapQueries=" + gaps
                + " collision=preserved cache=shared legacyParts=preserved negativeAndChunkOrigins=true nonSpiralGate=unchanged");
    }

    private static void requireCollision(Fixture fixture, BlockPos owner, AABB query, VoxelShape direct) {
        require(overlap(direct, query), "Spiral engine fixture does not intersect the approved outline");
        List<BlockPos> owners = owners(fixture, query);
        require(owners.equals(List.of(owner)), "Engine missed/duplicated spiral owner " + owner + " for " + query + ": " + owners);
        int returned = 0;
        for (VoxelShape shape : fixture.view.getBlockCollisions(null, query)) {
            require(!Shapes.joinIsNotEmpty(shape, direct, BooleanOp.NOT_SAME), "Engine changed the spiral collision voxels");
            returned++;
        }
        require(returned == 1, "World collision path did not return the spiral exactly once");
        if (boundaryAxes(owner, query) == 2) {
            diagonal++;
            if (owner.equals(BlockPos.ZERO) && diagonalQuery == null) { diagonalQuery = query; diagonalShape = direct; }
        }
        samples++;
    }

    private static void diagonalWallDiscovery() {
        var wall = new DiagonalWallBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.COBBLESTONE_WALL));
        var straight = wall.defaultBlockState().setValue(BlockStateProperties.UP, false)
                .setValue(BlockStateProperties.NORTH_WALL, WallSide.LOW);
        var flat = new Fixture(Map.of(BlockPos.ZERO, straight));
        Vec3 from = new Vec3(-.2, .5, .25), to = new Vec3(1.2, .5, .25);
        require(straight.getOcclusionShape(flat.view, BlockPos.ZERO).clip(from, to, BlockPos.ZERO) != null
                        && straight.getShape(flat.view, BlockPos.ZERO).clip(from, to, BlockPos.ZERO) == null,
                "Opening the handrail changed its pre-existing culling geometry");
        var states = new HashMap<BlockPos, BlockState>();
        var wallState = wall.defaultBlockState();
        // The lower landing uses a full support. The three higher sections follow actual northbound stairs.
        for (int i = 0; i < 4; i++) {
            BlockPos pos = BlockPos.ZERO.north(i).above(i);
            var support = i == 0 ? Blocks.STONE.defaultBlockState() : Blocks.STONE_STAIRS.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.NORTH);
            states.put(pos.below(), support);
            states.put(pos, wallState);
        }
        var fixture = new Fixture(states);
        boolean steepOverhang = false;
        for (int i = 0; i < 4; i++) {
            BlockPos pos = BlockPos.ZERO.north(i).above(i);
            for (AABB box : wallState.getCollisionShape(fixture.view, pos).toAabbs()) {
                double y = outerPoint(box.minY, box.maxY);
                if (!Double.isFinite(y)) continue;
                double z = outerPoint(box.minZ, box.maxZ);
                if (!Double.isFinite(z)) z = (box.minZ + box.maxZ) * .5;
                AABB query = around(pos, (box.minX + box.maxX) * .5, y, z);
                require(owners(fixture, query).contains(pos), "Missing the rail at the edge of a Georgian stair flight");
                steepOverhang = true;
            }
        }
        require(steepOverhang, "Missing Georgian stair-flight vertical overhang");

        // The swept steep rails now stop exactly on their mitre plane. The high
        // shallow landing still has a real two-axis projection beneath the deck.
        var shallow = new HashMap<BlockPos, BlockState>();
        for (int i = 0; i < 4; i++) {
            BlockPos pos = BlockPos.ZERO.north(i).above((i + 1) / 2);
            shallow.put(pos, wallState);
            shallow.put(pos.below(), (i % 2 == 0 ? Blocks.SMOOTH_STONE : Blocks.SMOOTH_STONE_SLAB).defaultBlockState());
        }
        BlockPos head = BlockPos.ZERO.north(3).above(2);
        shallow.put(head.north(), wallState);
        shallow.put(head.north().below(), Blocks.SMOOTH_STONE.defaultBlockState());
        var landing = new Fixture(shallow);
        AABB projection = around(head, .5, -3 / 16D, -4 / 16D);
        require(boundaryAxes(head, projection) == 2 && owners(landing, projection).contains(head),
                "Missing two-axis Georgian landing collision below the next cell");
    }

    private static double outerPoint(double low, double high) {
        if (low < 0) return (low + Math.min(high, 0)) * .5;
        if (high > 1) return (Math.max(low, 1) + high) * .5;
        return Double.NaN;
    }

    private static void remotePicks(StairsSpiralLargeBlock block) {
        var marker = new Marker(EntityType.MARKER, null);
        BlockPos owner = new BlockPos(-16, 2, 16);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            int turn = (facing.get2DDataValue() + 3) & 3;
            BlockState capped = block.defaultBlockState().setValue(StairsSpiralLargeBlock.PART, StairsSpiralLargeBlock.Part.B)
                    .setValue(StairsSpiralLargeBlock.FACING, facing).setValue(StairsSpiralLargeBlock.CAP, true);
            // The north template's rectangular off-step fills (-0.5,-0.5) from y=12.01 to
            // y=15.99 px. The thin, approved walking plate deliberately starts at 15.5 px.
            Vec3 ridge = turnFromNorth(turn, -.5, 0, -.5).add(Vec3.atLowerCornerOf(owner));
            Vec3 start = ridge.add(0, .50, 0), end = ridge.add(0, 1.5, 0);
            Fixture single = new Fixture(Map.of(owner, capped));
            var pick = single.view.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, marker));
            require(pick.getType() == HitResult.Type.BLOCK && pick.getBlockPos().equals(owner)
                    && Math.abs(pick.getLocation().y - owner.getY() - 12.01 / 16) < 1e-5, "Could not select rendered landing underside " + facing);
            var movement = single.view.clip(new ClipContext(start, end, ClipContext.Block.COLLIDER,
                    ClipContext.Fluid.NONE, marker));
            require(movement.getBlockPos().equals(owner) && Math.abs(movement.getLocation().y - owner.getY() - .96875) < 1e-5,
                    "A collider ray hit the selection surface instead of the walking plate");
            Fixture uncapped = new Fixture(Map.of(owner, capped.setValue(StairsSpiralLargeBlock.CAP, false)));
            var gap = uncapped.view.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, marker));
            require(gap.getType() == HitResult.Type.MISS, "Uncapped pivot filled landing aperture");
            BlockPos covering = BlockPos.containing(ridge).above();
            Fixture shielded = new Fixture(Map.of(owner, capped, covering, Blocks.STONE.defaultBlockState()));
            var shield = shielded.view.clip(new ClipContext(ridge.add(0, 3, 0), start, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, marker));
            require(shield.getBlockPos().equals(covering), "Spiral target pierced solid intervening block");
            BlockPos water = BlockPos.containing(start);
            Fixture flooded = new Fixture(Map.of(owner, capped, water, Blocks.WATER.defaultBlockState()));
            var waterHit = flooded.view.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.SOURCE_ONLY, marker));
            require(waterHit.getBlockPos().equals(water), "Remote stair hid a nearer water source in the same cell");
            var throughWater = flooded.view.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE,
                    ClipContext.Fluid.NONE, marker));
            require(throughWater.getBlockPos().equals(owner), "Ignoring fluids lost the remote stair");
        }
    }

    private static Vec3 turnFromNorth(int turns, double x, double y, double z) {
        for (int i = 0; i < turns; i++) {
            double next = 1 - z;
            z = x;
            x = next;
        }
        return new Vec3(x, y, z);
    }


    private static void strictNonSpiralControl() {
        require(diagonalQuery != null, "Missing actual two-boundary spiral regression query");
        Block ordinary = new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE)) {
            @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) { return diagonalShape; }
        };
        ordinary.defaultBlockState().initCache();
        require(ordinary.defaultBlockState().hasLargeCollisionShape() && overlap(diagonalShape, diagonalQuery), "Nonspiral negative control is ineffective");
        require(owners(new Fixture(Map.of(BlockPos.ZERO, ordinary.defaultBlockState())), diagonalQuery).isEmpty(),
                "Spiral gate incorrectly admitted an unrelated block with the same wide voxels");
    }

    private static void ordinaryReadBudget() {
        AABB query = new AABB(.2, .2, .2, .3, .3, .3);
        for (Map<BlockPos, BlockState> map : List.of(Map.<BlockPos, BlockState>of(), Map.of(BlockPos.ZERO, Blocks.STONE.defaultBlockState()))) {
            Fixture fixture = new Fixture(map);
            owners(fixture, query);
            require(fixture.reads == 19, "Spiral fix expanded ordinary collision queries: " + fixture.reads);
        }
    }

    private static List<BlockPos> owners(Fixture fixture, AABB query) {
        List<BlockPos> result = new ArrayList<>();
        var iterator = new BlockCollisions<>(fixture.view, null, query, false, (pos, shape) -> pos.immutable());
        iterator.forEachRemaining(result::add);
        return result;
    }

    private static boolean overlap(VoxelShape shape, AABB query) { return Shapes.joinIsNotEmpty(shape, Shapes.create(query), BooleanOp.AND); }
    private static AABB around(BlockPos owner, double x, double y, double z) {
        return new AABB(owner.getX() + x - .002, owner.getY() + y - .002, owner.getZ() + z - .002,
                owner.getX() + x + .002, owner.getY() + y + .002, owner.getZ() + z + .002);
    }
    private static int boundaryAxes(BlockPos owner, AABB box) {
        double[] low = {box.minX, box.minY, box.minZ}, high = {box.maxX, box.maxY, box.maxZ};
        int[] position = {owner.getX(), owner.getY(), owner.getZ()};
        int count = 0;
        for (int axis = 0; axis < 3; axis++) {
            int first = Mth.floor(low[axis] - 1e-7) - 1, last = Mth.floor(high[axis] + 1e-7) + 1;
            if (position[axis] < first || position[axis] > last) return -1;
            if (position[axis] == first || position[axis] == last) count++;
        }
        return count;
    }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }

    private static final class Fixture {
        final CollisionGetter view;
        int reads;
        Fixture(Map<BlockPos, BlockState> states) {
            view = (CollisionGetter) Proxy.newProxyInstance(CollisionGetter.class.getClassLoader(), new Class<?>[]{CollisionGetter.class},
                    (proxy, method, args) -> switch (method.getName()) {
                        case "getBlockState" -> { reads++; yield states.getOrDefault(args[0], Blocks.AIR.defaultBlockState()); }
                        case "getChunkForCollisions" -> proxy;
                        case "getFluidState" -> states.getOrDefault(args[0], Blocks.AIR.defaultBlockState()).getFluidState();
                        case "getEntityCollisions" -> List.of();
                        case "getWorldBorder" -> new WorldBorder();
                        case "getBlockEntity" -> null;
                        case "getHeight" -> 384;
                        case "getMinBuildHeight" -> -64;
                        default -> {
                            if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy, method, args);
                            throw new UnsupportedOperationException(method.toString());
                        }
                    });
        }
    }
}
