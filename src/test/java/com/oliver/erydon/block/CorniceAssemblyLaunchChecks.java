package com.oliver.erydon.block;

import com.oliver.erydon.block.entity.CorniceAssemblyBlockEntity;
import com.oliver.erydon.block.entity.ModBlockEntities;
import com.oliver.erydon.item.CorniceItem;
import com.oliver.erydon.item.CoverItem;
import com.sun.management.ThreadMXBean;
import net.fabricmc.fabric.api.rendering.data.v1.RenderAttachedBlockView;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.ListTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.server.MinecraftServer;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.AABB;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.BlockCollisions;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.gameevent.GameEvent;

import java.lang.management.ManagementFactory;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

/** Real shared-cell mutation, immutable attachments and closed-room joins; no save or game window. */
public final class CorniceAssemblyLaunchChecks {
    private static CorniceAssemblyBlock carrier;
    private static CoverBlock cover;
    private static volatile Object blackhole;
    private static int rings, seams, orderings, transforms, maximumParticles;
    private CorniceAssemblyLaunchChecks() { }

    public static CorniceAssemblyBlock assemblyBlock() { return carrier; }
    public static CoverBlock coverBlock() { return cover; }

    public static void run() throws Exception {
        registerFixtures();
        reciprocalSupportQueries();
        immutableAndMalformedNbt();
        compoundExactPlanes();
        for (String style : List.of("modern", "georgian", "byzantine", "gothic")) {
            for (Rotation rotation : Rotation.values()) {
                Scene forward = ring(style, rotation, false);
                Scene reverse = ring(style, rotation, true);
                sameScene(forward, reverse);
                verifyRing(forward);
                transforms(forward);
            }
        }
        allTopCellOrders();
        capacityAndRemoval();
        duplicateSupport();
        legacyOuterConversion();
        oldCoverPlane();
        externalCoverRemoval();
        rejectedReconciliation();
        unavailableSupportReconciliation();
        localRecalc();
        paidItemPaths();
        ordinaryItemExtension();
        CorniceInnerCornerLaunchChecks.runShared();
        lightingAndAttachments();
        performance();
        require(carrier.getStateDefinition().getPossibleStates().size() == 48,
                "Assembly pose/light/water state matrix grew; review state/cache budget");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_OK: " + rings + " closed eight-edge rooms, " + seams
                + " reciprocal depth seams, " + orderings + " placement-order comparisons, " + transforms
                + " NBT/transform cases; global break sampler maximum " + maximumParticles
                + "; two distinct slope supports share a covered cell without ceiling writes");
    }

    private static void registerFixtures() {
        carrier = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "cornice_assembly"),
                new CorniceAssemblyBlock(Block.Properties.ofFullCopy(Blocks.STONE)));
        ModBlockEntities.registerCorniceAssembly(carrier);
        cover = Registry.register(BuiltInRegistries.BLOCK, ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cover"),
                new CoverBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion().lightLevel(CoverBlock::luminance)));
        Registry.register(BuiltInRegistries.ITEM, ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cover"), new CoverItem(cover, new Item.Properties()));
        carrier.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
        cover.getStateDefinition().getPossibleStates().forEach(BlockState::initCache);
    }

    private static void reciprocalSupportQueries() {
        BlockPos owner = BlockPos.ZERO;
        MemoryWorld world = world();
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockPos neighbourPos = owner.relative(direction);
            BlockState angled = pose(cornice("modern").defaultBlockState(), CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, direction);
            // Like a frieze, the neighbouring block checks the cornice while resolving its own support shape.
            BlockState neighbour = new Block(Block.Properties.ofFullCopy(Blocks.STONE).dynamicShape()) {
                @Override public VoxelShape getBlockSupportShape(BlockState state, BlockGetter view, BlockPos pos) {
                    return view.getBlockState(owner).isFaceSturdy(view, owner, direction)
                            ? Shapes.block() : Shapes.empty();
                }
            }.defaultBlockState();
            world.states.put(owner, angled);
            VoxelShape standalone = angled.getShape(world, owner);
            world.states.put(neighbourPos, neighbour);
            require(angled.getShape(world, owner) == standalone,
                    "Reciprocal support query changed the standalone cornice: " + direction);
            CollisionShapeChecks.check(standalone, angled.getCollisionShape(world, owner));
            require(!neighbour.isFaceSturdy(world, neighbourPos, direction.getOpposite()),
                    "Standalone cornice was mistaken for a supporting wall: " + direction);

            BlockState shared = carrier.defaultBlockState();
            var entity = new CorniceAssemblyBlockEntity(owner, shared);
            entity.setContents(new CorniceAssembly.Contents(List.of(angled), ceiling()));
            world.states.put(owner, shared);
            world.entities.put(owner, entity);
            require(shared.getBlockSupportShape(world, owner) == angled.getBlockSupportShape(world, owner),
                    "Shared cornice used neighbouring geometry or included the thin cover in its support shape: " + direction);
            require(!shared.getCollisionShape(world, owner).isEmpty()
                            && !neighbour.isFaceSturdy(world, neighbourPos, direction.getOpposite()),
                    "Reciprocal support query broke the shared cornice: " + direction);
            world.states.remove(neighbourPos);
            world.entities.remove(owner);
        }
        System.out.println("ERYDON_CORNICE_RECIPROCAL_SUPPORT_OK: standalone and shared cornices in all four facings");
    }

    private record Paid(BlockPos pos, BlockState state) { }
    private record Scene(MemoryWorld world, List<Paid> paid, Set<BlockPos> owners, Map<BlockPos, BlockState> ceilings) { }

    /** The small octagon forces two different sloped supports and one straight arm into owner (0,0). */
    private static Scene ring(String style, Rotation rotation, boolean coverFirst) {
        MemoryWorld world = world();
        BlockState cornice = cornice(style).defaultBlockState();
        List<Paid> paid = List.of(
                new Paid(new BlockPos(0, 0, 0), pose(cornice, CorniceBlock.CorniceShape.STRAIGHT, Direction.NORTH)),
                new Paid(new BlockPos(0, 0, 0), pose(cornice, CorniceBlock.CorniceShape.DIAGONAL_SECONDARY, Direction.EAST)),
                new Paid(new BlockPos(1, 0, 1), pose(cornice, CorniceBlock.CorniceShape.STRAIGHT, Direction.EAST)),
                new Paid(new BlockPos(0, 0, 2), pose(cornice, CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, Direction.SOUTH)),
                new Paid(new BlockPos(0, 0, 2), pose(cornice, CorniceBlock.CorniceShape.STRAIGHT, Direction.SOUTH)),
                new Paid(new BlockPos(-1, 0, 1), pose(cornice, CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, Direction.WEST)),
                new Paid(new BlockPos(-1, 0, 1), pose(cornice, CorniceBlock.CorniceShape.STRAIGHT, Direction.WEST)),
                new Paid(new BlockPos(0, 0, 0), pose(cornice, CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, Direction.NORTH)));
        List<Paid> actual = paid.stream().map(part -> new Paid(part.pos.rotate(rotation), part.state.rotate(rotation))).toList();
        Set<BlockPos> owners = new LinkedHashSet<>();
        for (Paid part : actual) {
            owners.add(part.pos);
            BlockPos support = part.state.getValue(CorniceBlock.SHAPE).isAngled()
                    ? CorniceSlopePlacement.supportPos(part.state, part.pos) : part.pos.relative(part.state.getValue(CorniceBlock.FACING));
            world.states.put(support, part.state.getValue(CorniceBlock.SHAPE).isAngled()
                    ? slope(part.state.getValue(CorniceBlock.FACING)) : Blocks.STONE.defaultBlockState());
        }
        Map<BlockPos, BlockState> ceilings = new HashMap<>();
        for (BlockPos pos : new ArrayList<>(world.states.keySet())) ceilings.put(pos.above(), Blocks.STONE.defaultBlockState());
        for (BlockPos owner : owners) ceilings.put(owner.above(), Blocks.STONE.defaultBlockState());
        world.states.putAll(ceilings);
        if (coverFirst) for (BlockPos owner : owners) add(world, owner, ceiling());
        for (int index = 0; index < actual.size(); index++) {
            Paid part = actual.get(coverFirst ? actual.size() - 1 - index : index);
            add(world, part.pos, part.state);
        }
        if (!coverFirst) for (BlockPos owner : owners) add(world, owner, ceiling());
        for (var entry : ceilings.entrySet()) require(world.states.get(entry.getKey()) == entry.getValue(), "Assembly moved/replaced a ceiling");
        require(owners.containsAll(world.writes), "Assembly mutation wrote a support or ceiling cell: " + world.writes);
        CorniceAssembly.Contents top = CorniceAssembly.contents(world, BlockPos.ZERO);
        require(top.cornices().size() == 3 && top.cover() != null, "Closed room did not retain three paid top-cell cornices and cover");
        require(top.cornices().stream().filter(s -> s.getValue(CorniceBlock.SHAPE).isAngled()).count() == 2,
                "Closed room fixture no longer exercises two slope owners in one cell");
        return new Scene(world, actual, Set.copyOf(owners), Map.copyOf(ceilings));
    }

    private static void verifyRing(Scene scene) {
        List<Located> runs = new ArrayList<>();
        for (Paid paid : scene.paid) {
            List<CorniceConnections.Segment> components = CorniceConnections.components(scene.world, paid.state, paid.pos);
            require(components.size() == 1, "Explicit paid arm also emitted an inferred duplicate return: " + paid);
            CorniceConnections.Segment segment = components.get(0);
            require(segment.joinedStart() && segment.joinedEnd(), "Closed room retained a free end: " + paid + " " + segment);
            runs.add(new Located(paid.pos, segment));
            for (double u : new double[]{.2, .5, .8}) {
                var point = segment.point(u, .125);
                VoxelShape outline = scene.world.getBlockState(paid.pos).getShape(scene.world, paid.pos);
                require(contains(outline, point.x(), .95, point.z()), "Carrier outline lost a real cornice body: " + paid);
            }
            var point = segment.point(.5, .125);
            double x = paid.pos.getX() + point.x(), z = paid.pos.getZ() + point.z();
            AABB query = new AABB(x - .002, .941, z - .002, x + .002, .959, z + .002);
            require(scene.world.getBlockCollisions(null, query).iterator().hasNext(), "Actual engine omitted a shared cornice body");
            var owners = new BlockCollisions<BlockPos>(scene.world, null, query, false, (pos, shape) -> pos.immutable());
            boolean found = false; while (owners.hasNext()) found |= owners.next().equals(paid.pos);
            require(found, "Actual engine collision was provided only by a different owner");
            double nx = segment.run().normalX(), nz = segment.run().normalZ();
            Vec3 start = new Vec3(x + nx * .45, .95, z + nz * .45), end = new Vec3(x - nx * .25, .95, z - nz * .25);
            var entity = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, null);
            var hit = scene.world.clip(new ClipContext(start, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, entity));
            require(hit.getBlockPos().equals(paid.pos), "Actual world ray missed the owning shared cornice cell: " + paid);
            int selected = CorniceAssembly.partIndexAt(scene.world, paid.pos, start, end);
            require(selected >= 0 && CorniceAssembly.contents(scene.world, paid.pos).parts().get(selected) == paid.state,
                    "Shared owner ray selected another paid component: " + paid);
        }
        require(runs.size() == 8, "Closed room edge count changed");
        for (BlockPos owner : scene.owners) particleBudget(scene.world, owner);
        for (int index = 0; index < runs.size(); index++) {
            Located a = runs.get(index), b = runs.get((index + 1) % runs.size());
            for (double depth : new double[]{0, .0625, .1875, .3125, .5}) {
                var end = a.segment.point(1, depth); var start = b.segment.point(0, depth);
                require(Math.hypot(a.pos.getX() + end.x() - b.pos.getX() - start.x(),
                        a.pos.getZ() + end.z() - b.pos.getZ() - start.z()) < .00003,
                        "Closed octagon has a profile-depth gap at edge " + index);
                seams++;
            }
        }
        rings++;
    }

    private record Located(BlockPos pos, CorniceConnections.Segment segment) { }

    private static void sameScene(Scene a, Scene b) {
        for (BlockPos owner : a.owners) {
            require(partKey(CorniceAssembly.contents(a.world, owner)).equals(partKey(CorniceAssembly.contents(b.world, owner))),
                    "Placement order changed the paid parts");
            VoxelShape first = a.world.getBlockState(owner).getShape(a.world, owner);
            VoxelShape second = b.world.getBlockState(owner).getShape(b.world, owner);
            require(!Shapes.joinIsNotEmpty(first, second, BooleanOp.NOT_SAME), "Placement order changed physical geometry");
        }
        orderings++;
    }

    private static void allTopCellOrders() {
        List<List<Integer>> orders = new ArrayList<>(); permutations(new ArrayList<>(), new boolean[4], orders);
        Scene reference = ring("modern", Rotation.NONE, false);
        List<BlockState> parts = CorniceAssembly.contents(reference.world, BlockPos.ZERO).parts();
        VoxelShape expected = reference.world.getBlockState(BlockPos.ZERO).getShape(reference.world, BlockPos.ZERO);
        for (List<Integer> order : orders) {
            MemoryWorld world = world(); world.states.putAll(reference.world.states);
            for (var entry : reference.world.entities.entrySet()) {
                var original = (CorniceAssemblyBlockEntity) entry.getValue();
                var copy = new CorniceAssemblyBlockEntity(entry.getKey(), original.getBlockState());
                copy.loadAdditional(original.saveWithoutMetadata(net.minecraft.core.RegistryAccess.EMPTY), net.minecraft.core.RegistryAccess.EMPTY); copy.setLevel(world); world.entities.put(entry.getKey(), copy);
            }
            world.states.remove(BlockPos.ZERO); world.entities.remove(BlockPos.ZERO);
            for (int index : order) add(world, BlockPos.ZERO, parts.get(index));
            require(partKey(CorniceAssembly.contents(world, BlockPos.ZERO)).equals(partKey(CorniceAssembly.contents(reference.world, BlockPos.ZERO))),
                    "One of 24 cover/two-slope/cardinal orders lost a part");
            require(!Shapes.joinIsNotEmpty(expected, world.getBlockState(BlockPos.ZERO).getShape(world, BlockPos.ZERO), BooleanOp.NOT_SAME),
                    "One of 24 top-cell placement orders changed its physical outline");
            orderings++;
        }
    }

    private static void permutations(List<Integer> selected, boolean[] used, List<List<Integer>> result) {
        if (selected.size() == used.length) { result.add(List.copyOf(selected)); return; }
        for (int index = 0; index < used.length; index++) if (!used[index]) {
            used[index] = true; selected.add(index); permutations(selected, used, result);
            selected.remove(selected.size() - 1); used[index] = false;
        }
    }

    private static void transforms(Scene scene) {
        for (BlockPos owner : scene.owners) {
            BlockState basis = scene.world.getBlockState(owner);
            var entity = (CorniceAssemblyBlockEntity) scene.world.getBlockEntity(owner);
            CompoundTag saved = entity.saveWithoutMetadata(net.minecraft.core.RegistryAccess.EMPTY);
            CorniceAssembly.Contents expected = CorniceAssembly.contents(scene.world, owner);
            for (Rotation rotation : Rotation.values()) for (Mirror mirror : Mirror.values()) {
                BlockState transformed = basis.rotate(rotation).mirror(mirror);
                var copy = new CorniceAssemblyBlockEntity(owner, transformed); copy.loadAdditional(saved.copy(), net.minecraft.core.RegistryAccess.EMPTY);
                CorniceAssembly.Contents actual = copy.worldContents(transformed);
                List<BlockState> parts = expected.parts().stream().map(p -> p.rotate(rotation).mirror(mirror)).toList();
                require(partKey(actual).equals(parts.stream().map(Object::toString).sorted().toList()), "NBT move/rotate/mirror changed component states");
                require(CorniceAssembly.toWorld(CorniceAssembly.toLocal(actual, transformed), transformed).equals(actual),
                        "Assembly basis conversion is not reversible");
                require(copy.getRenderAttachmentData() == copy.getRenderAttachmentData(), "Unchanged transformed attachment was rebuilt");
                transforms++;
            }
            var restored = new CorniceAssemblyBlockEntity(owner, basis); restored.loadAdditional(entity.getUpdateTag(net.minecraft.core.RegistryAccess.EMPTY), net.minecraft.core.RegistryAccess.EMPTY);
            require(restored.worldContents(basis).equals(expected), "Initial client chunk NBT lost parts/cover settings");
            require(entity.getUpdatePacket() != null, "Assembly has no client entity update packet");
        }
    }

    private static void immutableAndMalformedNbt() {
        List<BlockState> mutable = new ArrayList<>(List.of(cornice("modern").defaultBlockState()));
        var snapshot = new CorniceAssembly.Contents(mutable, ceiling()); mutable.clear();
        require(snapshot.cornices().size() == 1 && snapshot.parts().size() == 2, "Attachment retained a mutable caller list");
        try { snapshot.parts().clear(); throw new AssertionError("Attachment parts are mutable"); } catch (UnsupportedOperationException expected) { }
        CompoundTag invalid = new CompoundTag(); ListTag entries = new ListTag();
        for (int index = 0; index < 12; index++) entries.add(NbtUtils.writeBlockState(cornice("modern").defaultBlockState()));
        invalid.put("Cornices", entries); invalid.put("Cover", NbtUtils.writeBlockState(Blocks.STONE.defaultBlockState()));
        var entity = new CorniceAssemblyBlockEntity(BlockPos.ZERO, carrier.defaultBlockState()); entity.loadAdditional(invalid, net.minecraft.core.RegistryAccess.EMPTY);
        require(entity.contents().cornices().size() <= 4 && entity.contents().cover() == null, "Untrusted NBT escaped the four-part/type bounds");
    }

    private static void compoundExactPlanes() throws ReflectiveOperationException {
        var combine = CorniceAssemblyBlock.class.getDeclaredMethod("combined", List.class); combine.setAccessible(true);
        VoxelShape body = Shapes.box(-.375, .25, .0625, 1.75, 1, .4375);
        VoxelShape ornament = Shapes.box(.28125, .6875, -.0625, .3125, .75, .5);
        for (Direction face : Direction.values()) {
            VoxelShape thinCover = cover.defaultBlockState().setValue(CoverBlock.ATTACH, face)
                    .getShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
            List<VoxelShape> parts = List.of(body, ornament, thinCover);
            VoxelShape actual = (VoxelShape) combine.invoke(null, parts);
            VoxelShape reference = Shapes.or(Shapes.or(body, ornament), thinCover);
            require(!Shapes.joinIsNotEmpty(actual, reference, BooleanOp.NOT_SAME),
                    "Compound shape rounded a thin cover or changed an ornament/overhang: " + face);
            require(actual == combine.invoke(null, parts), "Identical compound inputs missed the immutable union cache");
            require(actual.toAabbs() == actual.toAabbs(), "Compound ray boxes are rebuilt on every selection");
            try { actual.toAabbs().clear(); throw new AssertionError("Compound boxes are mutable"); }
            catch (UnsupportedOperationException expected) { }
        }
        System.out.println("ERYDON_CORNICE_ASSEMBLY_EXACT_UNION_OK: all six off-grid thin-cover planes, ornament envelopes and negative/extended bounds match native union; immutable boxes reused");
    }

    private static void capacityAndRemoval() {
        MemoryWorld world = world(); BlockPos pos = new BlockPos(16, 0, 16);
        world.states.put(pos.above(), Blocks.STONE.defaultBlockState());
        for (Direction facing : Direction.Plane.HORIZONTAL) world.states.put(pos.relative(facing), Blocks.STONE.defaultBlockState());
        VoxelShape beforeFourth = null; BlockState samePose = null; int installed = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            if (installed++ == 3) { samePose = world.getBlockState(pos); beforeFourth = samePose.getCollisionShape(world, pos); }
            add(world, pos, cornice("modern").defaultBlockState().setValue(CorniceBlock.FACING, facing));
        }
        require(world.getBlockState(pos) == samePose && Shapes.joinIsNotEmpty(beforeFourth,
                samePose.getCollisionShape(world, pos), BooleanOp.NOT_SAME),
                "Unchanged carrier state cached collision instead of following its new fourth paid part");
        add(world, pos, ceiling());
        var contents = CorniceAssembly.contents(world, pos);
        CollisionShapeChecks.check(carrier.getCollisionShape(samePose, world, pos, CollisionContext.empty()),
                samePose.getCollisionShape(world, pos, CollisionContext.empty()));
        require(contents.cornices().size() == 4 && contents.parts().size() == 5, "Four paid cornices and cover do not fit");
        require(!CorniceAssembly.canAdd(world, pos, cornice("georgian").defaultBlockState()), "Fifth paid cornice entered a full owner");
        require(!CorniceAssembly.canAdd(world, pos, ceiling()), "A second cover entered the same owner");
        require(world.getBlockState(pos).getLightEmission() == 15, "Lit cover did not set carrier block light");
        Object oldAttachment = world.getBlockEntity(pos) instanceof CorniceAssemblyBlockEntity entity ? entity.getRenderAttachmentData() : null;
        require(CorniceAssembly.removePart(world, pos, 4) == contents.cover(), "Removing a cover returned a different paid component");
        require(CorniceAssembly.contents(world, pos).cornices().size() == 4 && world.getBlockState(pos).getLightEmission() == 0,
                "Removing a cover removed moulding or retained its light");
        require(oldAttachment instanceof CorniceAssembly.Contents old && old.parts().size() == 5, "Publishing new contents mutated an old render snapshot");
        for (int index = 0; index < 4; index++) require(CorniceAssembly.removePart(world, pos, 0) != null, "Paid cornice disappeared during partial breaking");
        require(world.getBlockState(pos).isAir(), "Empty assembly left an invisible carrier");
        MemoryWorld wet = world(); wet.states.put(pos, Blocks.WATER.defaultBlockState()); wet.states.put(pos.above(), Blocks.STONE.defaultBlockState());
        wet.states.put(pos.north(), Blocks.STONE.defaultBlockState());
        add(wet, pos, cornice("modern").defaultBlockState()); add(wet, pos, ceiling());
        require(wet.getBlockState(pos).getValue(CorniceAssemblyBlock.WATERLOGGED), "Assembly lost original water");
        CorniceAssembly.removePart(wet, pos, 1); CorniceAssembly.removePart(wet, pos, 0);
        require(wet.getBlockState(pos).is(Blocks.WATER), "Last removed paid part did not restore original water");
    }

    private static void duplicateSupport() {
        MemoryWorld world = world(); BlockPos owner = BlockPos.ZERO;
        world.states.put(owner.west(), slope(Direction.NORTH)); world.states.put(owner.above(), Blocks.STONE.defaultBlockState());
        BlockState first = pose(cornice("modern").defaultBlockState(), CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, Direction.NORTH);
        add(world, owner, first); add(world, owner, ceiling());
        BlockState otherMaterial = pose(cornice("georgian").defaultBlockState(), CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, Direction.NORTH);
        require(!CorniceAssembly.canAdd(world, owner, otherMaterial), "A different style duplicated the same slope face");
        BlockPos alternate = owner.west().south();
        BlockState alternatePose = first.setValue(CorniceBlock.SHAPE, CorniceBlock.CorniceShape.DIAGONAL_SECONDARY);
        require(!CorniceAssembly.canAdd(world, alternate, alternatePose), "Alternate front cell duplicated an already paid slope face");
        require(CorniceItem.target(world, owner.west(), Direction.SOUTH, first) == null, "Item target bypassed physical support duplicate rejection");
        world.states.remove(owner.west());
        require(!CorniceAssembly.canAdd(world, owner, otherMaterial), "Unsupported angled part was accepted");
    }

    private static void paidItemPaths() {
        for (boolean coverFirst : new boolean[]{false, true}) {
            MemoryWorld world = world(); BlockPos pos = BlockPos.ZERO;
            world.states.put(pos.above(), Blocks.STONE.defaultBlockState()); world.states.put(pos.west(), slope(Direction.NORTH));
            BlockState initial = coverFirst ? ceiling() : pose(cornice("modern").defaultBlockState(), CorniceBlock.CorniceShape.DIAGONAL_PRIMARY, Direction.NORTH);
            add(world, pos, initial);
            ItemStack stack = new ItemStack(coverFirst ? cornice("modern").asItem() : cover.asItem(), 3);
            if (!coverFirst) stack.set(net.minecraft.core.component.DataComponents.BLOCK_STATE,
                    new net.minecraft.world.item.component.BlockItemStateProperties(Map.of("light", "bright", "finish", "gloss")));
            BlockPos clicked = coverFirst ? pos.west() : pos;
            Direction side = coverFirst ? Direction.EAST : Direction.DOWN;
            UseOnContext context = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                    new BlockHitResult(Vec3.atCenterOf(clicked), side, clicked, false));
            InteractionResult result = stack.getItem().useOn(context);
            require(result.consumesAction() && stack.getCount() == 2, "Actual shared item path did not consume exactly one paid item");
            var stored = CorniceAssembly.contents(world, pos);
            require(stored.cornices().size() == 1 && stored.cover() != null, "Actual cover-first/cornice-first item placement lost a component");
            require(stored.cover().getValue(CoverBlock.FINISH) == CoverBlock.CoverFinish.GLOSS
                    && CoverBlock.luminance(stored.cover()) == 15, "Actual item path lost cover stack settings");
            require(world.states.get(pos.above()).is(Blocks.STONE), "Actual item placement replaced the ceiling");
            require(world.sounds == 1 && world.events == 1, "Shared item placement omitted or duplicated vanilla sound/event side effects");
        }
        MemoryWorld blocked = world(); blocked.placementAllowed = false;
        blocked.states.put(BlockPos.ZERO.above(), Blocks.STONE.defaultBlockState()); blocked.states.put(BlockPos.ZERO.west(), slope(Direction.NORTH));
        add(blocked, BlockPos.ZERO, ceiling()); blocked.writes.clear();
        ItemStack stack = new ItemStack(cornice("modern").asItem(), 3);
        var context = new UseOnContext(blocked, null, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(Vec3.atCenterOf(BlockPos.ZERO.west()), Direction.EAST, BlockPos.ZERO.west(), false));
        require(!stack.getItem().useOn(context).consumesAction() && stack.getCount() == 3 && blocked.writes.isEmpty(),
                "A rejected valid shared placement fell back to a different cell or consumed an item");
    }

    private static void ordinaryItemExtension() {
        MemoryWorld world = world(); BlockPos owner = BlockPos.ZERO, next = owner.east();
        BlockState nativeCornice = cornice("modern").defaultBlockState();
        world.states.put(owner, nativeCornice); world.states.put(owner.north(), Blocks.STONE.defaultBlockState());
        world.states.put(next.north(), Blocks.STONE.defaultBlockState());
        ItemStack stack = new ItemStack(cornice("modern").asItem(), 3);
        var context = new UseOnContext(world, null, InteractionHand.MAIN_HAND, stack,
                new BlockHitResult(new Vec3(1, .95, .25), Direction.EAST, owner, false));
        require(stack.getItem().useOn(context).consumesAction() && stack.getCount() == 2,
                "Clicking a duplicate same-cell attachment blocked ordinary paid run extension");
        require(world.getBlockState(owner) == nativeCornice && world.getBlockState(next).is(nativeCornice.getBlock()),
                "Ordinary end-face extension replaced its source or missed the next supported cell");
    }

    private static void legacyOuterConversion() {
        MemoryWorld world = world(); world.lifecycle = true;
        BlockState block = cornice("modern").defaultBlockState();
        BlockPos outer = BlockPos.ZERO, north = outer.north(), east = outer.east();
        BlockState oldOuter = pose(block, CorniceBlock.CorniceShape.OUTER_CORNER, Direction.EAST);
        BlockState arm = pose(block, CorniceBlock.CorniceShape.STRAIGHT, Direction.EAST);
        world.states.put(outer, oldOuter); world.states.put(north, arm);
        world.states.put(east, pose(block, CorniceBlock.CorniceShape.STRAIGHT, Direction.NORTH));
        world.states.put(outer.east().north(), Blocks.STONE.defaultBlockState());
        world.states.put(north.above(), Blocks.STONE.defaultBlockState());
        add(world, north, ceiling());
        require(world.getBlockState(outer) == oldOuter, "Cover conversion made a supported native outer corner disappear or change pose");
        require(CorniceAssembly.contents(world, north).cornices().equals(List.of(arm))
                && CorniceAssembly.contents(world, north).cover() != null
                && world.getBlockState(east).is(block.getBlock()), "Conversion observer lost one of the three paid native cornices");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_OBSERVER_OK: actual old-cornice replacement callback runs before carrier entity publication; supported outer corner and both arms survive");
    }

    private static void oldCoverPlane() {
        MemoryWorld world = world(); BlockPos owner = BlockPos.ZERO, west = owner.west();
        world.states.put(owner.north(), Blocks.STONE.defaultBlockState());
        world.states.put(owner.above(), Blocks.STONE.defaultBlockState()); world.states.put(west.above(), Blocks.STONE.defaultBlockState());
        BlockState large = ceiling().setValue(CoverBlock.SIZE, CoverBlock.CoverSize.LARGE);
        world.states.put(west, large);
        add(world, owner, cornice("modern").defaultBlockState()); add(world, owner, large);
        require((world.getBlockState(west).getValue(CoverBlock.EXT).mask & 2) == 0, "Large neighbour did not hide its east strip against the shared UP cover");
        var contents = CorniceAssembly.contents(world, owner);
        require(CorniceAssembly.replacePart(world, owner, contents.cornices().size(), contents.cover().setValue(CoverBlock.ATTACH, Direction.NORTH)),
                "Supported cover plane change was rejected");
        require((world.getBlockState(west).getValue(CoverBlock.EXT).mask & 2) != 0, "Changing a shared cover plane left the old neighbour's east strip hidden");
        require(CorniceAssembly.contents(world, owner).cornices().size() == 1, "Cover plane change removed its paid moulding");
        particleBudget(world, owner);
    }

    private static void particleBudget(MemoryWorld world, BlockPos pos) {
        int[] particles = {0};
        com.oliver.erydon.client.particle.BlockBreakParticleBudget.emit(world.getBlockState(pos).getShape(world, pos),
                (x, y, z, vx, vy, vz) -> particles[0]++);
        require(particles[0] > 0 && particles[0] <= com.oliver.erydon.client.particle.BlockBreakParticleBudget.MAX_PARTICLES,
                "Fragmented shared shape escaped the actual global break-particle cap");
        maximumParticles = Math.max(maximumParticles, particles[0]);
    }

    private static void rejectedReconciliation() {
        MemoryWorld world = world(); BlockPos pos = BlockPos.ZERO;
        world.states.put(pos.north(), Blocks.STONE.defaultBlockState()); world.states.put(pos.above(), Blocks.STONE.defaultBlockState());
        BlockState cornice = cornice("modern").defaultBlockState(); add(world, pos, cornice); add(world, pos, ceiling());
        var before = CorniceAssembly.contents(world, pos); BlockState host = world.getBlockState(pos);
        world.states.remove(pos.north()); world.writeAllowed = false;
        carrier.tick(host, world, pos, net.minecraft.util.RandomSource.create(0));
        require(CorniceAssembly.contents(world, pos).equals(before) && world.getBlockState(pos) == host && world.spawnedItems == 0,
                "Rejected normalization changed paid contents or emitted a duplicate drop");
        world.writeAllowed = true; carrier.tick(host, world, pos, net.minecraft.util.RandomSource.create(0));
        require(CorniceAssembly.contents(world, pos).cornices().isEmpty() && CorniceAssembly.contents(world, pos).cover() == before.cover()
                        && world.spawnedItems == 1 && world.lastSpawnedStack.is(cornice.getBlock().asItem()),
                "Accepted normalization did not emit exactly the removed paid component");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_REJECTED_WRITE_OK: rejected support reconciliation keeps paid contents and emits no drop; successful retry emits one source item");
    }

    private static void unavailableSupportReconciliation() {
        for (boolean ticketed : List.of(false, true)) {
            MemoryWorld world = world();
            BlockPos owner = new BlockPos(7, 0, 8), remote = new BlockPos(16, 1, 8);
            var dependency = new net.minecraft.world.level.ChunkPos(remote);
            BlockState moulding = cornice("modern").defaultBlockState();
            Block support = new Block(Block.Properties.ofFullCopy(Blocks.STONE).dynamicShape()) {
                @Override public VoxelShape getCollisionShape(BlockState state, BlockGetter view, BlockPos pos, CollisionContext context) {
                    return view.getBlockState(remote).is(Blocks.STONE) ? Shapes.block() : Shapes.empty();
                }
            };
            world.states.put(owner.north(), Blocks.STONE.defaultBlockState());
            world.states.put(owner.above(), support.defaultBlockState());
            world.states.put(remote, Blocks.STONE.defaultBlockState());
            add(world, owner, moulding);
            add(world, owner, ceiling());
            BlockState host = world.getBlockState(owner);
            var paid = CorniceAssembly.contents(world, owner);
            var unavailable = ticketed ? world.pendingChunks : world.unloadedChunks;
            unavailable.add(dependency.toLong());
            require(world.hasChunkAt(remote) == ticketed, "Fixture lost the distinction between ticket and ready data");
            require(CorniceAssembly.supported(world, owner, moulding), "An unrelated missing chunk invalidated a solid support");
            world.writes.clear();
            carrier.tick(host, world, owner, net.minecraft.util.RandomSource.create(0));
            require(carrier.recalcCluster(world, owner).status() == ClusterRebuildableBlock.RecalcStatus.UNLOADED_EDGE
                    && CorniceAssembly.contents(world, owner).equals(paid) && world.writes.isEmpty() && world.spawnedItems == 0,
                    "Incomplete dynamic cover support changed or dropped paid parts");
            require(world.blockTicks.count() == 1 && world.blockTicks.hasScheduledTick(owner, carrier),
                    "Repeated missing support checks did not coalesce into one vanilla recovery tick");
            var tick = world.blockTicks.poll();
            require(tick.triggerTick() >= 100 && tick.triggerTick() < 140, "A pending support was scheduled on every tick");
            // The first attempt can run before a ticketed chunk is published.
            carrier.tick(host, world, owner, net.minecraft.util.RandomSource.create(0));
            require(world.blockTicks.count() == 1 && world.spawnedItems == 0 && world.writes.isEmpty(),
                    "A premature retry lost the pending reconciliation");
            unavailable.clear();
            world.blockTicks.poll();
            carrier.tick(host, world, owner, net.minecraft.util.RandomSource.create(0));
            require(CorniceAssembly.contents(world, owner).equals(paid) && world.spawnedItems == 0 && world.blockTicks.count() == 0,
                    "Ready solid dynamic support lost its paid cover");

            unavailable.add(dependency.toLong());
            carrier.tick(host, world, owner, net.minecraft.util.RandomSource.create(0));
            var saved = world.blockTicks.save(0, block -> BuiltInRegistries.BLOCK.getKey(block).toString());
            world.blockTicks = net.minecraft.world.ticks.LevelChunkTicks.load(saved,
                    id -> BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse(id)), new net.minecraft.world.level.ChunkPos(owner));
            world.blockTicks.unpack(500);
            var restored = world.blockTicks.poll();
            require(restored != null && restored.type() == carrier && restored.pos().equals(owner) && restored.triggerTick() >= 600,
                    "Recovery tick was lost across vanilla chunk save and restore");
            world.states.remove(remote);
            unavailable.clear();
            carrier.tick(host, world, restored.pos(), net.minecraft.util.RandomSource.create(0));
            require(world.getBlockState(owner).is(moulding.getBlock()) && world.spawnedItems == 1
                    && world.lastSpawnedStack.is(cover.asItem()) && world.blockTicks.count() == 0,
                    "Ready air did not remove and return exactly the paid cover");
        }
        System.out.println("ERYDON_CORNICE_ASSEMBLY_PENDING_SUPPORT_OK missing+ticketed=true coalesced=true restoredSolid=retained restoredAir=oneDrop vanillaTickSaveReload=true");
    }

    private static void externalCoverRemoval() {
        MemoryWorld world = world(); world.lifecycle = true; BlockPos pos = BlockPos.ZERO, west = pos.west(), diagonal = west.north();
        world.states.put(pos.north(), Blocks.STONE.defaultBlockState());
        for (BlockPos owner : List.of(pos, west, diagonal)) world.states.put(owner.above(), Blocks.STONE.defaultBlockState());
        BlockState large = ceiling().setValue(CoverBlock.SIZE, CoverBlock.CoverSize.LARGE);
        world.states.put(west, large); world.states.put(diagonal, large);
        add(world, pos, cornice("modern").defaultBlockState()); add(world, pos, large);
        require((world.getBlockState(west).getValue(CoverBlock.EXT).mask & 2) == 0, "Whole-host removal fixture has no hidden east strip");
        world.states.put(diagonal, world.getBlockState(diagonal).setValue(CoverBlock.EXT, CoverBlock.CoverExt.M0));
        world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        require((world.getBlockState(west).getValue(CoverBlock.EXT).mask & 2) != 0, "External shared-host removal left its old neighbouring cover strip hidden");
        require(world.getBlockState(diagonal).getValue(CoverBlock.EXT) != CoverBlock.CoverExt.M0,
                "External shared-host removal skipped the old plane's diagonal refresh");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_EXTERNAL_REMOVAL_OK: whole-host replacement captures old cover before entity removal and refreshes cardinal plus diagonal old-plane neighbours");
    }

    private static void localRecalc() {
        Scene scene = ring("modern", Rotation.NONE, false); MemoryWorld world = scene.world;
        var original = CorniceAssembly.contents(world, BlockPos.ZERO); world.writes.clear(); world.loaded = false;
        var blocked = carrier.recalcCluster(world, BlockPos.ZERO);
        require(blocked.status() == ClusterRebuildableBlock.RecalcStatus.UNLOADED_EDGE && world.writes.isEmpty()
                && CorniceAssembly.contents(world, BlockPos.ZERO).equals(original), "Recalc mutated a shared cell before loaded-edge validation");
        world.loaded = true;
        var result = carrier.recalcCluster(world, BlockPos.ZERO);
        require(result.recalculated() && result.positions().equals(Set.of(BlockPos.ZERO)), "Assembly recalc grew into a neighbour BFS");
        require(CorniceAssembly.contents(world, BlockPos.ZERO).equals(original), "Safe recalc lost an existing paid part");
        MemoryWorld edge = world(); BlockPos seed = new BlockPos(11, 0, 0);
        edge.states.put(seed.north(), Blocks.STONE.defaultBlockState()); edge.states.put(seed.above(), Blocks.STONE.defaultBlockState());
        add(edge, seed, cornice("modern").defaultBlockState()); add(edge, seed, ceiling());
        var contents = CorniceAssembly.contents(edge, seed); BlockState state = edge.getBlockState(seed); edge.writes.clear();
        edge.unloadedChunks.add(net.minecraft.world.level.ChunkPos.asLong(1, 0));
        var boundary = carrier.recalcCluster(edge, seed);
        require(boundary.status() == ClusterRebuildableBlock.RecalcStatus.UNLOADED_EDGE && edge.writes.isEmpty()
                        && edge.getBlockState(seed) == state && CorniceAssembly.contents(edge, seed).equals(contents),
                "Radius-five cover/redraw dependency crossed the x=16 unloaded boundary from seed x=11");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_RECALC_EDGE_OK: seed x=11 preflights radius-five chunk x=16 before world/entity reads or mutation; paid contents retained");
    }

    private static void lightingAndAttachments() throws Exception {
        Scene scene = ring("gothic", Rotation.NONE, false);
        Map<BlockPos, Object> attachments = new HashMap<>();
        for (BlockPos owner : scene.owners) attachments.put(owner, ((CorniceAssemblyBlockEntity) scene.world.getBlockEntity(owner)).getRenderAttachmentData());
        BlockGetter snapshot = (BlockGetter) Proxy.newProxyInstance(BlockGetter.class.getClassLoader(),
                new Class[]{BlockGetter.class, RenderAttachedBlockView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState" -> scene.world.states.getOrDefault(args[0], Blocks.AIR.defaultBlockState());
                    case "getBlockEntityRenderAttachment" -> attachments.get(args[0]);
                    case "getBlockEntity" -> throw new AssertionError("Render attachment path queried a live mutable entity");
                    case "getFluidState" -> scene.world.states.getOrDefault(args[0], Blocks.AIR.defaultBlockState()).getFluidState();
                    case "getHeight" -> 384;
                    case "getMinBuildHeight" -> -64;
                    default -> { if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy, method, args); throw new UnsupportedOperationException(method.toString()); }
                });
        for (BlockPos owner : scene.owners) {
            require(CorniceAssembly.contents(snapshot, owner) == attachments.get(owner), "Render worker did not reuse its immutable attachment");
            require(!snapshot.getBlockState(owner).getShape(snapshot, owner).isEmpty(), "Attachment-only view lost composite shape");
            for (BlockState part : CorniceAssembly.contents(snapshot, owner).cornices()) {
                BlockGetter partView = (BlockGetter) Proxy.newProxyInstance(BlockGetter.class.getClassLoader(),
                        new Class[]{BlockGetter.class, RenderAttachedBlockView.class}, (proxy, method, args) -> {
                            if (method.getName().equals("getBlockState") && owner.equals(args[0])) return part;
                            return method.invoke(snapshot, args);
                        });
                require(CorniceConnections.components(partView, part, owner).equals(CorniceConnections.components(snapshot, part, owner)),
                        "Original-part render view lost shared geometry after the native-state fast path");
            }
        }
        BlockState[] missingState = {carrier.defaultBlockState()};
        BlockGetter missingAttachment = (BlockGetter) Proxy.newProxyInstance(BlockGetter.class.getClassLoader(),
                new Class[]{BlockGetter.class, RenderAttachedBlockView.class}, (proxy, method, args) -> switch (method.getName()) {
                    case "getBlockState" -> missingState[0];
                    case "getBlockEntityRenderAttachment" -> null;
                    case "getBlockEntity" -> throw new AssertionError("Missing captured attachment fell back to a live entity");
                    case "getFluidState" -> missingState[0].getFluidState();
                    case "getHeight" -> 384;
                    case "getMinBuildHeight" -> -64;
                    default -> { if (method.isDefault()) yield InvocationHandler.invokeDefault(proxy, method, args); throw new UnsupportedOperationException(method.toString()); }
                });
        for (BlockState state : carrier.getStateDefinition().getPossibleStates()) {
            missingState[0] = state;
            require(CorniceAssembly.contents(missingAttachment, BlockPos.ZERO).isEmpty()
                            && state.getShape(missingAttachment, BlockPos.ZERO).isEmpty()
                            && state.getCollisionShape(missingAttachment, BlockPos.ZERO).isEmpty(),
                    "Packet-gap carrier inferred uncaptured parts or a live entity");
        }
        missingState[0] = cornice("modern").defaultBlockState();
        require(CorniceAssembly.contents(missingAttachment, BlockPos.ZERO).cornices().equals(List.of(missingState[0])),
                "Missing attachment hid an ordinary standalone cornice");
        missingState[0] = ceiling();
        require(CorniceAssembly.contents(missingAttachment, BlockPos.ZERO).cover() == missingState[0],
                "Missing attachment hid an ordinary standalone cover");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_NULL_ATTACHMENT_OK: all 48 captured carrier states stay empty without live entity access during packet gap; ordinary native parts retain standalone fallback");
        var executor = Executors.newSingleThreadExecutor();
        int before = scene.world.reads, beBefore = scene.world.entityReads;
        try {
            executor.submit(() -> {
                for (BlockState state : carrier.getStateDefinition().getPossibleStates()) {
                    carrier.getShape(state, scene.world, BlockPos.ZERO, CollisionContext.empty());
                    carrier.getCollisionShape(state, scene.world, BlockPos.ZERO, CollisionContext.empty());
                    require(carrier.getLightBlock(state, scene.world, BlockPos.ZERO) == 0, "Carrier blocks background light");
                }
            }).get(10, TimeUnit.SECONDS);
        } finally { executor.shutdownNow(); }
        require(scene.world.reads == before && scene.world.entityReads == beBefore, "Off-thread assembly shape entered world/entity lookup");
        require(carrier.getTicker(scene.world, carrier.defaultBlockState(), ModBlockEntities.corniceAssembly()) == null, "Assembly added a per-tick entity workload");
        System.out.println("ERYDON_CORNICE_ASSEMBLY_LIGHTING_OK: immutable attachment-only shape view; all 48 carrier states avoid world/entity queries off-thread; no entity ticker");
    }

    private static void performance() throws ReflectiveOperationException {
        System.out.printf(Locale.ROOT, "ERYDON_CORNICE_ASSEMBLY_PERF_ENV: Java %s; %s/%s; %d CPUs; max heap %.0f MiB; seven trials; proxy/map fixture, no chunks/GPU/FPS%n",
                System.getProperty("java.version"), System.getProperty("os.name"), System.getProperty("os.arch"),
                Runtime.getRuntime().availableProcessors(), Runtime.getRuntime().maxMemory() / 1048576.0);
        for (String style : List.of("modern", "georgian", "byzantine", "gothic")) {
            Scene scene = ring(style, Rotation.NONE, false); BlockPos pos = BlockPos.ZERO;
            BlockState state = scene.world.getBlockState(pos);
            Supplier<?> outlines = () -> state.getShape(scene.world, pos);
            outlines.get(); scene.world.reads = 0; scene.world.entityReads = 0; outlines.get();
            int reads = scene.world.reads, entities = scene.world.entityReads;
            // A discovery reads 25 owners, each with <=4 parts and <=8 support/explicit-arm reads.
            // <=2 components x2 reciprocal ports need at most five discoveries per paid cornice.
            int discoveryBound = 25 + 25 * CorniceAssembly.MAX_CORNICES * 8;
            int partBound = 8 + 5 * discoveryBound + 2;
            require(reads <= 1 + CorniceAssembly.MAX_CORNICES * partBound && entities <= reads,
                    "Composite outline escaped its fixed local scan budget");
            System.out.printf(Locale.ROOT, "ERYDON_CORNICE_ASSEMBLY_PERF: %s top-cell 3cornices+cover; %s; %d state/%d entity reads; %d boxes%n",
                    style, measure(outlines, 96, 256), reads, entities, ((VoxelShape) outlines.get()).toAabbs().size());
            var cacheField = CorniceAssemblyBlock.class.getDeclaredField("SHAPES"); cacheField.setAccessible(true);
            var cache = (com.google.common.cache.Cache<?, ?>) cacheField.get(null);
            double[] cold = new double[7];
            for (int trial = 0; trial < cold.length; trial++) {
                cache.invalidateAll(); long started = System.nanoTime(); blackhole = outlines.get(); cold[trial] = (System.nanoTime() - started) / 1e6;
            }
            Arrays.sort(cold);
            System.out.printf(Locale.ROOT, "ERYDON_CORNICE_ASSEMBLY_COMPOSE_COLD: %s; median %.3f ms (%.3f..%.3f); component rasters warm, union cache independently cleared seven times; retained union estimate %d bytes%n",
                    style, cold[3], cold[0], cold[6], CorniceInteractionShapes.estimatedBytes((VoxelShape) blackhole));
            System.out.printf(Locale.ROOT, "ERYDON_CORNICE_ASSEMBLY_CONTENTS_PERF: %s; %s%n", style,
                    measure(() -> CorniceAssembly.contents(scene.world, pos), 1000, 4000));
            var marker = new net.minecraft.world.entity.Marker(net.minecraft.world.entity.EntityType.MARKER, null);
            var context = new ClipContext(new Vec3(.5, .95, 1.5), new Vec3(.5, .95, -.5),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, marker);
            Supplier<?> selection = () -> scene.world.clip(context);
            scene.world.reads = 0; scene.world.entityReads = 0;
            require(((BlockHitResult) selection.get()).getBlockPos().equals(pos), "Timed closed-room selection missed its top shared owner");
            int rayReads = scene.world.reads, rayEntities = scene.world.entityReads;
            System.out.printf(Locale.ROOT, "ERYDON_CORNICE_ASSEMBLY_SELECTION_PERF: %s actual mixed-in world ray; %s; %d state/%d entity reads%n",
                    style, measure(selection, 64, 128), rayReads, rayEntities);
        }
        maximumCapacityPerformance();
    }

    private static void maximumCapacityPerformance() throws ReflectiveOperationException {
        MemoryWorld world = world(); BlockPos pos = BlockPos.ZERO;
        world.states.put(pos.above(), Blocks.STONE.defaultBlockState());
        List<String> styles = List.of("modern", "georgian", "byzantine", "gothic"); int style = 0;
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            world.states.put(pos.relative(facing), Blocks.STONE.defaultBlockState());
            add(world, pos, cornice(styles.get(style++)).defaultBlockState().setValue(CorniceBlock.FACING, facing));
        }
        add(world, pos, ceiling()); BlockState state = world.getBlockState(pos);
        require(CorniceAssembly.contents(world, pos).parts().size() == 5, "Maximum-cost fixture lost a paid part");
        Supplier<?> outlines = () -> state.getShape(world, pos); outlines.get();
        world.reads = 0; world.entityReads = 0; outlines.get(); int reads = world.reads, entities = world.entityReads;
        var cacheField = CorniceAssemblyBlock.class.getDeclaredField("SHAPES"); cacheField.setAccessible(true);
        var cache = (com.google.common.cache.Cache<?, ?>) cacheField.get(null); double[] cold = new double[7];
        for (int trial = 0; trial < cold.length; trial++) {
            cache.invalidateAll(); long started = System.nanoTime(); blackhole = outlines.get(); cold[trial] = (System.nanoTime() - started) / 1e6;
        }
        Arrays.sort(cold); VoxelShape shape = (VoxelShape) outlines.get();
        System.out.printf(Locale.ROOT, "ERYDON_CORNICE_ASSEMBLY_MAX_CAPACITY_PERF: four styles/four cardinal arms+cover; %s; %d state/%d entity reads; cold union median %.3f ms (%.3f..%.3f); %d boxes; retained union estimate %d bytes; child shapes warm, seven independent cache clears%n",
                measure(outlines, 96, 256), reads, entities, cold[3], cold[0], cold[6], shape.toAabbs().size(),
                CorniceInteractionShapes.estimatedBytes(shape));
        particleBudget(world, pos);
    }

    private static String measure(Supplier<?> operation, int warmup, int count) {
        var bean = ManagementFactory.getThreadMXBean();
        ThreadMXBean meter = bean instanceof ThreadMXBean supported && supported.isThreadAllocatedMemorySupported() ? supported : null;
        if (meter != null && !meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        for (int index = 0; index < warmup; index++) blackhole = operation.get();
        double[] times = new double[7], bytes = new double[7]; long thread = Thread.currentThread().getId();
        for (int trial = 0; trial < times.length; trial++) {
            long allocation = meter == null ? 0 : meter.getThreadAllocatedBytes(thread); long start = System.nanoTime();
            for (int index = 0; index < count; index++) blackhole = operation.get();
            times[trial] = (System.nanoTime() - start) / (double) count;
            bytes[trial] = meter == null ? -1 : (meter.getThreadAllocatedBytes(thread) - allocation) / (double) count;
        }
        Arrays.sort(times); Arrays.sort(bytes);
        return String.format(Locale.ROOT, "median %.0f ns (%.0f..%.0f), %.0f allocated bytes; 7x%d after%d warmups", times[3], times[0], times[6], bytes[3], count, warmup);
    }

    private static void add(MemoryWorld world, BlockPos pos, BlockState state) {
        require(CorniceAssembly.canAdd(world, pos, state) && CorniceAssembly.add(world, pos, state), "Supported paid assembly part was rejected: " + pos + " " + state);
    }
    private static BlockState ceiling() { return cover.defaultBlockState().setValue(CoverBlock.ATTACH, Direction.UP)
            .setValue(CoverBlock.SIZE, CoverBlock.CoverSize.SMALL).setValue(CoverBlock.FINISH, CoverBlock.CoverFinish.GLOSS).setValue(CoverBlock.LIGHT, CoverBlock.CoverLight.BRIGHT); }
    private static CorniceBlock cornice(String style) { return (CorniceBlock) BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_cornice_" + style)); }
    private static BlockState pose(BlockState state, CorniceBlock.CorniceShape shape, Direction facing) { return state.setValue(CorniceBlock.SHAPE, shape).setValue(CorniceBlock.FACING, facing); }
    private static BlockState slope(Direction facing) { return BuiltInRegistries.BLOCK.get(ResourceLocation.fromNamespaceAndPath("erydon", "glacium_slope_vertical")).defaultBlockState().setValue(SlopeVerticalBlock.FACING, facing); }
    private static List<String> partKey(CorniceAssembly.Contents contents) { return contents.parts().stream().map(Object::toString).sorted().toList(); }
    private static boolean contains(VoxelShape shape, double x, double y, double z) { return shape.toAabbs().stream().anyMatch(box -> box.inflate(.00001).contains(x, y, z)); }
    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }

    static MemoryWorld world() {
        try {
            MemoryWorld world = DoubleColumnRepairLaunchProbe.allocate(MemoryWorld.class);
            world.server = DoubleColumnRepairLaunchProbe.allocate(MemoryServer.class); world.server.owner = Thread.currentThread();
            world.states = new HashMap<>(); world.entities = new HashMap<>(); world.writes = new LinkedHashSet<>(); world.border = new WorldBorder(); world.placementAllowed = true; world.loaded = true; world.modificationAllowed = true; world.writeAllowed = true;
            world.unloadedChunks = new java.util.HashSet<>();
            world.pendingChunks = new java.util.HashSet<>();
            world.blockTicks = new net.minecraft.world.ticks.LevelChunkTicks<>();
            world.chunkManager = DoubleColumnRepairLaunchProbe.allocate(MemoryChunkManager.class);
            world.chunkManager.world = world;
            world.chunkManager.chunks = new HashMap<>();
            world.rules = new net.minecraft.world.level.GameRules();
            var random = net.minecraft.world.level.Level.class.getDeclaredField("random"); random.setAccessible(true);
            random.set(world, net.minecraft.util.RandomSource.create(0));
            return world;
        } catch (Exception exception) { throw new AssertionError(exception); }
    }
    private static final class MemoryServer extends IntegratedServer {
        Thread owner;
        private MemoryServer() { super(null, null, null, null, null, null, null); }
        @Override public Thread getRunningThread() { return owner; }
    }
    /** Only required world operations are replaced; production part/shape/NBT/item code runs normally. */
    static final class MemoryWorld extends ServerLevel {
        MemoryServer server;
        MemoryChunkManager chunkManager;
        Map<BlockPos, BlockState> states; Map<BlockPos, BlockEntity> entities; Set<BlockPos> writes; WorldBorder border;
        Set<Long> unloadedChunks, pendingChunks;
        net.minecraft.world.ticks.LevelChunkTicks<Block> blockTicks;
        int reads, entityReads, sounds, events, breakEvents, lastBreakRawId, spawnedItems;
        ItemStack lastSpawnedStack; net.minecraft.world.level.GameRules rules;
        boolean lifecycle, placementAllowed, loaded, modificationAllowed, writeAllowed;
        private MemoryWorld() { super(null, null, null, null, null, null, null, false, 0, List.of(), false, null); }
        @Override public MinecraftServer getServer() { return server; }
        // Update packets now obtain the registry lookup from the block entity's world.
        @Override public net.minecraft.core.RegistryAccess registryAccess() {
            return net.minecraft.core.RegistryAccess.EMPTY;
        }
        @Override public net.minecraft.server.level.ServerChunkCache getChunkSource() { return chunkManager; }
        private boolean available(BlockPos pos) {
            long key = net.minecraft.world.level.ChunkPos.asLong(pos);
            return !unloadedChunks.contains(key) && !pendingChunks.contains(key);
        }
        @Override public BlockState getBlockState(BlockPos pos) { require(server.isSameThread(), "Background assembly performed a world read"); require(available(pos), "Assembly read an unavailable dependency"); reads++; return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()); }
        @Override public BlockEntity getBlockEntity(BlockPos pos) { require(server.isSameThread(), "Background assembly performed an entity read"); require(available(pos), "Assembly read an unavailable entity dependency"); entityReads++; return entities.get(pos); }
        boolean guardSupplementalChunkReads;
        @Override public BlockGetter getChunkForCollisions(int x, int z) {
            if (!guardSupplementalChunkReads) return this;
            // Vanilla's normal iterator can use this accessor. Additional server-side
            // cornice checks must use getWorldChunk, even for a currently ready owner.
            boolean supplemental = StackWalker.getInstance().walk(frames -> frames.anyMatch(
                    frame -> frame.getMethodName().contains("erydon$discoverAttachedOwners")));
            require(!supplemental, "Supplemental cornice used the waiting chunk accessor");
            return chunkManager.getChunkNow(x, z);
        }
        @Override public boolean hasChunkAt(BlockPos pos) { return loaded && !unloadedChunks.contains(net.minecraft.world.level.ChunkPos.asLong(pos)); }
        @Override public void scheduleTick(BlockPos pos, Block block, int delay) {
            blockTicks.schedule(new net.minecraft.world.ticks.ScheduledTick<>(block, pos.immutable(), delay, 0L));
        }
        @Override public FluidState getFluidState(BlockPos pos) { return states.getOrDefault(pos, Blocks.AIR.defaultBlockState()).getFluidState(); }
        @Override public boolean setBlock(BlockPos pos, BlockState state, int flags) {
            require(available(pos), "Assembly wrote an unavailable dependency");
            if (!writeAllowed) return false;
            BlockPos fixed = pos.immutable(); BlockState old = states.getOrDefault(pos, Blocks.AIR.defaultBlockState());
            writes.add(fixed); states.put(fixed, state);
            if (lifecycle && (old.getBlock() instanceof CorniceBlock || old.getBlock() instanceof CorniceAssemblyBlock
                    || old.getBlock() instanceof ArchLayerBlock)
                    && old.getBlock() != state.getBlock())
                old.onRemove(this, fixed, state, false);
            if (old.getBlock() != state.getBlock()) entities.remove(fixed);
            if (state.getBlock() instanceof net.minecraft.world.level.block.EntityBlock block) {
                BlockEntity entity = entities.get(fixed);
                if (entity == null) { entity = block.newBlockEntity(fixed, state); entities.put(fixed, entity); entity.setLevel(this); }
                entity.setBlockState(state);
            }
            return old != state;
        }
        @Override public void removeBlockEntity(BlockPos pos) { entities.remove(pos); }
        @Override public void blockEntityChanged(BlockPos pos) { }
        @Override public void updateNeighbourForOutputSignal(BlockPos pos, Block block) { }
        @Override public void blockUpdated(BlockPos pos, Block block) { }
        @Override public void sendBlockUpdated(BlockPos pos, BlockState old, BlockState state, int flags) { }
        @Override public WorldBorder getWorldBorder() { return border; }
        @Override public net.minecraft.world.flag.FeatureFlagSet enabledFeatures() {
            return net.minecraft.world.flag.FeatureFlags.VANILLA_SET;
        }
        @Override public int getHeight() { return 384; }
        @Override public int getMinBuildHeight() { return -64; }
        @Override public boolean isUnobstructed(BlockState state, BlockPos pos, CollisionContext context) { return placementAllowed; }
        @Override public boolean mayInteract(Player player, BlockPos pos) { return modificationAllowed; }
        @Override public net.minecraft.world.level.GameRules getGameRules() { return rules; }
        @Override public boolean addFreshEntity(net.minecraft.world.entity.Entity entity) {
            if (entity instanceof net.minecraft.world.entity.item.ItemEntity item) { spawnedItems++; lastSpawnedStack = item.getItem().copy(); }
            return true;
        }
        @Override public void levelEvent(Player player, int eventId, BlockPos pos, int data) {
            if (eventId == 2001) { breakEvents++; lastBreakRawId = data; }
        }
        @Override public void playSound(Player player, BlockPos pos, SoundEvent sound, SoundSource category, float volume, float pitch) { sounds++; }
        @Override public void gameEvent(net.minecraft.core.Holder<GameEvent> event, Vec3 pos, GameEvent.Context emitter) { events++; }
    }

    /** Models the non-loading get-now path separately from forbidden chunk loads. */
    private static final class MemoryChunkManager extends net.minecraft.server.level.ServerChunkCache {
        MemoryWorld world;
        Map<Long, MemoryChunk> chunks;
        private MemoryChunkManager() { super(null, null, null, null, null, null, 0, 0, false, null, null, null); }
        @Override public net.minecraft.world.level.chunk.LevelChunk getChunkNow(int x, int z) {
            require(world.server.isSameThread(), "Worker queried the server chunk manager");
            long key = net.minecraft.world.level.ChunkPos.asLong(x, z);
            if (!world.loaded || world.unloadedChunks.contains(key) || world.pendingChunks.contains(key)) return null;
            return chunks.computeIfAbsent(key, ignored -> {
                try {
                    MemoryChunk ready = DoubleColumnRepairLaunchProbe.allocate(MemoryChunk.class);
                    ready.world = world;
                    ready.x = x;
                    ready.z = z;
                    return ready;
                } catch (Exception failure) { throw new AssertionError(failure); }
            });
        }
        @Override public net.minecraft.world.level.chunk.ChunkAccess getChunk(int x, int z,
                net.minecraft.world.level.chunk.status.ChunkStatus status, boolean create) {
            throw new AssertionError("Shape query attempted to load or await a chunk");
        }
    }

    private static final class MemoryChunk extends net.minecraft.world.level.chunk.LevelChunk {
        MemoryWorld world;
        int x, z;
        private MemoryChunk() { super(null, new net.minecraft.world.level.ChunkPos(0, 0)); }
        @Override public BlockEntity getBlockEntity(BlockPos pos, EntityCreationType creation) {
            require(creation == EntityCreationType.CHECK, "Shape tried to create a block entity");
            return world.getBlockEntity(pos);
        }
        @Override public FluidState getFluidState(BlockPos pos) { return world.getFluidState(pos); }
        @Override public BlockState getBlockState(BlockPos pos) {
            require(pos.getX() >> 4 == x && pos.getZ() >> 4 == z, "Shape used the owner's chunk for its neighbour");
            return world.getBlockState(pos);
        }
    }
}
