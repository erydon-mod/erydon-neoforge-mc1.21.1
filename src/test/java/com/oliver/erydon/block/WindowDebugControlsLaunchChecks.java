package com.oliver.erydon.block;

import com.oliver.erydon.util.BlockStateTagHelper;

import com.mojang.authlib.GameProfile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

import net.minecraft.world.item.DebugStickItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelAccessor;

import java.util.Map;

/** Exercise the actual mixed-in debug stick, including its remembered-property behaviour. */
public final class WindowDebugControlsLaunchChecks {
    private WindowDebugControlsLaunchChecks() { }

    public static void run(WindowFrenchGeorgianBlock french) throws Exception {
        var arch = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "window_debug_probe_arch"),
                new WindowArchBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
        var world = CorniceAssemblyLaunchChecks.world();
        var states = world.states;
        var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
        unsafeField.setAccessible(true);
        Player player = (Player) ((sun.misc.Unsafe) unsafeField.get(null)).allocateInstance(Player.class);
        player.level = world;
        var use = DebugStickItem.class.getDeclaredMethod("handleInteraction", net.minecraft.world.entity.player.Player.class, BlockState.class,
                LevelAccessor.class, BlockPos.class, boolean.class, ItemStack.class);
        use.setAccessible(true);
        for (Block block : new Block[]{french, arch}) {
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            String[] remembered = block == french ? new String[]{"", "piece", "sill", "hinge", "corner"}
                    : new String[]{"", "piece", "sill"};
            for (String stale : remembered) {
                states.put(BlockPos.ZERO, block.defaultBlockState());
                states.put(BlockPos.ZERO.above(), block.defaultBlockState());
                ItemStack stick = Items.DEBUG_STICK.getDefaultInstance();
                if (!stale.isEmpty()) {
                    var property = block.getStateDefinition().getProperty(stale);
                    // Retired names cannot be decoded into a typed property, so simulate a stale selection.
                    BlockStateTagHelper.selectProperty(stick, block,
                            property != null ? property : net.minecraft.world.level.block.state.properties.BooleanProperty.create(stale));
                }
                use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, false, stick);
                require(BlockStateTagHelper.debugProperty(stick, block).equals("glass"),
                        "Glass was not the first visible window control");
                world.modificationAllowed = false;
                var snapshot = Map.copyOf(states);
                use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                require(states.equals(snapshot), "Protected window was changed");
                world.modificationAllowed = true;
                use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                require(states.get(BlockPos.ZERO).getValue(WindowArchBlock.GLASS) == WindowArchBlock.Glass.TWO_WAY,
                        "First window control did not enable two-way glass");
                require(states.get(BlockPos.ZERO.above()).getValue(WindowArchBlock.GLASS) == WindowArchBlock.Glass.TWO_WAY,
                        "Glass control left the upper window behind");
                player.reverse = true;
                use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                require(states.get(BlockPos.ZERO.above()).getValue(WindowArchBlock.GLASS) == WindowArchBlock.Glass.NORMAL,
                        "Reverse failed to restore the complete window");
                player.reverse = false;
                use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                BlockState beforeFlip = states.get(BlockPos.ZERO);
                use.invoke(Items.DEBUG_STICK, player, beforeFlip, world, BlockPos.ZERO, true, stick);
                require(states.get(BlockPos.ZERO) == beforeFlip.setValue(WindowArchBlock.GLASS, WindowArchBlock.Glass.TWO_WAY_REVERSED),
                        "Changing the coated side must leave all other settings intact");
                use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                require(states.get(BlockPos.ZERO) == beforeFlip.setValue(WindowArchBlock.GLASS, WindowArchBlock.Glass.NORMAL),
                        "The third glass change must restore clear glass");
                if (block == french) {
                    use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, false, stick);
                    require(BlockStateTagHelper.debugProperty(stick, block).equals("sill_side"),
                            "Sill side did not follow the glass control");
                    use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                    require(states.get(BlockPos.ZERO).getValue(WindowFrenchGeorgianBlock.SILL_SIDE)
                                    == WindowFrenchGeorgianBlock.SillSide.INWARD,
                            "The sill control did not select inward");
                    use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                    require(states.get(BlockPos.ZERO).getValue(WindowFrenchGeorgianBlock.SILL_SIDE)
                                    == WindowFrenchGeorgianBlock.SillSide.NONE,
                            "The existing sill-side control did not reach none after inward");
                } else {
                    use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, false, stick);
                    require(BlockStateTagHelper.debugProperty(stick, block).equals("sill_enabled"),
                            "Arch sill visibility did not follow the glass control");
                    use.invoke(Items.DEBUG_STICK, player, states.get(BlockPos.ZERO), world, BlockPos.ZERO, true, stick);
                    require(!states.get(BlockPos.ZERO).getValue(WindowArchBlock.SILL_ENABLED),
                            "Arch sill control did not disable the sill");
                }
            }
        }
        ItemStack ordinaryStick = Items.DEBUG_STICK.getDefaultInstance();
        BlockState ordinary = Blocks.OAK_STAIRS.defaultBlockState();
        states.put(BlockPos.ZERO, ordinary);
        use.invoke(Items.DEBUG_STICK, player, ordinary, world, BlockPos.ZERO, false, ordinaryStick);
        require(BlockStateTagHelper.debugProperty(ordinaryStick, ordinary.getBlock())
                        .equals(ordinary.getBlock().getStateDefinition().getProperties().iterator().next().getName()),
                "An unrelated block's debug controls changed");
        System.out.println("ERYDON_WINDOW_DEBUG_CONTROLS_OK glass=first sillControls=second noSill=bothWindows staleInternal=reset unrelated=preserved");
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
    private static final class Player extends ServerPlayer {
        ServerLevel level;
        @Override public ServerLevel serverLevel() { return level; }
        @Override public boolean mayBuild() { return true; }
        private Player(MinecraftServer server, ServerLevel world, GameProfile profile) { super(server, world, profile, net.minecraft.server.level.ClientInformation.createDefault()); }
        @Override public boolean canUseGameMasterBlocks() { return true; }
        boolean reverse;
        @Override public boolean isSecondaryUseActive() { return reverse; }
        @Override public void displayClientMessage(Component message, boolean overlay) { }
        @Override public void sendSystemMessage(Component message, boolean overlay) { }
    }
}
