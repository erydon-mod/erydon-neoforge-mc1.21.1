package com.oliver.erydon.client.texturealias;

import net.fabricmc.fabric.api.resource.ModResourcePack;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.resources.ResourceLocation;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

final class TextureAliasTestSupport {
    static final String NAMESPACE = "erydon";
    static final String ALIAS_PATH = "textures/block/pilot_alias.png";
    static final ResourceLocation ALIAS = id(NAMESPACE, ALIAS_PATH);

    private TextureAliasTestSupport() {
    }

    static AliasFixture singleAliasPack(String name, String contents) {
        FakePack pack = new FakePack(name);
        return populateSingleAlias(pack, NAMESPACE, ALIAS_PATH, contents);
    }

    static AliasFixture populateSingleAlias(
            FakePack pack,
            String namespace,
            String aliasPath,
            String contents
    ) {
        ResourceLocation alias = id(namespace, aliasPath);
        byte[] canonicalBytes = bytes(contents);
        ResourceLocation blob = blobId(namespace, canonicalBytes);
        pack.putBytes(blob, canonicalBytes);
        addManifest(
                pack,
                namespace,
                linkedAliases(alias, blob),
                false
        );
        return new AliasFixture(pack, alias, blob);
    }

    static void addManifest(
            FakePack pack,
            String namespace,
            Map<ResourceLocation, ResourceLocation> aliases,
            boolean mcmetaPresent
    ) {
        addManifest(pack, namespace, aliases, mcmetaPresent, "test");
    }

    static void addManifest(
            FakePack pack,
            String namespace,
            Map<ResourceLocation, ResourceLocation> aliases,
            boolean mcmetaPresent,
            String tier
    ) {
        pack.put(
                id(namespace, TextureAliasManifest.MANIFEST_PATH),
                manifest(namespace, aliases, mcmetaPresent, tier)
        );
    }

    static LinkedHashMap<ResourceLocation, ResourceLocation> linkedAliases(
            ResourceLocation firstAlias,
            ResourceLocation firstTarget
    ) {
        LinkedHashMap<ResourceLocation, ResourceLocation> aliases = new LinkedHashMap<>();
        aliases.put(firstAlias, firstTarget);
        return aliases;
    }

    static ResourceLocation blobId(String namespace, byte[] contents) {
        return id(namespace, "texture_blobs/" + sha256(contents) + ".png");
    }

    static ResourceLocation id(String namespace, String path) {
        return ResourceLocation.fromNamespaceAndPath(namespace, path);
    }

    static byte[] bytes(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    static String sha256(byte[] data) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(data));
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is unavailable", exception);
        }
    }

    private static String manifest(
            String namespace,
            Map<ResourceLocation, ResourceLocation> aliases,
            boolean mcmetaPresent,
            String tier
    ) {
        StringBuilder json = new StringBuilder(
                "{\"schema_version\":1,\"format\":\"erydon-texture-aliases\","
                        + "\"namespace\":\"" + namespace + "\",\"tier\":\"" + tier
                        + "\",\"aliases\":["
        );
        boolean first = true;
        Set<ResourceLocation> blobs = new LinkedHashSet<>();
        for (Map.Entry<ResourceLocation, ResourceLocation> entry : aliases.entrySet()) {
            if (!first) {
                json.append(',');
            }
            first = false;
            ResourceLocation alias = entry.getKey();
            ResourceLocation target = entry.getValue();
            String fileSha = hashFromBlobPath(target.getPath());
            String fullTarget = target.getNamespace().equals(namespace)
                    ? "assets/" + namespace + "/" + target.getPath()
                    : target.toString();
            String logicalPath = alias.getPath();
            if (logicalPath.startsWith("textures/")) {
                logicalPath = logicalPath.substring("textures/".length());
            }
            logicalPath = logicalPath.substring(0, logicalPath.length() - ".png".length());
            json.append("{\"file_sha256\":\"").append(fileSha)
                    .append("\",\"logical_id\":\"")
                    .append(alias.getNamespace()).append(':').append(logicalPath)
                    .append("\",\"mcmeta_present\":").append(mcmetaPresent)
                    .append(",\"mcmeta_sha256\":null,\"path\":\"").append(alias.getPath())
                    .append("\",\"role\":\"albedo\",\"source\":\"test\",\"target\":\"")
                    .append(fullTarget)
                    .append("\",\"tier\":\"").append(tier).append("\"}");
            blobs.add(target);
        }

        json.append("],\"blobs\":[");
        first = true;
        for (ResourceLocation blob : blobs) {
            if (!first) {
                json.append(',');
            }
            first = false;
            json.append("{\"file_sha256\":\"").append(hashFromBlobPath(blob.getPath()))
                    .append("\",\"target\":\"assets/").append(namespace).append('/')
                    .append(blob.getPath()).append("\"}");
        }
        return json.append("]}").toString();
    }

    private static String hashFromBlobPath(String path) {
        String prefix = "texture_blobs/";
        String suffix = ".png";
        if (path.startsWith(prefix) && path.endsWith(suffix)) {
            return path.substring(prefix.length(), path.length() - suffix.length());
        }
        return "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    }

    record AliasFixture(FakePack pack, ResourceLocation alias, ResourceLocation blob) {
    }

    static class FakePack implements PackResources {
        private final String name;
        private final Map<ResourceLocation, byte[]> resources = new LinkedHashMap<>();
        private final Map<ResourceLocation, Integer> supplierReads = new LinkedHashMap<>();
        private int closeCount;

        FakePack(String name) {
            this.name = name;
        }

        void put(ResourceLocation id, String value) {
            putBytes(id, bytes(value));
        }

        void putBytes(ResourceLocation id, byte[] value) {
            resources.put(id, value.clone());
        }

        void resetSupplierReads() {
            supplierReads.clear();
        }

        int supplierReads(ResourceLocation id) {
            return supplierReads.getOrDefault(id, 0);
        }

        int closeCount() {
            return closeCount;
        }

        @Override
        public IoSupplier<InputStream> getRootResource(String... segments) {
            return null;
        }

        @Override
        public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
            if (type != PackType.CLIENT_RESOURCES) {
                return null;
            }
            byte[] value = resources.get(id);
            if (value == null) {
                return null;
            }
            return () -> {
                supplierReads.merge(id, 1, Integer::sum);
                return new ByteArrayInputStream(value);
            };
        }

        @Override
        public void listResources(
                PackType type,
                String namespace,
                String prefix,
                ResourceOutput consumer
        ) {
            if (type != PackType.CLIENT_RESOURCES) {
                return;
            }
            resources.entrySet().stream()
                    .filter(entry -> entry.getKey().getNamespace().equals(namespace))
                    .filter(entry -> matchesPrefix(entry.getKey().getPath(), prefix))
                    .sorted(Map.Entry.comparingByKey())
                    .forEach(entry -> consumer.accept(
                            entry.getKey(),
                            () -> {
                                supplierReads.merge(entry.getKey(), 1, Integer::sum);
                                return new ByteArrayInputStream(entry.getValue());
                            }
                    ));
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            if (type != PackType.CLIENT_RESOURCES) {
                return Set.of();
            }
            Set<String> namespaces = new LinkedHashSet<>();
            resources.keySet().forEach(id -> namespaces.add(id.getNamespace()));
            return namespaces;
        }

        @Override
        public <T> T getMetadataSection(MetadataSectionSerializer<T> metaReader) {
            return null;
        }

        @Override
        public net.minecraft.server.packs.PackLocationInfo location() {
            return com.oliver.erydon.client.TestResourcePacks.info(name);
        }

        @Override
        public void close() {
            closeCount++;
        }
    }

    static final class FakeModPack extends FakePack implements ModResourcePack {
        FakeModPack(String name) {
            super(name);
        }

        @Override
        public ModResourcePack createOverlay(String overlay) { return null; }

        @Override
        public ModMetadata getFabricModMetadata() {
            return null;
        }
    }

    static final class NullStreamPack extends FakePack {
        private final Set<String> namespaces;
        private int openCount;

        NullStreamPack(String name, Set<String> namespaces) {
            super(name);
            this.namespaces = Set.copyOf(namespaces);
        }

        int openCount() {
            return openCount;
        }

        @Override
        public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
            if (type != PackType.CLIENT_RESOURCES) {
                return null;
            }
            openCount++;
            return () -> null;
        }

        @Override
        public Set<String> getNamespaces(PackType type) {
            return type == PackType.CLIENT_RESOURCES ? namespaces : Set.of();
        }
    }

    private static boolean matchesPrefix(String path, String prefix) {
        return prefix.isEmpty() || path.equals(prefix) || path.startsWith(prefix + "/");
    }
}
