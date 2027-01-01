package com.oliver.erydon.client.pom;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.MetallicMaterials;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.SpriteLoader;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.resources.ResourceLocation;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Rebuilt once per block-atlas upload. ResourceManager reads also honour virtual texture aliases. */
public final class MetallicLookupTexture {
    public static final ResourceLocation TEXTURE_ID = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "metal_lookup");

    private MetallicLookupTexture() { }

    public static void registerPlaceholder() {
        install(createTexture(new byte[4], 1, 1));
    }

    public static void rebuildAfterBlockAtlasUpload(TextureAtlas atlas, SpriteLoader.Preparations result) {
        if (!TextureAtlas.LOCATION_BLOCKS.equals(atlas.location())) return;
        try {
            ResourceManager resources = Minecraft.getInstance().getResourceManager();
            List<MetallicLookupLayout.SpriteData> records = new ArrayList<>();
            int skipped = 0;
            List<TextureAtlasSprite> sprites = result.regions().values().stream().distinct()
                    .sorted(Comparator.comparing(sprite -> sprite.contents().name().toString())).toList();
            for (TextureAtlasSprite sprite : sprites) {
                ResourceLocation id = sprite.contents().name();
                var material = MetallicMaterials.classify(id.getNamespace(), id.getPath());
                // Unknown alloys retain native PBR. Do not decode every ordinary stone
                // sprite merely to discover that it is outside the supported alloy set.
                if (material == null || material.alloy() == MetallicMaterials.AUTHORED
                        && material.kind() != MetallicMaterials.GLOSS_COVER) continue;
                try {
                    MetallicLookupLayout.SpriteData record = readSprite(resources, sprite, material);
                    if (record != null) {
                        records.add(record);
                    }
                } catch (IOException | IllegalArgumentException exception) {
                    skipped++;
                    Erydon.LOGGER.warn("[{}] Metal lookup kept native rendering for {}: {}",
                            Erydon.MOD_ID, id, exception.getMessage());
                }
            }
            MetallicLookupLayout.Encoded encoded = MetallicLookupLayout.encode(result.width(), result.height(), records);
            byte[] rgba = encoded.rgba();
            install(createTexture(rgba, encoded.width(), encoded.height()));
            Erydon.LOGGER.info("[{}] Metal lookup ready: sprites={}, masks={}, skipped={}, runtimeBytes={}, atlas={}x{}.",
                    Erydon.MOD_ID, encoded.recordCount(), encoded.uniqueMasks(), skipped, rgba.length, result.width(), result.height());
        } catch (RuntimeException exception) {
            registerPlaceholder();
            Erydon.LOGGER.warn("[{}] Metal lookup unavailable; native materials retained: {}", Erydon.MOD_ID, exception.getMessage());
        }
    }

    private static MetallicLookupLayout.SpriteData readSprite(ResourceManager resources, TextureAtlasSprite sprite,
                                                               MetallicMaterials.Candidate material) throws IOException {
        ResourceLocation id = sprite.contents().name();
        int width = sprite.contents().width(), height = sprite.contents().height();
        // The saved finish enum selects these exact sprites. No colour/PBR
        // heuristic or texture decoding is needed to identify the inset.
        if (material.kind() == MetallicMaterials.GLOSS_COVER) {
            return MetallicLookupLayout.glossCover(sprite.getX(), sprite.getY(), width, height);
        }
        ResourceLocation specularId = resourceId(id, "_s");
        int[] specular;
        boolean nativePair = false;
        try (NativeImage image = readImage(resources, specularId)) {
            if (image == null) {
                if (!material.pureMetalFallback()) return null;
                specular = null;
            } else {
                requireDimensions(image, width, height, specularId);
                specular = pixels(image);
                boolean anyMetal = false;
                for (int value : specular) if (((value >>> 8) & 255) >= 230) { anyMetal = true; break; }
                if (!anyMetal) {
                    nativePair = MetallicMaterials.nativeBronzeCounterpart(id.getPath()) != null
                            && MetallicMaterials.nativeBronzePlaceholder(width, height, specular);
                    if (!nativePair) return null; // Other explicit nonmetal pack overrides take precedence.
                }
            }
        }
        ResourceLocation albedoId = resourceId(id, "");
        int[] albedo;
        try (NativeImage image = readImage(resources, albedoId)) {
            if (image == null) throw new IllegalArgumentException("Missing albedo resource " + albedoId);
            // Animated strip images differ from the stitched frame; keep their native path until animation is supported.
            requireDimensions(image, width, height, albedoId);
            albedo = pixels(image);
        }
        byte[] coverage = MetallicMaterials.coverage(albedo, specular, material.pureMetalFallback());
        if (nativePair) {
            ResourceLocation counterpart = ResourceLocation.fromNamespaceAndPath(id.getNamespace(), MetallicMaterials.nativeBronzeCounterpart(id.getPath()));
            ResourceLocation groutId = resourceId(counterpart, "");
            try (NativeImage image = readImage(resources, groutId)) {
                if (image == null) throw new IllegalArgumentException("Missing native bronze counterpart " + groutId);
                requireDimensions(image, width, height, groutId);
                coverage = MetallicMaterials.nativeBronzeCoverage(albedo, pixels(image));
                if (coverage == null) throw new IllegalArgumentException("Native bronze/grout pair changed; explicit PBR mask required");
            }
        }
        boolean anyVisibleMetal = false;
        for (byte value : coverage) if (value != 0) { anyVisibleMetal = true; break; }
        if (!anyVisibleMetal) return null;
        return new MetallicLookupLayout.SpriteData(sprite.getX(), sprite.getY(), width, height,
                material.kind(), material.alloy(), MetallicMaterials.roughness(coverage, specular, material.pureMetalFallback()),
                specular == null && material.pureMetalFallback(), coverage, MetallicMaterials.meanMetalAlbedo(coverage, albedo));
    }

    static ResourceLocation resourceId(ResourceLocation sprite, String suffix) {
        return ResourceLocation.fromNamespaceAndPath(sprite.getNamespace(), "textures/" + sprite.getPath() + suffix + ".png");
    }

    private static NativeImage readImage(ResourceManager resources, ResourceLocation id) throws IOException {
        var resource = resources.getResource(id);
        if (resource.isEmpty()) return null;
        try (var stream = resource.get().open()) {
            return NativeImage.read(NativeImage.Format.RGBA, stream);
        }
    }

    private static void requireDimensions(NativeImage image, int width, int height, ResourceLocation id) {
        if (image.getWidth() != width || image.getHeight() != height) {
            throw new IllegalArgumentException("Animated or mismatched image dimensions for " + id);
        }
    }

    private static int[] pixels(NativeImage image) {
        int width = image.getWidth(), height = image.getHeight();
        int[] result = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) result[y * width + x] = image.getPixelRGBA(x, y);
        }
        return result;
    }

    private static DynamicTexture createTexture(byte[] rgba, int width, int height) {
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int i = (y * width + x) * 4;
                image.setPixelRGBA(x, y, (rgba[i] & 255) | ((rgba[i + 1] & 255) << 8)
                        | ((rgba[i + 2] & 255) << 16) | ((rgba[i + 3] & 255) << 24));
            }
        }
        DynamicTexture texture = new ClampedNearestTexture(image);
        texture.setFilter(false, false);
        return texture;
    }

    private static void install(DynamicTexture texture) {
        Minecraft.getInstance().getTextureManager().register(TEXTURE_ID, texture);
    }

    /** Identifies the texels the material shader can currently read, including same-object reuploads. */
    public static long uploadRevision(DynamicTexture texture) {
        return texture instanceof ClampedNearestTexture lookup ? lookup.uploadRevision : 0;
    }

    private static final class ClampedNearestTexture extends DynamicTexture {
        private long uploadRevision;
        private ClampedNearestTexture(NativeImage image) { super(image); }
        @Override public void upload() {
            NativeImage image = getPixels();
            if (image == null) return;
            bind();
            image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), false, true, false, false);
            uploadRevision++;
        }
    }
}
