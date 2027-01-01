package com.oliver.erydon.client.model;

import com.google.gson.JsonParser;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.renderer.block.model.BlockModel;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.joml.Vector3f;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Exercise the packaged sparse replacements against Minecraft's actual quad baker. */
final class SurfaceMeshLaunchChecks {
    private SurfaceMeshLaunchChecks() { }

    static void run() throws IOException {
        var plans = JsonParser.parseString(new String(resource("meshes/surfaces/standard.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        require(plans.size() > 0, "Missing standard surface templates");
        int regions = 0;
        for (var entry : plans.entrySet()) {
            String path = entry.getKey();
            var plan = entry.getValue().getAsJsonObject();
            byte[] bytes = resource(path);
            require(PlanarMeshFace.matches(plan, bytes), "Stale mesh " + path);
            var template = SurfaceMeshes.Template.parse(plan);
            var model = BlockModel.fromString(new String(bytes, StandardCharsets.UTF_8));
            regions += template.regions().size();
            for (int width : new int[]{16, 32, 64}) {
                var id = ResourceLocation.fromNamespaceAndPath("erydon", "surface_probe_" + width);
                try (var contents = new SpriteContents(id, new FrameSize(width, width),
                        new NativeImage(width, width, false), net.minecraft.server.packs.resources.ResourceMetadata.EMPTY)) {
                    var sprite = new TextureAtlasSprite(id, contents, 512, 512, width, 2 * width) { };
                    verify(path, template, model, sprite, id);
                }
            }
        }
        System.out.println("Verified " + plans.size() + " standard surface meshes and " + regions
                + " regions on 16x, 32x and 64x sprites.");
    }

    private static byte[] resource(String path) throws IOException {
        try (var input = SurfaceMeshLaunchChecks.class.getResourceAsStream("/assets/erydon/" + path)) {
            if (input == null) throw new IOException("Missing surface resource " + path);
            return input.readAllBytes();
        }
    }

    private static void verify(String path, SurfaceMeshes.Template template, BlockModel model,
                               TextureAtlasSprite sprite, ResourceLocation id) {
        var factory = new FaceBakery();
        Map<Direction, List<BakedQuad>> buckets = new HashMap<>();
        buckets.put(null, new ArrayList<>());
        for (var side : Direction.values()) buckets.put(side, new ArrayList<>());
        var originals = new BakedQuad[model.getElements().size() * 6];
        var culls = new Direction[originals.length];
        int elementIndex = 0;
        for (var element : model.getElements()) {
            for (var face : element.faces.entrySet()) {
                var quad = factory.bakeQuad(element.from, element.to, face.getValue(), sprite, face.getKey(),
                        BlockModelRotation.X0_Y0, element.rotation, element.shade);
                int address = 6 * elementIndex + face.getKey().ordinal();
                originals[address] = quad;
                culls[address] = face.getValue().cullForDirection();
                buckets.get(culls[address]).add(quad);
            }
            elementIndex++;
        }
        var general = buckets.remove(null);
        BakedModel vanilla = new SimpleBakedModel(general, buckets, true, true, true, sprite, null, null);
        var fitted = template.bind(vanilla, model);
        require(fitted != vanilla && fitted.getParticleIcon() == sprite, "Did not bind " + path);

        var selected = new boolean[originals.length];
        for (var region : template.regions()) {
            for (int index : region.ids()) {
                require(originals[index] != null && !selected[index], "Invalid source address " + path);
                selected[index] = true;
            }
        }
        var random = RandomSource.create(0);
        var sides = new ArrayList<>(buckets.keySet());
        sides.add(null);
        for (Direction side : sides) {
            List<BakedQuad> actual = fitted.getQuads(null, side, random);
            int index = 0;
            for (int i = 0; i < originals.length; i++) {
                if (originals[i] != null && !selected[i] && culls[i] == side) {
                    var kept = actual.get(index++);
                    var move = template.moves().get(i / 6);
                    if (move == null) {
                        require(kept == originals[i], "Untouched face changed in " + path);
                    } else {
                        var before = originals[i].getVertices();
                        var after = kept.getVertices();
                        for (int at = 0; at < 32; at++) {
                            boolean hit = at % 8 == move.axis()
                                    && Math.abs(Float.intBitsToFloat(before[at]) - move.from()) <= 1e-6F;
                            int expected = hit ? Float.floatToRawIntBits(move.to()) : before[at];
                            require(after[at] == expected, "Unexpected side edit in " + path);
                        }
                    }
                }
            }
            for (var region : template.regions()) {
                int first = region.ids()[0];
                if (culls[first] != side) continue;
                var normal = normal(originals[first]);
                // Swept shells have many wall normals within the same material group.
                boolean planar = true;
                for (int source : region.ids()) {
                    planar &= normal(originals[source]).dot(normal) > 0.999F;
                }
                for (var piece : region.pieces()) {
                    var quad = actual.get(index++);
                    require(quad.getSprite() == sprite && quad.getDirection() == piece.direction(), "Wrong material or face " + path);
                    var winding = normal(quad);
                    require(winding.isFinite() && (!planar || winding.dot(normal) > 0.999F), "Reversed mesh winding " + path);
                    int[] data = quad.getVertices();
                    for (int at = 0; at < 32; at += 8) {
                        float u = Float.intBitsToFloat(data[at + 4]), v = Float.intBitsToFloat(data[at + 5]);
                        require(u >= sprite.getU0() - 1e-6F && u <= sprite.getU1() + 1e-6F
                                && v >= sprite.getV0() - 1e-6F && v <= sprite.getV1() + 1e-6F,
                                "Mesh UV left its sprite in " + path);
                        int packed = data[at + 7];
                        var stored = new Vector3f((byte) packed, (byte) (packed >> 8), (byte) (packed >> 16));
                        require(stored.normalize().dot(winding) > 0.999F, "Invalid flat normal " + path);
                    }
                }
            }
            require(index == actual.size(), "Unexpected quad count in " + path + " bucket " + side);
        }
        // A custom bake can add faces. Never replace a subset when its buckets no longer match.
        general.add(originals[template.regions().get(0).ids()[0]]);
        require(template.bind(vanilla, model) == vanilla, "Changed bake lost its fallback " + path);
    }

    private static Vector3f normal(BakedQuad quad) {
        int[] data = quad.getVertices();
        var a = point(data, 0);
        return point(data, 8).sub(a).cross(point(data, 16).sub(a)).normalize();
    }

    private static Vector3f point(int[] data, int at) {
        return new Vector3f(Float.intBitsToFloat(data[at]), Float.intBitsToFloat(data[at + 1]),
                Float.intBitsToFloat(data[at + 2]));
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
