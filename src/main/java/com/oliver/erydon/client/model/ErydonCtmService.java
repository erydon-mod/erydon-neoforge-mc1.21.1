package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.util.ErydonIdNaming;
import net.fabricmc.fabric.api.resource.ResourceManagerHelper;
import net.fabricmc.fabric.api.resource.SimpleSynchronousResourceReloadListener;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.PackType;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public final class ErydonCtmService {
    private static final ErydonCtmService INSTANCE = new ErydonCtmService();
    private static final ResourceLocation RELOAD_LISTENER_ID = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "ctm_service");
    private static final int REPEAT_TILE_COUNT = 36;
    private static final String NO_CTM_SET = "<none>";
    private static final String MODERN_ARCH_SUFFIX = "_arch_modern";
    private static final String GOTHIC_ARCH_SUFFIX = "_arch_gothic";
    private static final String[] SLOPE_SUFFIXES = {
            "_slope_vertical_shallow_narrow",
            "_slope_vertical_shallow_broad",
            "_slope_vertical_layer",
            "_slope_vertical",
            "_slope_shallow_lower",
            "_slope_shallow_upper",
            "_slope_steep_lower",
            "_slope_steep_upper",
            "_slope"
    };

    private final Map<String, String> slopeSetNames = new ConcurrentHashMap<>();
    private final Map<String, TextureAtlasSprite[]> repeatSpritesBySet = new ConcurrentHashMap<>();

    private ErydonCtmService() {
    }

    public static ErydonCtmService get(ResourceManager manager) {
        return INSTANCE;
    }

    public static void registerReloadListener() {
        ResourceManagerHelper.get(PackType.CLIENT_RESOURCES).registerReloadListener(new SimpleSynchronousResourceReloadListener() {
            @Override
            public ResourceLocation getFabricId() {
                return RELOAD_LISTENER_ID;
            }

            @Override
            public void onResourceManagerReload(ResourceManager manager) {
                INSTANCE.clearSpriteCache();
            }
        });
    }

    public boolean handlesSlope(BlockState state) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        return blockId != null
                && Erydon.MOD_ID.equals(blockId.getNamespace())
                && slopeCtmSetName(blockId.getPath()) != null;
    }

    public boolean handlesModelId(ResourceLocation id) {
        return ErydonSlopeModelClassifier.isHandledSlopeId(id);
    }

    public String slopeCtmSetName(String blockPath) {
        if (blockPath == null) {
            return null;
        }

        String cached = slopeSetNames.computeIfAbsent(blockPath, ErydonCtmService::resolveSlopeCtmSetName);
        return NO_CTM_SET.equals(cached) ? null : cached;
    }

    public String gothicArchCtmSetName(String blockPath) {
        return archCtmSetName(blockPath, GOTHIC_ARCH_SUFFIX);
    }

    public String modernArchCtmSetName(String blockPath) {
        return archCtmSetName(blockPath, MODERN_ARCH_SUFFIX);
    }

    private static String archCtmSetName(String blockPath, String suffix) {
        if (blockPath == null) {
            return null;
        }
        boolean aged = ErydonIdNaming.isAged(blockPath);
        String basePath = ErydonIdNaming.withoutAged(blockPath);
        if (!basePath.endsWith(suffix)) {
            return null;
        }
        String ctmSet = basePath.substring(0, basePath.length() - suffix.length());
        return aged ? ctmSet + "_aged" : ctmSet;
    }

    private static String resolveSlopeCtmSetName(String blockPath) {
        if (ErydonSlopeModelClassifier.isGlazingPath(blockPath)) {
            return NO_CTM_SET;
        }

        boolean aged = ErydonIdNaming.isAged(blockPath);
        String basePath = ErydonIdNaming.withoutAged(blockPath);

        for (String suffix : SLOPE_SUFFIXES) {
            if (basePath.endsWith(suffix)) {
                String ctmSet = basePath.substring(0, basePath.length() - suffix.length());
                if (ctmSet.endsWith("_tiled")) ctmSet = ctmSet.substring(0, ctmSet.length() - "_tiled".length());
                return aged ? ctmSet + "_aged" : ctmSet;
            }
        }

        return NO_CTM_SET;
    }

    public TextureAtlasSprite resolveSlopeRepeatSprite(BlockState state,
                                           BlockPos pos,
                                           Direction face,
                                           String baseSetName) {
        return repeatSprites(baseSetName)[repeatTileIndex(pos, face)];
    }

    static FaceSprites slopeSprites(BlockState state, BlockPos pos, TextureAtlasSprite fallback) {
        ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        String ctmSet = blockId == null ? null : INSTANCE.slopeCtmSetName(blockId.getPath());
        if (ctmSet == null) {
            return face -> fallback;
        }

        // Slopes choose sprites before Synapheia's outer transform so their authored UVs survive.
        SynapheiaService.Snapshot snapshot = SynapheiaService.current();
        SynapheiaBlockPlan plan = snapshot.planFor(blockId);
        boolean verticalLayer = ErydonSlopeModelClassifier.isVerticalLayerPath(blockId.getPath());
        ResourceLocation sourceSprite = fallback.contents().name();
        TextureAtlasSprite[] spriteCache = new TextureAtlasSprite[SlopeQuadUtil.DIRECTION_COUNT];
        return face -> {
            if (face == null) {
                return fallback;
            }
            TextureAtlasSprite cached = spriteCache[face.ordinal()];
            if (cached == null) {
                SynapheiaManifest.Rule repeat = plan == null ? null : verticalLayer
                        ? plan.authoredRepeatRule(face, sourceSprite) : plan.staggeredRepeatRule(face, sourceSprite);
                if (repeat == null) {
                    cached = verticalLayer ? fallback : INSTANCE.resolveSlopeRepeatSprite(state, pos, face, ctmSet);
                } else {
                    int index = repeat.repeatSelection().tileIndex(pos.getX(), pos.getY(), pos.getZ(), face);
                    List<TextureAtlasSprite> tiles = SynapheiaService.sprites(snapshot, repeat);
                    cached = tiles == null ? fallback : tiles.get(index);
                }
                spriteCache[face.ordinal()] = cached;
            }
            return cached;
        };
    }

    @FunctionalInterface
    interface FaceSprites {
        TextureAtlasSprite sprite(Direction face);
    }

    TextureAtlasSprite[] repeatSprites(String baseSetName) {
        return repeatSpritesBySet.computeIfAbsent(baseSetName, ErydonCtmService::loadRepeatSprites);
    }

    private static TextureAtlasSprite[] loadRepeatSprites(String baseSetName) {
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite[] sprites = new TextureAtlasSprite[REPEAT_TILE_COUNT];
        for (int index = 0; index < REPEAT_TILE_COUNT; index++) {
            ResourceLocation spriteId = ResourceLocation.fromNamespaceAndPath("minecraft", "optifine/ctm/" + baseSetName + "/" + index);
            sprites[index] = atlas.apply(spriteId);
        }
        return sprites;
    }

    private void clearSpriteCache() {
        repeatSpritesBySet.clear();
        ArchRepeatCtmRenderer.clearGeometryCache();
    }

    private static int repeatTileIndex(BlockPos pos, Direction face) {
        return repeatTileIndex(pos.getX(), pos.getY(), pos.getZ(), face);
    }

    static int repeatTileIndex(int x, int y, int z, Direction face) {
        // Preserve the established world-aligned 6x6 repeat mapping.
        Direction safeFace = face == null ? Direction.UP : face;
        int tileX;
        int tileY;

        switch (safeFace) {
            case DOWN -> {
                tileX = x;
                tileY = -z - 1;
            }
            case UP -> {
                tileX = x;
                tileY = z;
            }
            case NORTH -> {
                tileX = -x - 1;
                tileY = -y;
            }
            case SOUTH -> {
                tileX = x;
                tileY = -y;
            }
            case WEST -> {
                tileX = z;
                tileY = -y;
            }
            case EAST -> {
                tileX = -z - 1;
                tileY = -y;
            }
            default -> {
                tileX = 0;
                tileY = 0;
            }
        }

        return Math.floorMod(tileY, 6) * 6 + Math.floorMod(tileX, 6);
    }
}
