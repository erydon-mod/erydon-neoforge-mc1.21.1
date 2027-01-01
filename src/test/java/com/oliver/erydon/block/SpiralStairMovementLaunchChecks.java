package com.oliver.erydon.block;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Marker;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.entity.PersistentEntitySectionManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.profiling.InactiveProfiler;
import net.minecraft.util.profiling.ProfilerFiller;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.LevelChunk;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Drives entity collision and automatic stepping through a complete spiral turn, with or without Lithium. */
public final class SpiralStairMovementLaunchChecks implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            SpiralStairCollisionLaunchChecks.run();
            run();
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    static void run() throws Exception {
        var block = new StairsSpiralLargeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE));
        block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        Method movement = Entity.class.getDeclaredMethod("collide", Vec3.class);
        movement.setAccessible(true);
        Field position = Entity.class.getDeclaredField("position");
        position.setAccessible(true);
        verifyAuthoredShaft();
        verifyDiagonalStep(block, movement, position);
        verifyArchitecturalCorners();
        int routes = 0, tightControls = 0, ticks = 0;
        for (boolean legacy : new boolean[]{false, true}) {
            for (int rotation = 0; rotation < 4; rotation++) {
            for (double radius : new double[]{.65, .75, .85, 1, 1.15}) {
                MovementWorld world = DoubleColumnRepairLaunchProbe.allocate(MovementWorld.class);
                world.states = new HashMap<>();
                world.border = new WorldBorder();
                Direction facing = Direction.WEST;
                for (int turn = 0; turn < rotation; turn++) facing = facing.getClockWise();
                for (int y = 0; y < 8; y++) {
                    BlockPos owner = new BlockPos(0, y, 0);
                    BlockState state = block.defaultBlockState().setValue(StairsSpiralLargeBlock.FACING, facing);
                    world.states.put(owner, state);
                    if (legacy) {
                        for (var helper : StairsSpiralLargeBlock.legacyHelperPositions(owner, facing).entrySet()) {
                            world.states.put(helper.getValue(), state.setValue(StairsSpiralLargeBlock.PART, helper.getKey()));
                        }
                    }
                    facing = facing.getClockWise();
                }
                world.loadSections();
                Walker walker = DoubleColumnRepairLaunchProbe.allocate(Walker.class);
                walker.attach(world);
                double startAngle = Math.PI / 2 + rotation * Math.PI / 2;
                Vec3 location = new Vec3(.5 + Math.cos(startAngle) * radius, .25,
                        .5 + Math.sin(startAngle) * radius);
                int blocked = 0, descending = 0;
                double maxError = 0;
                for (int tick = 1; tick <= 120; tick++) {
                    double angle = startAngle + Math.PI * 2 * tick / 120;
                    Vec3 target = new Vec3(.5 + Math.cos(angle) * radius, location.y,
                            .5 + Math.sin(angle) * radius);
                    Vec3 requested = new Vec3(target.x - location.x, -.08, target.z - location.z);
                    walker.setBoundingBox(new AABB(location.x - .3, location.y, location.z - .3,
                            location.x + .3, location.y + 1.8, location.z + .3));
                    position.set(walker, location);
                    Vec3 actual = (Vec3) movement.invoke(walker, requested);
                    if (actual.horizontalDistanceSqr() < requested.horizontalDistanceSqr() * .25) blocked++;
                    if (actual.y < -1e-7) descending++;
                    location = location.add(actual);
                    maxError = Math.max(maxError, Math.hypot(location.x - target.x, location.z - target.z));
                    ticks++;
                }
                if (radius >= .75) {
                    require(blocked == 0 && descending == 0 && maxError <= 1 / 64.0 && location.y >= 4.25,
                            "Spiral ascent stalled or slipped: legacy=" + legacy + " rotation=" + rotation
                                    + " radius=" + radius + " finalY=" + location.y + " blocked=" + blocked
                                    + " descending=" + descending + " error=" + maxError);
                    routes++;
                } else {
                    require(blocked > 0, "A player walked through the solid shaft on the too-tight inner route");
                    tightControls++;
                }
            }
            }
        }
        require(routes == 32 && tightControls == 8 && ticks == 4800, "Incomplete movement matrix");
        System.out.println("ERYDON_SPIRAL_MOVEMENT_OK: clearRoutes=" + routes + " tightShaftControls=" + tightControls
                + " ticks=" + ticks + " facings=4 legacyHelpers=both vanillaStepHeight=0.6 playerWidth=0.6"
                + " noStalls=true noDescendingSteps=true");
    }

    private static void verifyArchitecturalCorners() throws Exception {
        BlockPos owner = new BlockPos(15, 64, 15);
        var crest = new AlcoveBlock(Block.Properties.ofFullCopy(Blocks.STONE), 3, AlcoveBlock.GeometryProfile.GEORGIAN)
                .defaultBlockState().setValue(AlcoveBlock.PART, AlcoveBlock.AlcovePart.TOP)
                .setValue(AlcoveBlock.SPAN, AlcoveBlock.AlcoveSpan.LEFT).setValue(AlcoveBlock.FACING, Direction.SOUTH);
        var arch = new ArchRomanesqueBlock(Block.Properties.ofFullCopy(Blocks.STONE)).defaultBlockState()
                .setValue(ArchRomanesqueBlock.FACING, Direction.NORTH)
                .setValue(ArchRomanesqueBlock.ARRANGEMENT, ArchRomanesqueBlock.Arrangement.TRIPLE_ROW2_R_COLUMN);
        boolean lithium = FabricLoader.getInstance().isModLoaded("lithium");
        for (var state : List.of(crest, arch)) {
            state.initCache();
            if (state == crest) verifyPendingCollisionCorner(owner, crest);
            MovementWorld world = DoubleColumnRepairLaunchProbe.allocate(MovementWorld.class);
            world.states = Map.of(owner, state);
            world.border = new WorldBorder();
            world.loadSections();
            Vec3 start = (state == crest ? new Vec3(1.003, 1.075, 1.5) : new Vec3(1.01, -.1, 1.5)).add(Vec3.atLowerCornerOf(owner));
            var marker = new Marker(EntityType.MARKER, null);
            var hit = world.clip(new ClipContext(start, start.add(0, 0, -.49),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker));
            require(hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(owner),
                    "Real chunk-section ray traversal skipped " + state.getBlock().getClass().getSimpleName());
            AABB query = (state == crest ? new AABB(1.002, 1.075, 1.02, 1.004, 1.08, 1.03)
                    : new AABB(1.005, -.11, 1.01, 1.012, -.09, 1.02)).move(owner);
            Iterable<?> results;
            if (lithium) {
                Class<?> type = Class.forName("net.caffeinemc.mods.lithium.common.entity.movement.ChunkAwareBlockCollisionSweeper");
                var sweeper = type.getConstructor(net.minecraft.world.level.Level.class, Entity.class, AABB.class)
                        .newInstance(world, null, query);
                results = (Iterable<?>) type.getMethod("collectAll").invoke(sweeper);
            } else {
                results = world.getBlockCollisions(null, query);
            }
            var iterator = results.iterator();
            require(iterator.hasNext(), "Engine skipped the three-axis projecting " + state.getBlock().getClass().getSimpleName());
            iterator.next();
            require(!iterator.hasNext(), "Duplicate owner for a single projecting corner");
        }
        System.out.println("ERYDON_ARCHITECTURAL_3AXIS_OK lithium=" + lithium + " upperCrest=true lowerArch=true chunkCorner=true");
    }

    private static void verifyPendingCollisionCorner(BlockPos owner, BlockState crest) throws Exception {
        var world = DoubleColumnRepairLaunchProbe.allocate(MovementWorld.class);
        world.states = Map.of(owner, crest);
        world.border = new WorldBorder();
        world.loadSections();
        world.guardCorner = true;
        // The iterator's first possible owner is exactly at the unpublished corner, before it can cache a chunk.
        AABB query = new AABB(1.002, 1.075, 1.02, 1.004, 1.08, 1.03).move(owner);
        ChunkPos position = new ChunkPos(owner);
        MovementChunk pending = world.chunks.remove(position);
        require(!world.getBlockCollisions(null, query).iterator().hasNext(), "Collision used an unpublished corner");
        require(world.pendingCornerReads > 0, "The added corner path did not check the pending chunk");
        world.chunks.put(position, pending);
        require(!java.util.concurrent.CompletableFuture.supplyAsync(
                () -> world.getBlockCollisions(null, query).iterator().hasNext()).join(), "Worker looked up the live corner");
        System.out.println("ERYDON_PENDING_COLLISION_CORNER_OK pending=true worker=true ordinaryTraversalAllowed=true");
    }

    /** Walking on a diagonal tread requires support from an owner outside both player-box axes. */
    private static void verifyDiagonalStep(StairsSpiralLargeBlock block, Method movement, Field position) throws Exception {
        BlockState spiral = block.defaultBlockState().setValue(StairsSpiralLargeBlock.FACING, Direction.WEST);
        VoxelShape treadShape = spiral.getCollisionShape(null, BlockPos.ZERO);
        Block ordinary = new Block(BlockBehaviour.Properties.ofFullCopy(Blocks.STONE)) {
            @Override
            public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
                return treadShape;
            }
        };
        ordinary.defaultBlockState().initCache();
        BlockPos owner = new BlockPos(0, 64, 0);
        Vec3 location = new Vec3(-.35, 65, 1.35);
        AABB playerBox = new AABB(-.65, 65, 1.05, -.05, 66.8, 1.65);
        require(treadShape.move(0, owner.getY(), 0).collide(Direction.Axis.Y, playerBox, -.08) == 0,
                "Diagonal fixture is missing a tread under the player's feet");
        for (BlockState state : List.of(spiral, ordinary.defaultBlockState())) {
            MovementWorld world = DoubleColumnRepairLaunchProbe.allocate(MovementWorld.class);
            world.states = Map.of(owner, state);
            world.border = new WorldBorder();
            world.loadSections();
            Walker walker = DoubleColumnRepairLaunchProbe.allocate(Walker.class);
            walker.attach(world);
            walker.setBoundingBox(playerBox);
            position.set(walker, location);
            Vec3 actual = (Vec3) movement.invoke(walker, new Vec3(0, -.08, 0));
            boolean lithium = FabricLoader.getInstance().isModLoaded("lithium");
            require(!lithium || world.chunkReads > 0, "The configured Lithium movement path was not exercised");
            require(actual.y == (state == spiral ? 0 : -.08), "Unexpected diagonal tread support: state=" + state
                    + " lithium=" + lithium + " verticalMovement=" + actual.y);
        }
        System.out.println("ERYDON_SPIRAL_DIAGONAL_SUPPORT_OK: playerSupported=true ordinaryBlockUnchanged=true");
    }

    /** Independent polygon/cell overlap checks against the actual authored, rotated shaft bars. */
    private static void verifyAuthoredShaft() throws Exception {
        Field field = StairsSpiralLargeBlock.class.getDeclaredField("SHAFT");
        field.setAccessible(true);
        VoxelShape shaft = (VoxelShape) field.get(null);
        List<double[][]> bars = new ArrayList<>();
        try (var stream = SpiralStairMovementLaunchChecks.class.getClassLoader().getResourceAsStream(
                "assets/erydon/models/block/stairs/spiral/stairs_spiral_large.json")) {
            require(stream != null, "Missing authored spiral model");
            JsonArray elements = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonArray("elements");
            for (var value : elements) {
                JsonObject element = value.getAsJsonObject();
                JsonArray from = element.getAsJsonArray("from"), to = element.getAsJsonArray("to");
                // The full-height bars at the central pivot are the shaft, not the quarter-height treads.
                if (from.get(1).getAsDouble() >= .1 || to.get(1).getAsDouble() < 16
                        || from.get(0).getAsDouble() < 0 || to.get(0).getAsDouble() > 16
                        || from.get(2).getAsDouble() < 0 || to.get(2).getAsDouble() > 16) continue;
                JsonObject rotation = element.getAsJsonObject("rotation");
                require("y".equals(rotation.get("axis").getAsString()), "Unreviewed shaft rotation axis");
                JsonArray origin = rotation.getAsJsonArray("origin");
                double angle = Math.toRadians(rotation.get("angle").getAsDouble());
                double cosine = Math.cos(angle), sine = Math.sin(angle);
                double ox = origin.get(0).getAsDouble(), oz = origin.get(2).getAsDouble();
                double[][] polygon = new double[4][2];
                for (int corner = 0; corner < 4; corner++) {
                    double x = (corner == 0 || corner == 3 ? from : to).get(0).getAsDouble() - ox;
                    double z = (corner < 2 ? from : to).get(2).getAsDouble() - oz;
                    polygon[corner][0] = (ox + x * cosine - z * sine) / 16;
                    polygon[corner][1] = (oz + x * sine + z * cosine) / 16;
                }
                bars.add(polygon);
            }
        }
        require(bars.size() == 8, "Unreviewed authored shaft family: " + bars.size());
        int cells = 0;
        for (int x = -21; x <= 20; x++) for (int z = -21; z <= 20; z++) {
            AABB cell = new AABB(.5 + x / 64.0, .25, .5 + z / 64.0,
                    .5 + (x + 1) / 64.0, .75, .5 + (z + 1) / 64.0);
            boolean expected = bars.stream().anyMatch(bar -> intersects(bar, cell));
            boolean actual = shaft.toAabbs().stream().anyMatch(box -> box.contains(cell.getCenter()));
            require(expected == actual, "Shaft cell diverges from authored bars: " + x + "," + z);
            cells++;
        }
        require(!shaft.toAabbs().stream().anyMatch(box -> box.contains(.26, .5, .74)),
                "Phantom square shaft corner returned");
        require(shaft.toAabbs().stream().anyMatch(box -> box.contains(.205, .5, .5)),
                "Rounded shaft lost its real cardinal edge");
        require(shaft.min(Direction.Axis.Y) == 0 && shaft.max(Direction.Axis.Y) == 1,
                "Shaft no longer meets adjacent vertical sections");
        System.out.println("ERYDON_SPIRAL_AUTHORED_SHAFT_OK: bars=" + bars.size() + " conservativeCells=" + cells
                + " grid=1/64 phantomCornersRemoved=true cardinalEdgesRetained=true");
    }

    /** Separating-axis test, independent of the collision profile's nested-rectangle representation. */
    private static boolean intersects(double[][] polygon, AABB cell) {
        for (int edge = -2; edge < polygon.length; edge++) {
            double ax, az;
            if (edge == -2) { ax = 1; az = 0; }
            else if (edge == -1) { ax = 0; az = 1; }
            else {
                double[] a = polygon[edge], b = polygon[(edge + 1) % polygon.length];
                ax = b[1] - a[1]; az = a[0] - b[0];
            }
            double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
            for (double[] point : polygon) {
                double projection = point[0] * ax + point[1] * az;
                low = Math.min(low, projection); high = Math.max(high, projection);
            }
            double a = ax * cell.minX, b = ax * cell.maxX, c = az * cell.minZ, d = az * cell.maxZ;
            if (high <= Math.min(a, b) + Math.min(c, d) + 1e-10
                    || low >= Math.max(a, b) + Math.max(c, d) - 1e-10) return false;
        }
        return true;
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class Walker extends Entity {
        private Walker() { super(null, null); }
        // Entity's 1.21.1 movement solver also reads the world field directly.
        private void attach(Level world) { setLevel(world); }
        @Override public boolean onGround() { return true; }
        @Override public boolean isDescending() { return false; }
        @Override public boolean isShiftKeyDown() { return false; }
        @Override public float maxUpStep() { return .6F; }
        @Override protected void defineSynchedData(net.minecraft.network.syncher.SynchedEntityData.Builder builder) { }
        @Override protected void readAdditionalSaveData(CompoundTag nbt) { }
        @Override protected void addAdditionalSaveData(CompoundTag nbt) { }
    }

    private static final class MovementWorld extends ServerLevel {
        // Lithium caches these from the World constructor, which this in-memory fixture bypasses.
        private static final LevelHeightAccessor HEIGHT_LIMIT = LevelHeightAccessor.create(-64, 384);
        Map<BlockPos, BlockState> states;
        Map<ChunkPos, MovementChunk> chunks;
        MovementServer server;
        MovementChunkManager manager;
        int chunkReads;
        boolean guardCorner;
        int pendingCornerReads;
        WorldBorder border;
        private MovementWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        void loadSections() throws Exception {
            server = DoubleColumnRepairLaunchProbe.allocate(MovementServer.class);
            server.owner = Thread.currentThread();
            manager = DoubleColumnRepairLaunchProbe.allocate(MovementChunkManager.class);
            manager.world = this;
            // The walker is the only entity. Give Lithium's adjacent-entity query a real, empty cache.
            Field entityManager = ServerLevel.class.getDeclaredField("entityManager");
            entityManager.setAccessible(true);
            entityManager.set(this, new PersistentEntitySectionManager<>(Entity.class, null, null));
            chunks = new HashMap<>();
            LevelChunkSection empty = newSection();
            for (var entry : states.entrySet()) {
                BlockPos pos = entry.getKey();
                ChunkPos chunkPos = new ChunkPos(pos);
                MovementChunk chunk = chunks.get(chunkPos);
                if (chunk == null) {
                    chunk = DoubleColumnRepairLaunchProbe.allocate(MovementChunk.class);
                    chunk.world = this;
                    chunk.sections = new LevelChunkSection[getSectionsCount()];
                    Arrays.fill(chunk.sections, empty);
                    chunks.put(chunkPos, chunk);
                }
                int sectionIndex = getSectionIndex(pos.getY());
                if (chunk.sections[sectionIndex] == empty) chunk.sections[sectionIndex] = newSection();
                chunk.sections[sectionIndex].setBlockState(pos.getX() & 15, pos.getY() & 15, pos.getZ() & 15, entry.getValue());
            }
        }
        private static LevelChunkSection newSection() {
            return new LevelChunkSection(new PalettedContainer<>(Block.BLOCK_STATE_REGISTRY, Blocks.AIR.defaultBlockState(),
                    PalettedContainer.Strategy.SECTION_STATES), null);
        }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public net.minecraft.server.MinecraftServer getServer() { return server; }
        @Override public net.minecraft.server.level.ServerChunkCache getChunkSource() { return manager; }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public BlockGetter getChunkForCollisions(int x, int z) {
            if (!guardCorner) return this;
            require(!insideAddedCorner(), "Added collision lookup reached the possibly blocking vanilla chunk accessor");
            return chunks.get(new ChunkPos(x, z));
        }

        private static boolean insideAddedCorner() {
            return StackWalker.getInstance().walk(frames -> frames.anyMatch(frame ->
                    frame.getMethodName().contains("erydon$admitArchitecturalCorner")));
        }
        @Override public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean create) {
            chunkReads++;
            return chunks.get(new ChunkPos(x, z));
        }
        @Override public List<VoxelShape> getEntityCollisions(Entity entity, AABB box) { return List.of(); }
        @Override public ProfilerFiller getProfiler() { return InactiveProfiler.INSTANCE; }
        @Override public WorldBorder getWorldBorder() { return border; }
        @Override public int getHeight() { return HEIGHT_LIMIT.getHeight(); }
        @Override public int getMinBuildHeight() { return HEIGHT_LIMIT.getMinBuildHeight(); }
        @Override public int getMaxBuildHeight() { return HEIGHT_LIMIT.getMaxBuildHeight(); }
        @Override public int getSectionsCount() { return HEIGHT_LIMIT.getSectionsCount(); }
        @Override public int getMinSection() { return HEIGHT_LIMIT.getMinSection(); }
        @Override public int getMaxSection() { return HEIGHT_LIMIT.getMaxSection(); }
        @Override public boolean isOutsideBuildHeight(int y) { return HEIGHT_LIMIT.isOutsideBuildHeight(y); }
        @Override public int getSectionIndex(int y) { return HEIGHT_LIMIT.getSectionIndex(y); }
        @Override public int getSectionIndexFromSectionY(int sectionY) { return HEIGHT_LIMIT.getSectionIndexFromSectionY(sectionY); }
    }

    private static final class MovementChunk extends LevelChunk {
        LevelChunkSection[] sections;
        MovementWorld world;
        private MovementChunk() { super(null, new ChunkPos(0, 0)); }
        @Override public LevelChunkSection[] getSections() { return sections; }
        @Override public BlockState getBlockState(BlockPos pos) { return world.getBlockState(pos); }
        @Override public FluidState getFluidState(BlockPos pos) { return world.getFluidState(pos); }
        @Override public net.minecraft.world.level.block.entity.BlockEntity getBlockEntity(BlockPos pos, LevelChunk.EntityCreationType type) { return null; }
    }

    private static final class MovementServer extends net.minecraft.client.server.IntegratedServer {
        Thread owner;
        private MovementServer() { super(null, null, null, null, null, null, null); }
        @Override public Thread getRunningThread() { return owner; }
    }

    private static final class MovementChunkManager extends net.minecraft.server.level.ServerChunkCache {
        MovementWorld world;
        private MovementChunkManager() { super(null, null, null, null, null, null, 0, 0, false, null, null, null); }
        @Override public LevelChunk getChunkNow(int x, int z) {
            require(world.server.isSameThread(), "Collision fixture queried chunks off the server thread");
            world.chunkReads++;
            var chunk = world.chunks.get(new ChunkPos(x, z));
            if (world.guardCorner && chunk == null && MovementWorld.insideAddedCorner()) world.pendingCornerReads++;
            return chunk;
        }
    }
}
