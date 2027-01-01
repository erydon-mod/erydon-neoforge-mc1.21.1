package com.oliver.erydon.block;

import com.oliver.erydon.item.CopingItem;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.ClipContext;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Both registered designs must share placement rules while retaining their own physical dimensions. */
final class GrandCopingPlacementLaunchChecks {
    static void run(CopingBlock original,CopingBlock grand) throws Exception {
        var counts=new java.util.EnumMap<CopingDesign,Integer>(CopingDesign.class);
        for(var block:BuiltInRegistries.BLOCK) if(block instanceof CopingBlock coping) counts.merge(coping.design(),1,Integer::sum);
        for(var design:CopingDesign.values()) require(counts.get(design)==135,"Incomplete coping design registration: "+design);
        require(original.design()==CopingDesign.GEORGIAN && grand.design()==CopingDesign.GEORGIAN_GRAND,"Existing coping was replaced by Grand");
        require(original.asItem() instanceof CopingItem && grand.asItem() instanceof CopingItem,"Grand lost normal placement handling");
        int states=0,placements=0,mixed=0,rays=0;
        for(var profile:CopingBlock.Surface.values()) for(Direction facing:Direction.Plane.HORIZONTAL)
            for(boolean offset:new boolean[]{false,true}) for(boolean water:new boolean[]{false,true}) {
                BlockState before=original.defaultBlockState().setValue(CopingBlock.SURFACE,profile).setValue(CopingBlock.FACING,facing)
                        .setValue(CopingBlock.OFFSET,offset).setValue(CopingBlock.WATERLOGGED,water);
                BlockState after=grand.defaultBlockState().setValue(CopingBlock.SURFACE,profile).setValue(CopingBlock.FACING,facing)
                        .setValue(CopingBlock.OFFSET,offset).setValue(CopingBlock.WATERLOGGED,water);
                var view=CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,after));
                var shape=after.getShape(view,BlockPos.ZERO);
                require(!shape.isEmpty(), "Grand coping lost its outline");
                CollisionShapeChecks.check(shape, after.getCollisionShape(view, BlockPos.ZERO));
                require(shape==after.getShape(view,BlockPos.ZERO),"Unjoined Grand outlines are rebuilt per query");
                require(before.getShape(CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,before)),BlockPos.ZERO)!=shape,
                        "Old and Grand designs share the same cached outline");
                require(after.getFluidState().getType()==(water ? Fluids.WATER : Fluids.EMPTY),"Grand waterlogging changed");
                require(grand.getBreakParticleShape(after).toAabbs().size()==1,"Grand break particles use a detailed mesh");
                for(var rotation:Rotation.values()) require(after.rotate(rotation).rotate(rotation==Rotation.CLOCKWISE_90
                        ? Rotation.COUNTERCLOCKWISE_90 : rotation==Rotation.COUNTERCLOCKWISE_90 ? Rotation.CLOCKWISE_90 : rotation)==after,
                        "Grand rotation failed to preserve its saved profile");
                for(var mirror:Mirror.values()) require(after.mirror(mirror).mirror(mirror)==after,"Grand mirror lost its handed profile");
                var pose=CopingBlock.attachmentPose(after);
                double middle=(profile.start+profile.end)/2;
                require(Math.abs(pose.topCentreY()-profile.height(middle)-.5/Math.sqrt(1+profile.gradient()*profile.gradient()))<.000001,
                        "Grand attachment still uses the thin coping height");
                states++;
            }
        for(Direction facing:Direction.Plane.HORIZONTAL) {
            for(String supportName:List.of("glacium_block","glacium_slope","glacium_slope_shallow_lower","glacium_slope_shallow_upper",
                    "glacium_slope_steep_lower","glacium_slope_steep_upper","glacium_slope_vertical")) {
                BlockState support=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon",supportName)).defaultBlockState();
                if(support.hasProperty(CopingBlock.FACING)) support=support.setValue(CopingBlock.FACING,facing);
                var view=CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,support));
                for(boolean water:new boolean[]{false,true}) {
                    BlockState a=original.forSupport(support,view,BlockPos.ZERO,water,false);
                    BlockState b=grand.forSupport(support,view,BlockPos.ZERO,water,false);
                    require(a!=null && b!=null && a.getValue(CopingBlock.SURFACE)==b.getValue(CopingBlock.SURFACE)
                            && a.getValue(CopingBlock.FACING)==b.getValue(CopingBlock.FACING),"Grand selected a different support profile");
                    placements++;
                }
            }
            BlockState slab=Blocks.STONE_SLAB.defaultBlockState().setValue(SlabBlock.TYPE,SlabType.BOTTOM);
            BlockState half=grand.forSupport(slab,CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,slab)),BlockPos.ZERO,false,false)
                    .setValue(CopingBlock.FACING,facing);
            require(half.getValue(CopingBlock.SURFACE)==CopingBlock.Surface.FLAT_HALF,"Grand missed a bottom slab's true support height");
            BlockState flat=half.setValue(CopingBlock.SURFACE,CopingBlock.Surface.FLAT);
            var fullShape=flat.getShape(CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,flat)),BlockPos.ZERO);
            var halfShape=half.getShape(CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,half)),BlockPos.ZERO);
            require(Math.abs(fullShape.max(Direction.Axis.Y)-.5)<.000001,"Grand is not half a block tall");
            require(!Shapes.joinIsNotEmpty(fullShape.move(0,-.5,0),halfShape,BooleanOp.NOT_SAME),"Half-height Grand changed its silhouette");
            rays+=rayProof(grand,flat,Blocks.STONE.defaultBlockState())+rayProof(grand,half,slab);
            for(var a:CopingBlock.Surface.values()) for(var b:CopingBlock.Surface.values()) {
                var first=grand.defaultBlockState().setValue(CopingBlock.SURFACE,a).setValue(CopingBlock.FACING,facing);
                var second=original.defaultBlockState().setValue(CopingBlock.SURFACE,b).setValue(CopingBlock.FACING,facing);
                for(BlockPos next:List.of(new BlockPos(1,0,0),new BlockPos(0,0,1))) {
                    var view=CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,first,next,second));
                    require(CopingConnections.mask(view,first,BlockPos.ZERO)==0 && CopingConnections.mask(view,second,next)==0,
                            "Different coping designs silently joined and removed their free ends");
                    mixed++;
                }
            }
            for(var surface:CopingBlock.Surface.values()) if(surface.aligned() || surface==CopingBlock.Surface.FLAT) {
                var joins=new CopingConnections.Joins(0);
                var a=CopingHorizontalShape.shape(CopingDesign.GEORGIAN,surface,facing,joins);
                var b=CopingHorizontalShape.shape(CopingDesign.GEORGIAN_GRAND,surface,facing,joins);
                require(a!=b && Math.abs(a.max(Direction.Axis.Y)-.225)<.000001
                        && Math.abs(b.max(Direction.Axis.Y)-.5)<.000001,"Joined shape cache conflated coping designs");
            }
        }
        BlockState one=grand.defaultBlockState(),two=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon","aterzon_coping_georgian_grand")).defaultBlockState();
        var neighbours=CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,one,BlockPos.ZERO.east(),two));
        require((CopingConnections.mask(neighbours,one,BlockPos.ZERO)&CopingConnections.EAST)!=0,
                "Grand copings of different stone materials stopped joining");
        for(Direction side:Direction.Plane.HORIZONTAL) {
            Direction turn=side.getClockWise();
            var ramp=one.setValue(CopingBlock.SURFACE,CopingBlock.Surface.SLOPE);
            var corner=CopingPlacementLaunchProbe.view(Map.of(BlockPos.ZERO,one,
                    BlockPos.ZERO.relative(side),ramp.setValue(CopingBlock.FACING,side),
                    BlockPos.ZERO.relative(turn),ramp.setValue(CopingBlock.FACING,turn)));
            // The top reaches .207 blocks beyond both edges, past the free outline.
            var tip=new Vec3(.5,0,.5).relative(side,.70).relative(turn,.70);
            var ray=new ClipContext(tip.add(0,1,0),tip,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,
                    new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER,null));
            var hit=corner.clip(ray);
            require(hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(BlockPos.ZERO)
                    && Math.abs(hit.getLocation().y-.5)<.00001,"Missed Grand's joined top corner "+side);
            rays++;
        }
        com.oliver.erydon.client.model.GrandCopingMeshLaunchChecks.run(original,grand);
        System.out.println("ERYDON_GRAND_COPING_PLACEMENT_OK registered=135 original=135 states="+states+" autoFits="+placements
                +" differentDesignPairs="+mixed+" ownedRays="+rays+" caches=designScoped halfHeight=exact");
    }

    private static int rayProof(CopingBlock grand,BlockState state,BlockState support) {
        BlockPos owner=BlockPos.ZERO.above(); var entity=new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER,null);
        var view=CopingPlacementLaunchProbe.view(Map.of(owner,state,BlockPos.ZERO,support));
        double y=state.getValue(CopingBlock.SURFACE)==CopingBlock.Surface.FLAT_HALF ? .75 : 1.25;
        var rays=List.of(new Vec3[]{new Vec3(.5,3,.5),new Vec3(.5,-1,.5)},
                new Vec3[]{new Vec3(-2,y,.5),new Vec3(2,y,.5)},
                new Vec3[]{new Vec3(-2,y,-.16),new Vec3(2,y,-.16)});
        for(var ray:rays) {
            var hit=view.clip(new ClipContext(ray[0],ray[1],ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,entity));
            require(hit.getType()==HitResult.Type.BLOCK && hit.getBlockPos().equals(owner),"Grand's taller body/overhang could not be targeted through its owning cell");
        }
        return rays.size();
    }
    private static void require(boolean condition,String message) { if(!condition) throw new AssertionError(message); }
}
