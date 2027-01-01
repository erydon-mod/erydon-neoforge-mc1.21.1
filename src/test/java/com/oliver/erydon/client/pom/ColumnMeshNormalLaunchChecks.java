package com.oliver.erydon.client.pom;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import net.caffeinemc.mods.sodium.client.model.quad.properties.ModelQuadOrientation;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.parameters.AlphaCutoffParameter;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.ChunkVertexEncoder;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadView;
import net.irisshaders.iris.vertices.sodium.terrain.BlockContextHolder;
import net.irisshaders.iris.vertices.sodium.terrain.FormatAnalyzer;
import net.irisshaders.iris.vertices.sodium.terrain.XHFPTerrainVertex;
import net.irisshaders.iris.vertices.NormI8;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.Direction;
import org.lwjgl.system.MemoryUtil;

import java.lang.reflect.Proxy;
import java.util.Arrays;

/** Actual Fabric-woven renderer hooks, with no Minecraft window or OpenGL context. */
public final class ColumnMeshNormalLaunchChecks {
    private static final float[][] NORMALS = {{-.6f, 0, -.8f}, {0, .6f, -.8f}, {.6f, 0, -.8f}, {0, -.6f, -.8f}};
    private ColumnMeshNormalLaunchChecks() { }

    public static void run() throws Exception {
        // Transformation must validate the real WrapOperation signature even though this check never renders terrain.
        Class.forName("net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer", false,
                ColumnMeshNormalLaunchChecks.class.getClassLoader());
        require(ColumnMeshNormalFormat.supported(), "Pinned normal layout guard rejected the actual renderer");
        require(ColumnMeshNormalFormat.supportsTangents(), "Pinned tangent layout guard rejected the actual renderer");
        require(InlaySubstrateTransport.rendererSupported(), "Pinned renderer versions must enable the woven hooks");
        BlockState part = Blocks.GLOWSTONE.defaultBlockState();
        Object2IntOpenHashMap<BlockState> ids = new Object2IntOpenHashMap<>(); ids.put(part, 654);
        BlockContextHolder holder = new BlockContextHolder();
        var settings = net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings.INSTANCE;
        var oldIds = settings.getBlockStateIds();
        settings.setBlockStateIds(ids);
        holder.setBlockData(321, (byte) 1, (byte) 37, 0, 0, 0);
        XHFPTerrainVertex encoder = new XHFPTerrainVertex(20, 24, 28, 32, 36); encoder.iris$setContextHolder(holder);
        Material material = new Material(null, AlphaCutoffParameter.ZERO, true);
        long memory = MemoryUtil.nmemAlloc(144);
        int cases = 0;
        try {
            optionalLayouts(holder, memory, material, part);
            flatProjectionCalibration(encoder, memory, material);
            for (ModelQuadOrientation order : ModelQuadOrientation.values()) {
                ChunkVertexEncoder.Vertex[] vertices = vertices(order);
                byte[] baseline = write(encoder, memory, material, vertices);
                require(MemoryUtil.memGetInt(memory + 20) == ((322 << 1) | 1)
                        && MemoryUtil.memGetByte(memory + 35) == 37, "Iris context payload fixture is invalid");
                int previous;
                for (int tag : columnTags()) {
                    previous = push(quad(tag), vertices, order);
                    try {
                        byte[] actual = write(encoder, memory, material, vertices);
                        unchanged(baseline, actual, false, tangentFrame(tag));
                        normals(memory, order);
                        if (tangentFrame(tag)) for (int vertex=0;vertex<4;vertex++) {
                            float[] normal=NORMALS[order.getVertexIndex(vertex)];
                            require((MemoryUtil.memGetInt(memory+vertex*36L+24) & 0xffff0000)==IrisTerrainFixture.tangent(ColumnMeshTangentFrame.pack(
                                    ColumnMeshNormalTransport.projectionFace(tag),NormI8.pack(normal[0],normal[1],normal[2],0))),
                                    "Woven tangent order/packing differs from the projection frame");
                        }
                        require(!Arrays.equals(baseline, actual), "Actual woven Iris return hook did not override column tag " + tag);
                    } finally { ColumnMeshNormalTransport.restore(previous); }
                }
                require(!ColumnMeshNormalTransport.hasScope(), "Successful write leaked a normal scope");
                for (int tag : new int[]{0, 0x0DAE0000, 0x0DAEFFFF, 0x0DAF0000, 0x434E4300}) {
                    previous = push(quad(tag), vertices, order);
                    try { require(Arrays.equals(baseline, write(encoder, memory, material, vertices)), "Foreign draw changed: " + tag); }
                    finally { ColumnMeshNormalTransport.restore(previous); }
                }
                BlockState oldPart = CornicePartMaterialTransport.push(part);
                previous = push(quad(ColumnMeshNormalTransport.tag(Direction.EAST)), vertices, order);
                try {
                    unchanged(baseline, write(encoder, memory, material, vertices), true);
                    normals(memory, order);
                    for (int vertex = 0; vertex < 4; vertex++) require(MemoryUtil.memGetInt(memory + vertex * 36L + 20) == ((655 << 1) | 1)
                                    && MemoryUtil.memGetByte(memory + vertex * 36L + 35) == 15,
                            "Column normals must coexist with the existing cornice material/luminance payload");
                } finally {
                    ColumnMeshNormalTransport.restore(previous);
                    CornicePartMaterialTransport.restore(oldPart);
                }
                previous = push(quad(ColumnMeshNormalTransport.tag(Direction.WEST)), vertices, order);
                boolean failed = false;
                try { encoder.write(memory, material.bits(), null, 7); }
                catch (NullPointerException expected) { failed = true; }
                finally { ColumnMeshNormalTransport.restore(previous); }
                require(failed && !ColumnMeshNormalTransport.hasScope(), "Exceptional encoder exit leaked a payload");
                require(Arrays.equals(baseline, write(encoder, memory, material, vertices)), "Failed column draw contaminated the next ordinary draw");
                cases++;
            }
        } finally { settings.setBlockStateIds(oldIds); MemoryUtil.nmemFree(memory); }
        System.out.println("ERYDON_COLUMN_NORMAL_WOVEN_OK orders=" + cases
                + " columnTags=7 optionalLayouts=15 nativeStride=36 tangentOffset=26 flatDirectionCalibrations=12 normalOffset=24 foreignTags=5 entity20=preserved luminance35=preserved exceptionCleanup=pass");
    }

    /** Test each nonempty layout that Iris builds from the shader's attribute requests. */
    private static void optionalLayouts(BlockContextHolder holder, long memory, Material material, BlockState part) {
        var order = ModelQuadOrientation.NORMAL;
        var vertices = vertices(order);
        for (int mask = 1; mask < 16; mask++) {
            boolean id = (mask & 1) != 0, normal = (mask & 2) != 0, uv = (mask & 4) != 0, mid = (mask & 8) != 0;
            var format = FormatAnalyzer.createFormat(id, normal, uv, mid);
            int stride = format.getVertexFormat().getStride();
            require(stride == 20 + Integer.bitCount(mask) * 4, "Unexpected Iris stride for layout " + mask);
            var encoder = (XHFPTerrainVertex) format.getEncoder();
            encoder.iris$setContextHolder(holder);
            MemoryUtil.memSet(memory, 0xA7, 144);
            encoder.write(memory, material.bits(), vertices, 7);
            var expected = MemoryUtil.memByteBuffer(memory, 144);
            for (int i = 0; i < 4; i++) {
                int at = i * stride;
                if (id) expected.putInt(at + 20, (655 << 1) | 1);
                if (mid) expected.put(at + stride - 1, (byte) part.getLightEmission());
                if (normal) {
                    float[] n = NORMALS[i];
                    expected.putShort(at + (id ? 24 : 20), (short) IrisTerrainFixture.normal(n[0], n[1], n[2]));
                }
            }
            byte[] reference = new byte[144];
            expected.get(reference);
            MemoryUtil.memSet(memory, 0xA7, 144);
            BlockState previousPart = CornicePartMaterialTransport.push(part);
            int previous = push(quad(ColumnMeshNormalTransport.tag()), vertices, order);
            try {
                require(encoder.write(memory, material.bits(), vertices, 7) == memory + 4L * stride,
                        "Wrong end pointer for layout " + mask);
            } finally {
                ColumnMeshNormalTransport.restore(previous);
                CornicePartMaterialTransport.restore(previousPart);
            }
            for (int i = 0; i < reference.length; i++) require(MemoryUtil.memGetByte(memory + i) == reference[i],
                    "Unexpected byte " + i + " in layout " + mask);
        }
    }

    private static boolean tangentFrame(int tag) {
        Direction plane=ColumnMeshNormalTransport.projectionFace(tag);
        if(plane==null)return false;
        for(float[] n:NORMALS)if(ColumnMeshTangentFrame.pack(plane,NormI8.pack(n[0],n[1],n[2],0))==0)return false;
        return true;
    }

    /** Byte-for-byte handedness calibration against the actual pinned Iris writer, not a duplicated sign formula. */
    private static void flatProjectionCalibration(XHFPTerrainVertex encoder,long memory,Material material) {
        for(Direction face:Direction.values())for(ModelQuadOrientation order:ModelQuadOrientation.values()) {
            float[][] points=switch(face) {
                case UP->new float[][]{{0,1,0},{0,1,1},{1,1,1},{1,1,0}};
                case DOWN->new float[][]{{0,0,1},{0,0,0},{1,0,0},{1,0,1}};
                case NORTH->new float[][]{{1,1,0},{1,0,0},{0,0,0},{0,1,0}};
                case SOUTH->new float[][]{{0,1,1},{0,0,1},{1,0,1},{1,1,1}};
                case WEST->new float[][]{{0,1,0},{0,0,0},{0,0,1},{0,1,1}};
                case EAST->new float[][]{{1,1,1},{1,0,1},{1,0,0},{1,1,0}};
            };
            float[][] normals=new float[4][3];ChunkVertexEncoder.Vertex[] vertices=new ChunkVertexEncoder.Vertex[4];
            for(int i=0;i<4;i++) {
                normals[i][0]=face.getStepX();normals[i][1]=face.getStepY();normals[i][2]=face.getStepZ();
                float[] p=points[order.getVertexIndex(i)];var v=vertices[i]=new ChunkVertexEncoder.Vertex();
                v.x=p[0];v.y=p[1];v.z=p[2];v.color=-1;v.light=0x00F000A0;
                v.u=switch(face){case NORTH->1-v.x;case SOUTH,UP,DOWN->v.x;case WEST->v.z;case EAST->1-v.z;};
                v.v=switch(face){case UP->v.z;case DOWN->1-v.z;default->1-v.y;};
            }
            byte[] original=write(encoder,memory,material,vertices);
            int previous=push(quad(ColumnMeshNormalTransport.tag(face),normals),vertices,order);
            try {require(Arrays.equals(original,write(encoder,memory,material,vertices)),
                    "Projection frame changed the actual flat Iris axis/handedness/payload: "+face+" "+order);}
            finally {ColumnMeshNormalTransport.restore(previous);}
        }
    }

    private static int[] columnTags() {
        int[] tags = new int[7]; tags[0] = ColumnMeshNormalTransport.tag();
        for (Direction face : Direction.values()) {
            int tag = ColumnMeshNormalTransport.tag(face);
            require(ColumnMeshNormalTransport.projectionFace(tag) == face, "Column source plane did not round-trip");
            tags[face.get3DDataValue() + 1] = tag;
        }
        return tags;
    }

    private static byte[] write(XHFPTerrainVertex encoder, long memory, Material material, ChunkVertexEncoder.Vertex[] vertices) {
        MemoryUtil.memSet(memory, 0xA7, 144);
        require(encoder.write(memory, material.bits(), vertices, 7) == memory + 144, "Actual Iris writer changed stride");
        byte[] data = new byte[144]; MemoryUtil.memByteBuffer(memory, 144).get(data); return data;
    }

    private static void unchanged(byte[] before, byte[] after, boolean part) {
        unchanged(before, after, part, false);
    }

    private static void unchanged(byte[] before, byte[] after, boolean part, boolean tangent) {
        for (int offset = 0; offset < 144; offset++) {
            int field = offset % 36;
            if (field >= 24 && field < 26 || tangent && field >= 26 && field < 28
                    || part && (field == 20 || field == 21 || field == 35)) continue;
            require(before[offset] == after[offset], "Woven column hook changed unrelated byte " + offset);
        }
    }

    private static void normals(long memory, ModelQuadOrientation order) {
        for (int vertex = 0; vertex < 4; vertex++) {
            float[] n = NORMALS[order.getVertexIndex(vertex)];
            require((MemoryUtil.memGetInt(memory + vertex * 36L + 24) & 65535) == IrisTerrainFixture.normal(n[0], n[1], n[2]),
                    "Woven normal order/packing differs at " + vertex + "/" + order);
        }
    }

    private static int push(QuadView quad, Object vertices, ModelQuadOrientation order) {
        return ColumnMeshNormalTransport.push(quad, vertices, order.getVertexIndex(0), order.getVertexIndex(1),
                order.getVertexIndex(2), order.getVertexIndex(3));
    }

    private static ChunkVertexEncoder.Vertex[] vertices(ModelQuadOrientation order) {
        float[][] corners = {{0, 0, 0, 0, 1}, {0, 1, 0, 0, 0}, {1, 1, 0, 1, 0}, {1, 0, 0, 1, 1}};
        ChunkVertexEncoder.Vertex[] vertices = new ChunkVertexEncoder.Vertex[4];
        for (int i = 0; i < 4; i++) {
            float[] p = corners[order.getVertexIndex(i)];
            var vertex = vertices[i] = new ChunkVertexEncoder.Vertex();
            vertex.x = p[0]; vertex.y = p[1]; vertex.z = p[2]; vertex.u = p[3]; vertex.v = p[4];
            vertex.color = -1; vertex.light = 0x00F000A0;
        }
        return vertices;
    }

    private static QuadView quad(int tag) { return quad(tag, NORMALS); }

    private static QuadView quad(int tag, float[][] normals) {
        return (QuadView) Proxy.newProxyInstance(QuadView.class.getClassLoader(), new Class<?>[]{QuadView.class},
                (proxy, method, args) -> switch (method.getName()) {
                    case "tag" -> tag;
                    case "hasNormal" -> true;
                    case "normalX" -> normals[(int) args[0]][0];
                    case "normalY" -> normals[(int) args[0]][1];
                    case "normalZ" -> normals[(int) args[0]][2];
                    default -> throw new AssertionError("Unexpected normal fixture access: " + method.getName());
                });
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
