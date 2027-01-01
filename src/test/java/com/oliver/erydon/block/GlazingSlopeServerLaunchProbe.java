package com.oliver.erydon.block;

import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.EmptyBlockGetter;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/** Dedicated-server smoke proof; exits before creating a server, world, window or save. */
public final class GlazingSlopeServerLaunchProbe implements PreLaunchEntrypoint {
    private static final List<String> SHAPES = List.of(
            "straight", "inner_left", "inner_right", "outer_left", "outer_right");

    @Override public void onPreLaunch() {
        try {
            require(FabricLoader.getInstance().getEnvironmentType() == EnvType.SERVER,
                    "Glazing server probe must run through KnotServer");
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            run();
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    public static void run() throws Exception {
        for (Class<?> type : List.of(GlazingSlopeGeometry.class, GlazingSlopeGeometry.Template.class,
                GlazingSlopeGeometry.Profile.class, GlazingSlopeBlock.class, GlazingShallowSlopeBlock.class)) {
            assertNoClientReference(type);
        }
        Block[] blocks = {
                new GlazingSlopeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS)),
                new GlazingShallowSlopeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS), GlazingShallowSlopeBlock.Variant.LOWER),
                new GlazingShallowSlopeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS), GlazingShallowSlopeBlock.Variant.UPPER)
        };
        int poses = 0, blockShapes = 0, shallowHalfAliases = 0;
        for (GlazingSlopeGeometry.Profile profile : GlazingSlopeGeometry.Profile.values()) {
            Block block = blocks[profile.ordinal()];
            List<Half> halves = profile == GlazingSlopeGeometry.Profile.STANDARD
                    ? List.of(Half.BOTTOM, Half.TOP) : List.of(Half.BOTTOM);
            for (Direction facing : Direction.Plane.HORIZONTAL) for (String corner : SHAPES) for (Half half : halves) {
                List<GlazingSlopeGeometry.Face> faces = GlazingSlopeGeometry.faces(profile, facing, corner, half);
                VoxelShape shape = GlazingSlopeGeometry.shape(profile, facing, corner, half);
                require(!faces.isEmpty() && !shape.isEmpty(), "Empty server glazing geometry: " + profile + " " + corner);
                require(faces == GlazingSlopeGeometry.faces(profile, facing, corner, half), "Faces were not cached");
                require(shape == GlazingSlopeGeometry.shape(profile, facing, corner, half), "Shape was not cached");
                var boxes = shape.toAabbs();
                var expectedBoxes = shape.toAabbs();
                var bounds = shape.bounds();
                require(!boxes.isEmpty() && boxes != expectedBoxes, "Shape boxes must be fresh mutable lists");
                boxes.clear();
                require(shape.toAabbs().equals(expectedBoxes) && shape.bounds().equals(bounds),
                        "Mutating returned boxes changed the cached geometry");
                for (var face : faces) for (var vertex : face.vertices()) {
                    require(Double.isFinite(vertex.x()) && Double.isFinite(vertex.y()) && Double.isFinite(vertex.z())
                                    && Double.isFinite(vertex.u()) && Double.isFinite(vertex.v()),
                            "Non-finite server glazing vertex");
                }
                BlockState state = block.defaultBlockState().setValue(GlazingSlopeBlock.FACING, facing).setValue(GlazingSlopeBlock.HALF, half);
                state = profile == GlazingSlopeGeometry.Profile.STANDARD
                        ? state.setValue(GlazingSlopeBlock.SHAPE, GlazingSlopeBlock.SlopeShape.valueOf(corner.toUpperCase(Locale.ROOT)))
                        : state.setValue(GlazingShallowSlopeBlock.SHAPE, GlazingShallowSlopeBlock.SlopeShape.valueOf(corner.toUpperCase(Locale.ROOT)));
                require(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()) == shape,
                        "Block outline did not use the common cached geometry");
                require(state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()) == shape,
                        "Block collision did not use the common cached geometry");
                blockShapes += 2;
                if (profile != GlazingSlopeGeometry.Profile.STANDARD) {
                    require(faces == GlazingSlopeGeometry.faces(profile, facing, corner, Half.TOP), "Shallow HALF duplicated faces");
                    require(shape == GlazingSlopeGeometry.shape(profile, facing, corner, Half.TOP), "Shallow HALF duplicated shapes");
                    BlockState legacy = state.setValue(GlazingSlopeBlock.HALF, Half.TOP);
                    require(legacy.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()) == shape
                                    && legacy.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO, CollisionContext.empty()) == shape,
                            "Legacy shallow HALF changed the registered section");
                    shallowHalfAliases++;
                }
                poses++;
            }
        }
        require(poses == 80 && blockShapes == 160 && shallowHalfAliases == 40, "Incomplete dedicated-server pose matrix");
        System.out.println("ERYDON_GLAZING_SERVER_OK poses=" + poses + " blockShapeChecks=" + blockShapes
                + " shallowHalfAliases=" + shallowHalfAliases);
    }

    private static void assertNoClientReference(Class<?> type) throws Exception {
        String resource = "/" + type.getName().replace('.', '/') + ".class";
        try (var stream = type.getResourceAsStream(resource)) {
            require(stream != null, "Missing probe class bytes: " + resource);
            String bytes = new String(stream.readAllBytes(), StandardCharsets.ISO_8859_1);
            require(!bytes.contains("net/minecraft/client/") && !bytes.contains("net/fabricmc/fabric/api/renderer/"),
                    "Client-only reference in common glazing class: " + type.getName());
        }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
