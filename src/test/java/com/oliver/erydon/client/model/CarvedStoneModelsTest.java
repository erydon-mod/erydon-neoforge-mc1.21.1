package com.oliver.erydon.client.model;

import com.google.gson.JsonParser;
import com.oliver.erydon.block.AlcoveBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

final class CarvedStoneModelsTest {
    private static final Path ASSETS = Path.of("src/main/resources/assets/erydon");

    // A reflective proxy would eagerly initialise the Minecraft block registry.
    private static final class Child implements BakedModel {
        @Override public List<BakedQuad> getQuads(BlockState state, Direction face, RandomSource random) {
            return List.of();
        }

        @Override public boolean useAmbientOcclusion() { return true; }
        @Override public boolean isGui3d() { return true; }
        @Override public boolean usesBlockLight() { return true; }
        @Override public boolean isCustomRenderer() { return false; }
        @Override public TextureAtlasSprite getParticleIcon() { return null; }
        @Override public ItemTransforms getTransforms() { return null; }
        @Override public ItemOverrides getOverrides() { return null; }
    }

    @Test
    void vanillaFallbackWaitsUntilFirstUseAndBakesOnlyOnce() {
        var count = new AtomicInteger();
        var deferred = new CarvedStoneModels.Deferred(null, () -> {
            count.incrementAndGet();
            return new Child();
        });
        assertNull(deferred.getParticleIcon());
        assertTrue(deferred.useAmbientOcclusion());
        assertEquals(0, count.get());
        assertTrue(deferred.getQuads(null, null, null).isEmpty());
        assertTrue(deferred.getQuads(null, null, null).isEmpty());
        assertEquals(1, count.get());
    }

    @Test
    void everyFinishBindsItsOwnSpriteAndNativeRepeatRule() throws Exception {
        for (String family : CarvedStoneModels.FAMILIES) {
            int count = 0;
            String marker = "_" + family + ".json";
            try (var states = Files.newDirectoryStream(ASSETS.resolve("blockstates"), "*" + marker)) {
                for (Path file : states) {
                    count++;
                    String name = file.getFileName().toString();
                    String finish = name.substring(0, name.length() - marker.length());
                    String path = finish + "_" + family;
                    String sprite = "erydon:block/" + (finish.endsWith("_aged")
                            ? finish.substring(0, finish.length() - 5) + "_block_aged" : finish + "_block");
                    assertTrue(Files.readString(file).contains("erydon:block/internal/wrapped/" + path + "\""), path);
                    for (String folder : new String[]{"item", "block/internal/wrapped"}) {
                        var data = JsonParser.parseString(Files.readString(
                                ASSETS.resolve("models/" + folder + "/" + name))).getAsJsonObject();
                        assertEquals(sprite, data.getAsJsonObject("textures").get("particle").getAsString(), path);
                    }
                    String rule = Files.readString(ASSETS.resolveSibling("minecraft")
                            .resolve("synapheia/erydon/" + finish + "/z_carved_stone.properties"));
                    assertTrue(rule.contains("erydon:" + path), path);
                    assertTrue(rule.contains("tiles=0-35"), path);
                    for (var suffix : CarvedStoneModels.suffixes(family)) {
                        ResourceLocation child;
                        if (ErydonModelFamilyIndex.isAlcoveBlock(path)) child = AlcoveBakedModel.modelId(path, suffix);
                        else if (ErydonModelFamilyIndex.isSurroundBlock(path)) child = SurroundBakedModel.modelId(path, suffix);
                        else {
                            assertTrue(ErydonModelFamilyIndex.isCorniceBlock(path), path);
                            child = CorniceBakedModel.modelId(path, suffix);
                        }
                        var binding = CarvedStoneModels.binding(child);
                        assertNotNull(binding, child::toString);
                        assertEquals(family + "/" + suffix, binding.key(), path);
                        assertEquals(sprite, binding.texture().toString(), path);
                    }
                }
            }
            assertEquals(family.startsWith("alcove_") ? 162 : 54, count, family);
        }
        assertNull(CarvedStoneModels.binding(ResourceLocation.fromNamespaceAndPath("erydon", "block/arch/romanesque/aganite_arch_romanesque_icon")));
        assertNull(CarvedStoneModels.binding(ResourceLocation.fromNamespaceAndPath("other", "block/cornice/romanesque/aganite_cornice_romanesque_icon")));
    }

    @Test
    void everySharedPartSplitsAtSpriteBoundaries() throws Exception {
        var seen = new HashSet<ResourceLocation>();
        for (String family : CarvedStoneModels.FAMILIES) {
            for (String suffix : CarvedStoneModels.suffixes(family)) {
                String key = family + "/" + suffix;
                var id = CarvedStoneModels.source(key);
                assertTrue(seen.add(id), key);
                var json = JsonParser.parseString(Files.readString(ASSETS.resolve(id.getPath())));
                var surfaces = ErydonRawModelLoadingPlugin.surfaceSnapshots(key, id, json);
                assertFalse(surfaces.isEmpty(), key);
                for (var surface : surfaces) {
                    for (var uv : surface.normalizedUvs()) for (float n : uv) {
                        assertTrue(Float.isFinite(n) && n >= -1e-6F && n <= 1.000001F, key);
                    }
                }
            }
        }
        assertEquals(76, seen.size());
    }

    @Test
    void eachAlcoveRowAndSpanUsesExactlyOneFittedPart() {
        for (String family : CarvedStoneModels.FAMILIES) {
            if (!family.startsWith("alcove_")) continue;
            String path = "latmion_aged_" + family;
            Map<ResourceLocation, BakedModel> models = new HashMap<>();
            var components = new AlcoveBakedModel.ComponentModels(path, id -> {
                var model = new Child();
                models.put(id, model);
                return model;
            });
            assertEquals(25, models.size());
            for (var row : AlcoveBlock.AlcovePart.values()) for (var span : AlcoveBlock.AlcoveSpan.values()) {
                var selected = components.forState(row, span);
                assertEquals(1, selected.size());
                var suffix = row.getSerializedName() + "_" + span.getSerializedName();
                assertSame(models.get(AlcoveBakedModel.modelId(path, suffix)), selected.get(0));
                assertSame(selected, components.forState(row, span));
            }
        }
    }
}
