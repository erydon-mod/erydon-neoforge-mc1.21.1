package com.oliver.erydon.block;

import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientboundBlockUpdatePacket;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerPlayerGameMode;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Actual mixed-in server mining retains Fabric cancellation and emits one original-part AFTER event. */
public final class CorniceAssemblyBreakLaunchChecks {
    private static Scope active;
    private static boolean registered;
    private CorniceAssemblyBreakLaunchChecks() { }

    public static void run() throws Exception {
        registerEvents();
        Method factory = CorniceAssemblyLaunchChecks.class.getDeclaredMethod("world");
        factory.setAccessible(true);
        ServerLevel world = (ServerLevel) factory.invoke(null);
        @SuppressWarnings("unchecked") Map<BlockPos, BlockState> states = (Map<BlockPos, BlockState>) field(world, "states").get(world);
        @SuppressWarnings("unchecked") Set<BlockPos> writes = (Set<BlockPos>) field(world, "writes").get(world);
        BlockPos pos = BlockPos.ZERO;
        states.put(pos.north(), Blocks.STONE.defaultBlockState());
        states.put(pos.west(), Blocks.STONE.defaultBlockState());
        states.put(pos.above(), Blocks.STONE.defaultBlockState());
        BlockState selected = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_modern")).defaultBlockState()
                .setValue(CorniceBlock.FACING, Direction.NORTH);
        BlockState retained = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_georgian")).defaultBlockState()
                .setValue(CorniceBlock.FACING, Direction.WEST);
        BlockState cover = CorniceAssemblyLaunchChecks.coverBlock().defaultBlockState()
                .setValue(CoverBlock.ATTACH, Direction.UP).setValue(CoverBlock.SIZE, CoverBlock.CoverSize.SMALL);
        require(CorniceAssembly.add(world, pos, selected) && CorniceAssembly.add(world, pos, retained)
                && CorniceAssembly.add(world, pos, cover), "Mining fixture could not create three paid parts");
        CorniceAssembly.Contents original = CorniceAssembly.contents(world, pos);
        BlockState carrier = world.getBlockState(pos);
        BlockEntity originalEntity = world.getBlockEntity(pos);
        // preLaunch runs before Minecraft assigns raw IDs to newly registered fixture states.
        for (BlockState state : List.of(selected, carrier)) if (Block.BLOCK_STATE_REGISTRY.getId(state) < 0) Block.BLOCK_STATE_REGISTRY.add(state);
        require(Block.getId(selected) != Block.getId(carrier),
                "Original-part break effect cannot be distinguished from the carrier's raw state ID");
        TestPlayer player = DoubleColumnRepairLaunchProbe.allocate(TestPlayer.class);
        player.fixture = world;
        player.held = new ItemStack(Items.STICK);
        player.creative = true;
        player.yaw = 180;
        TestNetwork network = DoubleColumnRepairLaunchProbe.allocate(TestNetwork.class);
        player.connection = network;
        Field position = Entity.class.getDeclaredField("position"); position.setAccessible(true);
        position.set(player, new Vec3(.65, .95, 1.5));
        Vec3 start = player.getEyePosition(), end = start.add(player.getViewVector(1).scale(6));
        int index = CorniceAssembly.partIndexAt(world, pos, start, end);
        require(index >= 0 && original.parts().get(index) == selected,
                "Mining ray did not distinguish the north original part from its shared west arm/cover");
        survivalDeltas(world, pos, player, selected, retained, position);
        ServerPlayerGameMode manager = new ServerPlayerGameMode(player);
        Field mode = ServerPlayerGameMode.class.getDeclaredField("gameModeForPlayer"); mode.setAccessible(true);
        mode.set(manager, GameType.CREATIVE);
        Scope scope = new Scope(world, player, pos, carrier, originalEntity, selected);
        active = scope;
        try {
            writes.clear();
            field(world, "modificationAllowed").setBoolean(world, false);
            require(!manager.destroyBlock(pos), "Protected shared cell allowed partial breaking");
            require(scope.before == 0 && scope.after == 0 && scope.canceled == 0 && writes.isEmpty()
                            && network.packets == 0 && CorniceAssembly.contents(world, pos).equals(original),
                    "Permission rejection ran break events, mutated paid contents or wrote a block");

            field(world, "modificationAllowed").setBoolean(world, true);
            scope.cancel = true;
            require(!manager.destroyBlock(pos), "Fabric BEFORE cancellation was bypassed by partial breaking");
            require(scope.before == 1 && scope.canceled == 1 && scope.after == 0 && writes.isEmpty()
                            && network.packets == 27 && CorniceAssembly.contents(world, pos).equals(original),
                    "Canceled shared break mutated a component or emitted AFTER");
            require(field(world, "breakEvents").getInt(world) == 0 && field(world, "events").getInt(world) == 0,
                    "Canceled shared break emitted vanilla particles or destruction events");

            scope.cancel = false;
            require(manager.destroyBlock(pos), "Allowed partial breaking did not succeed through actual server manager");
            require(scope.before == 2 && scope.canceled == 1 && scope.after == 1,
                    "Allowed shared break did not fire exactly one BEFORE and original-part AFTER");
            require(network.packets == 27, "Allowed break repeated Fabric's canceled-neighbour resynchronization");
            require(CorniceAssembly.contents(world, pos).equals(new CorniceAssembly.Contents(List.of(retained), original.cover())),
                    "Breaking the selected moulding removed another paid cornice or ceiling skin");
            require(world.getBlockState(pos).getBlock() instanceof CorniceAssemblyBlock
                            && world.getBlockEntity(pos) == originalEntity && writes.isEmpty(),
                    "Partial breaking removed/replaced the shared owner instead of updating its attachment");
            require(field(world, "breakEvents").getInt(world) == 1
                            && field(world, "lastBreakRawId").getInt(world) == Block.getId(selected)
                            && field(world, "events").getInt(world) == 1,
                    "Partial breaking omitted/duplicated the original part's particles or destruction event");
            require(player.held.getCount() == 1 && player.held.is(Items.STICK), "Creative partial breaking changed its held item");
            require(states.get(pos.above()).is(Blocks.STONE) && states.get(pos.north()).is(Blocks.STONE)
                            && states.get(pos.west()).is(Blocks.STONE), "Partial breaking wrote a support or ceiling");
        } finally {
            active = null;
        }
        System.out.println("ERYDON_CORNICE_ASSEMBLY_BREAK_OK: actual server tryBreakBlock rejects permissions and Fabric BEFORE cancellation; 27 real Fabric cancellation-resync packets captured by a network sink; one original-part AFTER, particle and destruction event; other paid cornice/cover retained; four survival mining deltas follow the aimed original part");
    }

    private static void survivalDeltas(ServerLevel world, BlockPos pos, TestPlayer player, BlockState north,
                                       BlockState west, Field position) throws ReflectiveOperationException {
        player.creative = false;
        for (BlockState selected : List.of(north, west)) {
            boolean isNorth = selected == north;
            position.set(player, isNorth ? new Vec3(.65, .95, 1.5) : new Vec3(1.5, .95, .65));
            player.yaw = isNorth ? 180 : 90;
            player.fastPart = selected;
            for (boolean harvest : new boolean[]{false, true}) {
                player.harvestable = harvest ? selected : null;
                float expected = selected.getDestroyProgress(player, world, pos);
                player.lastSpeed = null; player.lastHarvest = null;
                float actual = world.getBlockState(pos).getDestroyProgress(player, world, pos);
                require(expected > 0 && Float.isFinite(actual) && Math.abs(actual - expected) < .0000001F
                                && player.lastSpeed == selected && player.lastHarvest == selected,
                        "Survival mining speed/harvest divisor used the carrier instead of the aimed original part");
            }
        }
        player.creative = true;
        player.harvestable = null;
        player.yaw = 180;
        position.set(player, new Vec3(.65, .95, 1.5));
    }

    private static void registerEvents() {
        if (registered) return;
        registered = true;
        // This probe precedes mod initializers: install the pinned Fabric cancellation router explicitly.
        new net.fabricmc.fabric.impl.event.interaction.InteractionEventsRouter().onInitialize();
        PlayerBlockBreakEvents.BEFORE.register((world, player, pos, state, entity) -> {
            Scope scope = scope(world, player, pos);
            if (scope == null) return true;
            require(state == scope.carrier && entity == scope.entity, "Fabric BEFORE did not receive the original shared carrier/entity");
            scope.before++;
            return !scope.cancel;
        });
        PlayerBlockBreakEvents.CANCELED.register((world, player, pos, state, entity) -> {
            Scope scope = scope(world, player, pos);
            if (scope == null) return;
            require(state == scope.carrier && entity == scope.entity, "Fabric cancellation lost the original shared carrier/entity");
            scope.canceled++;
        });
        PlayerBlockBreakEvents.AFTER.register((world, player, pos, state, entity) -> {
            Scope scope = scope(world, player, pos);
            if (scope == null) return;
            require(state == scope.selected && entity == null, "Fabric AFTER exposed the carrier rather than the removed original part");
            require(!CorniceAssembly.contents(world, pos).cornices().contains(scope.selected), "Fabric AFTER fired before the selected part was removed");
            scope.after++;
        });
    }

    private static Scope scope(Level world, net.minecraft.world.entity.player.Player player, BlockPos pos) {
        Scope scope = active;
        return scope != null && scope.world == world && scope.player == player && scope.pos.equals(pos) ? scope : null;
    }

    private static Field field(Object instance, String name) throws ReflectiveOperationException {
        Field field = instance.getClass().getDeclaredField(name); field.setAccessible(true); return field;
    }

    private static final class Scope {
        final ServerLevel world;
        final TestPlayer player;
        final BlockPos pos;
        final BlockState carrier, selected;
        final BlockEntity entity;
        boolean cancel;
        int before, canceled, after;
        Scope(ServerLevel world, TestPlayer player, BlockPos pos, BlockState carrier, BlockEntity entity, BlockState selected) {
            this.world = world; this.player = player; this.pos = pos; this.carrier = carrier; this.entity = entity; this.selected = selected;
        }
    }

    /** The real manager and final eye/rotation methods run; unrelated network/player storage stays absent. */
    private static final class TestPlayer extends ServerPlayer {
        ServerLevel fixture;
        ItemStack held;
        BlockState fastPart, harvestable, lastSpeed, lastHarvest;
        boolean creative = true;
        float yaw = 180;
        private TestPlayer() { super(null, null, null, null); }
        @Override public ServerLevel serverLevel() { return fixture; }
        @Override public Level level() { return fixture; }
        @Override public ItemStack getMainHandItem() { return held; }
        @Override public boolean blockActionRestricted(Level world, BlockPos pos, GameType mode) { return false; }
        @Override public boolean hasCorrectToolForDrops(BlockState state) { lastHarvest = state; return state == harvestable; }
        @Override public float getDestroySpeed(BlockState state) { lastSpeed = state; return state == fastPart ? 9 : .1F; }
        @Override public boolean isCreative() { return creative; }
        @Override public boolean isSpectator() { return false; }
        @Override public double getEyeY() { return .95; }
        @Override public float getViewXRot(float tickDelta) { return 0; }
        @Override public float getViewYRot(float tickDelta) { return yaw; }
    }

    /** Capture the pinned router's actual packet path without opening a socket or allocating player storage. */
    private static final class TestNetwork extends ServerGamePacketListenerImpl {
        int packets;
        private TestNetwork() { super(null, null, null, null); }
        @Override public void send(Packet<?> packet) {
            require(packet instanceof ClientboundBlockUpdatePacket, "Canceled shared break emitted an unexpected packet type");
            packets++;
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
