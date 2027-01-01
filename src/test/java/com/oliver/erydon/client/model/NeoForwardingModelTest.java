package com.oliver.erydon.client.model;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertSame;

final class NeoForwardingModelTest {
    @Test
    void nativePassesKeepTheOuterWrapperAndItsQuads() {
        List<BakedQuad> authored = new ArrayList<>();
        var base = new NeoForwardingModel() {
            @Override public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
                return List.of(this);
            }
        };
        BakedModel model = new NeoForwardingModel.Geometry() {
            { wrapped = base; }
            @Override public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random) {
                return authored;
            }
        };
        assertSame(model, model.getRenderPasses(ItemStack.EMPTY, true).getFirst());
        assertSame(authored, model.getQuads(null, null, RandomSource.create(7), ModelData.EMPTY, null));
    }
}
