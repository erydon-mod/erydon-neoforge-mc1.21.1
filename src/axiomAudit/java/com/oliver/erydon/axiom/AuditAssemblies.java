package com.oliver.erydon.axiom;

import com.oliver.daedalon.block.CapitalBlock;
import com.oliver.daedalon.block.CapitalPartBlock;
import com.oliver.daedalon.block.FountainBasinBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.FountainAssemblyLayout;
import com.oliver.daedalon.block.LouterionBasinBlock;
import com.oliver.daedalon.block.TwoSizeDecorBlock;
import com.oliver.daedalon.block.PlinthBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.glaux.GlauxBlockEntity;
import com.oliver.erydon.block.DoubleCircularColumnBlock;
import com.oliver.erydon.compat.AuthoredSettingsFixture;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Consumer;
import java.util.function.Function;

/** Valid assemblies above the intentionally isolated registry-state samples. */
final class AuditAssemblies {
    final Map<BlockPos,BlockState> states = new LinkedHashMap<>();
    final BlockPos column, capital, basin, authored, glaux;
    final BlockPos cornice;
    final BlockPos wetLouterion, dryLouterion;
    private final BlockState plinth;

    AuditAssemblies(int y) {
        cornice = new BlockPos(28, y, 25);
        states.put(cornice, com.oliver.erydon.ModBlocks.CORNICE_ASSEMBLY.defaultBlockState());
        column = new BlockPos(15, y, 15);
        capital = new BlockPos(23, y, 15);
        basin = new BlockPos(7, y, 7);
        glaux = new BlockPos(31, y, 7);
        wetLouterion = new BlockPos(31,y,31);
        dryLouterion = new BlockPos(6,y,23);
        authored = new BlockPos(11, y, 27);
        var shaft = first(DoubleCircularColumnBlock.class).defaultBlockState();
        for (int dy = 0; dy < 4; dy++) for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++) {
            var sections = DoubleCircularColumnBlock.Section.values();
            states.put(column.offset(dx,dy,dz), shaft.setValue(DoubleCircularColumnBlock.X,dx)
                    .setValue(DoubleCircularColumnBlock.Z,dz).setValue(DoubleCircularColumnBlock.SECTION,sections[dy < 2 ? dy : dy+1]));
        }
        var controller = first(CapitalBlock.class).defaultBlockState().setValue(CapitalBlock.SIZE, CapitalBlock.Size.DOUBLE);
        var helper = first(CapitalPartBlock.class);
        for (int dy = 0; dy < 2; dy++) for (int dx = 0; dx < 2; dx++) for (int dz = 0; dz < 2; dz++)
            states.put(capital.offset(dx,dy,dz), dx+dy+dz == 0 ? controller : helper.stateForOffset(dx,dy,dz));
        states.put(capital.below(), Blocks.STONE.defaultBlockState());
        var owl = first(GlauxBlock.class).defaultBlockState().setValue(GlauxBlock.FACING, Direction.NORTH);
        states.put(glaux.below(), Blocks.STONE.defaultBlockState());
        states.put(glaux, owl);
        states.put(glaux.above(), owl.setValue(GlauxBlock.HALF, DoubleBlockHalf.UPPER));
        var basinBlock = first(FountainBasinBlock.class);
        var basinState = basinBlock.defaultBlockState().setValue(FountainBasinBlock.RAISED_BASE, true);
        states.put(basin, basinState);
        plinth = BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof PlinthBlock p && p.supportsFountains())
                .findFirst().orElseThrow().defaultBlockState();
        var basinLayout = FountainAssemblyLayout.create(basinBlock.style(), basinState.getValue(FountainBasinBlock.SIZE),
                false, true, plinth, 2);
        var basinPart = first(FountainBasinPartBlock.class);
        var louterion = first(LouterionBasinBlock.class).defaultBlockState()
                .setValue(LouterionBasinBlock.SIZE, TwoSizeDecorBlock.Size.LARGE);
        var partType = (BooleanProperty) basinPart.getStateDefinition().getProperty("louterion");
        for (var anchor : java.util.List.of(wetLouterion,dryLouterion)) {
            states.put(anchor,louterion.setValue(LouterionBasinBlock.WATERLOGGED,anchor.equals(wetLouterion)));
            // Four neighbours at foot level. The bowl spans a full 3x3 on the upper level.
            for (int h=0; h<2; h++) for (int x=-1; x<=1; x++) for (int z=-1; z<=1; z++)
                if ((h != 0 || x != 0 || z != 0) && (h==1 || x==0 || z==0))
                    states.put(anchor.offset(x,h,z),basinPart.stateForOffset(x,h,z).setValue(partType,true));
        }
        for (int dy = 0; dy <= 6; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            if ((dx != 0 || dy != 0 || dz != 0) && !basinLayout.outlinePartShape(dx,dy,dz).isEmpty())
                states.put(basin.offset(dx,dy,dz), basinPart.stateForOffset(dx,dy,dz));
        AuthoredSettingsFixture.fixture().forEach((p,s) -> states.put(authored.offset(p),s));
    }

    private static <T extends Block> T first(Class<T> type) {
        return BuiltInRegistries.BLOCK.stream().filter(type::isInstance).map(type::cast).findFirst().orElseThrow();
    }

    void seed(ServerLevel world, Consumer<String> problem) {
        // Place through each actual item. CapitalBlock creates its seven helpers and GlauxBlock creates its upper half.
        for (int dy=0; dy<2; dy++) for (int dx=0; dx<2; dx++) for (int dz=0; dz<2; dz++)
            AxiomRegistryAudit.raw(world, capital.offset(dx,dy,dz), Blocks.AIR.defaultBlockState());
        AxiomRegistryAudit.raw(world, glaux, Blocks.AIR.defaultBlockState());
        AxiomRegistryAudit.raw(world, glaux.above(), Blocks.AIR.defaultBlockState());
        var player = world.players().get(0);
        player.setYRot(0);
        for (var position : java.util.List.of(capital,glaux)) {
            player.setShiftKeyDown(position.equals(capital));
            var stack = states.get(position).getBlock().asItem().getDefaultInstance();
            var hit = new BlockHitResult(Vec3.atBottomCenterOf(position), Direction.UP, position.below(), false);
            if (!((BlockItem) stack.getItem()).place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, stack, hit)).consumesAction())
                problem.accept("normal item placement failed at " + position.toShortString());
        }
        player.setShiftKeyDown(false);
        var be = (FountainBasinBlockEntity) world.getBlockEntity(basin);
        var nbt = new CompoundTag();
        nbt.put("Plinth", NbtUtils.writeBlockState(plinth));
        nbt.putInt("BowlCount", 2);
        be.readNbt(nbt);
        be.setChanged();
        FountainBasinBlock.refreshAssembly(world, basin, states.get(basin));
        world.getChunkSource().blockChanged(basin);
        if (be.bowlCount() != 2 || be.plinthState() == null) problem.accept("fixture failed to initialize fountain bowls");
        AuthoredSettingsFixture.seed(world, authored);
        CornicePickFixture.seed(world, cornice);
    }

    void verify(ServerLevel world, Function<BlockPos,BlockPos> transform, Rotation rotation, Consumer<String> problem) {
        var mappedCapital = transform.apply(capital);
        var footprint = new java.util.ArrayList<BlockPos>();
        for (int x=0; x<2; x++) for (int z=0; z<2; z++) footprint.add(transform.apply(capital.offset(x,0,z)));
        BlockPos westNorth = new BlockPos(footprint.stream().mapToInt(BlockPos::getX).min().orElseThrow(),
                mappedCapital.getY(), footprint.stream().mapToInt(BlockPos::getZ).min().orElseThrow());
        for (int y=0; y<2; y++) for (var base : footprint) {
            var cell=base.above(y);
            var s=world.getBlockState(cell);
            if (cell.equals(westNorth)) {
                if (!(s.getBlock() instanceof CapitalBlock) || s.getValue(CapitalBlock.SIZE) != CapitalBlock.Size.DOUBLE)
                    problem.accept("capital anchor missing at " + cell.toShortString() + " got " + s);
            } else if (!(s.getBlock() instanceof CapitalPartBlock) || !CapitalPartBlock.isOwnedBy(s,cell,westNorth)) {
                problem.accept("capital helper at " + cell.toShortString() + " must resolve to " + westNorth.toShortString() + " got " + s);
            }
        }
        for (int dy=0; dy<4; dy++) for (int dx=0; dx<2; dx++) for (int dz=0; dz<2; dz++) {
            var p = column.offset(dx,dy,dz);
            var dest = transform.apply(p);
            var actual = world.getBlockState(dest);
            if (actual != states.get(p).rotate(rotation))
                problem.accept("column cell mismatch at " + dest.toShortString() + " got " + actual);
            if (DoubleCircularColumnBlock.selectionCells(world, dest).isEmpty())
                problem.accept("column selection empty at " + dest.toShortString());
        }
        if (!(world.getBlockEntity(transform.apply(basin)) instanceof FountainBasinBlockEntity be)
                || be.bowlCount() != 2 || be.plinthState() == null || be.plinthState().getBlock() != plinth.getBlock())
            problem.accept("fountain plinth/bowl NBT failed at " + transform.apply(basin).toShortString());
        for (var entry : states.entrySet()) {
            if (!(entry.getValue().getBlock() instanceof FountainBasinPartBlock)) continue;
            var cell = transform.apply(entry.getKey());
            var expectedOwner = transform.apply(fountainOwner(entry.getKey()));
            if (!expectedOwner.equals(FountainBasinPartBlock.resolveAnchorPos(world,cell,world.getBlockState(cell))))
                problem.accept("fountain edge ownership failed at " + cell.toShortString());
        }
        for (var anchor : java.util.List.of(wetLouterion,dryLouterion))
            if (world.getBlockState(transform.apply(anchor)) != states.get(anchor))
                problem.accept("Large Louterion size/water changed at " + transform.apply(anchor).toShortString());
        var bottom = transform.apply(glaux);
        for (var pos : java.util.List.of(glaux, glaux.above()))
            if (world.getBlockState(transform.apply(pos)) != states.get(pos).rotate(rotation))
                problem.accept("Glaux two-half facing mismatch at " + transform.apply(pos).toShortString());
        if (!(world.getBlockEntity(bottom) instanceof GlauxBlockEntity) || world.getBlockEntity(bottom.above()) != null)
            problem.accept("Glaux lower-half block entity mismatch at " + bottom.toShortString());
        try { AuthoredSettingsFixture.verify(world, transform.apply(authored), rotation); }
        catch (AssertionError e) { problem.accept("authored settings " + e.getMessage()); }
        CornicePickFixture.verify(world, transform.apply(cornice), rotation, problem);
    }

    void verifyUndo(ServerLevel world, Function<BlockPos,BlockPos> transform, Consumer<String> problem) {
        if (world.getBlockEntity(transform.apply(cornice)) != null) problem.accept("Undo left cornice contents at the destination");
        if (world.getBlockEntity(transform.apply(basin)) != null) problem.accept("undo left fountain NBT at destination");
        try { AuthoredSettingsFixture.verifyPrior(world, transform.apply(authored), Rotation.CLOCKWISE_90); }
        catch (AssertionError e) { problem.accept("undo authored settings " + e.getMessage()); }
    }

    void seedPrior(ServerLevel world, Function<BlockPos,BlockPos> transform) {
        AuthoredSettingsFixture.seedPrior(world,transform.apply(authored),Rotation.CLOCKWISE_90);
    }

    BlockPos fountainOwner(BlockPos sourcePos) {
        if (wetLouterion.closerThan(sourcePos,3)) return wetLouterion;
        if (dryLouterion.closerThan(sourcePos,3)) return dryLouterion;
        return basin;
    }
}
