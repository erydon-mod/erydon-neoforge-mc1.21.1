package com.oliver.erydon.client.model;

import net.fabricmc.fabric.api.renderer.v1.model.FabricBakedModel;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.impl.client.indigo.renderer.IndigoRenderer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/** Calls the public placed renderer, including POM splitting and real mesh encoding. */
final class SlopeRenderCapture implements AutoCloseable {
    private final Field clientField;
    private final Object previousClient;
    private final Map<String, TextureAtlasSprite[]> spriteCache;
    private final TextureAtlasSprite[] previousSprites;
    private final TextureAtlasSprite sprite;

    @SuppressWarnings("unchecked")
    SlopeRenderCapture(TextureAtlasSprite sprite) throws ReflectiveOperationException {
        this.sprite=sprite;
        clientField=Minecraft.class.getDeclaredField("instance");
        clientField.setAccessible(true);
        previousClient=clientField.get(null);
        if(previousClient==null) {
            Field field=sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); field.setAccessible(true);
            clientField.set(null,((sun.misc.Unsafe)field.get(null)).allocateInstance(Minecraft.class));
        }
        // The test launch has no atlas. Seed only the fixture material; restore
        // the previous entry and client afterward without loading a game window.
        Field cache=ErydonCtmService.class.getDeclaredField("repeatSpritesBySet"); cache.setAccessible(true);
        spriteCache=(Map<String, TextureAtlasSprite[]>)cache.get(ErydonCtmService.get(null));
        TextureAtlasSprite[] tiles=new TextureAtlasSprite[36]; Arrays.fill(tiles,sprite);
        previousSprites=spriteCache.put("glacium",tiles);
    }

    @SuppressWarnings("removal")
    List<float[][]> emit(BakedModel model,BlockState state) {
        var builder=IndigoRenderer.INSTANCE.meshBuilder();
        var emitter=builder.getEmitter();
        // Capture an isolated placed slope: neighbour culling must see real air states.
        BlockAndTintGetter view=(BlockAndTintGetter)Proxy.newProxyInstance(BlockAndTintGetter.class.getClassLoader(),
                new Class<?>[]{BlockAndTintGetter.class},(proxy,method,args) -> {
                    if(method.getName().equals("getBlockState"))
                        return BlockPos.ZERO.equals(args[0]) ? state : Blocks.AIR.defaultBlockState();
                    throw new AssertionError("Unexpected isolated slope world query: "+method.getName());
                });
        RenderContext context=(RenderContext)Proxy.newProxyInstance(RenderContext.class.getClassLoader(),
                new Class<?>[]{RenderContext.class},(proxy,method,args) -> {
                    if(method.getName().equals("getEmitter")) return emitter;
                    throw new AssertionError("Slope bypassed its native emitter: "+method.getName());
                });
        ((FabricBakedModel)model).emitBlockQuads(view,state,BlockPos.ZERO,() -> RandomSource.create(0),context);
        List<float[][]> quads=new ArrayList<>();
        builder.build().forEach(quad -> {
            float[][] points=new float[4][3];
            for(int v=0;v<4;v++) {
                points[v]=new float[]{quad.x(v),quad.y(v),quad.z(v)};
                for(float coordinate:points[v]) if(!Float.isFinite(coordinate) || coordinate<-.001F || coordinate>1.001F)
                    throw new AssertionError("Placed slope vertex escaped its cell: "+state);
                if(!Float.isFinite(quad.u(v)) || !Float.isFinite(quad.v(v))
                        || quad.u(v)<sprite.getU0()-.00001 || quad.u(v)>sprite.getU1()+.00001
                        || quad.v(v)<sprite.getV0()-.00001 || quad.v(v)>sprite.getV1()+.00001)
                    throw new AssertionError("Placed slope UV escaped its atlas sprite: "+state);
            }
            quads.add(points);
        });
        if(quads.isEmpty()) throw new AssertionError("Placed slope emitted no geometry: "+state);
        return quads;
    }

    @Override public void close() {
        if(previousSprites==null) spriteCache.remove("glacium");
        else spriteCache.put("glacium",previousSprites);
        try { clientField.set(null,previousClient); }
        catch(IllegalAccessException failure) { throw new AssertionError(failure); }
    }
}
