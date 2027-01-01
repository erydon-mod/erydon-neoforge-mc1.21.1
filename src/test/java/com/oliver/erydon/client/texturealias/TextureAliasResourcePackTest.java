package com.oliver.erydon.client.texturealias;

import net.fabricmc.fabric.api.resource.ModResourcePack;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.ALIAS;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.ALIAS_PATH;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.NAMESPACE;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.addManifest;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.blobId;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.bytes;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.id;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.linkedAliases;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.populateSingleAlias;
import static com.oliver.erydon.client.texturealias.TextureAliasTestSupport.singleAliasPack;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextureAliasResourcePackTest {
    @Test
    void enumerationPreservesEncounterOrderAndAllPrefixBoundaries() {
        var pack = new TextureAliasTestSupport.FakePack("prefix-corpus");
        byte[] canonical = bytes("canonical");
        ResourceLocation blob = blobId(NAMESPACE, canonical);
        pack.putBytes(blob, canonical);
        List<String> paths = List.of("textures/block/z.png", "textures/blockade/sibling.png",
                "textures/block/a.png", "textures/block//nested.png", "optifine/ctm/test/0.png");
        var aliases = new LinkedHashMap<ResourceLocation, ResourceLocation>();
        paths.forEach(path -> aliases.put(id(NAMESPACE, path), blob));
        addManifest(pack, NAMESPACE, aliases, false);
        try (PackResources wrapped = TextureAliasResourcePack.wrap(pack, NAMESPACE)) {
            for (String prefix : List.of("", "textures", "textures/block", "textures/block/z.png",
                    "textures/block/", "textures/blo", "optifine/ctm/test", "missing")) {
                var found = new LinkedHashMap<ResourceLocation, IoSupplier<InputStream>>();
                wrapped.listResources(PackType.CLIENT_RESOURCES, NAMESPACE, prefix, found::put);
                List<ResourceLocation> expected = aliases.keySet().stream().filter(alias -> prefix.isEmpty()
                        || alias.getPath().equals(prefix) || alias.getPath().startsWith(prefix + "/")).toList();
                assertEquals(expected, found.keySet().stream().filter(aliases::containsKey).toList(), prefix);
            }
            var foreign = new LinkedHashMap<ResourceLocation, IoSupplier<InputStream>>();
            wrapped.listResources(PackType.CLIENT_RESOURCES, "foreign", "", foreign::put);
            assertTrue(foreign.isEmpty());
            wrapped.listResources(PackType.SERVER_DATA, NAMESPACE, "", foreign::put);
            assertTrue(foreign.isEmpty());
        }
    }

    @Test
    void physicalMetadataRemainsAvailable() throws Exception {
        var fixture = singleAliasPack("metadata-override", "canonical");
        ResourceLocation metadata = id(NAMESPACE, ALIAS_PATH + ".mcmeta");
        fixture.pack().put(metadata, "{\"texture\":{\"blur\":true}}");
        try (PackResources wrapped = TextureAliasResourcePack.wrap(fixture.pack(), NAMESPACE)) {
            var found = new LinkedHashMap<ResourceLocation, IoSupplier<InputStream>>();
            wrapped.listResources(PackType.CLIENT_RESOURCES, NAMESPACE, "textures/block", found::put);
            assertArrayEquals(bytes("{\"texture\":{\"blur\":true}}"), read(found.get(metadata)));
            assertArrayEquals(bytes("canonical"), read(found.get(ALIAS)));
        }
    }

    @Test
    void missingTargetAfterWrappingStillFailsEnumeration() {
        byte[] canonical = bytes("canonical");
        ResourceLocation blob = blobId(NAMESPACE, canonical);
        var hidden = new java.util.concurrent.atomic.AtomicBoolean();
        var pack = new TextureAliasTestSupport.FakePack("disappearing-target") {
            @Override public IoSupplier<InputStream> getResource(PackType type, ResourceLocation resource) {
                return hidden.get() && resource.equals(blob) ? null : super.getResource(type, resource);
            }
        };
        pack.putBytes(blob, canonical);
        addManifest(pack, NAMESPACE, linkedAliases(ALIAS, blob), false);
        try (PackResources wrapped = TextureAliasResourcePack.wrap(pack, NAMESPACE)) {
            hidden.set(true);
            assertThrows(IllegalStateException.class, () -> wrapped.listResources(
                    PackType.CLIENT_RESOURCES, NAMESPACE, "textures", (resource, supplier) -> {}));
        }
        assertEquals(1, pack.closeCount());
    }

    @Test
    void repeatedCloseAndReopenUsesFreshManifestAndStreams() throws Exception {
        for (int reload = 0; reload < 4; reload++) {
            String content = "reload-" + reload;
            var fixture = singleAliasPack("same-pack-name", content);
            try (var manager = new MultiPackResourceManager(PackType.CLIENT_RESOURCES,
                    TextureAliasResourcePack.wrapAll(List.of(fixture.pack()), NAMESPACE))) {
                for (int query = 0; query < 3; query++) {
                    assertArrayEquals(bytes(content), read(manager.listResources("textures", ignored -> true).get(ALIAS)));
                }
            }
            assertEquals(1, fixture.pack().closeCount());
        }
    }

    @Test
    void disablePropertyKeepsPhysicalPackUnwrapped() {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("physical-fallback", "canonical");
        String property = "erydon.texture_aliases.disable";
        String previous = System.getProperty(property);
        try {
            System.setProperty(property, "true");
            assertSame(
                    fixture.pack(),
                    TextureAliasResourcePack.wrap(fixture.pack(), NAMESPACE)
            );
        } finally {
            if (previous == null) {
                System.clearProperty(property);
            } else {
                System.setProperty(property, previous);
            }
            fixture.pack().close();
        }
        assertEquals(1, fixture.pack().closeCount());
    }

    @Test
    void resolvesAliasAndEnumeratesLogicalPath() throws Exception {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("base", "canonical");
        List<PackResources> wrapped =
                TextureAliasResourcePack.wrapAll(List.of(fixture.pack()), NAMESPACE);

        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, wrapped)) {
            assertArrayEquals(bytes("canonical"), read(manager.getResource(ALIAS).orElseThrow()));
            Resource enumerated = manager.listResources("textures", ignored -> true).get(ALIAS);
            assertNotNull(enumerated);
            assertArrayEquals(bytes("canonical"), read(enumerated));
        }
    }

    @Test
    void resolvesAndEnumeratesOptifineAliasPath() throws Exception {
        String namespace = "minecraft";
        String aliasPath = "optifine/ctm/glacium_aged/0_n.png";
        ResourceLocation alias = id(namespace, aliasPath);
        TextureAliasTestSupport.FakePack pack =
                new TextureAliasTestSupport.FakePack("optifine");
        populateSingleAlias(pack, namespace, aliasPath, "normal-bytes");
        PackResources wrapped = TextureAliasResourcePack.wrap(pack, namespace);

        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(
                             PackType.CLIENT_RESOURCES,
                             List.of(wrapped)
                     )) {
            assertArrayEquals(
                    bytes("normal-bytes"),
                    read(manager.getResource(alias).orElseThrow())
            );
            Resource enumerated = manager.listResources(
                    "optifine/ctm/glacium_aged",
                    ignored -> true
            ).get(alias);
            assertNotNull(enumerated);
            assertArrayEquals(bytes("normal-bytes"), read(enumerated));
        }
    }

    @Test
    void physicalFileInSamePackWinsForLookupAndEnumeration() throws Exception {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("base", "canonical");
        fixture.pack().put(ALIAS, "physical");
        PackResources wrapped = TextureAliasResourcePack.wrap(fixture.pack(), NAMESPACE);

        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, List.of(wrapped))) {
            assertArrayEquals(bytes("physical"), read(manager.getResource(ALIAS).orElseThrow()));
            assertArrayEquals(
                    bytes("physical"),
                    read(manager.listResources("textures", ignored -> true).get(ALIAS))
            );
        }
    }

    @Test
    void higherPriorityPhysicalOverrideWinsForLookupAndEnumeration() throws Exception {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("base", "canonical");
        TextureAliasTestSupport.FakePack override =
                new TextureAliasTestSupport.FakePack("override");
        override.put(ALIAS, "override");

        List<PackResources> wrapped =
                TextureAliasResourcePack.wrapAll(List.of(fixture.pack(), override), NAMESPACE);
        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, wrapped)) {
            assertWinner(manager.getResource(ALIAS).orElseThrow(), "override", "override");
            assertWinner(
                    manager.listResources("textures", ignored -> true).get(ALIAS),
                    "override",
                    "override"
            );
        }
    }

    @Test
    void higherPriorityAliasWinsOverLowerPhysicalForLookupAndEnumeration() throws Exception {
        TextureAliasTestSupport.FakePack lower =
                new TextureAliasTestSupport.FakePack("lower");
        lower.put(ALIAS, "lower-physical");
        TextureAliasTestSupport.AliasFixture higher =
                singleAliasPack("higher", "higher-canonical");

        List<PackResources> wrapped =
                TextureAliasResourcePack.wrapAll(List.of(lower, higher.pack()), NAMESPACE);
        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, wrapped)) {
            assertWinner(
                    manager.getResource(ALIAS).orElseThrow(),
                    "higher-canonical",
                    "higher"
            );
            assertWinner(
                    manager.listResources("textures", ignored -> true).get(ALIAS),
                    "higher-canonical",
                    "higher"
            );
        }
    }

    @Test
    void wrappingTheSameNamespaceTwiceIsIdempotent() {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("base", "canonical");
        PackResources once = TextureAliasResourcePack.wrap(fixture.pack(), NAMESPACE);
        PackResources twice = TextureAliasResourcePack.wrap(once, NAMESPACE);
        assertSame(once, twice);
        once.close();
        assertEquals(1, fixture.pack().closeCount());
    }

    @Test
    void supportsMultipleNamespacesWithoutDuplicatingAnExistingHandler() throws Exception {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("multi-namespace");
        populateSingleAlias(base, NAMESPACE, ALIAS_PATH, "erydon-canonical");
        ResourceLocation daedalonAlias = id("daedalon", ALIAS_PATH);
        populateSingleAlias(base, "daedalon", ALIAS_PATH, "daedalon-canonical");

        PackResources erydonWrapped = TextureAliasResourcePack.wrap(base, NAMESPACE);
        PackResources bothWrapped = TextureAliasResourcePack.wrap(erydonWrapped, "daedalon");
        PackResources wrappedAgain = TextureAliasResourcePack.wrap(bothWrapped, NAMESPACE);

        assertNotSame(erydonWrapped, bothWrapped);
        assertSame(bothWrapped, wrappedAgain);
        assertNotNull(TextureAliasResourcePack.findHandler(bothWrapped, NAMESPACE));
        assertNotNull(TextureAliasResourcePack.findHandler(bothWrapped, "daedalon"));
        assertArrayEquals(
                bytes("erydon-canonical"),
                read(bothWrapped.getResource(PackType.CLIENT_RESOURCES, ALIAS))
        );
        assertArrayEquals(
                bytes("daedalon-canonical"),
                read(bothWrapped.getResource(PackType.CLIENT_RESOURCES, daedalonAlias))
        );

        bothWrapped.close();
        assertEquals(1, base.closeCount());
    }

    @Test
    void familyWrapperCoversEveryUnifiedPackNamespace() {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("family");
        for (String namespace : TextureAliasResourcePack.FAMILY_NAMESPACES) {
            populateSingleAlias(
                    base,
                    namespace,
                    ALIAS_PATH,
                    namespace + "-canonical"
            );
        }

        PackResources wrapped =
                TextureAliasResourcePack.wrapFamilyNamespaces(base);

        for (String namespace : TextureAliasResourcePack.FAMILY_NAMESPACES) {
            assertNotNull(TextureAliasResourcePack.findHandler(wrapped, namespace));
        }
        wrapped.close();
        assertEquals(1, base.closeCount());
    }

    @Test
    void familyWrapperSkipsNotReadyVirtualPackOutsideFamilyNamespaces() {
        TextureAliasTestSupport.NullStreamPack pack =
                new TextureAliasTestSupport.NullStreamPack(
                        "PFM-Runtime-RP",
                        Set.of("pfm")
                );

        assertSame(pack, TextureAliasResourcePack.wrapFamilyNamespaces(pack));
        assertEquals(0, pack.openCount());
        pack.close();
        assertEquals(1, pack.closeCount());
    }

    @Test
    void nullManifestStreamIsTreatedAsMissing() {
        TextureAliasTestSupport.NullStreamPack pack =
                new TextureAliasTestSupport.NullStreamPack(
                        "not-ready",
                        Set.of(NAMESPACE)
                );

        assertSame(pack, TextureAliasResourcePack.wrap(pack, NAMESPACE));
        assertEquals(1, pack.openCount());
        pack.close();
        assertEquals(1, pack.closeCount());
    }

    @Test
    void findResourcesRequiresAPathSegmentBoundary() {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("prefix-boundary");
        byte[] canonical = bytes("canonical");
        ResourceLocation blob = blobId(NAMESPACE, canonical);
        ResourceLocation sibling = id(NAMESPACE, "textures/blockade/not-a-block.png");
        base.putBytes(blob, canonical);
        LinkedHashMap<ResourceLocation, ResourceLocation> aliases = linkedAliases(ALIAS, blob);
        aliases.put(sibling, blob);
        addManifest(base, NAMESPACE, aliases, false);
        PackResources wrapped = TextureAliasResourcePack.wrap(base, NAMESPACE);
        Map<ResourceLocation, IoSupplier<InputStream>> found = new LinkedHashMap<>();

        wrapped.listResources(
                PackType.CLIENT_RESOURCES,
                NAMESPACE,
                "textures/block",
                found::put
        );

        assertEquals(Set.of(ALIAS), found.keySet());
        wrapped.close();
    }

    @Test
    void validatesASharedCanonicalBlobOnlyOnceWhileWrapping() {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("shared-blob");
        byte[] canonical = bytes("canonical");
        ResourceLocation blob = blobId(NAMESPACE, canonical);
        ResourceLocation secondAlias = id(NAMESPACE, "textures/gui/shared.png");
        base.putBytes(blob, canonical);
        LinkedHashMap<ResourceLocation, ResourceLocation> aliases = linkedAliases(ALIAS, blob);
        aliases.put(secondAlias, blob);
        addManifest(base, NAMESPACE, aliases, false);
        base.resetSupplierReads();

        PackResources wrapped = TextureAliasResourcePack.wrap(base, NAMESPACE);

        assertEquals(1, base.supplierReads(blob));
        wrapped.close();
        assertEquals(1, base.closeCount());
    }

    @Test
    void higherModPackAliasWinsOverLowerPhysical() throws Exception {
        TextureAliasTestSupport.FakeModPack lower =
                new TextureAliasTestSupport.FakeModPack("lower-mod");
        lower.put(ALIAS, "lower-physical");
        TextureAliasTestSupport.FakeModPack higher =
                new TextureAliasTestSupport.FakeModPack("higher-mod");
        populateSingleAlias(higher, NAMESPACE, ALIAS_PATH, "higher-canonical");

        List<ModResourcePack> children =
                TextureAliasResourcePack.wrapAllModPacks(List.of(lower, higher), NAMESPACE);
        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, new java.util.ArrayList<>(children))) {
            assertWinner(
                    manager.getResource(ALIAS).orElseThrow(),
                    "higher-canonical",
                    "higher-mod"
            );
        }
        assertEquals(1, lower.closeCount());
        assertEquals(1, higher.closeCount());
    }

    @Test
    void higherModPackPhysicalWinsOverLowerAlias() throws Exception {
        TextureAliasTestSupport.FakeModPack lower =
                new TextureAliasTestSupport.FakeModPack("lower-mod");
        populateSingleAlias(lower, NAMESPACE, ALIAS_PATH, "lower-canonical");
        TextureAliasTestSupport.FakeModPack higher =
                new TextureAliasTestSupport.FakeModPack("higher-mod");
        higher.put(ALIAS, "higher-physical");

        List<ModResourcePack> children =
                TextureAliasResourcePack.wrapAllModPacks(List.of(lower, higher), NAMESPACE);
        try (MultiPackResourceManager manager =
                     new MultiPackResourceManager(PackType.CLIENT_RESOURCES, new java.util.ArrayList<>(children))) {
            assertWinner(
                    manager.getResource(ALIAS).orElseThrow(),
                    "higher-physical",
                    "higher-mod"
            );
        }
        assertEquals(1, lower.closeCount());
        assertEquals(1, higher.closeCount());
    }

    @Test
    void managerClosesWrappedDelegateExactlyOnce() {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("close-once", "canonical");
        PackResources wrapped = TextureAliasResourcePack.wrap(fixture.pack(), NAMESPACE);

        try (MultiPackResourceManager ignored =
                     new MultiPackResourceManager(
                             PackType.CLIENT_RESOURCES,
                             List.of(wrapped)
                     )) {
            assertEquals(0, fixture.pack().closeCount());
        }

        assertEquals(1, fixture.pack().closeCount());
    }

    @Test
    void invalidBlobHashFailsAndClosesPack() {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("bad-hash");
        ResourceLocation declaredBlob = blobId(NAMESPACE, bytes("declared-contents"));
        base.put(declaredBlob, "different-contents");
        addManifest(base, NAMESPACE, linkedAliases(ALIAS, declaredBlob), false);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> TextureAliasResourcePack.wrap(base, NAMESPACE)
        );

        assertTrue(exception.getCause().getMessage().contains("hash"));
        assertEquals(1, base.closeCount());
    }

    @Test
    void metadataBackedAliasIsExcludedAndClosesPack() {
        TextureAliasTestSupport.AliasFixture fixture =
                singleAliasPack("metadata", "canonical");
        addManifest(
                fixture.pack(),
                NAMESPACE,
                linkedAliases(fixture.alias(), fixture.blob()),
                true
        );

        assertThrows(
                IllegalStateException.class,
                () -> TextureAliasResourcePack.wrap(fixture.pack(), NAMESPACE)
        );
        assertEquals(1, fixture.pack().closeCount());
    }

    @Test
    void danglingTargetFailsWithDiagnosticAndClosesPack() {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("broken");
        ResourceLocation missingBlob = blobId(NAMESPACE, bytes("missing"));
        addManifest(base, NAMESPACE, linkedAliases(ALIAS, missingBlob), false);

        IllegalStateException exception = assertThrows(
                IllegalStateException.class,
                () -> TextureAliasResourcePack.wrap(base, NAMESPACE)
        );

        assertTrue(exception.getMessage().contains("broken"));
        assertTrue(exception.getMessage().contains(NAMESPACE));
        assertEquals(1, base.closeCount());
    }

    @Test
    void crossNamespaceTargetIsRejectedAndClosesPack() {
        TextureAliasTestSupport.FakePack base =
                new TextureAliasTestSupport.FakePack("cross-namespace");
        ResourceLocation otherBlob = blobId("other", bytes("canonical"));
        base.putBytes(otherBlob, bytes("canonical"));
        addManifest(base, NAMESPACE, linkedAliases(ALIAS, otherBlob), false);

        assertThrows(
                IllegalStateException.class,
                () -> TextureAliasResourcePack.wrap(base, NAMESPACE)
        );
        assertEquals(1, base.closeCount());
    }

    @Test
    void failedModPackBatchClosesEveryOriginalPackExactlyOnce() {
        TextureAliasTestSupport.FakeModPack valid =
                new TextureAliasTestSupport.FakeModPack("valid");
        populateSingleAlias(valid, NAMESPACE, ALIAS_PATH, "canonical");
        TextureAliasTestSupport.FakeModPack broken =
                new TextureAliasTestSupport.FakeModPack("broken");
        ResourceLocation missingBlob = blobId(NAMESPACE, bytes("missing"));
        addManifest(broken, NAMESPACE, linkedAliases(ALIAS, missingBlob), false);

        assertThrows(
                IllegalStateException.class,
                () -> TextureAliasResourcePack.wrapAllModPacks(
                        List.of(valid, broken),
                        NAMESPACE
                )
        );

        assertEquals(1, valid.closeCount());
        assertEquals(1, broken.closeCount());
    }

    private static void assertWinner(
            Resource resource,
            String expectedContents,
            String expectedPackName
    ) throws IOException {
        assertNotNull(resource);
        assertArrayEquals(bytes(expectedContents), read(resource));
        assertEquals(expectedPackName, resource.sourcePackId());
    }

    private static byte[] read(Resource resource) throws IOException {
        try (InputStream input = resource.open()) {
            return input.readAllBytes();
        }
    }

    private static byte[] read(IoSupplier<InputStream> supplier) throws IOException {
        try (InputStream input = supplier.get()) {
            return input.readAllBytes();
        }
    }
}
