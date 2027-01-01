package com.oliver.erydon.block;

import com.oliver.erydon.item.CopingItem;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ClipContext;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.HashMap;
import java.util.Map;

/** Real Minecraft registries/state hooks and the actual mixed-in raycast entry point. */
public final class CopingPlacementLaunchProbe implements PreLaunchEntrypoint {
    @Override public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion(); Bootstrap.bootStrap();
            com.oliver.erydon.compat.daedalon.CapitalDebugControlsLaunchChecks.run();
            // Exercise the production registration matrix without loading unrelated architectural families.
            CopingBlocks.register(source -> Blocks.STONE, (name,block) -> {
                ResourceLocation id=ResourceLocation.fromNamespaceAndPath("erydon",name);
                net.minecraft.core.Registry.register(BuiltInRegistries.BLOCK,id,block);
                net.minecraft.core.Registry.register(BuiltInRegistries.ITEM,id,new CopingItem(block,new net.minecraft.world.item.Item.Properties()));
            });
            fixture("glacium_block",new Block(Block.Properties.ofFullCopy(Blocks.STONE)));
            supportFixture("glacium_slab",new net.minecraft.world.level.block.SlabBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            supportFixture("glacium_layer",new LayerBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            supportFixture("glacium_layer_multiface",new LayerMultifaceBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            supportFixture("glacium_layer_vertical",new LayerVerticalBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            supportFixture("glacium_slice_vertical",new VerticalSliceBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            fixture("glacium_slope",new SlopeBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            fixture("glacium_slope_shallow_lower",new ShallowSlopeBlock(Block.Properties.ofFullCopy(Blocks.STONE),ShallowSlopeBlock.Variant.LOWER));
            fixture("glacium_slope_shallow_upper",new ShallowSlopeBlock(Block.Properties.ofFullCopy(Blocks.STONE),ShallowSlopeBlock.Variant.UPPER));
            fixture("glacium_slope_steep_lower",new SlopeSteepBlock(Block.Properties.ofFullCopy(Blocks.STONE),SlopeSteepBlock.Variant.LOWER));
            fixture("glacium_slope_steep_upper",new SlopeSteepBlock(Block.Properties.ofFullCopy(Blocks.STONE),SlopeSteepBlock.Variant.UPPER));
            fixture("glacium_slope_vertical",new SlopeVerticalBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            fixture("glacium_slope_vertical_shallow_broad",new SlopeVerticalShallowBroadBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            fixture("glacium_slope_vertical_shallow_narrow",new SlopeVerticalShallowNarrowBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
            for (String style : new String[]{"modern", "georgian", "byzantine", "gothic"}) {
                fixture("glacium_cornice_" + style, new CorniceBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion()));
                // The aged finish is used as a neighbouring state, outside the item catalogue fixture.
                net.minecraft.core.Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "glacium_aged_cornice_" + style),
                        new CorniceBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion()));
            }
            // Minecraft normally initialises these caches after mod registration, later than preLaunch.
            for (Block block:BuiltInRegistries.BLOCK) if (java.util.Set.of("erydon", "erydon_coping_placement_probe").contains(BuiltInRegistries.BLOCK.getKey(block).getNamespace())) {
                block.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
            }
            ImpermeableDripLaunchChecks.run();
            com.oliver.erydon.client.model.SlopeShapeLaunchChecks.run();
            CornicePlacementLaunchChecks.run();
            com.oliver.erydon.client.model.CorniceOuterCornerLaunchChecks.run();
            CorniceClientRedrawLaunchChecks.run();
            CorniceCollisionLaunchChecks.run();
            CornicePerformanceLaunchChecks.run();
            com.oliver.erydon.client.model.CorniceModelLoadingLaunchChecks.run();
            com.oliver.erydon.client.model.CorniceGeometryPerformanceLaunchChecks.run();
            com.oliver.erydon.client.model.PendantUvLaunchChecks.run();
            com.oliver.erydon.client.model.CopingMeshProjectionLaunchChecks.run();
            com.oliver.erydon.client.model.SynapheiaCubeConnectionsLaunchChecks.run();
            com.oliver.erydon.migration.ReiSearchLaunchChecks.run();
            com.oliver.erydon.migration.ViewerSearchLaunchChecks.run();
            long registered=BuiltInRegistries.BLOCK.stream().filter(block -> block instanceof CopingBlock).count();
            require(registered==270,"Expected both sets of 135 material/finish copings, got "+registered);
            for (Block block:BuiltInRegistries.BLOCK) if (block instanceof CopingBlock) {
                require(block.asItem() instanceof CopingItem,"Missing coping placement item");
                require(BuiltInRegistries.BLOCK.getKey(block).equals(BuiltInRegistries.ITEM.getKey(block.asItem())),"Block/item ID mismatch");
            }
            CopingBlock coping=(CopingBlock)block("glacium_coping_georgian");
            GrandCopingPlacementLaunchChecks.run(coping,(CopingBlock)block("glacium_coping_georgian_grand"));
            CopingHalfHeightPlacementLaunchChecks.run(coping);
            CopingLightingLaunchChecks.run(coping);
            CopingHorizontalPlacementLaunchChecks.run(coping);
            mixedJoins(coping);
            steepSupportRemoval(coping);
            String[] supports={"glacium_block","glacium_slope","glacium_slope_shallow_lower",
                    "glacium_slope_shallow_upper","glacium_slope_steep_lower","glacium_slope_steep_upper"};
            var rayEntity=new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER,null);
            InteractionRayChecks.run(coping, rayEntity);
            int cases=0;
            for (Direction facing:Direction.Plane.HORIZONTAL) for (int index=0;index<supports.length;index++) {
                BlockState support=block(supports[index]).defaultBlockState();
                if (support.hasProperty(CopingBlock.FACING)) support=support.setValue(CopingBlock.FACING,facing);
                Map<BlockPos,BlockState> states=new HashMap<>(); states.put(BlockPos.ZERO,support);
                BlockGetter view=view(states);
                for (boolean water:new boolean[]{false,true}) {
                    BlockState placed=coping.forSupport(support,view,BlockPos.ZERO,water,false);
                    require(placed!=null && placed.getValue(CopingBlock.SURFACE)==CopingBlock.Surface.values()[index],"Wrong automatically selected profile");
                    require(placed.getValue(CopingBlock.FACING)==(index==0 ? Direction.EAST : facing),"Wrong slope direction");
                    require((placed.getFluidState().getType()==Fluids.WATER)==water,"Lost waterlogging");
                    var shape=placed.getShape(view,BlockPos.ZERO.above());
                    CollisionShapeChecks.check(shape, placed.getCollisionShape(view, BlockPos.ZERO.above()));
                    for (Rotation rotation:Rotation.values()) {
                        require(placed.rotate(rotation).getValue(CopingBlock.FACING)==rotation.rotate(placed.getValue(CopingBlock.FACING)),"Wrong Axiom/world rotation");
                    }
                    for (Mirror mirror:Mirror.values()) {
                        require(placed.mirror(mirror).mirror(mirror).equals(placed),"Mirror is not reversible");
                    }
                    cases++;
                }
            }
            for (Direction facing:Direction.Plane.HORIZONTAL) {
                BlockPos upper=new BlockPos(0,0,0),lower=upper.above();
                BlockState upperSlope=block("glacium_slope_steep_upper").defaultBlockState().setValue(SlopeSteepBlock.FACING,facing);
                BlockState lowerSlope=block("glacium_slope_steep_lower").defaultBlockState().setValue(SlopeSteepBlock.FACING,facing);
                Map<BlockPos,BlockState> states=new HashMap<>(); states.put(upper,upperSlope); states.put(lower,lowerSlope);
                BlockGetter view=view(states);
                var target=CopingItem.target(view,upper);
                require(target!=null && target.offset() && target.pos().equals(upper.above().relative(facing)),"Stacked steep upper has no usable placement cell");
                BlockState upperCap=coping.forSupport(upperSlope,view,upper,false,true);
                BlockState lowerCap=coping.forSupport(lowerSlope,view,lower,false,false);
                states.put(target.pos(),upperCap); states.put(lower.above(),lowerCap);
                require(CopingBlock.supportPos(upperCap,target.pos()).equals(upper),"Offset cap lost its actual support");
                require((CopingConnections.mask(view,lowerCap,lower.above())&CopingConnections.EAST)!=0,"Steep lower cannot join offset upper");
                require((CopingConnections.mask(view,upperCap,target.pos())&CopingConnections.WEST)!=0,"Offset upper cannot join steep lower");
                // Aim through the visible strip's centre; thickening a pitched
                // cap shifts that centre downhill along its surface normal.
                double downhill=.25+CopingBlock.THICKNESS/Math.sqrt(5);
                Vec3 rayPoint=Vec3.atCenterOf(upper).add(facing.getStepX()*downhill,0,facing.getStepZ()*downhill);
                Vec3 start=new Vec3(rayPoint.x,4,rayPoint.z),end=new Vec3(rayPoint.x,-2,rayPoint.z);
                var hit=view.clip(new ClipContext(start,end,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,rayEntity));
                require(hit.getBlockPos().equals(target.pos()),"Pitched coping cannot be selected/broken: "+hit.getBlockPos()+" expected "+target.pos());
                require(CopingItem.target(view,upper)==null,"An already placed offset cap can be overwritten");
                for (BlockState changed:new BlockState[]{upperSlope.setValue(SlopeSteepBlock.FACING,facing.getClockWise()),
                        upperSlope.setValue(SlopeSteepBlock.SHAPE,SlopeSteepBlock.SlopeShape.INNER_LEFT)}) {
                    var updated=coping.updateShape(upperCap,facing.getOpposite(),changed,
                            access(states,changed),target.pos(),upper);
                    require(updated==upperCap,"Offset cap changed after losing its matching support");
                }
                cases+=3;
            }
            Map<BlockPos,BlockState> states=new HashMap<>();
            BlockState ramp=block("glacium_slope").defaultBlockState().setValue(SlopeBlock.FACING,Direction.EAST);
            states.put(BlockPos.ZERO,ramp);
            BlockState cap=coping.forSupport(ramp,view(states),BlockPos.ZERO,false,false);
            states.put(BlockPos.ZERO.above(),cap);
            var selected=view(states).clip(new ClipContext(new Vec3(.75,3,.5),new Vec3(.75,-1,.5),
                    ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,rayEntity));
            require(selected.getBlockPos().equals(BlockPos.ZERO.above()),"Standard pitched cap cannot be selected");
            require(coping.forSupport(ramp.setValue(SlopeBlock.SHAPE,SlopeBlock.SlopeShape.INNER_LEFT),view(states),BlockPos.ZERO,false,false)==null,"Non-planar slope was treated as planar");
            var changed=coping.updateShape(cap,Direction.DOWN,Blocks.STONE.defaultBlockState(),
                    access(states,Blocks.STONE.defaultBlockState()),BlockPos.ZERO.above(),BlockPos.ZERO);
            require(changed.getValue(CopingBlock.SURFACE)==CopingBlock.Surface.FLAT,"Cap did not follow a changed support");
            for (var profile:CopingBlock.Surface.values()) for(Direction facing:Direction.Plane.HORIZONTAL)
                for(boolean offset:new boolean[]{false,true}) {
                    BlockState unsupported=coping.defaultBlockState().setValue(CopingBlock.SURFACE,profile)
                            .setValue(CopingBlock.FACING,facing).setValue(CopingBlock.OFFSET,offset).setValue(CopingBlock.WATERLOGGED,true);
                    for(Direction direction:Direction.values()) {
                        var retained=coping.updateShape(unsupported,direction,Blocks.AIR.defaultBlockState(),
                                access(Map.of(),Blocks.AIR.defaultBlockState()),BlockPos.ZERO,BlockPos.ZERO.relative(direction));
                        require(retained==unsupported,"Unsupported coping changed its profile or waterlogging");
                    }
                    require(coping.getBreakParticleShape(unsupported).toAabbs().size()==1,
                            "Coping debris still uses the detailed slope outline");
                    require(profile.aligned() || coping.getBreakParticleShape(unsupported).bounds().equals(
                            coping.getShape(unsupported,view(Map.of()),BlockPos.ZERO,net.minecraft.world.phys.shapes.CollisionContext.empty()).bounds()),
                            "Coping debris does not follow its visible offset/profile");
                    if(profile.aligned()) {
                        var box=coping.getBreakParticleShape(unsupported).bounds();
                        require(box.maxX-box.minX<=1.00001 && box.maxZ-box.minZ<=1.00001,"Aligned cap debris became excessive");
                    }
                    require(coping.canSurvive(unsupported,null,BlockPos.ZERO),"Coping still requires support");
                }
            System.out.println("ERYDON_COPING_OK: registered="+registered+" support/transform/water/stack/raycast cases="+(cases+3));
            System.out.println("ERYDON_COPING_FREE_OK: "+(CopingBlock.Surface.values().length*48)+" unsupported neighbour updates, "+(CopingBlock.Surface.values().length*8)+" profile/facing/offset particle bounds");
            CorniceAssemblyLaunchChecks.run();
            CorniceHalfSupportLaunchChecks.run();
            CorniceAssemblyBreakLaunchChecks.run();
            com.oliver.erydon.client.model.CorniceAssemblyRenderingLaunchChecks.run();
            com.oliver.erydon.command.CorniceAssemblySwapLaunchChecks.run();
            // Layer fixtures use real ERYDON IDs to exercise picked items, after catalogue checks have finished.
            LayerPlacementLaunchChecks.run();
            SlopeVerticalLayerPlacementLaunchChecks.run();
            System.exit(0);
        } catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
    }

    private static void steepSupportRemoval(CopingBlock coping) throws ReflectiveOperationException {
        // Support replacement must use Minecraft's inherited hook. The former
        // override broke offset owners before their retention update could run.
        var hook=SlopeSteepBlock.class.getMethod("onStateReplaced",BlockState.class,
                net.minecraft.world.level.Level.class,BlockPos.class,BlockState.class,boolean.class);
        require(hook.getDeclaringClass()!=SlopeSteepBlock.class,
                "Steep support replacement still has a coping destruction callback");
        for(Direction facing:Direction.Plane.HORIZONTAL) {
            BlockState cap=coping.defaultBlockState().setValue(CopingBlock.SURFACE,CopingBlock.Surface.STEEP_UPPER)
                    .setValue(CopingBlock.FACING,facing).setValue(CopingBlock.OFFSET,true).setValue(CopingBlock.WATERLOGGED,true);
            BlockPos owner=BlockPos.ZERO.above().relative(facing);
            Map<BlockPos,BlockState> states=Map.of(owner,cap);
            BlockState retained=coping.updateShape(cap,facing.getOpposite(),Blocks.AIR.defaultBlockState(),
                    access(states,Blocks.AIR.defaultBlockState()),owner,BlockPos.ZERO);
            require(retained==cap,"Removed steep support changed its offset upper coping");
            var free=coping.getShape(cap,null,owner,net.minecraft.world.phys.shapes.CollisionContext.empty());
            require(retained.getShape(view(states),owner)==free,
                    "Unsupported offset steep-upper outline lost its saved pose");
            CollisionShapeChecks.check(free, retained.getCollisionShape(view(states), owner));
            require(CopingBlock.supportPos(retained,owner).equals(BlockPos.ZERO)
                            && retained.getFluidState().getType()==Fluids.WATER,
                    "Removed steep support lost coping ownership or waterlogging");
        }
        System.out.println("ERYDON_COPING_STEEP_SUPPORT_REMOVAL_OK: inherited support hook and four unsupported offset upper profiles retain pose, collision and waterlogging");
    }

    private static void mixedJoins(CopingBlock coping) {
        int joins=0;
        for(Direction facing:Direction.Plane.HORIZONTAL) for(var a:CopingBlock.Surface.values()) for(var b:CopingBlock.Surface.values())
            for(int x=-1;x<=1;x++) for(int y=-1;y<=1;y++) {
                if(x==0 && y==0) continue;
                BlockPos otherPos=new BlockPos(x*facing.getStepX(),y,x*facing.getStepZ());
                int expected=CopingConnections.joins(a,facing,b,facing,otherPos.getX(),y,otherPos.getZ());
                if(expected==0) continue;
                BlockState first=coping.defaultBlockState().setValue(CopingBlock.SURFACE,a).setValue(CopingBlock.FACING,facing);
                BlockState other=coping.defaultBlockState().setValue(CopingBlock.SURFACE,b).setValue(CopingBlock.FACING,facing);
                BlockGetter world=view(Map.of(BlockPos.ZERO,first,otherPos,other));
                var result=CopingConnections.resolve(world,first,BlockPos.ZERO);
                require(result.mask()==expected,"Wrong mixed coping connection: "+a+" -> "+b+" "+facing);
                require(CopingConnections.mask(world,other,otherPos)!=0,"Missing reciprocal coping joint");
                require((expected&CopingConnections.WEST)==0 || result.westGradient()==b.gradient(),"Wrong uphill mitre incline");
                require((expected&CopingConnections.EAST)==0 || result.eastGradient()==b.gradient(),"Wrong downhill mitre incline");
                joins++;
            }
        for(Direction facing:Direction.Plane.HORIZONTAL) {
            BlockPos upperOwner=BlockPos.ZERO.relative(facing),flatOwner=upperOwner.below();
            BlockState upper=coping.defaultBlockState().setValue(CopingBlock.FACING,facing)
                    .setValue(CopingBlock.SURFACE,CopingBlock.Surface.STEEP_UPPER).setValue(CopingBlock.OFFSET,true);
            BlockState flat=coping.defaultBlockState();
            BlockGetter world=view(Map.of(upperOwner,upper,flatOwner,flat));
            require(CopingConnections.mask(world,upper,upperOwner)==CopingConnections.EAST,"Offset steep/flat joint lost");
            require(CopingConnections.mask(world,flat,flatOwner)==CopingConnections.WEST,"Flat cap missed the offset owner's physical edge");
            joins++;
        }
        System.out.println("ERYDON_COPING_JOINS_OK: "+joins+" reciprocal surface/height/facing/offset cases");
    }
    private static void supportFixture(String path,Block block) {
        net.minecraft.core.Registry.register(BuiltInRegistries.BLOCK,
                ResourceLocation.fromNamespaceAndPath("erydon_coping_placement_probe",path),block);
    }
    private static void fixture(String path,Block block) {
        ResourceLocation id=ResourceLocation.fromNamespaceAndPath("erydon",path);
        net.minecraft.core.Registry.register(BuiltInRegistries.BLOCK,id,block);
        net.minecraft.core.Registry.register(BuiltInRegistries.ITEM,id,block instanceof CorniceBlock
                ? new com.oliver.erydon.item.CorniceItem(block,new net.minecraft.world.item.Item.Properties())
                : new net.minecraft.world.item.BlockItem(block,new net.minecraft.world.item.Item.Properties()));
    }
    private static Block block(String path) {
        Block block=BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon",path));
        require(block!=Blocks.AIR,"Missing registered block "+path); return block;
    }
    static BlockGetter view(Map<BlockPos,BlockState> states) {
        return (BlockGetter)Proxy.newProxyInstance(BlockGetter.class.getClassLoader(),new Class[]{BlockAndTintGetter.class},handler(states));
    }
    private static net.minecraft.world.level.LevelAccessor access(Map<BlockPos,BlockState> states,BlockState replacement) {
        Map<BlockPos,BlockState> copy=new HashMap<>(states); copy.put(BlockPos.ZERO,replacement);
        return (net.minecraft.world.level.LevelAccessor)Proxy.newProxyInstance(BlockGetter.class.getClassLoader(),new Class[]{net.minecraft.world.level.LevelAccessor.class},handler(copy));
    }
    private static InvocationHandler handler(Map<BlockPos,BlockState> states) {
        return (proxy,method,args) -> {
            return switch(method.getName()) {
                case "getBlockState" -> states.getOrDefault(args[0],Blocks.AIR.defaultBlockState());
                case "getFluidState" -> states.getOrDefault(args[0],Blocks.AIR.defaultBlockState()).getFluidState();
                case "scheduleTick" -> null;
                case "getBlockEntity" -> null;
                case "getHeight" -> 384;
                case "getMinBuildHeight" -> -64;
                default -> {
                    if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy,method,args);
                    throw new UnsupportedOperationException(method.toString());
                }
            };
        };
    }
    private static void require(boolean condition,String message) { if (!condition) throw new AssertionError(message); }
}
