package com.oliver.erydon.client.model;

import java.util.List;
import net.fabricmc.fabric.api.renderer.v1.model.ForwardingBakedModel;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Keep a decorated model in the default NeoForge item pass. Respect custom multipass models. */
abstract class NeoForwardingModel extends ForwardingBakedModel {
    @Override
    public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
        List<BakedModel> passes = wrapped.getRenderPasses(stack, fabulous);
        return passes.size() == 1 && passes.getFirst() == wrapped ? List.of(this) : passes;
    }

    /** Only models with their own three-argument geometry should bypass the delegate here. */
    abstract static class Geometry extends NeoForwardingModel {
        @Override
        public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random,
                                        ModelData data, RenderType layer) {
            return getQuads(state, side, random);
        }
    }
}
