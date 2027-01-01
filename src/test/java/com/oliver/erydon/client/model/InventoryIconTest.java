package com.oliver.erydon.client.model;

import net.minecraft.client.renderer.block.model.ItemTransforms;
import net.minecraft.client.renderer.block.model.ItemTransform;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class InventoryIconTest {
    @Test void slopeLayerUsesItsOwnViewAfterTheSlopeBake() {
        var stock = ErydonSlopeItemTransforms.forFamily(ErydonSlopeModelClassifier.Family.VERTICAL, ItemTransforms.NO_TRANSFORMS);
        var thin = InventoryIcon.fit("glacium_slope_vertical_layer", stock);
        assertNotSame(stock, thin);
        assertSame(stock.fixed, thin.fixed);
        assertTrue(thin.gui.translation.y > .4f);
        assertTrue(thin.gui.scale.x > InventoryIcon.fit("glacium_slope_vertical", stock).gui.scale.x);
    }

    @Test void onlyTheGuiSlotUsesTheCentredPose() {
        var stock = new ItemTransform(new Vector3f(30, 225, 0), new Vector3f(), new Vector3f(.625f));
        var model = new ItemTransforms(stock, stock, stock, stock, stock, stock, stock, stock);
        var layer = InventoryIcon.fit("glacium_ashlar_layer", model);
        var step = InventoryIcon.fit("glacium_ashlar_stairs_shallow_bottom", model);
        assertEquals(3.79f / 16, layer.gui.translation.y);
        assertEquals(4f / 16, step.gui.translation.y);
        assertEquals(.58f, step.gui.scale.x);
        assertSame(stock, step.firstPersonRightHand);
        assertSame(stock, layer.thirdPersonLeftHand);
        assertSame(stock, layer.ground);
        assertSame(stock, layer.fixed);
        assertEquals(0f, stock.translation.y);
        assertSame(model, InventoryIcon.fit("unmapped", model));
        assertSame(ItemTransforms.NO_TRANSFORMS, InventoryIcon.fit("glacium_ashlar_layer", ItemTransforms.NO_TRANSFORMS));
        assertSame(layer, InventoryIcon.fit("glacium_ashlar_layer", layer));
    }
}
