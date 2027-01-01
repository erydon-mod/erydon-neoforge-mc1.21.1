package com.oliver.erydon.client.model;

import static com.oliver.erydon.client.TestResourcePacks.info;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.oliver.erydon.client.texturealias.TextureAliasResourcePack;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.FilePackResources;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class ShallowStairCtmCoverageTest {
    private static final Path NATIVE = Path.of("src/main/resources");

    @Test void allPlacedVariantsAndItemsUseTheCorrectTemplateAndWorldPhase() throws IOException {
        Set<ResourceLocation> ids = new HashSet<>();
        try (var paths = Files.newDirectoryStream(NATIVE.resolve("assets/erydon/blockstates"), "*_stairs_shallow_*.json")) {
            for (var path : paths) ids.add(ResourceLocation.fromNamespaceAndPath("erydon", path.getFileName().toString().replace(".json", "")));
        }
        assertEquals(810, ids.size());
        check(ids, null);
        String pack = System.getenv("ERYDON_SHALLOW_STAIR_PACK");
        if (pack != null && !pack.isBlank()) check(ids, Path.of(pack));
    }

    private static void check(Set<ResourceLocation> ids, Path pack) throws IOException {
        List<PackResources> stack = new ArrayList<>();
        stack.add(new PathPackResources(info("native"), NATIVE));
        if (pack != null) stack.add(TextureAliasResourcePack.wrapFamilyNamespaces(
                new FilePackResources.FileResourcesSupplier(pack).openPrimary(info(pack.getFileName().toString()))));
        try (var resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, stack)) {
            var snapshot = SynapheiaService.publish(SynapheiaManifest.load(resources));
            var tiles = new HashSet<ResourceLocation>();
            for (var id : ids) {
                var plan = snapshot.planFor(id);
                assertNotNull(plan, id::toString);
                ResourceLocation sprite = checkModels(resources, id);
                assertTrue(SynapheiaModelLoadingPlugin.ownsCtmModel(new ModelResourceLocation(id, "")));
                for (var face : Direction.values()) {
                    var rule = plan.authoredRepeatRule(face, sprite);
                    assertNotNull(rule, () -> id + " " + face + " " + sprite);
                    tiles.addAll(rule.tiles());
                    if (plan.hasOverlay()) {
                        var overlays = plan.overlayRules(face, sprite);
                        assertFalse(overlays.isEmpty(), () -> id + " " + face + " " + sprite);
                        for (var overlay : overlays) {
                            assertEquals(SynapheiaManifest.OverlayShape.SOURCE, overlay.overlayShape());
                            tiles.addAll(overlay.tiles());
                        }
                    }
                }
            }
            for (ResourceLocation tile : tiles) {
                assertTrue(resources.getResource(tile.withPath("textures/" + tile.getPath() + ".png")).isPresent(), tile::toString);
            }
        }
    }

    private static ResourceLocation checkModels(ResourceManager resources, ResourceLocation id) throws IOException {
        var variants = read(resources, "blockstates/" + id.getPath()).getAsJsonObject("variants");
        boolean upper = id.getPath().endsWith("_top");
        String itemParent = read(resources, "models/item/" + id.getPath()).get("parent").getAsString();
        var materials = new HashSet<ResourceLocation>();
        for (var shape : StairsShape.values()) {
            String child = null;
            ShallowStairModelBaker.Profile profile = null;
            for (var direction : Direction.Plane.HORIZONTAL) {
                String key = "facing=" + direction.getSerializedName() + ",shape=" + shape.name().toLowerCase(Locale.ROOT);
                var part = variants.getAsJsonObject(key + ",waterlogged=false");
                assertEquals(part, variants.getAsJsonObject(key + ",waterlogged=true"));
                String model = part.get("model").getAsString();
                if (child == null) {
                    child = model;
                    if (shape == StairsShape.STRAIGHT) assertEquals(child, itemParent);
                    var json = read(resources, "models/" + ResourceLocation.parse(child).getPath());
                    assertFalse(json.has("elements"));
                    profile = ShallowStairModelBaker.profile(ResourceLocation.parse(json.get("parent").getAsString()).getPath());
                    assertNotNull(profile, child);
                    var textures = json.getAsJsonObject("textures");
                    assertEquals("#all", textures.get("particle").getAsString());
                    if (textures.has("underside")) assertEquals(textures.get("all"), textures.get("underside"));
                    materials.add(ResourceLocation.parse(textures.get("all").getAsString()));
                }
                assertEquals(child, model);
                int y = part.has("y") ? part.get("y").getAsInt() : 0;
                var matrix = BlockModelRotation.by(0, y).getRotation().getMatrix();
                Direction facing = Direction.rotate(matrix, profile.facing());
                assertSame(ShallowStairGeometry.surfaces(upper, direction, shape),
                        ShallowStairGeometry.surfaces(profile.upper(), facing, profile.shape()), child);
            }
        }
        assertEquals(1, materials.size());
        return materials.iterator().next();
    }

    private static JsonObject read(ResourceManager resources, String path) throws IOException {
        try (var reader = resources.getResourceOrThrow(ResourceLocation.fromNamespaceAndPath("erydon", path + ".json")).openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
