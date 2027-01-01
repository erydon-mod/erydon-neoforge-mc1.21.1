package com.oliver.erydon.block;

import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Actual Minecraft face-visibility checks; exits before client/window/world initialization. */
public final class DiaphanesJoinLaunchProbe implements PreLaunchEntrypoint {
    private static final List<String> MATERIALS = List.of("borealis", "gelastrum", "mielonyx", "selenephos");

    @Override public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            run();
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run() throws Exception {
        Path source = Path.of(System.getProperty("erydon.diaphanes.sourceRoot"));
        String registrations = Files.readString(source.resolve("src/main/java/com/oliver/erydon/ModBlocks.java"));
        List<Block> cubes = new ArrayList<>();
        List<BlockState> controls = new ArrayList<>(List.of(Blocks.AIR.defaultBlockState(),
                Blocks.GLASS.defaultBlockState(), Blocks.STONE.defaultBlockState()));
        for (String material : MATERIALS) {
            String name = material + "_diaphanes";
            Pattern registration = Pattern.compile("registerBlock\\(\"" + name + "_block\",\\s*"
                    + "new DiaphanesBlock\\(AbstractBlock.Settings.copy\\("
                    + name.toUpperCase(java.util.Locale.ROOT) + "\\)\\)\\)");
            require(registration.matcher(registrations).find(), "Production registration lost Diaphanes culling: " + name);
            cubes.add(register(name + "_block", new DiaphanesBlock(Block.Properties.ofFullCopy(Blocks.GLASS_PANE))));
            controls.addAll(register(name, new IronBarsBlock(Block.Properties.ofFullCopy(Blocks.GLASS_PANE)))
                    .getStateDefinition().getPossibleStates());
            controls.addAll(register(name + "_slab", new SlabBlock(Block.Properties.ofFullCopy(Blocks.GLASS_PANE)))
                    .getStateDefinition().getPossibleStates());
            controls.addAll(register(name + "_layer", new LayerBlock(Block.Properties.ofFullCopy(Blocks.GLASS_PANE)))
                    .getStateDefinition().getPossibleStates());
            controls.addAll(register(name + "_layer_vertical", new LayerVerticalTranslucentBlock(Block.Properties.ofFullCopy(Blocks.GLASS_PANE)))
                    .getStateDefinition().getPossibleStates());
        }
        Block baseline = register("generic_control", new Block(Block.Properties.ofFullCopy(Blocks.GLASS_PANE)));
        View view = new View();
        int hidden = 0, retained = 0, thinControls = 0;
        for (Block cube : cubes) {
            BlockState state = cube.defaultBlockState();
            for (BlockPos pos : List.of(new BlockPos(15, 64, 15), new BlockPos(-16, 64, -16))) {
                for (Direction direction : Direction.values()) {
                    view.states.clear(); view.states.put(pos, state); view.states.put(pos.relative(direction), state);
                    require(!Block.shouldRenderFace(state, view, pos, direction, pos.relative(direction)),
                            "Shared Diaphanes face remained: " + cube + " " + direction);
                    require(!Block.shouldRenderFace(state, view, pos.relative(direction), direction.getOpposite(), pos),
                            "Reverse shared Diaphanes face remained");
                    hidden += 2;
                    for (Block other : cubes) if (other != cube) {
                        view.states.put(pos.relative(direction), other.defaultBlockState());
                        require(Block.shouldRenderFace(state, view, pos, direction, pos.relative(direction)),
                                "Different Diaphanes materials became invisible");
                        retained++;
                    }
                    for (BlockState neighbor : controls) {
                        view.states.put(pos.relative(direction), neighbor);
                        boolean expected = Block.shouldRenderFace(baseline.defaultBlockState(), view, pos,
                                direction, pos.relative(direction));
                        require(Block.shouldRenderFace(state, view, pos, direction, pos.relative(direction)) == expected,
                                "Thin/foreign interface changed: " + neighbor + " " + direction);
                        thinControls++;
                    }
                }
                require(state.getCollisionShape(view, pos).toAabbs().equals(
                                baseline.defaultBlockState().getCollisionShape(view, pos).toAabbs())
                                && state.getVisualShape(view, pos, CollisionContext.empty()).toAabbs().equals(
                                baseline.defaultBlockState().getVisualShape(view, pos, CollisionContext.empty()).toAabbs()),
                        "Diaphanes collision/camera behaviour changed");
                require(state.propagatesSkylightDown(view, pos) == baseline.defaultBlockState().propagatesSkylightDown(view, pos)
                                && state.getShadeBrightness(view, pos)
                                == baseline.defaultBlockState().getShadeBrightness(view, pos),
                        "Diaphanes light propagation/AO policy changed");
            }
            panel(view, state, 30);
            panel(view, baseline.defaultBlockState(), 54);
        }
        System.out.println("ERYDON_DIAPHANES_JOINS_OK: " + hidden + " hidden reciprocal faces, " + retained
                + " retained material boundaries, " + thinControls + " thin/foreign controls;"
                + " 3x3 panels: 54 -> 30 visible cube faces, unchanged outer geometry/camera/AO/transparency");
    }

    private static Block register(String path, Block block) {
        Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon_diaphanes_probe", path), block);
        block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        return block;
    }

    private static void panel(View view, BlockState state, int expected) {
        view.states.clear();
        for (int x = 0; x < 3; x++) for (int y = 0; y < 3; y++) {
            view.states.put(new BlockPos(x + 14, y + 64, 15), state);
        }
        int faces = 0;
        for (BlockPos pos : List.copyOf(view.states.keySet())) for (Direction side : Direction.values()) {
            if (Block.shouldRenderFace(state, view, pos, side, pos.relative(side))) faces++;
        }
        require(faces == expected, "3x3 panel face budget: expected " + expected + ", got " + faces);
    }

    private static final class View implements BlockGetter {
        final Map<BlockPos, BlockState> states = new HashMap<>();
        @Override public BlockEntity getBlockEntity(BlockPos pos) { return null; }
        @Override public BlockState getBlockState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
