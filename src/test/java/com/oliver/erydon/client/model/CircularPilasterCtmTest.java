package com.oliver.erydon.client.model;

import static com.oliver.erydon.client.TestResourcePacks.info;

import com.google.gson.JsonParser;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.*;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class CircularPilasterCtmTest {
    private static final Path CORE = Path.of("src/main/resources");
    @TempDir Path temp;

    @Test void placedStoneGetsTheMaterialSequenceInEachResourceStack() throws Exception {
        check(null);
        String a = System.getenv("ERYDON_CTM32"), b = System.getenv("ERYDON_CTM64");
        assertEquals(a == null, b == null, "Supply both Collection rule roots or neither");
        if (a == null) return;
        for (String env : List.of("ERYDON_CTM32", "ERYDON_CTM64")) {
            Path rules = Path.of(System.getenv(env)), pack = temp.resolve(env);
            assertTrue(Files.isRegularFile(rules.resolve("aganite/a_aganite_base.properties")), env);
            Path root = pack.resolve("assets/minecraft/synapheia/erydon");
            try (var paths = Files.walk(rules)) {
                for (Path p : paths.filter(f -> f.toString().endsWith(".properties")).toList()) {
                    Path dst = root.resolve(rules.relativize(p));
                    Files.createDirectories(dst.getParent());
                    Files.copy(p, dst);
                }
            }
            Files.writeString(pack.resolve("pack.mcmeta"),
                    "{\"pack\":{\"pack_format\": 34,\"description\":\"Collection rule fixture\"}}");
            check(pack);
        }
    }

    private void check(Path overlay) throws Exception {
        List<PackResources> stack = new ArrayList<>();
        stack.add(new PathPackResources(info("native"), CORE));
        if (overlay != null) stack.add(new PathPackResources(info("collection"), overlay));
        try (var rm = new MultiPackResourceManager(PackType.CLIENT_RESOURCES, stack)) {
            var snapshot = SynapheiaService.publish(SynapheiaManifest.load(rm));
            var ids = JsonParser.parseString(Files.readString(CORE.resolve(
                    "data/erydon/tags/block/column_circular_pilaster.json"))).getAsJsonObject().getAsJsonArray("values");
            assertEquals(54, ids.size());
            for (var value : ids) {
                var id = ResourceLocation.parse(value.getAsString());
                String path = id.getPath(), finish = path.substring(0, path.length() - "_column_circular_pilaster".length());
                String source = finish + "_column_circular";
                var state = JsonParser.parseString(Files.readString(CORE.resolve("assets/erydon/blockstates/" + source + ".json")));
                var model = ResourceLocation.parse(state.getAsJsonObject().getAsJsonArray("multipart").get(0)
                        .getAsJsonObject().getAsJsonObject("apply").get("model").getAsString());
                ResourceLocation stone;
                try (var r = rm.getResourceOrThrow(model.withPath("models/" + model.getPath() + ".json")).openAsReader()) {
                    stone = ResourceLocation.parse(JsonParser.parseReader(r).getAsJsonObject()
                            .getAsJsonObject("textures").get("particle").getAsString());
                }
                var baseId = ResourceLocation.fromNamespaceAndPath("minecraft", "synapheia/erydon/" + finish + "/a_" + finish + "_base.properties");
                var props = new Properties();
                try (var r = rm.getResourceOrThrow(baseId).openAsReader()) { props.load(r); }
                var reference = SynapheiaManifest.parseRule(baseId, "material", props, Set.of(id));
                var plan = snapshot.planFor(id);
                assertNotNull(plan, path);
                assertFalse(ErydonModelFamilyIndex.isColumnBlock(path), "Full column wrapper claimed " + path);
                assertTrue(SynapheiaModelLoadingPlugin.ownsCtmModel(new ModelResourceLocation(id, "")), path);
                assertFalse(SynapheiaModelLoadingPlugin.ownsCtmModel(new ModelResourceLocation(id, "inventory")), path);
                for (var face : Direction.values()) {
                    var rule = plan.repeatRule(face, stone);
                    assertNotNull(rule, path);
                    assertEquals(Set.of(stone), rule.matchTiles(), path);
                    assertEquals(reference.tiles(), rule.tiles(), path);
                    assertNull(plan.repeatRule(face, ResourceLocation.fromNamespaceAndPath("minecraft", "block/dirt")), path);
                }
                for (var tile : reference.tiles()) {
                    assertTrue(rm.getResource(tile.withPath("textures/" + tile.getPath() + ".png")).isPresent(), tile::toString);
                }
            }
        }
    }
}
