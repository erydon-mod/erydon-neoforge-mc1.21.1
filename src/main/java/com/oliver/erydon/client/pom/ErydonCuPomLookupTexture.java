package com.oliver.erydon.client.pom;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.model.SynapheiaGrout;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.List;

/** Owns the invalid placeholder and the post-atlas ERYDON repeat-CTM lookup texture. */
public final class ErydonCuPomLookupTexture {
    public static final ResourceLocation TEXTURE_ID = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "ctm_pom_lookup");

    public static void registerPlaceholder() {
        InlaySubstrateTransport.clearRecords();
        install(createInvalidTexture());
    }

    public static void rebuildAfterBlockAtlasUpload(TextureAtlas atlas) {
        if (!TextureAtlas.LOCATION_BLOCKS.equals(atlas.location())) {
            return;
        }
        try {
            List<ErydonCuPomFamilyDiscovery.Family> activeFamilies =
                    ErydonCuPomFamilyDiscovery.discover(Minecraft.getInstance().getResourceManager());
            List<ErydonCuPomLookupPlan.SpriteFamily> stitchedFamilies = new ArrayList<>(activeFamilies.size());
            for (ErydonCuPomFamilyDiscovery.Family family : activeFamilies) {
                stitchedFamilies.add(new ErydonCuPomLookupPlan.SpriteFamily(
                        family.name(), readPhases(atlas, family), family.tileLocal()));
            }
            List<ErydonCuPomLookupPlan.SpritePhase> groutBounds = SynapheiaGrout.maskIds().stream()
                    .map(id -> readBounds(atlas, id, "Tiled grout"))
                    .toList();
            ErydonCuPomLookupLayout.Encoded encoded =
                    ErydonCuPomLookupPlan.buildFamilies(stitchedFamilies, groutBounds);
            install(createTexture(encoded.rgba(), encoded.lookupWidth(), encoded.lookupHeight()));
            InlaySubstrateTransport.installRecords(activeFamilies);
            Erydon.LOGGER.info(
                    "[{}] CTM-POM lookup ready: families={}, phases={}, atlas={}x{}, runtimeBytes={}.",
                    Erydon.MOD_ID,
                    encoded.familyCount(),
                    encoded.recordCount(),
                    encoded.atlasWidth(),
                    encoded.atlasHeight(),
                    encoded.lookupWidth() * encoded.lookupHeight() * 4);
        } catch (RuntimeException exception) {
            registerPlaceholder();
            Erydon.LOGGER.warn(
                    "[{}] CTM-POM lookup validation failed; the invalid placeholder remains active: {}",
                    Erydon.MOD_ID,
                    exception.getMessage());
        }
    }

    private static List<ErydonCuPomLookupPlan.SpritePhase> readPhases(
            TextureAtlas atlas,
            ErydonCuPomFamilyDiscovery.Family family
    ) {
        List<ErydonCuPomLookupPlan.SpritePhase> phases =
                new ArrayList<>(ErydonCuPomLookupLayout.PHASES_PER_FAMILY);
        for (int phase = 0; phase < ErydonCuPomLookupLayout.PHASES_PER_FAMILY; phase++) {
            phases.add(readBounds(atlas, family.phases().get(phase), family.name()));
        }
        return phases;
    }

    private static ErydonCuPomLookupPlan.SpritePhase readBounds(
            TextureAtlas atlas, ResourceLocation spriteId, String use) {
        TextureAtlasSprite sprite = atlas.getSprite(spriteId);
        if (sprite == null || !spriteId.equals(sprite.contents().name())) {
            throw new IllegalArgumentException("Missing stitched sprite " + spriteId + " for " + use);
        }
        int width = sprite.contents().width();
        int height = sprite.contents().height();
        int atlasWidth = inferAtlasDimension(width, sprite.getU1() - sprite.getU0(), "width", spriteId);
        int atlasHeight = inferAtlasDimension(height, sprite.getV1() - sprite.getV0(), "height", spriteId);
        try {
            return new ErydonCuPomLookupPlan.SpritePhase(
                    atlasWidth, atlasHeight, sprite.getX(), sprite.getY(), width, height);
        } catch (IllegalArgumentException exception) {
            throw new IllegalArgumentException("Invalid stitched bounds for " + spriteId
                    + " in " + use + ": " + exception.getMessage(), exception);
        }
    }

    private static int inferAtlasDimension(int spriteSize, float uvSpan, String axis, ResourceLocation spriteId) {
        if (!(uvSpan > 0.0F) || !Float.isFinite(uvSpan)) {
            throw new IllegalArgumentException("Invalid " + axis + " UV span for " + spriteId);
        }
        double exact = spriteSize / (double) uvSpan;
        int rounded = (int) Math.round(exact);
        if (rounded <= 0 || rounded > 0xFFFF || Math.abs(exact - rounded) > 0.25D) {
            throw new IllegalArgumentException("Cannot resolve atlas " + axis + " for " + spriteId);
        }
        return rounded;
    }

    private static DynamicTexture createInvalidTexture() {
        return createTexture(new byte[4], 1, 1);
    }

    private static DynamicTexture createTexture(byte[] rgba, int width, int height) {
        if (width <= 0 || height <= 0 || rgba.length != width * height * 4) {
            throw new IllegalArgumentException("Unexpected lookup byte count: " + rgba.length);
        }
        NativeImage image = new NativeImage(width, height, false);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int offset = (y * width + x) * 4;
                int r = rgba[offset] & 0xFF;
                int g = rgba[offset + 1] & 0xFF;
                int b = rgba[offset + 2] & 0xFF;
                int a = rgba[offset + 3] & 0xFF;
                image.setPixelRGBA(x, y, r | (g << 8) | (b << 16) | (a << 24));
            }
        }
        DynamicTexture texture = new ClampedNearestTexture(image);
        texture.setFilter(false, false);
        return texture;
    }

    private static void install(DynamicTexture texture) {
        Minecraft.getInstance().getTextureManager().register(TEXTURE_ID, texture);
        // TextureManager closes and releases the previous texture registered at this identifier.
    }

    private static final class ClampedNearestTexture extends DynamicTexture {
        private ClampedNearestTexture(NativeImage image) {
            super(image);
        }

        @Override
        public void upload() {
            NativeImage image = getPixels();
            if (image == null) {
                return;
            }
            bind();
            image.upload(0, 0, 0, 0, 0, image.getWidth(), image.getHeight(), false, true, false, false);
        }
    }

    private ErydonCuPomLookupTexture() {
    }
}
