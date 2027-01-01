package com.oliver.erydon.block;

import com.oliver.erydon.util.BlockStateTagHelper;

import com.oliver.erydon.HighPolishSettings;
import com.google.gson.JsonParser;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.oliver.erydon.block.ColumnBlock.*;

/** Calls the real onUse/state callbacks before client startup; no window or save. */
public final class GothicColumnControlsLaunchProbe implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            pilasterChecks();
            AABB bareBounds = rawPillarBounds(false);
            AABB diagonalBounds = rawPillarBounds(true);
            int cases = 0;
            Player player = emptyHandedPlayer();
            largeColumnPlacement(player);
            for (String family : List.of("gothic", "square", "circular")) {
                List<String> prefixes = family.equals("gothic")
                        ? HighPolishSettings.MATERIALS.stream().flatMap(material ->
                                java.util.stream.Stream.of(material, material + "_aged")).toList()
                        : List.of("control_probe");
                for (String prefix : prefixes) {
                    ColumnBlock block = Registry.register(BuiltInRegistries.BLOCK,
                            ResourceLocation.fromNamespaceAndPath("erydon", prefix + "_column_" + family),
                            new ColumnBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
                    for (Direction side : Direction.Plane.HORIZONTAL) for (Orientation orientation : Orientation.values()) {
                        TestWorld world = allocate(TestWorld.class);
                        player.level = world;
                        world.states = new HashMap<>();
                        for (int y = 0; y < 3; y++) world.states.put(new BlockPos(0, y, 0), block.defaultBlockState()
                                .setValue(PART, y == 0 ? ColumnPart.BASE : y == 2 ? ColumnPart.CAPITAL : ColumnPart.PILLAR)
                                .setValue(CAPITAL_ORIENTATION, orientation));
                        CapitalStyle[] cycle = family.equals("circular")
                                ? new CapitalStyle[]{CapitalStyle.GUILLOCHE, CapitalStyle.NARROW, CapitalStyle.NONE, CapitalStyle.GEORGIAN}
                                : family.equals("gothic") ? new CapitalStyle[]{CapitalStyle.NONE, CapitalStyle.GEORGIAN}
                                : new CapitalStyle[]{CapitalStyle.GUILLOCHE, CapitalStyle.NONE, CapitalStyle.GEORGIAN};
                        BlockPos top = new BlockPos(0, 2, 0);
                        for (CapitalStyle expected : cycle) {
                            player.held = expected == CapitalStyle.NONE ? Items.STONE.getDefaultInstance() : ItemStack.EMPTY;
                            require(world.getBlockState(top).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit(top, side, .7)).result() == InteractionResult.SUCCESS, "Capital side-click was not handled: " + family);
                            for (BlockState state : world.states.values()) {
                                require(state.getValue(CAPITAL) == expected, "Side-click lost the selected capital in the stack");
                                require(state.getValue(BASE) == BaseStyle.FULL && state.getValue(CAPITAL_ORIENTATION) == orientation,
                                        "Capital cycling changed another option");
                                require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(state)) == state,
                                        "Column capital failed a saved-state round trip");
                            }
                            BlockState state = world.getBlockState(top);
                            require(withRecalculatedPart(state, true, false).getValue(CAPITAL) == expected,
                                    "Structural recalculation reset the capital option");
                            if (expected == CapitalStyle.NONE) {
                                checkSidePlacement(block, world, top, player, side);
                                checkSidePlacement(block, world, top.below(), player, side);
                                checkSidePlacement(block, world, BlockPos.ZERO, player, side);
                            }
                            if (family.equals("gothic") && expected == CapitalStyle.NONE) {
                                var collision = state.getCollisionShape(world, top);
                                AABB bounds = collision.bounds();
                                AABB raw = orientation == Orientation.DIAGONAL ? diagonalBounds : bareBounds;
                                require(Math.abs(bounds.minX - raw.minX) < 1e-8 && Math.abs(bounds.maxX - raw.maxX) < 1e-8
                                                && Math.abs(bounds.minZ - raw.minZ) < 1e-8 && Math.abs(bounds.maxZ - raw.maxZ) < 1e-8,
                                        "Bare Gothic collision does not match the turned shaft");
                                require(collision == state.getShape(world, top), "Bare top outline differs from cached collision");
                            }
                            cases++;
                        }
                        BlockState before = world.getBlockState(top);
                        require(before.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit(top, Direction.UP, 1)).result() == InteractionResult.PASS,
                                "Top click intercepted ordinary block placement");
                        player.held = Items.DEBUG_STICK.getDefaultInstance();
                        require(before.useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit(top, side, .7)).result() == InteractionResult.PASS,
                                "Vanilla debug-stick cycling was intercepted");
                        player.held = ItemStack.EMPTY;
                        if (family.equals("gothic")) {
                            require(world.getBlockState(BlockPos.ZERO).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit(BlockPos.ZERO, side, .2)).result() == InteractionResult.PASS,
                                    "Fixed Gothic base acquired a nonfunctional narrow option");
                        }
                        if (!family.equals("circular")) checkTurn(block, world, player, side, orientation);
                    }
                }
            }
            ArchitecturalInteractionChecks.run();
            System.out.println("ERYDON_GOTHIC_COLUMN_CONTROLS_OK cases=" + cases
                    + " GothicFinishes=54 sideClicks=all4 gothic=georgian,none savedStates=preserved recalc=preserved");
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void checkTurn(ColumnBlock block, TestWorld world, Player player, Direction side,
                                  Orientation original) throws Exception {
        var base = BlockPos.ZERO;
        var top = base.above(2);
        for (var click : List.of(base, base.above(), top)) {
            player.sneak = true;
            for (var expected : List.of(original.next(), original)) {
                require(world.getBlockState(click).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit(click, side, .2)).result() == InteractionResult.CONSUME, "Server did not consume the turn");
                for (var cell : List.of(base, base.above(), top)) {
                    var s = world.getBlockState(cell);
                    require(s.getValue(BASE_ORIENTATION) == expected && s.getValue(CAPITAL_ORIENTATION) == expected
                            && ColumnComponents.orientation(s) == expected, "Turn missed " + cell);
                    require(s.getValue(BASE) == BaseStyle.FULL && s.getValue(CAPITAL) == CapitalStyle.GEORGIAN,
                            "Turning changed the selected style");
                    require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(s)) == s,
                            "Lost turn on round trip");
                }
                var shaft = world.getBlockState(base.above());
                var bare = world.getBlockState(top).setValue(CAPITAL, CapitalStyle.NONE);
                require(shaft.getCollisionShape(world, base.above()) == bare.getShape(world, top),
                        "Bare top and shaft use different shapes");
                require(ColumnComponents.orientation(block.placementBetween(block.defaultBlockState(), bare,
                        Blocks.AIR.defaultBlockState(), false)) == expected, "Extension lost turn");
            }
            player.sneak = false;
        }
        player.held = Items.DEBUG_STICK.getDefaultInstance();
        var use = net.minecraft.world.item.DebugStickItem.class.getDeclaredMethod("handleInteraction",
                net.minecraft.world.entity.player.Player.class, BlockState.class, net.minecraft.world.level.LevelAccessor.class,
                BlockPos.class, boolean.class, ItemStack.class);
        use.setAccessible(true);
        for (var prop : List.of(BASE_ORIENTATION, CAPITAL_ORIENTATION)) {
            BlockStateTagHelper.selectProperty(player.held, block, prop);
            use.invoke(Items.DEBUG_STICK, player, world.getBlockState(base.above()), world, base.above(), true, player.held);
            for (var s : world.states.values()) {
                var expected = prop == BASE_ORIENTATION ? original.next() : original;
                require(s.getValue(BASE_ORIENTATION) == expected && s.getValue(CAPITAL_ORIENTATION) == expected,
                        "Debug stick left split orientation");
            }
        }
        player.held = ItemStack.EMPTY;
    }

    private static Player emptyHandedPlayer() throws Exception {
        Player player = allocate(Player.class);
        player.held = ItemStack.EMPTY;
        player.holdingHand = InteractionHand.MAIN_HAND;
        return player;
    }

    private static void checkSidePlacement(Block block, ServerLevel world, BlockPos pos, Player player, Direction side) {
        BlockState before = world.getBlockState(pos);
        player.sneak = true;
        player.held = Items.STONE.getDefaultInstance();
        for (InteractionHand buildingHand : InteractionHand.values()) {
            player.holdingHand = buildingHand;
            // Minecraft can try both hands, including after an obstructed placement.
            for (InteractionHand hand : InteractionHand.values()) {
                require(before.useItemOn(player.getItemInHand(hand), world, player, hand, hit(pos, side, .7)).result() == InteractionResult.PASS,
                        "Column intercepted side placement with " + buildingHand + " on " + side
                                + ", capital changed from " + before.getValue(CAPITAL) + " to " + world.getBlockState(pos).getValue(CAPITAL));
                require(world.getBlockState(pos) == before, "Placement changed the column style");
            }
        }
        player.sneak = false;
        player.holdingHand = InteractionHand.MAIN_HAND;
        player.held = ItemStack.EMPTY;
    }

    private static void largeColumnPlacement(Player player) throws Exception {
        var block = new DoubleCircularColumnBlock(Block.Properties.ofFullCopy(Blocks.STONE));
        var world = CorniceAssemblyLaunchChecks.world();
        player.level = world;
        var top = BlockPos.ZERO;
        world.states.put(top, block.defaultBlockState().setValue(CAPITAL, CapitalStyle.NONE)
                .setValue(DoubleCircularColumnBlock.SECTION, DoubleCircularColumnBlock.Section.CAPITAL_UPPER));
        for (Direction side : Direction.Plane.HORIZONTAL) checkSidePlacement(block, world, top, player, side);
        require(world.getBlockState(top).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), world, player, InteractionHand.MAIN_HAND, hit(top, Direction.NORTH, .7)).result() == InteractionResult.SUCCESS
                && world.getBlockState(top).getValue(CAPITAL) == CapitalStyle.GEORGIAN,
                "Empty-hand style control stopped working on large columns");
    }

    private static BlockState place(CircularPilasterBlock b, TestWorld w, Direction side) {
        return b.getStateForPlacement(new net.minecraft.world.item.context.DirectionalPlaceContext(w, BlockPos.ZERO,
                Direction.EAST, Items.STONE.getDefaultInstance(), side));
    }

    private static void pilasterChecks() throws Exception {
        var ids = new java.util.ArrayList<ResourceLocation>();
        require(com.oliver.erydon.migration.ErydonIdMigration.canonicalPath("aganite_column_circular_aged")
                .equals("aganite_aged_column_circular"), "Unexpected aged source alias");
        for (String mat : HighPolishSettings.MATERIALS) for (String finish : List.of("", "_aged")) {
            String src = mat + finish + "_column_circular";
            Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", src),
                    new ColumnBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion()));
            ids.add(ResourceLocation.fromNamespaceAndPath("erydon", src + "_pilaster"));
        }
        var register = com.oliver.erydon.ModBlocks.class.getDeclaredMethod("registerCircularPilasters");
        register.setAccessible(true);
        register.invoke(null);
        require(ids.size() == 54, "Wrong finish matrix");
        for (var id : ids) {
            var block = BuiltInRegistries.BLOCK.get(id);
            require(block instanceof CircularPilasterBlock && BuiltInRegistries.ITEM.get(id) instanceof net.minecraft.world.item.BlockItem item
                    && item.getBlock() == block, "Missing block/item " + id);
        }
        var b = (CircularPilasterBlock) BuiltInRegistries.BLOCK.get(ids.get(0));
        var f = CircularPilasterBlock.FACING;
        var s = b.defaultBlockState();
        var w = allocate(TestWorld.class);
        w.states = new HashMap<>();
        w.locks = new net.minecraft.world.level.storage.DimensionDataStorage(new java.io.File("pilaster-memory-only"), null, net.minecraft.core.RegistryAccess.EMPTY);
        var p = BlockPos.ZERO;
        require(s.getValue(f) == Direction.NORTH && place(b,w,Direction.UP).getValue(f) == Direction.WEST
                && place(b,w,Direction.DOWN).getValue(f) == Direction.WEST, "Independent facing");
        for (Direction side : Direction.Plane.HORIZONTAL) {
            var wall = place(b,w,side);
            require(wall.getValue(f) == side && wall.getValue(PART) == ColumnPart.PLINTH, "Wall facing");
            require(wall.rotate(net.minecraft.world.level.block.Rotation.CLOCKWISE_90).getValue(f) == side.getClockWise()
                    && wall.mirror(net.minecraft.world.level.block.Mirror.LEFT_RIGHT).getValue(f)
                    == (side.getAxis() == Direction.Axis.Z ? side.getOpposite() : side)
                    && wall.mirror(net.minecraft.world.level.block.Mirror.FRONT_BACK).getValue(f)
                    == (side.getAxis() == Direction.Axis.X ? side.getOpposite() : side), "Transform");
        }
        w.states.put(p.below(2), BuiltInRegistries.BLOCK.get(ids.get(1)).defaultBlockState().setValue(f, Direction.EAST));
        w.states.put(p.below(), s.setValue(f, Direction.EAST).setValue(BASE_ORIENTATION, Orientation.DIAGONAL)
                .setValue(CAPITAL_ORIENTATION, Orientation.DIAGONAL).setValue(CAPITAL, CapitalStyle.NONE));
        w.states.put(p.above(), s.setValue(f, Direction.SOUTH));
        var ext = place(b,w,Direction.UP);
        var under = place(b,w,Direction.DOWN);
        require(ext.getValue(f) == Direction.EAST && ext.getValue(PART) == ColumnPart.CAPITAL
                && ext.getValue(CAPITAL) == CapitalStyle.GEORGIAN && ext.getValue(BASE_ORIENTATION) == Orientation.DIAGONAL
                && ext.getValue(CAPITAL_ORIENTATION) == Orientation.DIAGONAL, "Top extension options");
        require(under.getValue(f) == Direction.SOUTH && under.getValue(PART) == ColumnPart.BASE
                && under.getValue(BASE_ORIENTATION) == Orientation.STRAIGHT, "Underside extension");
        require(place(b,w,Direction.NORTH).getValue(PART) == ColumnPart.PLINTH, "Wall placement joined cross-facing stack");
        w.states.put(p, ext.setValue(PART, ColumnPart.PILLAR).setValue(BASE, BaseStyle.NARROW));
        require(b.recalcCluster(w,p).positions().equals(java.util.Set.of(p,p.below()))
                && w.getBlockState(p) == ext.setValue(BASE, BaseStyle.NARROW)
                && w.getBlockState(p.below()).getValue(PART) == ColumnPart.BASE, "Recalc crossed edge or reset options");

        var player = emptyHandedPlayer();
        player.level = w;
        var bare = w.getBlockState(p).setValue(CAPITAL, CapitalStyle.NONE);
        var shaft = bare.setValue(PART, ColumnPart.PILLAR);
        w.states.put(p, shaft);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            require(b.updateShape(shaft, side, Blocks.STONE.defaultBlockState(), w, p, p.relative(side)) == shaft,
                    "Side placement recalculated a pending shaft");
        }
        require(b.updateShape(shaft, Direction.UP, w.getBlockState(p.above()), w, p, p.above()) == bare,
                "Vertical change failed to restore the bare top");
        w.states.put(p, bare);
        checkSidePlacement(b, w, p, player, Direction.NORTH);
        var sideHit = hit(p,Direction.NORTH,.75);
        for (int i = 0; i < 3; i++) w.getBlockState(p).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), w, player, InteractionHand.MAIN_HAND, sideHit).result();
        player.sneak = true;
        w.getBlockState(p).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), w, player, InteractionHand.MAIN_HAND, sideHit).result();
        for (var cell : List.of(p,p.below())) {
            var state = w.getBlockState(cell);
            require(state.getValue(CAPITAL) == CapitalStyle.NARROW && state.getValue(CAPITAL_ORIENTATION) == Orientation.STRAIGHT
                    && state.getValue(f) == Direction.EAST, "Stack control changed wall plane or missed member");
        }
        require(w.getBlockState(p.above()) == s.setValue(f,Direction.SOUTH)
                && w.getBlockState(p.below(2)).getValue(CAPITAL) == CapitalStyle.GEORGIAN, "Control leaked");
        player.held = Items.DEBUG_STICK.getDefaultInstance();
        require(w.getBlockState(p).useItemOn(player.getItemInHand(InteractionHand.MAIN_HAND), w, player, InteractionHand.MAIN_HAND, sideHit) == net.minecraft.world.ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION,
                "Sneak-debug must reach the reversible option handler");
        // Existing manual locks remain valid, but the player-facing controls never assign a structural role.
        com.oliver.erydon.state.ClusterManualLockState.toggleLocked(w,
                com.oliver.erydon.state.ClusterManualLockState.COLUMN_SCOPE, p);
        w.states.put(p,w.getBlockState(p).setValue(PART, ColumnPart.PLINTH));
        require(!b.recalcCluster(w,p).recalculated() && w.getBlockState(p).getValue(PART) == ColumnPart.PLINTH,
                "Manual debug part was rebuilt");
        player.sneak = false;
        BlockStateTagHelper.selectProperty(player.held, b, f);
        var use = net.minecraft.world.item.DebugStickItem.class.getDeclaredMethod("handleInteraction",
                net.minecraft.world.entity.player.Player.class, BlockState.class, net.minecraft.world.level.LevelAccessor.class,
                BlockPos.class, boolean.class, ItemStack.class);
        use.setAccessible(true);
        w.lastFlags = 0;
        use.invoke(Items.DEBUG_STICK,player,w.getBlockState(p),w,p,true,player.held);
        require(w.getBlockState(p).getValue(f) == Direction.EAST && w.getBlockState(p).getValue(PART) == ColumnPart.PLINTH
                        && w.getBlockState(p.below()).getValue(f) == Direction.EAST
                        && BlockStateTagHelper.debugProperty(player.held, b)
                                .equals(BASE_ORIENTATION.getName()),
                "Debug stick reset a saved part or exposed a detached facing");
        System.out.println("ERYDON_CIRCULAR_PILASTER_CONTROLS_OK");
    }

    private static BlockHitResult hit(BlockPos pos, Direction side, double height) {
        return new BlockHitResult(new Vec3(pos.getX() + .5, pos.getY() + height, pos.getZ() + .5), side, pos, false);
    }

    private static AABB rawPillarBounds(boolean diagonal) throws Exception {
        String path = "assets/erydon/authoring_models/block/column/gothic/column_gothic_pillar.json";
        double minX = Double.POSITIVE_INFINITY, minZ = minX;
        double maxX = Double.NEGATIVE_INFINITY, maxZ = maxX;
        try (var input = GothicColumnControlsLaunchProbe.class.getClassLoader().getResourceAsStream(path)) {
            require(input != null, "Missing authored Gothic pillar for collision proof");
            var document = JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var raw : document.getAsJsonArray("elements")) {
                var element = raw.getAsJsonObject();
                var from = element.getAsJsonArray("from");
                var to = element.getAsJsonArray("to");
                var rotation = element.getAsJsonObject("rotation");
                require(rotation == null || "y".equals(rotation.get("axis").getAsString()), "Unexpected Gothic shaft rotation");
                double angle = rotation == null ? 0 : Math.toRadians(rotation.get("angle").getAsDouble());
                double ox = rotation == null ? 8 : rotation.getAsJsonArray("origin").get(0).getAsDouble();
                double oz = rotation == null ? 8 : rotation.getAsJsonArray("origin").get(2).getAsDouble();
                for (double x : new double[]{from.get(0).getAsDouble(), to.get(0).getAsDouble()}) {
                    for (double z : new double[]{from.get(2).getAsDouble(), to.get(2).getAsDouble()}) {
                        double rx = (ox + (x - ox) * Math.cos(angle) + (z - oz) * Math.sin(angle)) / 16;
                        double rz = (oz - (x - ox) * Math.sin(angle) + (z - oz) * Math.cos(angle)) / 16;
                        if (diagonal) {
                            double x0 = rx;
                            rx = .5 + (x0 - rz) / Math.sqrt(2);
                            rz = .5 + (x0 + rz - 1) / Math.sqrt(2);
                        }
                        minX = Math.min(minX, rx); maxX = Math.max(maxX, rx);
                        minZ = Math.min(minZ, rz); maxZ = Math.max(maxZ, rz);
                    }
                }
            }
        }
        return new AABB(minX, 0, minZ, maxX, 1, maxZ);
    }

    private static <T> T allocate(Class<T> type) throws Exception {
        Field field = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        field.setAccessible(true);
        return type.cast(((sun.misc.Unsafe) field.get(null)).allocateInstance(type));
    }

    private static final class TestWorld extends ServerLevel {
        Map<BlockPos, BlockState> states;
        int lastFlags;
        net.minecraft.world.level.storage.DimensionDataStorage locks;
        @Override public net.minecraft.world.level.storage.DimensionDataStorage getDataStorage() { return locks; }
        @Override public net.minecraft.world.level.border.WorldBorder getWorldBorder() { return new net.minecraft.world.level.border.WorldBorder(); }
        @Override public boolean mayInteract(net.minecraft.world.entity.player.Player player, BlockPos pos) { return true; }
        @Override public boolean hasChunkAt(BlockPos pos) { return true; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public int getHeight() { return 384; }
        private TestWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public boolean setBlock(BlockPos pos, BlockState state, int flags) {
            lastFlags = flags;
            states.put(pos.immutable(), state);
            return true;
        }
    }

    private static final class Player extends ServerPlayer {
        ItemStack held;
        InteractionHand holdingHand;
        ServerLevel level;
        @Override public ServerLevel serverLevel() { return level; }
        @Override public boolean mayBuild() { return true; }
        private Player() { super(null, null, null, null); }
        @Override public ItemStack getItemInHand(InteractionHand hand) {
            return hand == holdingHand ? held : ItemStack.EMPTY;
        }
        boolean sneak;
        @Override public boolean isShiftKeyDown() { return sneak; }
        @Override public boolean isSecondaryUseActive() { return sneak; }
        @Override public boolean canUseGameMasterBlocks() { return true; }
        @Override public void sendSystemMessage(Component text, boolean overlay) { }
        @Override public void displayClientMessage(Component text, boolean overlay) { }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
