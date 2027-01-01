package com.oliver.erydon.client.model;

import com.google.gson.JsonParser;
import com.oliver.erydon.block.WindowFrenchGeorgianBlock;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.server.packs.resources.ResourceMetadata;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import java.io.InputStreamReader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;

/** Real vanilla bake buckets, replacement geometry, retained glazing and prepared corner cuts. */
final class WindowMeshLaunchChecks {
    private WindowMeshLaunchChecks() { }

    static BakedModel run(TextureAtlasSprite headSprite) throws Exception {
        BakedModel head = null;
        try (var stream = WindowMeshLaunchChecks.class.getResourceAsStream("/assets/erydon/meshes/windows.json")) {
            var entries = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            require(entries.size() == 12, "Expected nine shells and three corner guards");
            int count = 0;
            for (int size : new int[]{16, 32, 64}) {
                try (SpriteContents contents = new SpriteContents(ResourceLocation.fromNamespaceAndPath("erydon", "block/aganite_block"),
                        new FrameSize(size, size), new NativeImage(size, size, false), ResourceMetadata.EMPTY)) {
                    TextureAtlasSprite sprite = new TextureAtlasSprite(ResourceLocation.fromNamespaceAndPath("erydon", "window_atlas"), contents,
                            4 * size, 4 * size, size, size) {};
                    for (var entry : entries.entrySet()) {
                        String path = "block/window/" + entry.getKey();
                        if (path.endsWith("_open_corner_post")) continue;
                        ResourceLocation parent = ResourceLocation.fromNamespaceAndPath("erydon", path);
                        String childPath = path.replace("/window_", "/aganite_window_");
                        ResourceLocation child = ResourceLocation.fromNamespaceAndPath("erydon", childPath);
                        require(WindowMeshBaker.parentPath(child).equals(path), "Unrecognized child " + child);
                        var json = entry.getValue().getAsJsonObject();
                        byte[] raw;
                        try (var source = WindowMeshLaunchChecks.class.getResourceAsStream("/assets/erydon/models/" + path + ".json")) {
                            raw = source.readAllBytes();
                        }
                        require(WindowMeshBaker.checked(parent, json, new byte[]{1}) == null, "Changed master accepted");
                        var template = WindowMeshBaker.checked(parent, json, raw);
                        require(template != null, "Rejected native master " + path);
                        var model = BlockModel.fromStream(new StringReader(new String(raw, StandardCharsets.UTF_8)));
                        boolean gothic = path.endsWith("_gothic_head");
                        BakedModel result = bake(template, model, gothic && size == 16 ? headSprite : sprite);
                        if (gothic && size == 16) head = result;
                        count++;
                    }
                }
            }
            require(count == 33 && head != null, "Missing window mesh cases");
            System.out.println("ERYDON_WINDOW_MESH_OK cases=" + count + " atlas=16,32,64 cornerCuts=checked");
        }
        return head;
    }

    private static BakedModel bake(WindowMeshBaker.Template template, BlockModel model, TextureAtlasSprite sprite) {
        var sides = new EnumMap<Direction, List<BakedQuad>>(Direction.class);
        for (Direction side : Direction.values()) sides.put(side, new ArrayList<>());
        var general = new ArrayList<BakedQuad>();
        var retained = new ArrayList<BakedQuad>();
        var factory = new FaceBakery();
        int index = 0;
        for (var element : model.getElements()) {
            for (var pair : element.faces.entrySet()) {
                var face = pair.getValue();
                var baked = factory.bakeQuad(element.from, element.to, face, sprite, pair.getKey(),
                        BlockModelRotation.X0_Y0, element.rotation, element.shade);
                (face.cullForDirection() == null ? general : sides.get(face.cullForDirection())).add(baked);
                if (!template.selected().get(index)) retained.add(baked);
            }
            index++;
        }
        var original = new SimpleBakedModel(general, sides, true, true, true, sprite,
                ItemTransforms.NO_TRANSFORMS, ItemOverrides.EMPTY);
        BakedModel result = template.replace(original, model, sprite);
        require(result != original, "Unexpected window fallback " + template.parent());
        List<BakedQuad> all = new ArrayList<>(result.getQuads(null, null, RandomSource.create(0)));
        for (Direction side : Direction.values()) all.addAll(result.getQuads(null, side, RandomSource.create(0)));
        require(all.size() == retained.size() + template.faces().size() && all.containsAll(retained),
                "Authored glazing, leading or trim changed " + template.parent());
        for (var face : all) if (!retained.contains(face)) {
            require(face.getSprite() == sprite && face.getTintIndex() == -1 && face.isShade(), "Lost stone material");
            for (int offset = 0; offset < 32; offset += 8) {
                float u = Float.intBitsToFloat(face.getVertices()[offset + 4]);
                float v = Float.intBitsToFloat(face.getVertices()[offset + 5]);
                require(u >= sprite.getU0() && u <= sprite.getU1()
                        && v >= sprite.getV0() && v <= sprite.getV1(), "Window escaped atlas tile");
            }
        }
        if (result instanceof WindowBottomRail.CornerCuts cuts) {
            boolean post = template.parent().getPath().endsWith("_mid");
            boolean sill = template.parent().getPath().endsWith("_sill");
            for (boolean right : new boolean[]{false, true}) for (boolean alternate : new boolean[]{false, true}) {
                var part = right ? alternate ? cuts.alternateRight : cuts.right : alternate ? cuts.alternateLeft : cuts.left;
                var quads = part.getQuads(null, null, RandomSource.create(0));
                require(!quads.isEmpty(), "Empty window corner");
                int joined = 0;
                for (BakedQuad quad : quads) for (int at = 0; at < 32; at += 8) {
                    int[] data = quad.getVertices();
                    float x = Float.intBitsToFloat(data[at]);
                    float y = Float.intBitsToFloat(data[at + 1]);
                    float z = Float.intBitsToFloat(data[at + 2]);
                    if (sill && alternate) { x = 1 - x; z = .25f - z; }
                    float margin = (right ? 1 - x : x) - (post ? .25f : z);
                    require(margin >= -1e-6f, "Intersecting window arms");
                    if (Math.abs(margin) < 1e-6f) joined++;
                    require(!alternate || post || sill || y >= 1.5f / 16 - 1e-6f, "Corner cuts cross the bottom rail");
                }
                require(joined > 0, "Corner does not meet its neighbour");
            }
            if (sill) verifySillSelection(template.parent(), cuts, model, sprite);
        }
        return result;
    }

    private static void verifySillSelection(ResourceLocation parent, WindowBottomRail.CornerCuts cuts,
                                            BlockModel model, TextureAtlasSprite sprite) {
        var seed = net.minecraft.core.registries.BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "aganite_window_french_georgian")).defaultBlockState();
        var wrapped = WindowBottomRail.wrapSill(cuts, model, ignored -> sprite, BlockModelRotation.X0_Y0, parent, seed);
        for (var corner : WindowFrenchGeorgianBlock.Corner.values())
            for (var side : WindowFrenchGeorgianBlock.SillSide.values()) {
                var state = seed.setValue(WindowFrenchGeorgianBlock.CORNER, corner).setValue(WindowFrenchGeorgianBlock.SILL_SIDE, side);
                Direction primary = state.getValue(WindowFrenchGeorgianBlock.FACING);
                Direction secondary = corner.secondaryFacing(primary);
                for (Direction facing : new Direction[]{primary, secondary}) {
                    if (facing == null) continue;
                    BakedModel expected = wrapped;
                    if (secondary != null && side != WindowFrenchGeorgianBlock.SillSide.NONE) {
                        boolean right = (corner == WindowFrenchGeorgianBlock.Corner.RIGHT) == (facing == primary);
                        expected = side == WindowFrenchGeorgianBlock.SillSide.OUTWARD
                                ? right ? cuts.right : cuts.left : right ? cuts.alternateRight : cuts.alternateLeft;
                    }
                    require(WindowBottomRail.georgianArm(wrapped, true, state, facing) == expected, "Wrong sill arm");
                }
            }
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
