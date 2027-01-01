package com.oliver.erydon.client;

import com.oliver.erydon.HighPolishSettings;
import net.minecraft.server.packs.PackLocationInfo;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.repository.PackSource;
import net.minecraft.server.packs.resources.IoSupplier;
import net.minecraft.server.packs.metadata.MetadataSectionSerializer;
import net.minecraft.resources.ResourceLocation;
import java.io.*;
import java.util.*;

/** Reload-only stone and command labels. Never inspects textures, registries or worlds. */
public final class HighPolishLabelsPack implements PackResources {
    private static final Map<String, List<String>> FINISH_LABELS = Map.of(
            "en_us", List.of("Honed", "Polished", "Ganosis"),
            "de_de", List.of("Geschliffen", "Poliert", "Ganosis"),
            "es_es", List.of("Apomazado", "Pulido", "Ganosis"),
            "fr_fr", List.of("Finition adoucie", "Finition polie", "Ganosis"),
            "ja_jp", List.of("つや消し研磨", "研磨", "ガノーシス"));
    private final Map<ResourceLocation, IoSupplier<InputStream>> resources;

    private HighPolishLabelsPack(Map<ResourceLocation, IoSupplier<InputStream>> resources) {
        this.resources = Map.copyOf(resources);
    }

    public static List<PackResources> append(PackType type, List<PackResources> packs,
                                             HighPolishSettings settings) {
        if (type != PackType.CLIENT_RESOURCES) return packs;
        Map<ResourceLocation, IoSupplier<InputStream>> overrides = new HashMap<>();
        for (var language : FINISH_LABELS.entrySet()) {
            var labels = new com.google.gson.JsonObject();
            Bundled.LANGUAGES.get(language.getKey()).forEach((key, name) -> {
                if (!key.startsWith("block.erydon.") && !key.startsWith("item.erydon.")) return;
                String path = key.substring(key.indexOf("erydon.") + "erydon.".length());
                if (!PolishedStoneMaterials.includes("erydon", path)) return;
                String label = language.getValue().get(PolishedStoneMaterials.level(settings, path).ordinal());
                labels.addProperty(key, finishedName(name, path, label));
            });
            for (String material : HighPolishSettings.MATERIALS) {
                var level = settings.level(material, HighPolishSettings.Finish.PLAIN);
                labels.addProperty("command.erydon.swap.material." + material,
                        Character.toUpperCase(material.charAt(0)) + material.substring(1) + " "
                                + language.getValue().get(level.ordinal()));
            }
            byte[] bytes = labels.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8);
            overrides.put(ResourceLocation.fromNamespaceAndPath("erydon", "lang/" + language.getKey() + ".json"),
                    () -> new ByteArrayInputStream(bytes));
        }
        List<PackResources> result = new ArrayList<>(packs);
        result.add(new HighPolishLabelsPack(overrides));
        return result;
    }

    static String finishedName(String original, String path, String label) {
        // Only a stone-finish word immediately after the known material is replaceable.
        // In particular, "Bronze Polished" and other authored metal descriptors stay intact.
        String material = path.substring(0, path.indexOf('_'));
        String prefix = Character.toUpperCase(material.charAt(0)) + material.substring(1) + " ";
        if (original.startsWith(prefix)) {
            String rest = original.substring(prefix.length());
            for (String old : List.of("Honed", "Polished", "Mirror", "Ganosis", "Geschliffen", "Poliert",
                    "Spiegelglanz", "Apomazado", "Pulido", "Espejo")) {
                if (rest.startsWith(old + " ")) { original = prefix + rest.substring(old.length() + 1); break; }
            }
        }
        return original + " (" + label + ")";
    }

    private static final class Bundled {
        private static final Map<String, Map<String, String>> LANGUAGES = read();
        private static Map<String, Map<String, String>> read() {
            Map<String, Map<String, String>> result = new HashMap<>();
            for (String language : FINISH_LABELS.keySet()) {
                String path = "/assets/erydon/lang/" + language + ".json";
                try (InputStream input = HighPolishLabelsPack.class.getResourceAsStream(path)) {
                    if (input == null) throw new IOException("Missing bundled language " + path);
                    var json = com.google.gson.JsonParser.parseReader(new InputStreamReader(input,
                            java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
                    Map<String, String> names = new HashMap<>();
                    json.entrySet().forEach(entry -> names.put(entry.getKey(), entry.getValue().getAsString()));
                    result.put(language, Map.copyOf(names));
                } catch (IOException failure) { throw new java.io.UncheckedIOException(failure); }
            }
            return Map.copyOf(result);
        }
    }

    @Override public IoSupplier<InputStream> getResource(PackType type, ResourceLocation id) {
        return type == PackType.CLIENT_RESOURCES ? resources.get(id) : null;
    }
    @Override public IoSupplier<InputStream> getRootResource(String... segments) { return null; }
    @Override public Set<String> getNamespaces(PackType type) {
        return type == PackType.CLIENT_RESOURCES ? Set.of("erydon") : Set.of();
    }
    @Override public void listResources(PackType type, String namespace, String prefix, ResourceOutput consumer) {
        if (type != PackType.CLIENT_RESOURCES) return;
        resources.forEach((id, input) -> {
            if (id.getNamespace().equals(namespace) && (prefix.isEmpty() || id.getPath().startsWith(prefix + "/"))) consumer.accept(id, input);
        });
    }
    @Override public <T> T getMetadataSection(MetadataSectionSerializer<T> reader) { return null; }
    @Override public PackLocationInfo location() {
        return new PackLocationInfo("erydon:stone_finish_labels", net.minecraft.network.chat.Component.literal("ERYDON"),
                PackSource.BUILT_IN, java.util.Optional.empty());
    }
    @Override public void close() { }
}
