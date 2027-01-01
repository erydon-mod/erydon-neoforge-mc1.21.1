package com.oliver.erydon.client.model;

import static com.oliver.erydon.client.TestResourcePacks.info;

import com.oliver.erydon.block.CopingBlock;
import com.oliver.erydon.block.CopingDesign;
import net.fabricmc.fabric.api.renderer.v1.RendererAccess;
import net.fabricmc.fabric.api.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.renderer.v1.model.SpriteFinder;
import net.fabricmc.fabric.api.renderer.v1.render.RenderContext;
import net.fabricmc.fabric.impl.client.indigo.renderer.IndigoRenderer;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.EncodingFormat;
import net.fabricmc.fabric.impl.client.indigo.renderer.mesh.MutableQuadViewImpl;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.client.resources.model.BakedModel;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.server.packs.resources.ResourceMetadata;
import net.minecraft.server.packs.PathPackResources;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import net.minecraft.server.packs.PackType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;

import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The production loader, placed renderer and real Indigo mesh decoder retain Grand's triangular caps. */
public final class GrandCopingMeshLaunchChecks {
    private record Quad(float[][] points,Direction plane,Direction light,Vec3[] normals) { }

    public static void run(CopingBlock original,CopingBlock grand) throws Exception {
        if(RendererAccess.INSTANCE.getRenderer()==null) RendererAccess.INSTANCE.registerRenderer(IndigoRenderer.INSTANCE);
        String anchor="assets/erydon/authoring_models/block/coping/georgian_grand/coping_georgian_grand_flat.json";
        Path root=Path.of(GrandCopingMeshLaunchChecks.class.getClassLoader().getResource(anchor).toURI());
        for(int i=0;i<Path.of(anchor).getNameCount();i++) root=root.getParent();
        try(var resources=new MultiPackResourceManager(PackType.CLIENT_RESOURCES,List.of(new PathPackResources(info("erydon"), root)));
            var contents=new SpriteContents(ResourceLocation.fromNamespaceAndPath("erydon","block/glacium_block"),new FrameSize(16,16),
                    new NativeImage(16,16,false),ResourceMetadata.EMPTY)) {
            var designs=CopingModelLoadingPlugin.load(resources,Runnable::run).join();
            require(designs.size()==2 && designs.get(CopingDesign.GEORGIAN_GRAND).size()==CopingBlock.Surface.values().length,
                    "The production coping loader omitted a design or support profile");
            TextureAtlasSprite sprite=new TextureAtlasSprite(ResourceLocation.fromNamespaceAndPath("erydon","grand_coping_probe_atlas"),contents,64,64,16,32) {};
            BakedModel particle=(BakedModel) Proxy.newProxyInstance(BakedModel.class.getClassLoader(),new Class<?>[]{BakedModel.class},
                    (proxy,method,args) -> {
                        if(method.getName().equals("getParticleIcon")) return sprite;
                        if(method.getReturnType()==boolean.class) return true;
                        throw new AssertionError("Unexpected source model query "+method);
                    });
            var renderer=new CopingBakedModel(particle,designs.get(CopingDesign.GEORGIAN_GRAND));
            pitchCorners(original,new CopingBakedModel(particle,designs.get(CopingDesign.GEORGIAN)),sprite);
            pitchCorners(grand,renderer,sprite);
            ResourceLocation id=ResourceLocation.fromNamespaceAndPath("erydon","glacium_coping_georgian_grand");
            int cases=0,triangles=0,projectionWitnesses=0;
            for(var profile:CopingBlock.Surface.values()) for(Direction facing:Direction.Plane.HORIZONTAL) {
                BlockState state=grand.defaultBlockState().setValue(CopingBlock.SURFACE,profile).setValue(CopingBlock.FACING,facing);
                List<Quad> emitted=emit(renderer,state,Map.of(BlockPos.ZERO,state),sprite);
                require(!emitted.isEmpty(),"A Grand support profile disappeared: "+profile+" "+facing);
                var fallback=renderer.getQuads(state,null,RandomSource.create(0));
                require(emitted.size()==fallback.size(),"Fabric and Axiom lost different Grand faces");
                int capTriangles=0;
                for(int q=0;q<emitted.size();q++) {
                    var quad=emitted.get(q); int[] data=fallback.get(q).getVertices();
                    for(int vertex=0;vertex<4;vertex++) for(int axis=0;axis<3;axis++)
                        require(Math.abs(quad.points[vertex][axis]-Float.intBitsToFloat(data[vertex*8+axis]))<.000003,
                                "Grand Fabric/Axiom positions diverged: "+profile+" "+facing);
                    require(quad.plane!=null,"Grand lost its texture plane tag");
                    if(unique(quad.points)==3) {
                        Vec3 normal=areaVector(quad.points);
                        require(normal.length()>2e-9,"A cap triangle collapsed during mesh replay");
                        if(!profile.aligned()) {
                            double projected=normal.dot(Vec3.atLowerCornerOf(quad.plane.getNormal()));
                            require(projected>=normal.length()/Math.sqrt(3)-1e-9,
                                    "Corner texture projected edge-on: "+profile+" "+facing+" "+quad.plane);
                        }
                        // The ordered vertex comparison above also preserves winding;
                        // a renderer reversal cannot pass as the same triangle.
                        capTriangles++;
                    }
                    require(SynapheiaRepeatBakedModel.repeatProjectionFace(id,quad.light,null,CopingTexturePlane.tag(quad.plane))==quad.plane,
                            "CTM projected a Grand cap using its slanted lighting face");
                    if(quad.light!=quad.plane) projectionWitnesses++;
                }
                require(capTriangles>=32,"Real mesh emission lost an authored triangular corner: "+profile+" "+facing+" count="+capTriangles);
                triangles+=capTriangles; cases++;
            }
            for(Direction facing:Direction.Plane.HORIZONTAL) {
                BlockState state=grand.defaultBlockState().setValue(CopingBlock.FACING,facing);
                Map<BlockPos,BlockState> cluster=new HashMap<>(); cluster.put(BlockPos.ZERO,state);
                for(Direction direction:Direction.Plane.HORIZONTAL) cluster.put(BlockPos.ZERO.relative(direction),state);
                List<Quad> joined=emit(renderer,state,cluster,sprite);
                require(!joined.isEmpty(),"Joining all Grand edges removed the cap body");
                require(joined.stream().noneMatch(q -> unique(q.points)==3),"A fully concealed free-corner cap remained in a joined cluster");
                cases++;
            }
            require(projectionWitnesses>0,"CTM plane proof never exercised a slanted face");
            System.out.println("ERYDON_GRAND_COPING_MESH_OK cases="+cases+" retainedTriangles="+triangles
                    +" slantedTexturePlaneWitnesses="+projectionWitnesses
                    +" FabricAxiomOrderedPositions=3e-6 winding=preserved allFacings=true productionLoader=bothDesigns");
        }
    }

    private static void pitchCorners(CopingBlock block,CopingBakedModel renderer,TextureAtlasSprite sprite) throws Exception {
        int cases=0;
        for(Direction a:Direction.Plane.HORIZONTAL) for(Direction b:List.of(a.getClockWise(),a.getCounterClockWise())) {
            for(var pair:List.of(new double[]{1,1},new double[]{-1,-1},new double[]{1,-1},
                    new double[]{.5,2},new double[]{-2,1},new double[]{-2,-1},new double[]{.5,-.5})) {
                boolean half=pair[0]==.5 && pair[1]==-.5;
                var flat=block.defaultBlockState().setValue(CopingBlock.SURFACE,half ? CopingBlock.Surface.FLAT_HALF : CopingBlock.Surface.FLAT);
                Map<BlockPos,BlockState> blocks=new HashMap<>();
                blocks.put(BlockPos.ZERO,flat);
                BlockPos first=ramp(blocks,flat,a,pair[0],half),second=ramp(blocks,flat,b,pair[1],half);
                double h=block.design().thickness();
                double ka=Math.tan(Math.atan(pair[0])/2),kb=Math.tan(Math.atan(pair[1])/2);
                Vec3 up=new Vec3(0,1,0),da=Vec3.atLowerCornerOf(a.getNormal()),db=Vec3.atLowerCornerOf(b.getNormal());
                Vec3 corner=new Vec3(.5,h+(half ? -.5 : 0),.5).add(da.scale(.5+h*ka)).add(db.scale(.5+h*kb));
                Vec3 normal=up.add(da.scale(ka)).add(db.scale(kb)).normalize();
                for(BlockPos owner:blocks.keySet()) {
                    var mesh=emit(renderer,blocks.get(owner),blocks,sprite,owner);
                    String label=block.design()+" "+a+"/"+b+" "+java.util.Arrays.toString(pair)+" owner="+owner;
                    require(hasTopVertex(mesh,corner,normal),"Three-way coping tip or lighting seam lost: "+label);
                    if(!owner.equals(second)) require(hasTopVertex(mesh,corner.subtract(db.scale(.4+h*kb)),
                            up.add(da.scale(ka)).normalize()),"First coping seam lost: "+label);
                    if(!owner.equals(first)) require(hasTopVertex(mesh,corner.subtract(da.scale(.4+h*ka)),
                            up.add(db.scale(kb)).normalize()),"Second coping seam lost: "+label);
                    if(!owner.equals(BlockPos.ZERO)) {
                        checkSideProjection(mesh,owner.equals(first) ? a : b,label);
                        // The outside top edge of the base (Grand's lower lip)
                        // must turn once, at the same point on the two slopes.
                        double band=(block.design()==CopingDesign.GEORGIAN ? 1.944 : 4.594)/16;
                        double ra=block.design().overhang()/Math.max(1,Math.abs(pair[0]));
                        double rb=block.design().overhang()/Math.max(1,Math.abs(pair[1]));
                        Vec3 lip=corner.add(da.scale(ra+(band-h)*ka)).add(db.scale(rb+(band-h)*kb))
                                .add(0,band-h-(pair[0]*ra+pair[1]*rb)/2,0);
                        require(mesh.stream().filter(q -> q.plane==Direction.UP).flatMap(q -> java.util.Arrays.stream(q.points))
                                .anyMatch(p -> lip.distanceToSqr(p[0],p[1],p[2])<1e-9),"Unmatched corner overhang: "+label);
                    }
                }
                cases++;
            }
        }
        System.out.println("ERYDON_COPING_PITCH_CORNERS_OK "+block.design()+" corners="+cases);
    }

    private static BlockPos ramp(Map<BlockPos,BlockState> blocks,BlockState flat,Direction side,double grade,boolean half) {
        var profile=Math.abs(grade)==1 ? CopingBlock.Surface.SLOPE : Math.abs(grade)==2
                ? (grade>0 ? CopingBlock.Surface.STEEP_LOWER : CopingBlock.Surface.STEEP_UPPER)
                : ((grade>0)==half ? CopingBlock.Surface.SHALLOW_LOWER : CopingBlock.Surface.SHALLOW_UPPER);
        boolean offset=grade==-2;
        BlockPos owner=(offset ? BlockPos.ZERO : BlockPos.ZERO.relative(side)).above(grade<0 && !half ? 1 : 0);
        blocks.put(owner,flat.setValue(CopingBlock.SURFACE,profile).setValue(CopingBlock.FACING,grade<0 ? side.getOpposite() : side)
                .setValue(CopingBlock.OFFSET,offset));
        return owner;
    }

    private static boolean hasTopVertex(List<Quad> mesh,Vec3 target,Vec3 normal) {
        for(var quad:mesh) if(quad.plane==Direction.UP) for(int i=0;i<4;i++) {
            var v=quad.points[i];
            if(target.distanceToSqr(v[0],v[1],v[2])<1e-9 && quad.normals[i]!=null && normal.distanceTo(quad.normals[i])<.016)
                return true;
        }
        return false;
    }

    private static List<Quad> emit(CopingBakedModel renderer,BlockState state,Map<BlockPos,BlockState> blocks,TextureAtlasSprite sprite) throws Exception {
        return emit(renderer,state,blocks,sprite,BlockPos.ZERO);
    }

    private static List<Quad> emit(CopingBakedModel renderer,BlockState state,Map<BlockPos,BlockState> blocks,TextureAtlasSprite sprite,BlockPos owner) throws Exception {
        var builder=IndigoRenderer.INSTANCE.meshBuilder(); var destination=builder.getEmitter();
        var transforms=new ArrayDeque<RenderContext.QuadTransform>();
        QuadEmitter emitter=new MutableQuadViewImpl() {
            { data=new int[EncodingFormat.TOTAL_STRIDE]; clear(); }
            @Override public void emitDirectly() {
                for(var transform:transforms) if(!transform.transform(this)) return;
                destination.copyFrom(this).emit();
            }
        };
        SpriteFinder finder=(SpriteFinder) Proxy.newProxyInstance(SpriteFinder.class.getClassLoader(),new Class<?>[]{SpriteFinder.class},
                (proxy,method,args) -> sprite);
        RenderContext context=(RenderContext) Proxy.newProxyInstance(RenderContext.class.getClassLoader(),new Class<?>[]{RenderContext.class},
                (proxy,method,args) -> switch(method.getName()) {
                    case "getEmitter" -> emitter;
                    case "pushTransform" -> {
                        var transform=(RenderContext.QuadTransform)args[0];
                        if(transform instanceof WorldAlignedYRotation) {
                            var field=WorldAlignedYRotation.class.getDeclaredField("spriteFinder"); field.setAccessible(true); field.set(transform,finder);
                        }
                        transforms.push(transform); yield null;
                    }
                    case "popTransform" -> { transforms.pop(); yield null; }
                    case "hasTransform" -> !transforms.isEmpty();
                    case "isFaceCulled" -> false;
                    default -> throw new AssertionError("Unexpected Grand render context query "+method);
                });
        BlockAndTintGetter view=(BlockAndTintGetter) Proxy.newProxyInstance(BlockAndTintGetter.class.getClassLoader(),new Class<?>[]{BlockAndTintGetter.class},
                (proxy,method,args) -> switch(method.getName()) {
                    case "getBlockState" -> blocks.getOrDefault(args[0],Blocks.AIR.defaultBlockState());
                    case "getFluidState" -> blocks.getOrDefault(args[0],Blocks.AIR.defaultBlockState()).getFluidState();
                    case "getBlockEntity" -> null;
                    default -> throw new AssertionError("Unexpected Grand neighbour query "+method);
                });
        renderer.emitBlockQuads(view,state,owner,() -> RandomSource.create(0),context);
        require(transforms.isEmpty(),"Grand renderer leaked a transform");
        List<Quad> result=new ArrayList<>();
        builder.build().forEach(quad -> {
            float[][] points=new float[4][3];
            Vec3[] normals=new Vec3[4];
            for(int vertex=0;vertex<4;vertex++) {
                points[vertex][0]=owner.getX()+quad.x(vertex);
                points[vertex][1]=owner.getY()+quad.y(vertex);
                points[vertex][2]=owner.getZ()+quad.z(vertex);
                if(quad.hasNormal(vertex)) normals[vertex]=new Vec3(quad.normalX(vertex),quad.normalY(vertex),quad.normalZ(vertex));
            }
            result.add(new Quad(points,CopingTexturePlane.face(quad.tag()),quad.lightFace(),normals));
        });
        return result;
    }

    private static int unique(float[][] points) {
        List<float[]> found=new ArrayList<>();
        for(var point:points) if(found.stream().noneMatch(other -> Math.abs(other[0]-point[0])<.0000001
                && Math.abs(other[1]-point[1])<.0000001 && Math.abs(other[2]-point[2])<.0000001)) found.add(point);
        return found.size();
    }
    private static void checkSideProjection(List<Quad> mesh,Direction run,String label) {
        Vec3 cross=Vec3.atLowerCornerOf(run.getClockWise().getNormal());
        int bevels=0;
        for(var quad:mesh) {
            Vec3 normal=areaVector(quad.points);
            // The broad 67.5-degree side bevels retain their slope outside the mitre.
            double side=normal.dot(cross);
            if(Math.abs(Math.abs(side)/normal.length()-Math.sin(Math.toRadians(67.5)))<.0001) {
                require(quad.plane==(side>0 ? run.getClockWise() : run.getCounterClockWise()),
                        "Coping bevel projected across its narrow edge: "+label);
                bevels++;
            }
        }
        require(bevels>0,"No sloping side bevels checked: "+label);
    }

    private static Vec3 areaVector(float[][] p) {
        Vec3 a=new Vec3(p[1][0]-p[0][0],p[1][1]-p[0][1],p[1][2]-p[0][2]);
        Vec3 b=new Vec3(p[2][0]-p[0][0],p[2][1]-p[0][1],p[2][2]-p[0][2]);
        return a.cross(b);
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
}
