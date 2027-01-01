package com.oliver.erydon.client.model;

import com.oliver.erydon.block.ColumnBlock;
import com.oliver.erydon.block.DoubleCircularColumnBlock;
import net.fabricmc.fabric.api.renderer.v1.material.RenderMaterial;
import net.fabricmc.fabric.api.renderer.v1.mesh.Mesh;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static com.oliver.erydon.block.DoubleCircularColumnBlock.*;
import static com.oliver.erydon.client.model.DoubleColumnShaft.*;
import static com.oliver.erydon.client.model.DoubleColumnMeshLaunchChecks.require;

/** Exercise the actual cached meshes, including the exposed end after an edit. */
final class DoubleColumnShaftChecks {
    static void run(DoubleColumnShaft shaft, DoubleCircularColumnBlock block) {
        require(shaft != null, "Native Sodium FRAPI shaft did not prepare variants automatically");
        checkTerrainFormat();
        int[] counts = new int[4];
        for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
            List<Face> full = read(shaft.mesh(x, z, 0));
            for (int mask = 0; mask < 4; mask++) {
                Mesh mesh = shaft.mesh(x, z, mask);
                require(mesh == shaft.mesh(x, z, mask), "Rebuilt a shaft variant during emission");
                List<Face> actual = read(mesh);
                counts[mask] += actual.size();
                // Compare in emission order, including all vertex data, lighting and CTM metadata.
                int kept = 0;
                Map<Edge, Integer> edges = new HashMap<>();
                for (Face face : full) {
                    if (kept < actual.size() && face.equals(actual.get(kept))) {
                        kept++;
                        continue;
                    }
                    int end = face.y(0) == 0 ? BELOW : ABOVE;
                    require((mask & end) != 0, "Removed an exposed end");
                    double area = 0;
                    for (int i = 0; i < 4; i++) {
                        float u = face.x(i), v = face.z(i);
                        require(face.y(i) == (end == BELOW ? 0 : 1), "Removed a side");
                        require(Math.hypot(x + (double) u - 1, z + (double) v - 1) < 0.625, "Removed an outer flute");
                        int next = (i + 1) % 4;
                        area += (double)u * face.z(next) - (double)v * face.x(next);
                        edges.merge(new Edge(u, v, face.x(next), face.z(next)), 1, Integer::sum);
                    }
                    require(end == BELOW ? area > 0 : area < 0, "Unexpected cap winding");
                }
                require(kept == actual.size(), "Changed or reordered a retained shaft face");
                if (mask == (BELOW | ABOVE)) {
                    // Compare the exact float boundaries. Internal edges of each tessellation
                    // cancel in pairs. The two opposing perimeters must then cancel too.
                    require(!edges.isEmpty(), "No hidden faces");
                    edges.forEach((edge, n) -> require(n.equals(edges.get(edge.reverse())),
                            "Unmatched cap boundary " + edge));
                }
            }
        }
        require(Arrays.equals(counts, new int[]{416, 346, 346, 276}), "Unexpected shaft counts " + Arrays.toString(counts));
        checkNeighbours(block);
        System.out.println("ERYDON_COLUMN_SHAFT_OK slots=" + Arrays.toString(counts) + " paired=true partialRows=true");
    }

    private static void checkTerrainFormat() {
        var settings = net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings.INSTANCE;
        var original = settings.getVertexFormat();
        boolean pendingReload = settings.isReloadRequired();
        try {
            settings.setVertexFormat(net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats.COMPACT);
            require(standardTerrainFormat(), "Standard terrain excluded with Iris installed");
            settings.setVertexFormat(net.irisshaders.iris.vertices.sodium.terrain.FormatAnalyzer.createFormat(true, true, true, true));
            require(!standardTerrainFormat(), "Shader terrain lost full geometry");
            settings.setVertexFormat(net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkMeshFormats.COMPACT);
            require(standardTerrainFormat(), "Stale shader format after disabling shaders");
        } finally {
            settings.setVertexFormat(original);
            if (!pendingReload) settings.clearReloadRequired();
        }
    }

    private record Edge(float x1, float z1, float x2, float z2) {
        Edge reverse() { return new Edge(x2, z2, x1, z1); }
    }

    private record Face(List<Integer> words, RenderMaterial material,
                        Direction cull, Direction light,
                        Direction nominal, int tag, int tint) {
        float x(int i) { return Float.intBitsToFloat(words.get(i * QuadView.VANILLA_VERTEX_STRIDE)); }
        float y(int i) { return Float.intBitsToFloat(words.get(i * QuadView.VANILLA_VERTEX_STRIDE + 1)); }
        float z(int i) { return Float.intBitsToFloat(words.get(i * QuadView.VANILLA_VERTEX_STRIDE + 2)); }
    }

    private static List<Face> read(Mesh mesh) {
        List<Face> result = new ArrayList<>();
        mesh.forEach(quad -> {
            int[] data = new int[QuadView.VANILLA_QUAD_STRIDE];
            quad.toVanilla(data, 0);
            result.add(new Face(Arrays.stream(data).boxed().toList(), quad.material(), quad.cullFace(),
                    quad.lightFace(), quad.nominalFace(), quad.tag(), quad.colorIndex()));
        });
        return result;
    }

    private static void checkNeighbours(DoubleCircularColumnBlock block) {
        Map<BlockPos, BlockState> cells = new HashMap<>();
        BlockAndTintGetter view = (BlockAndTintGetter) Proxy.newProxyInstance(
                BlockAndTintGetter.class.getClassLoader(), new Class<?>[]{BlockAndTintGetter.class},
                (proxy, method, args) -> {
                    if (method.getName().equals("getBlockState"))
                        return cells.getOrDefault(args[0], Blocks.AIR.defaultBlockState());
                    throw new AssertionError("Unexpected terrain query: " + method.getName());
                });
        BlockState shaft = block.defaultBlockState().setValue(SECTION, Section.SHAFT);
        BlockState other = new DoubleCircularColumnBlock(BlockBehaviour.Properties.of())
                .defaultBlockState().setValue(SECTION, Section.SHAFT);
        for (int y : new int[]{-17, -16, -15, -1, 0, 1, 14, 15, 16}) {
            BlockPos root = new BlockPos(-1, y, 15);
            cells.clear();
            for (int dy = -1; dy <= 1; dy++) {
                for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                    cells.put(root.offset(x, dy, z), shaft.setValue(X, x).setValue(Z, z));
                }
            }
            int mask = (Math.floorMod(y, 16) == 0 ? 0 : BELOW)
                    | (Math.floorMod(y, 16) == 15 ? 0 : ABOVE);
            for (int x = 0; x < 2; x++) for (int z = 0; z < 2; z++) {
                BlockPos pos = root.offset(x, 0, z);
                BlockState state = cells.get(pos);
                require(hiddenEnds(view, state, pos) == mask, "Incorrect section boundary at " + pos);
                require(terrainMask(view, state, pos, null, null) == 0, "Preview lost its end caps");
                require(hiddenEnds(view, state.setValue(SECTION, Section.CAPITAL_LOWER)
                        .setValue(CAPITAL, ColumnBlock.CapitalStyle.NONE), pos) == 0, "Culled a pillar-style capital");
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos edit = root.offset(1 - x, dy, 1 - z);
                    BlockState original = cells.get(edit);
                    int expected = dy == 0 ? 0 : mask & (dy < 0 ? ABOVE : BELOW);
                    for (BlockState replacement : List.of(Blocks.AIR.defaultBlockState(),
                            other.setValue(X, 1 - x).setValue(Z, 1 - z), original.setValue(SECTION, Section.BASE_UPPER),
                            original.setValue(CAPITAL, ColumnBlock.CapitalStyle.NONE),
                            original.setValue(BASE, ColumnBlock.BaseStyle.NARROW), original.setValue(X, x), original.setValue(Z, z))) {
                        cells.put(edit, replacement);
                        require(hiddenEnds(view, state, pos) == expected, "Hidden end after a partial edit at " + edit);
                    }
                    cells.put(edit, original);
                    require(hiddenEnds(view, state, pos) == mask, "Stale end after restoring a row");
                }
            }
        }
    }
}
