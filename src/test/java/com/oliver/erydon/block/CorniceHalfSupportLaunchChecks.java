package com.oliver.erydon.block;

import com.oliver.erydon.item.CorniceItem;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.ArrayList;
import java.util.List;

/** Real clicked faces, paid placement, persistence and placed baked geometry on half-depth supports. */
public final class CorniceHalfSupportLaunchChecks {
    private static int placements, transforms, rays;
    private CorniceHalfSupportLaunchChecks() { }

    public static void run() throws Exception {
        List<BlockState> supports = new ArrayList<>();
        for (String id : new String[]{"glacium_layer_vertical", "glacium_slice_vertical"}) {
            Block block = fixture(id);
            for (Direction facing : Direction.Plane.HORIZONTAL) for (boolean water : new boolean[]{false, true})
                supports.add(block.defaultBlockState().setValue(LayerVerticalBlock.LAYERS, 4)
                        .setValue(LayerVerticalBlock.FACING, facing).setValue(LayerVerticalBlock.WATERLOGGED, water));
        }
        for (int mask = 0; mask < 16; mask++) for (boolean water : new boolean[]{false, true}) {
            BlockState state = fixture("glacium_layer_multiface").defaultBlockState().setValue(LayerMultifaceBlock.LAYERS, 4)
                    .setValue(LayerMultifaceBlock.WATERLOGGED, water).setValue(LayerMultifaceBlock.NORTH, (mask & 1) != 0)
                    .setValue(LayerMultifaceBlock.EAST, (mask & 2) != 0).setValue(LayerMultifaceBlock.SOUTH, (mask & 4) != 0)
                    .setValue(LayerMultifaceBlock.WEST, (mask & 8) != 0);
            supports.add(state);
            require(CorniceHalfSupports.faces(state.setValue(LayerMultifaceBlock.UP, true)).isEmpty()
                            && CorniceHalfSupports.faces(state.setValue(LayerMultifaceBlock.DOWN, true)).isEmpty(),
                    "A changing-height multiface cap was treated as a constant vertical wall");
        }
        Block broad = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_slope_vertical_shallow_broad"));
        for (Direction facing : Direction.Plane.HORIZONTAL) for (var hand : SlopeVerticalShallowBroadBlock.Handedness.values())
            for (boolean water : new boolean[]{false, true}) supports.add(broad.defaultBlockState()
                    .setValue(SlopeVerticalShallowBroadBlock.FACING, facing).setValue(SlopeVerticalShallowBroadBlock.HAND, hand)
                    .setValue(SlopeVerticalShallowBroadBlock.WATERLOGGED, water));
        Block narrow = BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_slope_vertical_shallow_narrow"));
        for (Direction facing : Direction.Plane.HORIZONTAL) for (var hand : SlopeVerticalShallowNarrowBlock.Handedness.values())
            for (boolean water : new boolean[]{false, true}) supports.add(narrow.defaultBlockState()
                    .setValue(SlopeVerticalShallowNarrowBlock.FACING, facing).setValue(SlopeVerticalShallowNarrowBlock.HAND, hand)
                    .setValue(SlopeVerticalShallowNarrowBlock.WATERLOGGED, water));
        int faces = supports.stream().mapToInt(s -> CorniceHalfSupports.faces(s).size()).sum();
        require(faces == 144, "Half-support face coverage changed: " + faces);
        for (String style : List.of("modern", "georgian", "byzantine", "gothic")) {
            CorniceBlock cornice = cornice(style);
            require(cornice.getStateDefinition().getPossibleStates().size() == 72, "Expected52 legacy poses plus20 half-support poses");
            for (BlockState support : supports) for (var face : CorniceHalfSupports.faces(support)) verify(cornice, support, face);
        }
        fullAndUnrequestedDepths();
        sharedFaces();
        outerCorners();
        com.oliver.erydon.client.model.CorniceCroppedProfileLaunchChecks.run();
        require(placements == 576 && rays == placements && transforms == placements * 7, "Incomplete half-support proof");
        System.out.println("ERYDON_CORNICE_HALF_SUPPORTS_OK placements=" + placements + " worldRays=" + rays
                + " transforms=" + transforms + " supports=verticalLayers+cornerSlices+exactMultifaceUnion+broadShortFace+narrowShortFace"
                + " water=both paidPlacement=actual ceilings=preserved legacyHypotenuses=unchanged distinctFaces=shared");
    }

    private static void verify(CorniceBlock cornice, BlockState support, CorniceHalfSupports.Face face) throws Exception {
        BlockPos supportPos = new BlockPos(15, 7, 15), owner = supportPos.relative(face.outward());
        var world = CorniceAssemblyLaunchChecks.world();
        world.states.put(supportPos, support); world.states.put(supportPos.above(), Blocks.STONE.defaultBlockState());
        world.states.put(owner.above(), Blocks.STONE.defaultBlockState());
        CorniceRun rear = face.supportRun();
        VoxelShape physical = support.getCollisionShape(world, supportPos, CollisionContext.empty());
        for (double u : new double[]{.25, .5, .75}) for (double y : new double[]{.3, .75, .96875}) {
            var point = rear.point(u, 0);
            require(contains(physical, point.x() - rear.normalX() * .00001, y, point.z() - rear.normalZ() * .00001)
                            && !contains(physical, point.x() + rear.normalX() * .00001, y, point.z() + rear.normalZ() * .00001),
                    "Fitted support edge is not an actually exposed vertical collision face: " + support + " " + face);
        }
        var midpoint = rear.point(.5, 0);
        Vec3 hit = Vec3.atLowerCornerOf(supportPos).add(midpoint.x(), .85, midpoint.z());
        CorniceItem.Target target = CorniceItem.target(world, supportPos, face.outward(), cornice.defaultBlockState(), hit);
        require(target != null && target.pos().equals(owner) && target.fittedShape() == face.shape(),
                "Actual clicked half face selected another pose or owner");
        ItemStack stack = new ItemStack(cornice.asItem(), 2);
        UseOnContext usage = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(hit, face.outward(), supportPos, false));
        require(stack.getItem().useOn(usage).consumesAction() && stack.getCount() == 1,
                "Real cornice item failed half-face placement or consumed another amount");
        BlockState placed = world.getBlockState(owner);
        require(placed.is(cornice) && placed.getValue(CorniceBlock.SHAPE) == face.shape()
                        && placed.getValue(CorniceBlock.FACING) == face.facing() && CorniceSlopePlacement.attached(placed, world, owner),
                "Placed/saved cornice lost its actual half support face");
        require(world.states.get(supportPos) == support && world.states.get(supportPos.above()).is(Blocks.STONE)
                        && world.states.get(owner.above()).is(Blocks.STONE) && world.writes.stream().allMatch(owner::equals),
                "Half-face placement modified a wall/ceiling or another owner cell");
        require(NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), NbtUtils.writeBlockState(placed)) == placed,
                "Half-support pose did not survive saved-state decoding");
        require(CorniceItem.target(world, supportPos, face.outward(), cornice("modern".equals(style(cornice))
                        ? "georgian" : "modern").defaultBlockState(), hit) == null,
                "A second style can duplicate the same physical half face");
        com.oliver.erydon.client.model.CorniceMeshLaunchChecks.verify(world, placed, owner);
        CorniceRun run = CorniceSlopePlacement.run(placed);
        require(Math.abs(run.length() - rear.length()) < .000001, "Half-width support was stretched to a full block");
        var centre = run.point(.5, .125);
        VoxelShape outline = placed.getShape(world, owner);
        CollisionShapeChecks.check(outline, placed.getCollisionShape(world, owner));
        require(contains(outline, centre.x(), .96875, centre.z()), "Fitted half-face lost its centre");
        Vec3 edge = Vec3.atLowerCornerOf(owner).add(run.point(.5, 0).x(), .96875, run.point(.5, 0).z());
        var marker = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, null);
        var ray = world.clip(new net.minecraft.world.level.ClipContext(edge.add(run.normalX(), 0, run.normalZ()),
                edge.add(-run.normalX() * .01, 0, -run.normalZ() * .01),
                net.minecraft.world.level.ClipContext.Block.OUTLINE, net.minecraft.world.level.ClipContext.Fluid.NONE, marker));
        require(ray.getBlockPos().equals(owner), "Actual half-support ray selected a wall instead of the cornice owner: " + placed);
        rays++;
        for (Rotation rotation : Rotation.values()) {
            require(CorniceSlopePlacement.matches(support.rotate(rotation), placed.rotate(rotation)),
                    "Quarter-turn lost a half support face"); transforms++;
        }
        for (Mirror mirror : Mirror.values()) {
            BlockState reflected = placed.mirror(mirror);
            require(reflected.mirror(mirror) == placed && CorniceSlopePlacement.matches(support.mirror(mirror), reflected),
                    "Reflection lost a physical half support face or reversible saved pose"); transforms++;
        }
        world.states.put(supportPos, Blocks.AIR.defaultBlockState());
        require(cornice.updateShape(placed, face.outward().getOpposite(), Blocks.AIR.defaultBlockState(),
                        world, owner, supportPos).isAir(), "Actual support-removal callback retained a floating half pose");
        require(!CorniceSlopePlacement.attached(placed, world, owner), "Removed support retained its half-face attachment");
        world.states.put(supportPos, support);
        require(CorniceSlopePlacement.attached(placed, world, owner), "Undoing support removal lost the original attachment");
        if (!(support.getBlock() instanceof SlopeVerticalShallowBroadBlock)
                && !(support.getBlock() instanceof SlopeVerticalShallowNarrowBlock)) {
            BlockState thinner = support.setValue(LayerVerticalBlock.LAYERS, 3);
            world.states.put(supportPos, thinner);
            require(cornice.updateShape(placed, face.outward().getOpposite(), thinner, world, owner, supportPos).isAir(),
                    "Changing the4/8 support thickness silently retained or moved its saved pose");
            world.states.put(supportPos, support);
        }
        placements++;
    }

    private static void fullAndUnrequestedDepths() {
        for (String id : new String[]{"glacium_layer_vertical", "glacium_slice_vertical", "glacium_layer_multiface"}) {
            Block block = fixture(id);
            for (int layers : new int[]{1, 2, 3, 5, 6, 7, 8}) {
                BlockState state = block.defaultBlockState().setValue(LayerVerticalBlock.LAYERS, layers);
                require(CorniceHalfSupports.faces(state).isEmpty(), "Half-depth classifier fitted an unrequested thickness");
            }
        }
        // Existing full8/8 supporting walls still use published native cardinal states.
        CorniceBlock cornice = cornice("modern");
        for (String id : new String[]{"glacium_layer_vertical", "glacium_slice_vertical", "glacium_layer_multiface"}) for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState support = fixture(id).defaultBlockState().setValue(LayerVerticalBlock.LAYERS, 8);
            if (support.getBlock() instanceof LayerMultifaceBlock) support = support.setValue(LayerMultifaceBlock.NORTH, true);
            var world = CorniceAssemblyLaunchChecks.world(); world.states.put(BlockPos.ZERO, support);
            ItemStack stack = new ItemStack(cornice.asItem());
            var context = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                    new BlockHitResult(Vec3.atCenterOf(BlockPos.ZERO).add(side.getStepX() * .5, 0, side.getStepZ() * .5), side, BlockPos.ZERO, false));
            require(stack.getItem().useOn(context).consumesAction()
                            && world.getBlockState(BlockPos.ZERO.relative(side)).getValue(CorniceBlock.SHAPE) == CorniceBlock.CorniceShape.STRAIGHT,
                    "Full8/8 support lost the published ordinary wall placement");
        }
    }

    private static void sharedFaces() {
        BlockState support = fixture("glacium_layer_multiface").defaultBlockState().setValue(LayerMultifaceBlock.LAYERS, 4)
                .setValue(LayerMultifaceBlock.NORTH, true).setValue(LayerMultifaceBlock.WEST, true);
        var faces = CorniceHalfSupports.faces(support).stream().filter(f -> f.outward() == Direction.EAST).toList();
        require(faces.size() == 2, "An L-shaped shell lost a real exposed edge or filled its pocket");
        var world = CorniceAssemblyLaunchChecks.world(); world.states.put(BlockPos.ZERO, support);
        BlockPos owner = BlockPos.ZERO.east();
        for (var face : faces) {
            BlockState part = cornice("modern").defaultBlockState().setValue(CorniceBlock.SHAPE, face.shape()).setValue(CorniceBlock.FACING, face.facing());
            require(CorniceAssembly.add(world, owner, part), "Distinct physical shell faces could not share an owner");
        }
        require(CorniceAssembly.contents(world, owner).cornices().size() == 2,
                "Shared half-support assembly dropped/merged a paid physical face");
    }

    private static void outerCorners() throws Exception {
        int joins = 0;
        for (String style : List.of("modern", "georgian", "byzantine", "gothic"))
            for (String id : new String[]{"glacium_layer_vertical", "glacium_slice_vertical", "glacium_layer_multiface"})
                for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockState support = fixture(id).defaultBlockState().setValue(LayerVerticalBlock.LAYERS, 4);
            if (support.getBlock() instanceof LayerMultifaceBlock) {
                Direction first = facing, second = facing.getCounterClockWise();
                support = support.setValue(LayerMultifaceBlock.NORTH, first == Direction.NORTH || second == Direction.NORTH)
                        .setValue(LayerMultifaceBlock.EAST, first == Direction.EAST || second == Direction.EAST)
                        .setValue(LayerMultifaceBlock.SOUTH, first == Direction.SOUTH || second == Direction.SOUTH)
                        .setValue(LayerMultifaceBlock.WEST, first == Direction.WEST || second == Direction.WEST);
            } else support = support.setValue(LayerVerticalBlock.FACING, facing);
            var faces = CorniceHalfSupports.faces(support);
            for (int first = 0; first < faces.size(); first++) for (int second = first + 1; second < faces.size(); second++) {
                var a = faces.get(first); var b = faces.get(second);
                if (a.outward() == b.outward() || a.outward() == b.outward().getOpposite()) continue;
                for (int end : new int[]{-1, 1}) {
                    var join = CorniceRun.join(a.supportRun(), end, b.supportRun(), -end);
                    if (join == null || (end < 0 ? join.sourceCut().at(.25) >= 0 : join.sourceCut().at(.25) <= 1)) continue;
                    var world = CorniceAssemblyLaunchChecks.world(); BlockPos supportPos = new BlockPos(15, 9, 15);
                    world.states.put(supportPos, support); world.states.put(supportPos.above(), Blocks.STONE.defaultBlockState());
                    BlockState ca = placeCorner(world, supportPos, support, a, cornice(style));
                    BlockState cb = placeCorner(world, supportPos, support, b, cornice(style));
                    BlockPos pa = supportPos.relative(a.outward()), pb = supportPos.relative(b.outward());
                    var sa = CorniceConnections.components(world, ca, pa).get(0);
                    var sb = CorniceConnections.components(world, cb, pb).get(0);
                    require((end < 0 ? sa.joinedStart() : sa.joinedEnd())
                                    && (end < 0 ? sb.joinedEnd() : sb.joinedStart()) && sa.usesProfileCrop() && sb.usesProfileCrop(),
                            "Real half-support exterior corner rejected its reciprocal mitre: " + support + " " + a + " " + b);
                    for (int step = 0; step <= 64; step++) {
                        double depth = step / 128.;
                        var one = sa.point(end < 0 ? 0 : 1, depth); var two = sb.point(end < 0 ? 1 : 0, depth);
                        require(Math.abs(one.x() + pa.getX() - two.x() - pb.getX()) < .000001
                                        && Math.abs(one.z() + pa.getZ() - two.z() - pb.getZ()) < .000001,
                                "Half-support outside corner has a depth-dependent crack");
                    }
                    com.oliver.erydon.client.model.CorniceMeshLaunchChecks.verify(world, ca, pa);
                    com.oliver.erydon.client.model.CorniceMeshLaunchChecks.verify(world, cb, pb);
                    require(world.states.get(supportPos) == support && world.states.get(supportPos.above()).is(Blocks.STONE)
                                    && world.writes.stream().allMatch(p -> p.equals(pa) || p.equals(pb)),
                            "Outside mitre changed a wall or ceiling owner");
                    joins++;
                }
            }
        }
        require(joins >= 64, "Outer-corner fixtures did not exercise all half-support families/facings: " + joins);
        System.out.println("ERYDON_CORNICE_HALF_OUTER_CORNERS_OK pairs=" + joins + " depthSamples=" + (joins * 65)
                + " paidPlacement=actual nativeWorldMeshes=true ceilingCells=preserved");
    }

    private static BlockState placeCorner(CorniceAssemblyLaunchChecks.MemoryWorld world, BlockPos supportPos, BlockState support,
                                          CorniceHalfSupports.Face face, CorniceBlock cornice) {
        var midpoint = face.supportRun().point(.5, 0);
        Vec3 hit = Vec3.atLowerCornerOf(supportPos).add(midpoint.x(), .85, midpoint.z());
        ItemStack stack = new ItemStack(cornice.asItem(), 2);
        require(stack.getItem().useOn(new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                        new BlockHitResult(hit, face.outward(), supportPos, false))).consumesAction() && stack.getCount() == 1,
                "Actual paid half-support corner placement failed: " + support + " " + face);
        return CorniceAssembly.contents(world, supportPos.relative(face.outward())).cornices().get(0);
    }

    static BlockState supportFor(BlockState cornice) {
        for (String id : new String[]{"glacium_layer_vertical", "glacium_slice_vertical"}) for (Direction facing : Direction.Plane.HORIZONTAL) {
            BlockState support = fixture(id).defaultBlockState().setValue(LayerVerticalBlock.LAYERS, 4).setValue(LayerVerticalBlock.FACING, facing);
            if (CorniceSlopePlacement.matches(support, cornice)) return support;
        }
        throw new AssertionError("Missing physical support fixture for " + cornice);
    }

    private static Block fixture(String id) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon_coping_placement_probe", id)); }
    private static CorniceBlock cornice(String style) { return (CorniceBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_" + style)); }
    private static String style(CorniceBlock block) { return BuiltInRegistries.BLOCK.getKey(block).getPath().substring("glacium_cornice_".length()); }
    private static boolean contains(VoxelShape shape, double x, double y, double z) { return shape.toAabbs().stream().anyMatch(b -> b.contains(x, y, z)); }
    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
