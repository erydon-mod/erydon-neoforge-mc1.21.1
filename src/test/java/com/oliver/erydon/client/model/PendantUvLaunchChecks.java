package com.oliver.erydon.client.model;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.server.packs.resources.ResourceMetadata;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** Real pendant source models baked by vanilla, without a window or a world. */
public final class PendantUvLaunchChecks {
    private static final String PREFIX = "block/light/pendant/";
    private static final float EPSILON = 0.000001F;
    private static final String[] MATERIALS = {"borealis", "gelastrum", "mielonyx", "selenephos"};
    private static final String[] FRAMES = {"bronze", "silver"};

    private PendantUvLaunchChecks() { }

    public static void run() {
        SourceModels sources = new SourceModels();
        int checkedQuads = 0;
        int sodiumQuads = 0;
        int wrappers = 0;
        for (String size : new String[]{"small", "large"}) {
            ResourceLocation masterId = id("light_pendant_" + size);
            BlockModel master = sources.resolve(masterId);
            master.resolveParents(sources::resolve);
            checkSourceCounts(master, size);
            for (String material : MATERIALS) for (String frame : FRAMES) {
                ResourceLocation wrapperId = id(material + "_diaphanes_light_pendant_" + size + "_" + frame);
                BlockModel wrapper = sources.resolve(wrapperId);
                wrapper.resolveParents(sources::resolve);
                require(wrapper.getElements().equals(master.getElements()),
                        wrapperId + " no longer inherits the shared pendant geometry");
                Map<String, ResourceLocation> textures = Map.of(
                        "stone", ResourceLocation.fromNamespaceAndPath("erydon", "block/" + material + "_diaphanes_block"),
                        "metal", ResourceLocation.fromNamespaceAndPath("erydon", "block/cover_" + frame + "_gloss"),
                        "bulb", ResourceLocation.fromNamespaceAndPath("erydon", "block/glazing_silver"));
                for (var element : wrapper.getElements()) for (var face : element.faces.values()) {
                    require(face.texture().startsWith("#"), wrapperId + " lost a material reference");
                    ResourceLocation expected = textures.get(face.texture().substring(1));
                    require(expected != null && expected.equals(wrapper.getMaterial(face.texture()).texture()),
                            wrapperId + " resolves the wrong material for " + face.texture());
                }
                require(textures.get("stone").equals(wrapper.getMaterial("particle").texture()),
                        wrapperId + " resolves the wrong particle material");
                wrappers++;
            }
            for (int resolution : new int[]{16, 32, 64}) {
                try (var contents = new SpriteContents(ResourceLocation.fromNamespaceAndPath("erydon", "pendant_uv_" + resolution),
                        new FrameSize(resolution, resolution), new NativeImage(resolution, resolution, false),
                        ResourceMetadata.EMPTY)) {
                    TextureAtlasSprite sprite = new AtlasSprite(contents, resolution);
                    // Sodium 0.6 overrides Sprite.getAnimationFrameDelta to return zero to the baker.
                    // Check its real result too, then restore the vanilla delta for this square atlas.
                    float vanillaDelta = 4.0F / (resolution * 8);
                    if (sprite.uvShrinkRatio() == 0 && FabricLoader.getInstance().isModLoaded("sodium")) {
                        sodiumQuads += checkBakedFaces(masterId, master, sprite, resolution);
                        sprite = new AtlasSprite(contents, resolution) {
                            @Override public float uvShrinkRatio() { return vanillaDelta; }
                        };
                    }
                    require(sprite.uvShrinkRatio() == vanillaDelta,
                            "Pendant proof must use vanilla's natural UV shrink");
                    checkedQuads += checkBakedFaces(masterId, master, sprite, resolution);
                }
            }
        }
        require(wrappers == 16, "Expected all material/frame wrappers for both pendant sizes");
        require(checkedQuads == (1159 + 4529) * 12, "Pendant baked face count changed");
        require(sodiumQuads == 0 || sodiumQuads == checkedQuads, "Incomplete Sodium pendant proof");
        System.out.println("ERYDON_PENDANT_UVS_OK: " + checkedQuads + " vanilla quads, " + sodiumQuads
                + " Sodium quads; 16 inherited material/frame wrappers; 16/32/64px; four Y rotations; negative controls detected");
    }

    private static int checkBakedFaces(ResourceLocation masterId, BlockModel master, TextureAtlasSprite sprite, int resolution) {
        int checkedQuads = 0;
        require(sprite.getU0() > 0 && sprite.getU1() < 1
                        && sprite.getV0() > 0 && sprite.getV1() < 1,
                "Pendant test sprite must occupy an interior atlas region");
        for (int yaw : new int[]{0, 90, 180, 270}) {
            BlockModelRotation rotation = BlockModelRotation.by(0, yaw);
            var factory = new FaceBakery();
            int elementIndex = 0;
            for (var element : master.getElements()) {
                for (var entry : element.faces.entrySet()) {
                    BakedQuad quad = factory.bakeQuad(element.from, element.to, entry.getValue(), sprite,
                            entry.getKey(), rotation, element.rotation, element.shade);
                    require(insideSprite(quad, sprite), masterId + " element " + elementIndex
                            + " face " + entry.getKey() + " escapes its " + resolution
                            + "px atlas sprite after Y=" + yaw);
                    checkedQuads++;
                }
                elementIndex++;
            }
            checkNegativeControls(factory, sprite, rotation, resolution, yaw);
        }
        return checkedQuads;
    }

    private static void checkSourceCounts(BlockModel model, String size) {
        boolean large = size.equals("large");
        require(model.getElements().size() == (large ? 848 : 218), size + " pendant geometry count changed");
        Map<String, Integer> materials = new HashMap<>();
        Map<String, Integer> cullFaces = new HashMap<>();
        for (var element : model.getElements()) for (var face : element.faces.values()) {
            materials.merge(face.texture(), 1, Integer::sum);
            cullFaces.merge(face.cullForDirection() == null ? "none" : face.cullForDirection().getSerializedName(), 1, Integer::sum);
        }
        require(materials.equals(large ? Map.of("#metal", 2833, "#stone", 1536, "#bulb", 160)
                        : Map.of("#metal", 735, "#stone", 384, "#bulb", 40)),
                size + " pendant material/face counts changed");
        require(cullFaces.equals(large ? Map.of("none", 131, "up", 8, "down", 88, "east", 1080,
                        "north", 1061, "west", 1429, "south", 732)
                        : Map.of("none", 1119, "up", 8, "down", 32)),
                size + " pendant cullface counts changed");
    }

    private static void checkNegativeControls(FaceBakery factory, TextureAtlasSprite sprite,
                                               BlockModelRotation rotation, int resolution, int yaw) {
        // These are the two original failure classes: a chart crossing V=0 and one above V=16.
        BlockModel negative = BlockModel.fromString("""
                {"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{
                  "south":{"texture":"#stone","uv":[0,-1,16,3]},
                  "north":{"texture":"#bulb","uv":[2,18,2,19]}
                }}]}
                """);
        for (var element : negative.getElements()) for (var entry : element.faces.entrySet()) {
            BakedQuad quad = factory.bakeQuad(element.from, element.to, entry.getValue(), sprite, entry.getKey(),
                    rotation, element.rotation, element.shade);
            require(!insideSprite(quad, sprite), "Pendant UV negative control was missed for " + entry.getKey()
                    + ", " + resolution + "px, Y=" + yaw);
        }
    }

    private static boolean insideSprite(BakedQuad quad, TextureAtlasSprite sprite) {
        int[] vertices = quad.getVertices();
        int stride = vertices.length / 4;
        for (int vertex = 0; vertex < 4; vertex++) {
            float u = Float.intBitsToFloat(vertices[vertex * stride + 4]);
            float v = Float.intBitsToFloat(vertices[vertex * stride + 5]);
            if (!Float.isFinite(u) || !Float.isFinite(v)
                    || u < sprite.getU0() - EPSILON || u > sprite.getU1() + EPSILON
                    || v < sprite.getV0() - EPSILON || v > sprite.getV1() + EPSILON) return false;
        }
        return true;
    }

    private static ResourceLocation id(String name) { return ResourceLocation.fromNamespaceAndPath("erydon", PREFIX + name); }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class SourceModels {
        private final Map<ResourceLocation, BlockModel> models = new HashMap<>();

        BlockModel resolve(ResourceLocation id) {
            require(id.getNamespace().equals("erydon"), "Unexpected pendant parent namespace " + id);
            return models.computeIfAbsent(id, key -> {
                String resource = "assets/" + key.getNamespace() + "/models/" + key.getPath() + ".json";
                var stream = PendantUvLaunchChecks.class.getClassLoader().getResourceAsStream(resource);
                require(stream != null, "Missing pendant source " + key);
                try (var reader = new InputStreamReader(stream, StandardCharsets.UTF_8)) {
                    BlockModel model = BlockModel.fromStream(reader);
                    model.name = key.toString();
                    return model;
                } catch (IOException exception) {
                    throw new UncheckedIOException("Could not read pendant source " + key, exception);
                }
            });
        }
    }

    private static class AtlasSprite extends TextureAtlasSprite {
        AtlasSprite(SpriteContents contents, int resolution) {
            super(ResourceLocation.fromNamespaceAndPath("erydon", "pendant_uv_atlas"), contents,
                    resolution * 8, resolution * 8, resolution * 2, resolution * 3);
        }
    }
}
