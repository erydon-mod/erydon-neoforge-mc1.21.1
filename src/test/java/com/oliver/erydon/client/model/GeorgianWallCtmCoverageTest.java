package com.oliver.erydon.client.model;

import static com.oliver.erydon.client.TestResourcePacks.info;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.oliver.erydon.client.texturealias.TextureAliasResourcePack;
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
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class GeorgianWallCtmCoverageTest {
    private static final Path NATIVE = Path.of("src/main/resources");

    @Test void registeredFinishesShareTheirPlacedParticleAndRepeatRuleOnAllRailParts() throws IOException {
        var walls = new HashSet<ResourceLocation>();
        var tag = JsonParser.parseString(Files.readString(NATIVE.resolve("data/erydon/tags/block/wall.json")));
        for (var entry : tag.getAsJsonObject().getAsJsonArray("values")) {
            var id = ResourceLocation.parse(entry.getAsString());
            if (GeorgianWallSlopeModelLoadingPlugin.isGeorgianWall(id.getPath())) walls.add(id);
        }
        assertEquals(159, walls.size());
        checkPack(walls, null);
        Path collection = Path.of("run-dev/resourcepacks");
        if (Files.isDirectory(collection)) {
            try (var packs = Files.newDirectoryStream(collection, "ERYDON-Collection-*-compat*-v*.zip")) {
                for (Path pack : packs) checkPack(walls, pack);
            }
        }
    }

    private static void checkPack(Set<ResourceLocation> walls, Path collection) throws IOException {
        List<PackResources> stack = new ArrayList<>();
        stack.add(new PathPackResources(info("native"), NATIVE));
        if (collection != null) stack.add(TextureAliasResourcePack.wrapFamilyNamespaces(
                new FilePackResources.FileResourcesSupplier(collection).openPrimary(info(collection.getFileName().toString()))));
        try (var resources = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, stack)) {
            var snapshot = SynapheiaService.publish(SynapheiaManifest.load(resources));
            Set<ResourceLocation> checkedTiles = new HashSet<>();
            for (ResourceLocation wall : walls) {
                var plan = snapshot.planFor(wall);
                assertNotNull(plan, wall::toString);
                assertTrue(SynapheiaModelLoadingPlugin.ownsCtmModel(new ModelResourceLocation(wall, "")), wall::toString);
                ResourceLocation particle = placedParticle(resources, wall);
                for (Direction face : Direction.values()) {
                    var repeat = plan.repeatRule(face, particle);
                    assertNotNull(repeat, () -> wall + " " + face + " " + particle + " in " + collection);
                    assertFalse(repeat.tiles().isEmpty(), wall::toString);
                    for (ResourceLocation tile : repeat.tiles()) {
                        if (checkedTiles.add(tile)) assertTrue(resources.getResource(
                                tile.withPath("textures/" + tile.getPath() + ".png")).isPresent(), tile::toString);
                    }
                }
            }
        }
    }

    private static ResourceLocation placedParticle(ResourceManager resources, ResourceLocation wall) throws IOException {
        JsonObject state = read(resources, wall.withPath("blockstates/" + wall.getPath() + ".json"));
        Set<ResourceLocation> children = new HashSet<>();
        Set<String> sprites = new HashSet<>();
        for (var part : state.getAsJsonArray("multipart")) {
            String name = part.getAsJsonObject().getAsJsonObject("apply").get("model").getAsString();
            var child = ResourceLocation.parse(name);
            if (children.add(child)) {
                var model = read(resources, child.withPath("models/" + child.getPath() + ".json"));
                var textures = model.getAsJsonObject("textures");
                sprites.add(textures.get("particle").getAsString());
                assertEquals(textures.get("wall"), textures.get("particle"), name);
            }
        }
        assertEquals(5, children.size(), wall::toString);
        assertEquals(1, sprites.size(), wall::toString);
        return ResourceLocation.parse(sprites.iterator().next());
    }

    private static JsonObject read(ResourceManager resources, ResourceLocation resource) throws IOException {
        try (var reader = resources.getResourceOrThrow(resource).openAsReader()) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }
}
