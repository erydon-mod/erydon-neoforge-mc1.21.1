package com.oliver.erydon.client.model;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.Material;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/** Bake-only closed authored element volumes used exclusively to close a new cut end. */
final class CorniceProfileVolumes {
    private CorniceProfileVolumes() { }

    static List<BakedQuad> bake(BlockModel source, Function<Material, TextureAtlasSprite> textures, ResourceLocation id) {
        FaceBakery factory=new FaceBakery();
        List<BakedQuad> result=new ArrayList<>();
        for(var element:source.getElements()) {
            if(element.faces.isEmpty())continue;
            BlockElementFace material=element.faces.values().iterator().next();
            for(Direction direction:Direction.values()) {
                BlockElementFace face=element.faces.get(direction);
                if(face==null)face=new BlockElementFace(null,material.tintIndex(),material.texture(),
                        new BlockFaceUV(new float[]{0,0,16,16},0));
                result.add(factory.bakeQuad(element.from,element.to,face,textures.apply(source.getMaterial(face.texture())),
                        direction,BlockModelRotation.X0_Y0,element.rotation,element.shade));
            }
        }
        return List.copyOf(result);
    }
}
