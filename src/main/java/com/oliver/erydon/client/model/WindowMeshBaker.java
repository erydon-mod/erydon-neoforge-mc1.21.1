package com.oliver.erydon.client.model;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.model.WindowBottomRail.CornerCuts;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelModifier;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/** Replace reviewed opaque volumes before shared pooling, corner cuts, rails and window glazing. */
public final class WindowMeshBaker {
    private static final String PREFIX = "block/window/";
    private static final String RESOURCE = "/assets/erydon/meshes/windows.json";

    private WindowMeshBaker() { }

    public static void register() {
        // Fabric initializes ordinary plugins before preparable ones. Use the
        // override phase so shared geometry pools the new surfaces, never the old bake.
        PreparableModelLoadingPlugin.register(
                (resources, executor) -> CompletableFuture.supplyAsync(() -> load(resources), executor),
                (windows, context) -> context.modifyModelAfterBake().register(ModelModifier.OVERRIDE_PHASE, (model, bake) -> {
                    ResourceLocation id = bake.resourceId();
                    if (bake.topLevelId() != null || id == null || !(model instanceof SimpleBakedModel)
                            || !id.getNamespace().equals(Erydon.MOD_ID) || !id.getPath().startsWith(PREFIX)
                            || bake.settings() != BlockModelRotation.X0_Y0
                            || !(bake.sourceModel() instanceof BlockModel source)) return model;
                    Template template = windows.get(parentPath(id));
                    if (template == null || !(bake.baker().getModel(template.parent) instanceof BlockModel master)
                            || source.getElements() != master.getElements()) return model;
                    String path = template.parent.getPath();
                    if (path.endsWith("_open_corner_post")) return model;
                    if (path.endsWith("_open_upper_single_mid")) {
                        // Only shorten a fanlight if its corner actually has the four-unit post.
                        String post = path.replace("_open_upper_single_mid", "_open_corner_post");
                        Template guarded = windows.get(post);
                        ResourceLocation child = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID,
                                id.getPath().replace("_open_upper_single_mid", "_open_corner_post"));
                        if (guarded == null || !(bake.baker().getModel(guarded.parent) instanceof BlockModel base)
                                || !(bake.baker().getModel(child) instanceof BlockModel postModel)
                                || postModel.getElements() != base.getElements()) return model;
                    }
                    TextureAtlasSprite stone = bake.textureGetter().apply(source.getMaterial("#stone"));
                    return template.replace(model, source, stone);
                }));
    }

    // Gothic puts "aged" before the window name, older material children put it last.
    static String parentPath(ResourceLocation id) {
        String path = id.getPath();
        int start = path.lastIndexOf('/') + 1;
        int marker = path.indexOf("_window_", start);
        if (marker < 0) return "";
        return path.substring(0, start) + path.substring(marker + 1, path.endsWith("_aged")
                ? path.length() - "_aged".length() : path.length());
    }

    /** One immutable set per resource reload. A pack can replace any master independently. */
    static Map<String, Template> load(ResourceManager resources) {
        // The empty map bypasses shell replacement and every French corner guard.
        if (!ErydonRawModelLoadingPlugin.sharedGeometryEnabled()) return Map.of();
        Map<String, Template> result = new HashMap<>();
        // The selection masks index the bundled masters. Never let a pack replace those masks.
        try (InputStream stream = WindowMeshBaker.class.getResourceAsStream(RESOURCE)) {
            if (stream == null) throw new IOException("Missing " + RESOURCE);
            var entries = JsonParser.parseReader(new InputStreamReader(stream, StandardCharsets.UTF_8)).getAsJsonObject();
            for (var entry : entries.entrySet()) {
                ResourceLocation parent = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, PREFIX + entry.getKey());
                ResourceLocation file = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "models/" + parent.getPath() + ".json");
                var active = resources.getResource(file);
                if (active.isEmpty()) continue;
                try (InputStream input = active.get().open()) {
                    Template template = checked(parent, entry.getValue().getAsJsonObject(), input.readAllBytes());
                    if (template != null) result.put(parent.getPath(), template);
                }
            }
        } catch (IOException | RuntimeException failure) {
            Erydon.LOGGER.warn("Window mesh data unavailable. Using authored components.", failure);
            return Map.of();
        }
        return Map.copyOf(result);
    }

    static Template checked(ResourceLocation parent, JsonObject entry, byte[] source) {
        if (!PlanarMeshFace.matches(entry, source)) return null;
        BitSet selected = new BitSet();
        for (var index : entry.getAsJsonArray("elements")) selected.set(index.getAsInt());
        List<PlanarMeshFace> faces = new ArrayList<>();
        for (var face : entry.getAsJsonArray("faces")) faces.add(new PlanarMeshFace(face.getAsJsonArray()));
        return new Template(parent, selected, List.copyOf(faces));
    }

    record Template(ResourceLocation parent, BitSet selected, List<PlanarMeshFace> faces) {
        BakedModel replace(BakedModel original, BlockModel source, TextureAtlasSprite stone) {
            if (parent.getPath().endsWith("_closed_lower_single")) return new CornerCuts(original, CornerCuts.Kind.CLOSED);
            if (parent.getPath().endsWith("_sill")) return new CornerCuts(original, CornerCuts.Kind.SILL);
            // Vanilla appends each element's faces in order to its culling bucket.
            // Keep the actual baked quads of the pane, leading, sash and other details.
            var sides = new EnumMap<Direction, List<BakedQuad>>(Direction.class);
            var general = new ArrayList<BakedQuad>();
            var buckets = new HashMap<Direction, java.util.Iterator<BakedQuad>>();
            RandomSource random = RandomSource.create(0);
            buckets.put(null, original.getQuads(null, null, random).iterator());
            for (Direction side : Direction.values()) {
                buckets.put(side, original.getQuads(null, side, random).iterator());
                sides.put(side, new ArrayList<>());
            }
            int index = 0;
            for (var element : source.getElements()) {
                boolean replace = selected.get(index++);
                for (var face : element.faces.values()) {
                    var bucket = buckets.get(face.cullForDirection());
                    if (!bucket.hasNext()) return original;
                    BakedQuad quad = bucket.next();
                    if (replace) {
                        if (!"#stone".equals(face.texture()) || quad.getSprite() != stone
                                || quad.getTintIndex() != -1 || !quad.isShade()) return original;
                    } else {
                        (face.cullForDirection() == null ? general : sides.get(face.cullForDirection())).add(quad);
                    }
                }
            }
            if (selected.length() > index || buckets.values().stream().anyMatch(java.util.Iterator::hasNext))
                return original;
            // A single panel can span multiple old buckets. Components rotate after baking
            // and already clear culling in both the Georgian and arched window families.
            for (PlanarMeshFace face : faces) general.add(face.bake(stone));
            BakedModel result = new SimpleBakedModel(List.copyOf(general), sides, original.useAmbientOcclusion(), original.usesBlockLight(),
                    original.isGui3d(), original.getParticleIcon(), original.getTransforms(), original.getOverrides());
            if (parent.getPath().endsWith("_open_upper_single_mid")) return new CornerCuts(result, CornerCuts.Kind.OPEN);
            if (parent.getPath().endsWith("_closed_upper_single")) return new CornerCuts(result, CornerCuts.Kind.CLOSED);
            return result;
        }
    }
}
