package com.oliver.erydon.client.model;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.client.model.SynapheiaSlopeConnections.Point;
import com.oliver.erydon.client.model.SynapheiaSlopeConnections.Surface;
import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.client.resources.model.UnbakedModel;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.Collection;
import java.util.EnumMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/** Bake the exterior once, before Synapheia wraps the placed model. No per-block geometry work. */
final class ShallowStairModelBaker {
    private static final String DIRECTORY = "block/stairs/shallow/";
    private static final String MASTER = DIRECTORY + "shallow_stairs_";

    // A resource reload owns the sprites and all quads referring to them. Equivalent left/right
    // rotations, water states, saved halves and the straight inventory model reuse these lists.
    private final Map<TextureAtlasSprite, Map<List<Surface>, Faces>> materials = new IdentityHashMap<>();

    void register(ModelLoadingPlugin.Context context) {
        context.modifyModelBeforeBake().register((model, bake) -> {
            ModelResourceLocation mid = bake.topLevelId();
            ResourceLocation id = mid == null ? bake.resourceId() : mid.id();
            if (!Erydon.MOD_ID.equals(id.getNamespace()) || !(model instanceof BlockModel json)
                    || !id.getPath().contains("_stairs_shallow_") || !json.getOverrides().isEmpty()) return model;
            boolean inventory = mid != null && "inventory".equals(mid.variant());
            if (!inventory && !id.getPath().startsWith(DIRECTORY)) return model;

            // Keep an explicitly remodelled child or item on its pack's ordinary loader.
            BlockModel child = json;
            if (inventory) {
                ResourceLocation parent = parentOf(json);
                if (parent == null || !parent.getPath().startsWith(DIRECTORY)
                        || !(bake.baker().getModel(parent) instanceof BlockModel block)) return model;
                child = block;
            }
            ResourceLocation master = parentOf(child);
            if (master == null || !master.getPath().startsWith(MASTER)
                    || !(bake.baker().getModel(master) instanceof BlockModel template)
                    || json.getElements() != template.getElements()) return model;
            Profile profile = profile(master.getPath());
            if (profile == null || !json.hasTexture("all")
                    || (json.hasTexture("underside")
                    && !json.getMaterial("underside").equals(json.getMaterial("all")))) return model;
            return new StairModel(this, json, profile);
        });
    }

    private static ResourceLocation parentOf(BlockModel model) {
        var ids = model.getDependencies();
        if (ids.size() != 1) return null;
        ResourceLocation id = ids.iterator().next();
        return Erydon.MOD_ID.equals(id.getNamespace()) ? id : null;
    }

    // The authored templates are not all south-facing. Follow their actual rotation so that
    // world models, held items and tools all go through the same path.
    record Profile(boolean upper, Direction facing, StairsShape shape) { }

    static Profile profile(String path) {
        if (!path.startsWith(MASTER)) return null;
        boolean upper = path.endsWith("_top");
        if (!upper && !path.endsWith("_bottom")) return null;
        String corner = path.substring(MASTER.length(), path.length() - (upper ? 3 : 6));
        Direction right = upper ? Direction.EAST : Direction.SOUTH;
        return switch (corner) {
            case "" -> new Profile(upper, Direction.SOUTH, StairsShape.STRAIGHT);
            case "inner_" -> new Profile(upper, Direction.WEST, StairsShape.INNER_LEFT);
            case "outer_" -> new Profile(upper, Direction.WEST, StairsShape.OUTER_LEFT);
            case "inner_right_" -> new Profile(upper, right, StairsShape.INNER_RIGHT);
            case "outer_right_" -> new Profile(upper, right, StairsShape.OUTER_RIGHT);
            default -> null;
        };
    }

    private record StairModel(ShallowStairModelBaker owner, BlockModel source, Profile profile)
            implements UnbakedModel {
        @Override public Collection<ResourceLocation> getDependencies() { return source.getDependencies(); }
        @Override public void resolveParents(Function<ResourceLocation, UnbakedModel> models) { source.resolveParents(models); }

        @Override
        public BakedModel bake(ModelBaker baker, Function<Material, TextureAtlasSprite> textures,
                                ModelState settings) {
            var matrix = settings.getRotation().getMatrix();
            if (Direction.rotate(matrix, Direction.UP) != Direction.UP) {
                return source.bake(baker, textures, settings);
            }
            Direction facing = Direction.rotate(matrix, profile.facing);
            var surfaces = ShallowStairGeometry.surfaces(profile.upper, facing, profile.shape);
            var faces = owner.faces(textures.apply(source.getMaterial("all")), surfaces);
            return new SimpleBakedModel(faces.general, faces.modelSides(), source.hasAmbientOcclusion(), source.getGuiLight().lightLikeBlock(),
                    true, textures.apply(source.getMaterial("particle")),
                    source.getTransforms(), ItemOverrides.EMPTY);
        }
    }

    record Faces(List<BakedQuad> general, Map<Direction, List<BakedQuad>> sides) {
        // FerriteCore replaces entries in the constructor. Give each model its own
        // writable map while sharing the immutable quad lists across equivalent bakes.
        Map<Direction, List<BakedQuad>> modelSides() {
            return new EnumMap<>(sides);
        }
    }

    synchronized Faces faces(TextureAtlasSprite sprite, List<Surface> surfaces) {
        return materials.computeIfAbsent(sprite, unused -> new IdentityHashMap<>())
                .computeIfAbsent(surfaces, geometry -> bakeFaces(sprite, geometry));
    }

    private static Faces bakeFaces(TextureAtlasSprite sprite, List<Surface> surfaces) {
        var general = new ArrayList<BakedQuad>();
        Map<Direction, List<BakedQuad>> sides = new EnumMap<>(Direction.class);
        for (Direction face : Direction.values()) sides.put(face, new ArrayList<>());
        for (Surface surface : surfaces) {
            Direction face = surface.face;
            boolean below = false;
            for (Point p : surface.points) below |= p.y() < 0;
            // The lip is in the cell below the owner. Its neighbour cannot be inferred
            // from the owner's cull bucket. Neither the pitched face nor a riser is a cap.
            boolean cull = !below && surface.onBoundary(face);
            int cellT = below && face.getAxis().isHorizontal() ? -1 : 0;
            var data = new int[32];
            Point normal = surface.normal(null);
            float scale = 127F / (float) Math.sqrt(normal.dot(normal));
            int packed = (Math.round(normal.x() * scale) & 255)
                    | ((Math.round(normal.y() * scale) & 255) << 8)
                    | ((Math.round(normal.z() * scale) & 255) << 16);
            for (int i = 0; i < 4; i++) {
                // Match Synapheia's A-B-C-A padding. Indium can start at B when it
                // changes the AO diagonal. Iris needs three distinct tangent vertices.
                Point p = surface.points[i % surface.points.length];
                float s = SpiralStairCtmGeometry.textureS(face, p.x(), p.y(), p.z());
                float t = SpiralStairCtmGeometry.textureT(face, p.x(), p.y(), p.z()) - cellT;
                int offset = i * 8;
                data[offset] = Float.floatToRawIntBits(p.x());
                data[offset + 1] = Float.floatToRawIntBits(p.y());
                data[offset + 2] = Float.floatToRawIntBits(p.z());
                data[offset + 3] = -1;
                data[offset + 4] = Float.floatToRawIntBits(sprite.getU(SpiralStairCtmGeometry.u(face, s)));
                data[offset + 5] = Float.floatToRawIntBits(sprite.getV(SpiralStairCtmGeometry.v(face, t)));
                data[offset + 7] = packed;
            }
            (cull ? sides.get(face) : general).add(new BakedQuad(data, -1, face, sprite, true));
        }
        sides.replaceAll((face, quads) -> List.copyOf(quads));
        return new Faces(List.copyOf(general), Map.copyOf(sides));
    }
}
