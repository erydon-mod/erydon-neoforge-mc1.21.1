package com.oliver.erydon.client.model;

import java.util.Map;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.ItemTransform;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import org.joml.Vector3f;

/** Item-only camera. Fit the visible mesh, including projections outside the block,
 * into roughly 14 of the inventory slot's 16 pixels. Keep the authored hand,
 * ground, head and frame views and any resource pack's custom GUI pose. */
public final class InventoryIcon extends NeoForwardingModel {
    private final ItemTransforms transforms;

    private InventoryIcon(BakedModel model, ItemTransforms transforms) {
        this.wrapped = model;
        this.transforms = transforms;
    }

    public static void register() {
        ModelLoadingPlugin.register(ctx -> {
            // Slopes supply their own transforms after the standard Fabric wrap phases.
            var phase = ResourceLocation.fromNamespaceAndPath("erydon", "inventory_icons");
            ctx.modifyModelAfterBake().addPhaseOrdering(ErydonSlopeModelLoadingPlugin.MINI_CTM_PHASE, phase);
            ctx.modifyModelAfterBake().register(phase, (model, context) -> {
                var id = context.topLevelId();
                if (model == null || id == null
                        || !"inventory".equals(id.variant()) || !"erydon".equals(id.id().getNamespace())) return model;
                var original = model.getTransforms();
                var fitted = fit(id.id().getPath(), original);
                return fitted == original ? model : new InventoryIcon(model, fitted);
            });
        });
    }

    @Override
    public BakedModel applyTransform(net.minecraft.world.item.ItemDisplayContext context,
                                     com.mojang.blaze3d.vertex.PoseStack poses, boolean leftHand) {
        getTransforms().getTransform(context).apply(leftHand, poses);
        return this;
    }

    @Override
    public ItemTransforms getTransforms() {
        return transforms;
    }

    static ItemTransforms fit(String path, ItemTransforms original) {
        if (original == null) return null;
        // Most specific suffix first, so e.g. arch layers never use the flooring camera.
        for (int i = 0; i < path.length(); ) {
            Frame frame = FRAMES.get(path.substring(i));
            if (frame != null) {
                if (!frame.stock.equals(original.gui) || !frame.stock.rightRotation.equals(original.gui.rightRotation)) return original;
                return new ItemTransforms(original.thirdPersonLeftHand, original.thirdPersonRightHand,
                        original.firstPersonLeftHand, original.firstPersonRightHand,
                        original.head, frame.gui, original.ground, original.fixed, original.moddedTransforms);
            }
            i = path.indexOf('_', i) + 1;
            if (i == 0) break;
        }
        return original;
    }

    private record Frame(ItemTransform stock, ItemTransform gui) {}

    // Match the model JSON convention, with translation in sixteenths.
    private static ItemTransform pose(float pitch, float yaw, float x, float y, float scale) {
        return pose(pitch, yaw, 0, x, y, scale);
    }

    private static ItemTransform pose(float pitch, float yaw, float roll, float x, float y, float scale) {
        return new ItemTransform(new Vector3f(pitch, yaw, roll), new Vector3f(x / 16, y / 16, 0), new Vector3f(scale));
    }

    // A concrete entry type keeps javac from inferring hundreds of coupled type variables.
    private static Map.Entry<String, Frame> frame(String path, Frame frame) {
        return Map.entry(path, frame);
    }

    // Stock and fitted poses are shared by every finish, looked up only when models bake.
    private static final Map<String, Frame> FRAMES = Map.ofEntries(
            frame("alcove_byzantine", new Frame(pose(18, 32, 0, 0, 0.86f), pose(18, 32, 0, 0, 0.805f))),
            frame("alcove_georgian", new Frame(pose(20, 40, 0, 0, 0.6f), pose(18, 32, 0, 0, 0.594f))),
            frame("alcove_gothic", new Frame(pose(20, 40, 0, 0, 0.6f), pose(18, 32, 0, 0, 0.608f))),
            frame("alcove_modern", new Frame(pose(20, 40, 0, 0, 0.6f), pose(18, 32, 0, 0, 0.613f))),
            frame("alcove_romanesque", new Frame(pose(18, 32, 0, 0, 0.86f), pose(18, 32, 0, 0, 0.816f))),
            frame("arch_georgian", new Frame(pose(20, -135, 0, 0, 0.625f), pose(20, 205, 0, 0, 0.73f))),
            frame("arch_gothic", new Frame(pose(20, -135, 1.5f, -0.75f, 0.625f), pose(20, 205, 1.09f, -0.8f, 0.716f))),
            frame("arch_layer_georgian", new Frame(pose(20, -135, 0, 0, 0.625f), pose(20, 205, 0, 0, 0.81f))),
            frame("arch_layer_gothic", new Frame(pose(20, -135, 1.5f, -0.75f, 0.625f), pose(20, 205, 0.15f, -0.24f, 0.79f))),
            frame("arch_layer_modern", new Frame(pose(20, -135, 0, 0, 0.625f), pose(20, 205, 0, 0, 0.81f))),
            frame("arch_layer_romanesque", new Frame(pose(20, -135, 0, 0, 0.625f), pose(20, 205, 0, 0, 0.825f))),
            frame("arch_modern", new Frame(pose(20, -135, 0, 0, 0.625f), pose(20, 205, 0, 0, 0.73f))),
            frame("arch_romanesque", new Frame(pose(20, -135, 0, 0, 0.625f), pose(20, 205, 0, 0, 0.8f))),
            frame("block", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.565f))),
            frame("brazier", new Frame(pose(20, 0, 0, 3.75f, 0.8f), pose(20, 0, 0, 2.943f, 0.942f))),
            frame("ceiling_coffered_byzantine_black_small", new Frame(pose(-20, 45, 0, 0, 0.6f), pose(-20, 45, 0, -1.513f, 0.605f))),
            frame("ceiling_coffered_byzantine_white_small", new Frame(pose(-20, 45, 0, 0, 0.6f), pose(-20, 45, 0, -1.513f, 0.605f))),
            frame("ceiling_coffered_georgian_black_small", new Frame(pose(-21.5f, -45, -180, 0, 0, 0.6f), pose(-21.5f, -45, -180, 0, -1.766f, 0.605f))),
            frame("ceiling_coffered_georgian_white_small", new Frame(pose(-21.5f, -45, -180, 0, 0, 0.6f), pose(-21.5f, -45, -180, 0, -1.766f, 0.605f))),
            frame("chimney_circular", new Frame(pose(20, 45, 0, 0, 0.5f), pose(20, 45, 0, 0.321f, 0.642f))),
            frame("column_circular", new Frame(pose(20, 45, 0, 0, 0.55f), pose(20, 45, 0, 0.589f, 0.647f))),
            frame("column_circular_double", new Frame(pose(20, 45, 0, 0, 0.65f), pose(20, 45, 0, 0.706f, 0.612f))),
            frame("column_circular_pilaster", new Frame(pose(20, 225, 0, 0, 0.55f), pose(20, 225, 0.731f, 0.244f, 0.536f))),
            frame("column_gothic", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.589f))),
            frame("coping_georgian", new Frame(pose(30, 225, 0, 5, 0.65f), pose(30, 225, 0, 3.139f, 0.51f))),
            frame("coping_georgian_grand", new Frame(pose(30, 225, 0, 3, 0.6f), pose(30, 225, 0, 1.569f, 0.471f))),
            frame("cornice_byzantine", new Frame(pose(30, 45, 3.5f, -3.75f, 0.8f), pose(30, 45, 3.531f, -4.708f, 0.942f))),
            frame("cornice_georgian", new Frame(pose(20, 45, 3.75f, -4, 0.8f), pose(20, 45, 3.826f, -4.414f, 0.942f))),
            frame("cornice_gothic", new Frame(pose(20, 45, 3.75f, -4, 0.8f), pose(20, 45, 3.826f, -3.531f, 0.942f))),
            frame("cornice_modern", new Frame(pose(20, 45, 2.25f, -4, 0.75f), pose(20, 45, 2.26f, -4.52f, 0.847f))),
            frame("cornice_romanesque", new Frame(pose(18, 32, 0, 0, 0.86f), pose(18, 32, 0, -0.272f, 0.934f))),
            frame("cover_black", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 4.288f, 0.631f))),
            frame("cover_bronze", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 4.288f, 0.631f))),
            frame("cover_silver", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 4.288f, 0.631f))),
            frame("cover_white", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 4.288f, 0.631f))),
            frame("diaphanes", new Frame(pose(30, 225, -3, 3, 0.625f), pose(15, 205, -2.5f, 1.34f, 0.84f))),
            frame("diaphanes_block", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.58f))),
            frame("diaphanes_layer", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 3.783f, 0.631f))),
            frame("diaphanes_layer_vertical", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, -3.46f, 1.73f, 0.7f))),
            frame("diaphanes_light_modern", new Frame(pose(30, 45, 4, 0, 0.9f), pose(30, 45, 4.889f, -1.63f, 0.978f))),
            frame("diaphanes_light_pendant", new Frame(pose(20, 20, 0, 0, 0.6f), pose(20, 20, 0, 0.68f, 0.82f))),
            frame("diaphanes_light_wall", new Frame(pose(20, 45, 3.75f, -0.75f, 0.7f), pose(20, 45, 3.5f, -1.6f, 0.919f))),
            frame("diaphanes_slab", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 2.018f, 0.631f))),
            frame("glazing_bronze", new Frame(pose(30, 225, -3, 3, 0.625f), pose(15, 205, -2.5f, 1.34f, 0.84f))),
            frame("glazing_bronze_block", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.58f))),
            frame("glazing_bronze_layer_vertical", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, -3.85f, 1.92f, 0.745f))),
            frame("glazing_crystal", new Frame(pose(30, 225, -3, 3, 0.625f), pose(15, 205, -2.5f, 1.34f, 0.82f))),
            frame("glazing_crystal_block", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.58f))),
            frame("glazing_crystal_layer_vertical", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, -3.85f, 1.92f, 0.745f))),
            frame("glazing_framed_bronze", new Frame(pose(20, 45, 3.25f, -1.25f, 0.6f), pose(20, 45, 3.992f, -1.228f, 0.737f))),
            frame("glazing_framed_bronze_slope", new Frame(pose(20, 105.5f, -11, 0, 0, 0.6f), pose(30, 225, 0, 0, 0.53f))),
            frame("glazing_framed_crystal", new Frame(pose(20, 45, 3.25f, -1.25f, 0.6f), pose(20, 45, 3.992f, -1.228f, 0.737f))),
            frame("glazing_framed_crystal_slope", new Frame(pose(20, 105.5f, -11, 0, 0, 0.6f), pose(30, 225, 0, 0, 0.53f))),
            frame("glazing_framed_silver", new Frame(pose(20, 45, 3.25f, -1.25f, 0.6f), pose(20, 45, 3.992f, -1.228f, 0.737f))),
            frame("glazing_framed_silver_slope", new Frame(pose(20, 105.5f, -11, 0, 0, 0.6f), pose(30, 225, 0, 0, 0.53f))),
            frame("glazing_framed_tinted", new Frame(pose(20, 45, 3.25f, -1.25f, 0.6f), pose(20, 45, 3.992f, -1.228f, 0.737f))),
            frame("glazing_framed_tinted_slope", new Frame(pose(20, 105.5f, -11, 0, 0, 0.6f), pose(30, 225, 0, 0, 0.53f))),
            frame("glazing_silver", new Frame(pose(30, 225, -3, 3, 0.625f), pose(15, 205, -2.5f, 1.34f, 0.84f))),
            frame("glazing_silver_block", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.58f))),
            frame("glazing_silver_layer_vertical", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, -3.85f, 1.92f, 0.745f))),
            frame("glazing_tinted", new Frame(pose(30, 225, -3, 3, 0.625f), pose(15, 205, -2.5f, 1.34f, 0.82f))),
            frame("glazing_tinted_block", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.58f))),
            frame("glazing_tinted_layer_vertical", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, -3.85f, 1.92f, 0.745f))),
            frame("herringbone_grout_layer", new Frame(pose(30, 225, 0, 1, 0.625f), pose(30, 225, 0, 3.79f, 0.625f))),
            frame("layer", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 3.79f, 0.625f))),
            frame("layer_multiface", new Frame(pose(30, 45, 0, 0, 0.65f), pose(30, 45, 0, -1.413f, 0.612f))),
            frame("layer_vertical", new Frame(pose(30, 135, 3.25f, 0, 0.625f), pose(30, 225, -3.46f, 1.73f, 0.7f))),
            frame("light_modern", new Frame(pose(20, 45, 3.75f, -0.75f, 0.7f), pose(20, 45, 4.494f, -0.963f, 0.899f))),
            frame("light_wall", new Frame(pose(20, 45, 3.75f, -0.75f, 0.7f), pose(20, 45, 3.5f, -1.6f, 0.919f))),
            frame("oil_burner", new Frame(pose(20, 10, 0, 0, 0.6f), pose(20, 10, 0, 1.55f, 0.96f))),
            frame("post", new Frame(pose(103, 0, 60, 0, 0, 0.6f), pose(30, 225, 0, 0, 1.12f))),
            frame("shallow_slope_lower", new Frame(pose(20, 105.5f, -11, 0, 0, 0.6f), pose(30, 225, 0, 2.05f, 0.615f))),
            frame("shallow_slope_upper", new Frame(pose(20, 105.5f, -11, 0, -0.75f, 0.6f), pose(30, 225, 0, -2.05f, 0.615f))),
            frame("slab", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 2.17f, 0.625f))),
            frame("slice_horizontal", new Frame(pose(20, -20, -1.25f, 0, 0.6f), pose(30, 225, -5.54f, 9.56f, 1.12f))),
            frame("slice_vertical", new Frame(pose(20, 10, 1.25f, -1.5f, 0.6f), pose(30, 225, -9.21f, 0, 0.93f))),
            frame("slope", new Frame(pose(20, -45, 0.75f, 0, 0.6f), pose(20, -45, 0, 0, 0.605f))),
            frame("slope_shallow_lower", new Frame(pose(20, -45, 0.75f, 2.25f, 0.6f), pose(20, -45, 0, 2.354f, 0.628f))),
            frame("slope_shallow_upper", new Frame(pose(20, -45, 0, 0, 0.5f), pose(20, -45, 0, 0, 0.642f))),
            frame("slope_steep_lower", new Frame(pose(20, -45, 2.25f, -1.25f, 0.6f), pose(20, -45, 1.977f, -0.565f, 0.678f))),
            frame("slope_vertical", new Frame(pose(20, 23.5f, 1.75f, -0.5f, 0.6f), pose(20, 23.5f, 2.173f, 0, 0.652f))),
            frame("slope_vertical_layer", new Frame(pose(20, 23.5f, 1.75f, -0.5f, 0.6f), pose(20, 23.5f, 3.324f, 6.647f, 0.997f))),
            frame("slope_vertical_shallow_broad", new Frame(pose(20, -69, 1.25f, -0.75f, 0.6f), pose(20, -69, 0, -0.847f, 0.678f))),
            frame("slope_vertical_shallow_narrow", new Frame(pose(20, -55, 3, -1.25f, 0.6f), pose(20, -55, 1.605f, -1.605f, 0.77f))),
            frame("stairs", new Frame(pose(30, 135, 0, 0, 0.625f), pose(30, 135, 0, 0, 0.565f))),
            frame("stairs_shallow_bottom", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 4, 0.58f))),
            frame("stairs_shallow_top", new Frame(pose(30, 225, 0, 0, 0.625f), pose(30, 225, 0, 0, 0.58f))),
            frame("stairs_spiral_large", new Frame(pose(20, -57, -1.5f, 2.25f, 0.7f), pose(20, -57, -2.119f, 4.238f, 0.989f))),
            frame("surround_byzantine", new Frame(pose(20, 45, 1, 2, 0.8f), pose(20, 45, 0.921f, 2.149f, 0.983f))),
            frame("surround_georgian", new Frame(pose(20, 45, 3.75f, 0, 0.8f), pose(20, 45, 4.414f, 0.589f, 0.942f))),
            frame("surround_gothic_ornate", new Frame(pose(20, 20, 1.25f, 0.75f, 0.8f), pose(20, 20, 1.471f, 0.589f, 0.942f))),
            frame("surround_modern", new Frame(pose(20, 45, 1.75f, 2, 0.8f), pose(20, 45, 1.284f, 2.568f, 1.027f))),
            frame("surround_romanesque", new Frame(pose(18, 32, 0, 0, 0.86f), pose(18, 32, 0.282f, 0, 0.972f))),
            frame("vertical_diagonal", new Frame(pose(20, 0, 0, -0.5f, 0.6f), pose(20, 0, 0, 0, 0.706f))),
            frame("wall", new Frame(pose(30, 135, 0, 0, 0.625f), pose(30, 225, 0, 0.37f, 0.69f))),
            frame("wall_georgian", new Frame(pose(20, 45, 0, 2.5f, 1), pose(20, 45, 0, 4.238f, 1.413f))),
            frame("wall_gothic", new Frame(pose(17, 152, 0, -1, 0.89f), pose(17, 152, 0, -0.214f, 0.762f))),
            frame("window_arch", new Frame(pose(20, 45, 0.25f, 0, 0.6f), pose(15, 25, -0.025f, 0.17f, 0.725f))),
            frame("window_byzantine", new Frame(pose(12, 156, 0, 0, 0.92f), pose(15, 155, 0.139f, 0.077f, 0.859f))),
            frame("window_french_georgian", new Frame(pose(20, 45, 3.25f, -1.25f, 0.7f), pose(15, 25, 2.53f, -1.695f, 0.85f))),
            frame("window_gothic", new Frame(pose(20, 45, 3.25f, -1.25f, 0.7f), pose(15, 25, 2.16f, -1.09f, 0.845f))),
            frame("window_modern", new Frame(pose(12, 156, 0, 0, 0.92f), pose(15, 155, 0.137f, 0.076f, 0.859f))),
            frame("window_romanesque", new Frame(pose(12, 156, 0, 0, 0.92f), pose(15, 155, 0.146f, 0.047f, 0.863f)))
    );
}
