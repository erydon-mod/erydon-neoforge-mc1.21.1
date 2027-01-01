package com.oliver.erydon.client.model;

import com.oliver.erydon.block.WindowFrenchGeorgianBlock;
import net.fabricmc.fabric.api.renderer.v1.mesh.MutableQuadView;
import net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.core.Direction;

/** Moves a reversed sill to the inside plane of its window frame. */
final class WindowSillTransform implements RenderContext.QuadTransform {
    private static final float OFFSET = 1 - WindowFrenchGeorgianBlock.FRAME_DEPTH_PIXELS / 16.0F;
    private final float x, z;
    private SpriteFinder spriteFinder;

    WindowSillTransform(Direction facing) {
        x = facing.getStepX() * OFFSET;
        z = facing.getStepZ() * OFFSET;
    }

    @Override public boolean transform(MutableQuadView quad) {
        for (int vertex = 0; vertex < 4; vertex++)
            quad.pos(vertex, quad.x(vertex) + x, quad.y(vertex), quad.z(vertex) + z);
        Direction face = quad.lightFace();
        if (face != null && face.getAxis() == Direction.Axis.Y) {
            if (spriteFinder == null) spriteFinder = SpriteFinder.get(Minecraft.getInstance()
                    .getModelManager().getAtlas(InventoryMenu.BLOCK_ATLAS));
            HorizontalUvLock.projectFlatHorizontal(quad, spriteFinder.find(quad), face);
        }
        return true;
    }

    static BakedQuad translate(BakedQuad quad, Direction facing) {
        int[] data = quad.getVertices().clone();
        for (int vertex = 0; vertex < 4; vertex++) {
            int at = vertex * 8;
            data[at] = Float.floatToRawIntBits(Float.intBitsToFloat(data[at]) + facing.getStepX() * OFFSET);
            data[at + 2] = Float.floatToRawIntBits(Float.intBitsToFloat(data[at + 2]) + facing.getStepZ() * OFFSET);
        }
        return HorizontalUvLock.projectFlatHorizontal(new BakedQuad(data, quad.getTintIndex(),
                quad.getDirection(), quad.getSprite(), quad.isShade()));
    }
}
