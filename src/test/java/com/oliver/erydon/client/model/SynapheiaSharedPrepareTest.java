package com.oliver.erydon.client.model;

import static com.oliver.erydon.client.TestResourcePacks.info;

import com.oliver.erydon.client.pom.ErydonCuPomFamilyDiscovery;
import com.oliver.erydon.mixin.client.ActiveResourceManagerAccessor;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

import static org.junit.jupiter.api.Assertions.*;

class SynapheiaSharedPrepareTest {
    @TempDir Path packs;

    @Test
    void sameReloadUsesWinningRulesWithoutOpeningThemAgain() throws IOException {
        var base = pack("native", "0-35");
        var overlay = pack("overrides", "36-71");
        try (var first = new CountingManager(List.of(base, overlay));
             var second = new CountingManager(List.of(base));
             var wrapper = new AtlasManager(first)) {
            var reference = ErydonCuPomFamilyDiscovery.discover(first);
            assertEquals(1, first.opens.get());
            var terrain = SynapheiaManifest.load(first, true);
            assertEquals("overrides", terrain.rules().get(0).sourcePack());
            assertTrue(terrain.rules().get(0).tiles().get(0).getPath().endsWith("/36"));
            assertEquals(reference, ErydonCuPomFamilyDiscovery.discover(wrapper));
            assertEquals(2, first.opens.get(), "Only the reference and terrain preparation should read a rule");

            wrapper.active = second;
            var changed = ErydonCuPomFamilyDiscovery.discover(second);
            assertNotEquals(reference, changed);
            SynapheiaManifest.load(second, true);
            assertEquals(changed, ErydonCuPomFamilyDiscovery.discover(wrapper));
            assertEquals(2, second.opens.get(), "A new generation gets its own family ordering");
        }
    }

    @Test
    void shaderOnlyFailureDoesNotPreventTerrainPreparation() throws IOException {
        String duplicates = String.join(" ", java.util.Collections.nCopies(36, "0"));
        try (var manager = new CountingManager(List.of(pack("invalid-shader-family", duplicates)))) {
            var original = assertThrows(IllegalArgumentException.class,
                    () -> ErydonCuPomFamilyDiscovery.discover(manager));
            assertEquals(1, SynapheiaManifest.load(manager, true).repeatRuleCount());
            var shared = assertThrows(IllegalArgumentException.class,
                    () -> ErydonCuPomFamilyDiscovery.discover(manager));
            assertEquals(original.getMessage(), shared.getMessage());
            assertEquals(2, manager.opens.get());
        }
    }

    @Test
    void onlyTheDedicatedRootCanChangeTerrainOrShaderSelection() throws IOException {
        var nativePack = pack("native", "0-35");
        var root = packs.resolve("foreign");
        for (var folder : List.of("minecraft/optifine/ctm", "minecraft/mcpatcher/ctm",
                "other/synapheia/erydon", "minecraft/synapheia/themelios", "minecraft/synapheia/erydon_extra")) {
            Path rules = Files.createDirectories(root.resolve("assets/" + folder + "/stone"));
            Files.writeString(rules.resolve("stone.properties"), "matchBlocks=erydon:aganite_block\n"
                    + "method=repeat\nwidth=6\nheight=6\ntiles=36-71\npriority=999\n");
            Files.writeString(rules.resolve("bad.properties"), "\ufeffmethod=fixed\nmatchBlocks=minecraft:glass\n");
        }
        try (var manager = new CountingManager(List.of(nativePack, new PathPackResources(info("other"), root)))) {
            var reference = ErydonCuPomFamilyDiscovery.discover(manager);
            var prepared = SynapheiaManifest.load(manager, true);
            assertEquals(List.of("synapheia/erydon", "synapheia/erydon"), manager.searches);
            assertEquals(2, manager.opens.get());
            assertEquals(1, prepared.rules().size());
            var rule = prepared.rules().get(0);
            assertEquals("native", rule.sourcePack());
            assertEquals(ResourceLocation.fromNamespaceAndPath("minecraft", "optifine/ctm/stone/0"), rule.tiles().get(0));
            assertEquals(reference, ErydonCuPomFamilyDiscovery.discover(manager));
            assertEquals(2, manager.opens.get());
        }
    }

    @Test
    void aMalformedPrivateRuleStillFailsWithItsResourceId() throws IOException {
        var root = packs.resolve("invalid");
        var rule = root.resolve("assets/minecraft/synapheia/erydon/stone/bad.properties");
        Files.createDirectories(rule.getParent());
        Files.writeString(rule, "\ufeffmethod=repeat\n");
        try (var manager = new CountingManager(List.of(new PathPackResources(info("invalid"), root)))) {
            var failure = assertThrows(IllegalStateException.class, () -> SynapheiaManifest.load(manager));
            assertTrue(failure.getMessage().contains("minecraft:synapheia/erydon/stone/bad.properties"));
        }
    }

    @Test
    void terrainAndStandaloneShadersIgnoreTheSameInvalidBlockIds() throws IOException {
        var pack = pack("paths", "0-35");
        var rule = packs.resolve("paths/assets/minecraft/synapheia/erydon/other/a.properties");
        Files.createDirectories(rule.getParent());
        Files.writeString(rule, "matchBlocks=erydon:Invalid\nmethod=repeat\nwidth=6\nheight=6\ntiles=0-35\n");
        try (var manager = new CountingManager(List.of(pack))) {
            var reference = ErydonCuPomFamilyDiscovery.discover(manager);
            assertEquals(1, reference.size());
            assertEquals(1, SynapheiaManifest.load(manager, true).rules().size());
            assertEquals(reference, ErydonCuPomFamilyDiscovery.discover(manager));
        }
    }

    @Test
    void explicitAndRelativeTilesHaveTheSameAtlasIdsInBothPreparationPaths() throws IOException {
        var pack = pack("paths", "./0.png textures/optifine/ctm/stone/1 other:./2 3-35");
        try (var manager = new CountingManager(List.of(pack))) {
            var reference = ErydonCuPomFamilyDiscovery.discover(manager);
            var tiles = SynapheiaManifest.load(manager, true).rules().get(0).tiles();
            for (int i = 0; i < 36; i++) {
                assertEquals(ResourceLocation.fromNamespaceAndPath(i == 2 ? "other" : "minecraft", "optifine/ctm/stone/" + i), tiles.get(i));
            }
            assertEquals(reference, ErydonCuPomFamilyDiscovery.discover(manager));
        }
    }

    private PackResources pack(String name, String tiles) throws IOException {
        Path root = packs.resolve(name);
        Path rule = root.resolve("assets/minecraft/synapheia/erydon/stone/stone.properties");
        Files.createDirectories(rule.getParent());
        Files.writeString(rule, "matchBlocks=erydon:aganite_block\nmethod=repeat\nwidth=6\nheight=6\ntiles=" + tiles + "\n");
        return new PathPackResources(info(name), root);
    }

    private static final class CountingManager extends MultiPackResourceManager {
        final AtomicInteger opens = new AtomicInteger();
        final List<String> searches = new java.util.ArrayList<>();

        CountingManager(List<PackResources> packs) {
            super(PackType.CLIENT_RESOURCES, packs);
        }

        @Override public Map<ResourceLocation, Resource> listResources(String prefix, Predicate<ResourceLocation> filter) {
            searches.add(prefix);
            Map<ResourceLocation, Resource> counted = new LinkedHashMap<>();
            super.listResources(prefix, filter).forEach((id, resource) ->
                    counted.put(id, new Resource(resource.source(), () -> {
                        opens.incrementAndGet();
                        return resource.open();
                    })));
            return counted;
        }
    }

    private static final class AtlasManager extends ReloadableResourceManager implements ActiveResourceManagerAccessor {
        CloseableResourceManager active;

        AtlasManager(CloseableResourceManager active) {
            super(PackType.CLIENT_RESOURCES);
            this.active = active;
        }

        @Override public CloseableResourceManager erydon$activeManager() {
            return active;
        }
    }
}
