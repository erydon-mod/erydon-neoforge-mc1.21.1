package com.oliver.erydon.block;

import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.VoxelShape;

import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;

/** One item chooses its surface profile from the supporting cell below. */
public final class CopingBlock extends HorizontalDirectionalBlock implements SimpleWaterloggedBlock {
    @Override
    protected com.mojang.serialization.MapCodec<? extends CopingBlock> codec() {
        return simpleCodec(settings -> new CopingBlock(settings, design));
    }

    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final EnumProperty<Surface> SURFACE = EnumProperty.create("surface", Surface.class);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final BooleanProperty OFFSET = BooleanProperty.create("offset");
    public static final double THICKNESS = 3.6 / 16.0;
    private record Shapes(VoxelShape[][] outline,VoxelShape[][] offset,
                          VoxelShape[][] particles,VoxelShape[][] offsetParticles) { }
    private static final java.util.Map<CopingDesign,Shapes> SHAPES = shapeSets();
    private final CopingDesign design;
    private final Shapes shapes;

    public CopingBlock(Properties settings) {
        this(settings,CopingDesign.GEORGIAN);
    }
    public CopingBlock(Properties settings,CopingDesign design) {
        super(settings.noOcclusion().dynamicShape());
        this.design=java.util.Objects.requireNonNull(design);
        this.shapes=SHAPES.get(design);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.EAST)
                .setValue(SURFACE, Surface.FLAT).setValue(WATERLOGGED, false).setValue(OFFSET, false));
    }
    public CopingDesign design() { return design; }

    public enum Surface implements StringRepresentable {
        FLAT("flat", 0, 1, 0, 0),
        SLOPE("slope", 0, 1, 0, -1),
        SHALLOW_LOWER("shallow_lower", 0, 1, -.5, -1),
        SHALLOW_UPPER("shallow_upper", 0, 1, 0, -.5),
        STEEP_LOWER("steep_lower", 0, .5, 0, -1),
        STEEP_UPPER("steep_upper", .5, 1, 0, -1),
        DIAGONAL("diagonal", CopingHorizontalFit.DIAGONAL),
        SHALLOW_BROAD_RIGHT("shallow_broad_right", CopingHorizontalFit.BROAD_RIGHT),
        SHALLOW_BROAD_LEFT("shallow_broad_left", CopingHorizontalFit.BROAD_LEFT),
        SHALLOW_BROAD_WIDE_RIGHT("shallow_broad_wide_right", CopingHorizontalFit.BROAD_WIDE_RIGHT),
        SHALLOW_BROAD_WIDE_LEFT("shallow_broad_wide_left", CopingHorizontalFit.BROAD_WIDE_LEFT),
        SHALLOW_NARROW_RIGHT("shallow_narrow_right", CopingHorizontalFit.NARROW_RIGHT),
        SHALLOW_NARROW_LEFT("shallow_narrow_left", CopingHorizontalFit.NARROW_LEFT),
        SHALLOW_NARROW_THIN_RIGHT("shallow_narrow_thin_right", CopingHorizontalFit.NARROW_THIN_RIGHT),
        SHALLOW_NARROW_THIN_LEFT("shallow_narrow_thin_left", CopingHorizontalFit.NARROW_THIN_LEFT),
        FLAT_HALF("flat_half", 0, 1, -.5, -.5);

        private final String name;
        public final double start, end, high, low;
        public final CopingHorizontalFit fit;
        Surface(String name, double start, double end, double high, double low) {
            this.name = name; this.start = start; this.end = end; this.high = high; this.low = low;
            fit=CopingHorizontalFit.AXIS;
        }
        Surface(String name,CopingHorizontalFit fit) { this.name=name; this.fit=fit; start=0; end=1; high=low=0; }
        @Override public String getSerializedName() { return name; }
        public double gradient() { return (high - low) / (end - start); }
        public double height(double x) { return high - (x - start) * gradient(); }
        public boolean aligned() { return fit!=CopingHorizontalFit.AXIS; }
        public boolean flat() { return fit == CopingHorizontalFit.AXIS && gradient() == 0; }
        public Surface authoringProfile() { return aligned() || this == FLAT_HALF ? FLAT : this; }
        public Surface mirroredHand() {
            return switch(this) {
                case SHALLOW_BROAD_RIGHT -> SHALLOW_BROAD_LEFT; case SHALLOW_BROAD_LEFT -> SHALLOW_BROAD_RIGHT;
                case SHALLOW_BROAD_WIDE_RIGHT -> SHALLOW_BROAD_WIDE_LEFT; case SHALLOW_BROAD_WIDE_LEFT -> SHALLOW_BROAD_WIDE_RIGHT;
                case SHALLOW_NARROW_RIGHT -> SHALLOW_NARROW_LEFT; case SHALLOW_NARROW_LEFT -> SHALLOW_NARROW_RIGHT;
                case SHALLOW_NARROW_THIN_RIGHT -> SHALLOW_NARROW_THIN_LEFT; case SHALLOW_NARROW_THIN_LEFT -> SHALLOW_NARROW_THIN_RIGHT;
                default -> this;
            };
        }
    }

    public record Support(Surface surface, Direction facing) { }

    public static Support support(BlockState state, BlockGetter world, BlockPos pos) {
        if(state.getBlock() instanceof SlopeVerticalBlock || state.getBlock() instanceof SlopeVerticalShallowBroadBlock
                || state.getBlock() instanceof SlopeVerticalShallowNarrowBlock)
            return CopingHorizontalFit.support(state,world,pos);
        if (state.getBlock() instanceof ShallowSlopeBlock block) {
            if (state.getValue(ShallowSlopeBlock.HALF) == Half.TOP) return flatSupport(state, world, pos);
            if (state.getValue(ShallowSlopeBlock.SHAPE) != ShallowSlopeBlock.SlopeShape.STRAIGHT) return null;
            return new Support(block.variant() == ShallowSlopeBlock.Variant.LOWER
                    ? Surface.SHALLOW_LOWER : Surface.SHALLOW_UPPER, state.getValue(ShallowSlopeBlock.FACING));
        }
        if (state.getBlock() instanceof SlopeSteepBlock block) {
            if (state.getValue(SlopeSteepBlock.HALF) == Half.TOP) return flatSupport(state, world, pos);
            if (state.getValue(SlopeSteepBlock.SHAPE) != SlopeSteepBlock.SlopeShape.STRAIGHT) return null;
            return new Support(block.variant() == SlopeSteepBlock.Variant.LOWER
                    ? Surface.STEEP_LOWER : Surface.STEEP_UPPER, state.getValue(SlopeSteepBlock.FACING));
        }
        if (state.getBlock() instanceof SlopeBlock) {
            if (state.getValue(SlopeBlock.HALF) == Half.TOP) return flatSupport(state, world, pos);
            if (state.getValue(SlopeBlock.SHAPE) != SlopeBlock.SlopeShape.STRAIGHT) return null;
            return new Support(Surface.SLOPE, state.getValue(SlopeBlock.FACING));
        }
        return flatSupport(state, world, pos);
    }

    /** Partial horizontal blocks keep the coping owner above their occupied support cell. */
    public static boolean hasHalfHeightTop(BlockState state) {
        if (state.getBlock() instanceof SlabBlock) return state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM;
        if (state.getBlock() instanceof LayerBlock) {
            return state.getValue(LayerBlock.LAYERS) == 4 && !state.getValue(LayerBlock.TOP);
        }
        if (state.getBlock() instanceof LayerMultifaceBlock) {
            return state.getValue(LayerMultifaceBlock.LAYERS) == 4 && state.getValue(LayerMultifaceBlock.DOWN)
                    && !state.getValue(LayerMultifaceBlock.UP) && !state.getValue(LayerMultifaceBlock.NORTH)
                    && !state.getValue(LayerMultifaceBlock.SOUTH) && !state.getValue(LayerMultifaceBlock.EAST)
                    && !state.getValue(LayerMultifaceBlock.WEST);
        }
        return false;
    }

    private static Support flatSupport(BlockState state, BlockGetter world, BlockPos pos) {
        if (hasHalfHeightTop(state)) return new Support(Surface.FLAT_HALF, Direction.EAST);
        return Block.isFaceFull(state.getCollisionShape(world, pos), Direction.UP)
                ? new Support(Surface.FLAT, Direction.EAST) : null;
    }

    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SURFACE, WATERLOGGED, OFFSET);
    }
    @Override public BlockState getStateForPlacement(BlockPlaceContext context) {
        boolean offset = context instanceof com.oliver.erydon.item.CopingItem.Placement placement && placement.offset;
        BlockPos below = context instanceof com.oliver.erydon.item.CopingItem.Placement placement
                ? placement.supportPos : context.getClickedPos().below();
        boolean waterlogged=context.getLevel().getFluidState(context.getClickedPos()).getType() == Fluids.WATER;
        BlockState fitted=forSupport(context.getLevel().getBlockState(below),context.getLevel(),below,waterlogged,offset);
        // Ordinary placement can build a free-standing cap; explicit slope placement
        // still rejects non-planar corners that have no matching profile.
        return fitted != null || context instanceof com.oliver.erydon.item.CopingItem.Placement
                ? fitted : defaultBlockState().setValue(WATERLOGGED,waterlogged);
    }
    public BlockState forSupport(BlockState supportState,BlockGetter world,BlockPos below,boolean waterlogged,boolean offset) {
        Support support = support(supportState, world, below);
        return support == null ? null : defaultBlockState().setValue(SURFACE, support.surface()).setValue(FACING, support.facing()).setValue(OFFSET, offset)
                .setValue(WATERLOGGED,waterlogged);
    }
    @Override public boolean canSurvive(BlockState state, LevelReader world, BlockPos pos) {
        return true;
    }
    @Override public BlockState updateShape(BlockState state, Direction direction, BlockState neighbour,
                                                         LevelAccessor world, BlockPos pos, BlockPos neighbourPos) {
        if (state.getValue(WATERLOGGED)) world.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(world));
        if (direction == Direction.DOWN || state.getValue(OFFSET)) {
            BlockPos below = supportPos(state,pos);
            Support support = support(world.getBlockState(below), world, below);
            if (support == null || (state.getValue(OFFSET) && (support.surface() != Surface.STEEP_UPPER
                    || support.facing() != state.getValue(FACING)))) return state;
            return state.setValue(SURFACE, support.surface()).setValue(FACING, support.facing());
        }
        return state;
    }
    public static BlockPos supportPos(BlockState state,BlockPos pos) {
        return state.getValue(OFFSET) && !state.getValue(SURFACE).aligned() ? pos.below().relative(state.getValue(FACING).getOpposite()) : pos.below();
    }

    /** Optional family integration can read this once at placement without a client model. */
    public record AttachmentPose(double centreX,double centreZ,double yawRadians,double topCentreY,
                                 double gradientX,double gradientZ,double runLength,double width) { }
    public static AttachmentPose attachmentPose(BlockState state) {
        Surface profile=state.getValue(SURFACE);
        Direction facing=state.getValue(FACING);
        var pose=profile.fit.pose(facing);
        double g=profile.gradient();
        double normalX=g/Math.sqrt(1+g*g);
        double midpoint=(profile.start+profile.end)/2;
        double thickness=((CopingBlock)state.getBlock()).design.thickness();
        double x=midpoint+normalX*thickness, z=.5;
        if(profile.aligned()) { x=pose.centreX(); z=pose.centreZ(); }
        else for(int turn=0;turn<CopingHorizontalFit.quarter(facing);turn++) { double next=1-z; z=x; x=next; }
        if(state.getValue(OFFSET) && !profile.aligned()) { x-=facing.getStepX(); z-=facing.getStepZ(); }
        double top=profile.height(midpoint)+thickness/Math.sqrt(1+g*g);
        return new AttachmentPose(x,z,pose.yawRadians(),top,-g*facing.getStepX(),-g*facing.getStepZ(),
                profile.aligned() ? pose.runLength() : profile.end-profile.start,pose.width());
    }
    @Override public FluidState getFluidState(BlockState state) {
        return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
    }
    @Override public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }
    @Override public BlockState mirror(BlockState state, Mirror mirror) {
        if(state.getValue(SURFACE).aligned() && mirror!=Mirror.NONE) {
            boolean handed=state.getValue(SURFACE)!=Surface.DIAGONAL;
            return state.setValue(SURFACE,state.getValue(SURFACE).mirroredHand()).setValue(FACING,
                    CopingHorizontalFit.mirrorFacing(state.getValue(FACING),mirror==Mirror.LEFT_RIGHT,handed));
        }
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }
    @Override public VoxelShape getShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        Surface surface=state.getValue(SURFACE);
        // Lighting workers must not query neighbours: a chunk may be waiting
        // for this very lighting task. Use the saved profile's cached shape;
        // client and server-thread interaction still resolves joined outlines.
        if (world instanceof ServerLevel serverWorld && !serverWorld.getServer().isSameThread()) {
            return (state.getValue(OFFSET) ? shapes.offset : shapes.outline)
                    [surface.ordinal()][state.getValue(FACING).get2DDataValue()];
        }
        world = LoadedInteractionView.of(world);
        if(world!=null && (surface.aligned() || (surface==Surface.FLAT && CopingConnections.needsJoinedOutline(world,state,pos,design)))) {
            Direction facing=CopingConnections.facing(world,state,pos);
            var joins=CopingConnections.resolve(world,state,pos,facing);
            if(!joins.horizontal().isEmpty() || joins.hasCrossPitch()) return CopingHorizontalShape.shape(design,surface,facing,joins);
        }
        return (state.getValue(OFFSET) ? shapes.offset : shapes.outline)
                [state.getValue(SURFACE).ordinal()][state.getValue(FACING).get2DDataValue()];
    }
    @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter world, BlockPos pos, CollisionContext context) {
        return getShape(state, world, pos, context);
    }
    @Override public VoxelShape getOcclusionShape(BlockState state, BlockGetter world, BlockPos pos) {
        return net.minecraft.world.phys.shapes.Shapes.empty();
    }

    /** One box bounds vanilla debris to at most 64 particles, regardless of slope detail. */
    public VoxelShape getBreakParticleShape(BlockState state) {
        return (state.getValue(OFFSET) ? shapes.offsetParticles : shapes.particles)
                [state.getValue(SURFACE).ordinal()][state.getValue(FACING).get2DDataValue()];
    }

    private static java.util.Map<CopingDesign,Shapes> shapeSets() {
        var result=new java.util.EnumMap<CopingDesign,Shapes>(CopingDesign.class);
        for(var design:CopingDesign.values()) {
            var outline=shapes(design);
            var particles=particleShapes(outline);
            result.put(design,new Shapes(outline,offsetShapes(outline),particles,offsetShapes(particles)));
        }
        return java.util.Map.copyOf(result);
    }

    private static VoxelShape[][] particleShapes(VoxelShape[][] outline) {
        VoxelShape[][] result=new VoxelShape[Surface.values().length][4];
        for (Surface surface:Surface.values()) for (Direction facing:Direction.Plane.HORIZONTAL) {
            var box=outline[surface.ordinal()][facing.get2DDataValue()].bounds();
            if(surface.aligned()) {
                var pose=surface.fit.pose(facing);
                result[surface.ordinal()][facing.get2DDataValue()]=net.minecraft.world.phys.shapes.Shapes.box(
                        pose.centreX()-.5,box.minY,pose.centreZ()-.5,pose.centreX()+.5,box.maxY,pose.centreZ()+.5);
            } else result[surface.ordinal()][facing.get2DDataValue()]=net.minecraft.world.phys.shapes.Shapes.create(box);
        }
        return result;
    }

    private static VoxelShape[][] offsetShapes(VoxelShape[][] source) {
        VoxelShape[][] result = new VoxelShape[Surface.values().length][4];
        for (Surface surface : Surface.values()) for (Direction facing : Direction.Plane.HORIZONTAL) {
            if(surface.aligned()) {
                result[surface.ordinal()][facing.get2DDataValue()]=source[surface.ordinal()][facing.get2DDataValue()];
                continue;
            }
            result[surface.ordinal()][facing.get2DDataValue()] = source[surface.ordinal()][facing.get2DDataValue()]
                    .move(-facing.getStepX(),0,-facing.getStepZ());
        }
        return result;
    }

    private static VoxelShape[][] shapes(CopingDesign design) {
        VoxelShape[][] result = new VoxelShape[Surface.values().length][4];
        for (Surface surface : Surface.values()) for (Direction facing : Direction.Plane.HORIZONTAL) {
            if(surface.aligned()) {
                result[surface.ordinal()][facing.get2DDataValue()]=alignedShape(surface.fit.pose(facing),design);
                continue;
            }
            var slices = new java.util.ArrayList<VoxelShape>();
            double gradient = surface.gradient(), length = Math.sqrt(1 + gradient * gradient);
            double normalX = gradient / length, normalY = 1 / length;
            // 1/32-cell sampling follows the support slopes' existing collision resolution.
            int padding=design==CopingDesign.GEORGIAN ? 4 : (int)Math.ceil(design.overhang()*32/(surface.end-surface.start));
            for (int step = 0; step < 32+2*padding; step++) {
                double a = surface.start + (surface.end - surface.start) * (step - padding) / 32.0;
                double b = surface.start + (surface.end - surface.start) * (step - padding + 1) / 32.0;
                double x1 = a, x2 = b + normalX * design.thickness();
                double y1 = surface.height(b), y2 = surface.height(a) + normalY * design.thickness();
                double z1 = -design.overhang(), z2 = 1+design.overhang();
                VoxelShape box = switch (facing) {
                    case SOUTH -> net.minecraft.world.phys.shapes.Shapes.box(1-z2, y1, x1, 1-z1, y2, x2);
                    case WEST -> net.minecraft.world.phys.shapes.Shapes.box(1-x2, y1, 1-z2, 1-x1, y2, 1-z1);
                    case NORTH -> net.minecraft.world.phys.shapes.Shapes.box(z1, y1, 1-x2, z2, y2, 1-x1);
                    default -> net.minecraft.world.phys.shapes.Shapes.box(x1, y1, z1, x2, y2, z2);
                };
                slices.add(box);
            }
            result[surface.ordinal()][facing.get2DDataValue()] = ShapeUnion.of(slices);
        }
        return result;
    }

    private static VoxelShape alignedShape(CopingHorizontalFit.Pose pose,CopingDesign design) {
        double cosine=Math.cos(pose.yawRadians()),sine=Math.sin(pose.yawRadians());
        double run=pose.runLength()/2+design.overhang(),cross=pose.width()/2+design.overhang();
        double zRadius=Math.abs(sine)*run+Math.abs(cosine)*cross;
        double step=1/32.0;
        int first=(int)Math.floor((pose.centreZ()-zRadius)/step),last=(int)Math.ceil((pose.centreZ()+zRadius)/step);
        var slices = new java.util.ArrayList<VoxelShape>();
        for(int row=first;row<last;row++) {
            double z=(row+.5)*step-pose.centreZ();
            double a=(-run-sine*z)/cosine,b=(run-sine*z)/cosine;
            double c=(-cross-cosine*z)/-sine,d=(cross-cosine*z)/-sine;
            double low=Math.max(Math.min(a,b),Math.min(c,d)),high=Math.min(Math.max(a,b),Math.max(c,d));
            if(low>=high) continue;
            double margin=step/2*Math.max(Math.abs(sine/cosine),Math.abs(cosine/sine));
            slices.add(net.minecraft.world.phys.shapes.Shapes.box(pose.centreX()+low-margin,0,row*step,
                    pose.centreX()+high+margin,design.thickness(),(row+1)*step));
        }
        return ShapeUnion.of(slices);
    }
}
