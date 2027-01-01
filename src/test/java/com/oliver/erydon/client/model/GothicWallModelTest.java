package com.oliver.erydon.client.model;

import com.oliver.erydon.block.GeorgianWallPierFooting;
import com.oliver.erydon.block.GothicWallLayout;
import net.minecraft.client.resources.model.SimpleBakedModel;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.server.packs.resources.ResourceMetadata;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

final class GothicWallModelTest {
    @Test void vanillaPreviewUsesTheRealMeshAndKeepsSpritesSeparate() throws IOException {
        try (var input = getClass().getResourceAsStream("/assets/erydon/meshes/gothic_wall.json");
             var contents = new SpriteContents(ResourceLocation.fromNamespaceAndPath("erydon", "test_stone"),
                     new FrameSize(16,16), new NativeImage(16,16,false), ResourceMetadata.EMPTY)) {
            assertNotNull(input);
            var mesh = new GothicWallMesh(new InputStreamReader(input, StandardCharsets.UTF_8));
            var previews = new GothicWallModel.Previews(mesh);
            var atlas = ResourceLocation.fromNamespaceAndPath("erydon", "test_atlas");
            TextureAtlasSprite stone = new TextureAtlasSprite(atlas, contents, 512,512,64,128) {};
            TextureAtlasSprite second = new TextureAtlasSprite(atlas, contents, 512,512,128,128) {};
            var anchor = new SimpleBakedModel(List.of(),Map.of(),true,true,true,stone,null,null);
            var model = new GothicWallModel(anchor, previews);
            for (var side : Direction.values()) assertTrue(model.getQuads(null,side,null).isEmpty());
            var icon = model.getQuads(null,null,null);
            check(mesh.icon(),icon,stone);
            assertSame(icon,model.getQuads(null,null,null));
            var layout = new GothicWallLayout(false,0, GeorgianWallPierFooting.FLAT,
                    List.of(new GothicWallLayout.Arm(1,0,0,false,0),
                            new GothicWallLayout.Arm(-1,0,0,false,0)));
            var placed = previews.get(stone,layout);
            check(mesh.section(layout),placed,stone);
            assertSame(placed,previews.get(stone,layout));
            assertNotSame(icon,placed);
            check(mesh.section(layout),previews.get(second,layout),second);
            assertNotSame(icon,new GothicWallModel.Previews(mesh).get(stone,null));
        }
    }

    private static void check(GothicWallMesh.Section mesh, List<BakedQuad> quads, TextureAtlasSprite sprite) {
        assertFalse(quads.isEmpty());
        assertEquals(mesh.faces.length,quads.size());
        for (int i=0; i<quads.size(); ++i) {
            var q = quads.get(i);
            assertSame(sprite,q.getSprite());
            assertEquals(mesh.faces[i],q.getDirection());
            int[] data = q.getVertices();
            for (int j=0; j<4; ++j) {
                var p = mesh.vertices[3*i+Math.min(j,2)];
                int offset = 8*j;
                assertEquals(p.x(),Float.intBitsToFloat(data[offset]));
                assertEquals(p.y(),Float.intBitsToFloat(data[offset+1]));
                assertEquals(p.z(),Float.intBitsToFloat(data[offset+2]));
                assertEquals(-1,data[offset+3]);
                float u = Float.intBitsToFloat(data[offset+4]);
                float v = Float.intBitsToFloat(data[offset+5]);
                assertTrue(sprite.getU0() <= u && u <= sprite.getU1());
                assertTrue(sprite.getV0() <= v && v <= sprite.getV1());
                for (int axis=0; axis<3; ++axis) {
                    float source = axis == 0 ? p.nx() : axis == 1 ? p.ny() : p.nz();
                    assertEquals(source,(byte)(data[offset+7] >> (axis*8)) / 127f, .004f);
                }
            }
        }
    }
}
