package com.oliver.erydon.axiom;

import com.oliver.daedalon.block.CapitalPartBlock;
import com.oliver.daedalon.block.FountainBasinPartBlock;
import com.oliver.daedalon.block.entity.FountainBasinBlockEntity;
import com.oliver.daedalon.glaux.GlauxBlock;
import com.oliver.daedalon.item.DaedalonBlockPick;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

import java.util.function.Consumer;

final class DaedalonPickChecks {
    private DaedalonPickChecks() {}

    static int verify(ServerLevel world, RegistryCases cases, AuditAssemblies assembly, Consumer<String> problem) {
        int checked = 0;
        for (var entry : cases.samples.entrySet()) {
            var state = entry.getValue();
            // An isolated itemless helper or upper half has no owner. Check their actual paired cells below.
            if (!DaedalonBlockPick.owns(state) || state.getBlock().asItem() == Items.AIR
                    || state.getBlock() instanceof GlauxBlock && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER)
                continue;
            check(world,entry.getKey(),state,problem);
            checked++;
        }
        for (var entry : assembly.states.entrySet()) {
            var cell = entry.getKey();
            var state = entry.getValue();
            if (state.getBlock() instanceof CapitalPartBlock) check(world,cell,world.getBlockState(assembly.capital),problem);
            else if (state.getBlock() instanceof FountainBasinPartBlock)
                check(world,cell,world.getBlockState(assembly.fountainOwner(cell)),problem);
            else if (state.getBlock() instanceof GlauxBlock) check(world,cell,world.getBlockState(assembly.glaux),problem);
            else continue;
            checked++;
        }
        var base = assembly.capital.offset(32,0,38);
        var clickedCapital = assembly.capital.offset(1,1,1);
        var cap = DaedalonBlockPick.pick(world,clickedCapital,world.getBlockState(clickedCapital),true);
        var capital = world.getBlockState(assembly.capital);
        // A capital can overlap construction. Only empty footprint cells get helpers.
        clear(world,base);
        var obstacle = base.offset(1,1,1);
        world.setBlockAndUpdate(obstacle,Blocks.OBSIDIAN.defaultBlockState());
        if (!place(world, base, cap) || !matchesCapitalFootprint(world, base, capital, obstacle))
            problem.accept("picked capital did not fill its free helper cells and preserve the occupied cell");
        clear(world,base);
        if (!place(world, base, cap) || !matchesCapitalFootprint(world, base, capital, null))
            problem.accept("picked capital did not place all its helpers from a helper-cell click");
        var owlAt = base.offset(4,0,0);
        clear(world,owlAt);
        var owlHit = assembly.glaux.above();
        var owl = DaedalonBlockPick.pick(world,owlHit,world.getBlockState(owlHit),true);
        if (!place(world,owlAt,owl) || world.getBlockState(owlAt) != world.getBlockState(assembly.glaux)
                || world.getBlockState(owlAt.above()) != world.getBlockState(owlHit))
            problem.accept("property-picked Glaux upper half did not place the complete ornament");
        var fountainAt=base.offset(9,0,0);
        clear(world,fountainAt);
        var fountain = DaedalonBlockPick.pick(world,assembly.basin,world.getBlockState(assembly.basin),true);
        if (!place(world,fountainAt,fountain) || !(world.getBlockEntity(fountainAt) instanceof FountainBasinBlockEntity entity)
                || entity.plinthState()==null || entity.bowlCount()!=2)
            problem.accept("property-picked fountain lost the plinth or bowl count on placement");
        return checked;
    }

    private static boolean matchesCapitalFootprint(ServerLevel world, BlockPos anchor, BlockState capital, BlockPos obstacle) {
        if (world.getBlockState(anchor) != capital) return false;
        for (var cell : BlockPos.betweenClosed(anchor, anchor.offset(1, 1, 1))) {
            if (cell.equals(anchor)) continue;
            var state = world.getBlockState(cell);
            if (cell.equals(obstacle) ? !state.is(Blocks.OBSIDIAN) : !CapitalPartBlock.isOwnedBy(state, cell, anchor))
                return false;
        }
        return true;
    }

    private static void clear(ServerLevel world, BlockPos p) {
        for (var cell : BlockPos.betweenClosed(p.offset(-2,0,-2),p.offset(2,6,2)))
            AxiomRegistryAudit.raw(world,cell,Blocks.AIR.defaultBlockState());
        world.setBlock(p.below(),Blocks.STONE.defaultBlockState(),Block.UPDATE_CLIENTS);
    }

    private static boolean place(ServerLevel world, BlockPos p, ItemStack template) {
        var player = world.players().get(0);
        var stack = template.copy();
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(p),Direction.UP,p.below(),false);
        return stack.getItem() instanceof BlockItem item &&
                item.place(new BlockPlaceContext(player,InteractionHand.MAIN_HAND,stack,hit)).consumesAction();
    }

    private static void check(ServerLevel world,BlockPos p,BlockState owner,Consumer<String> problem) {
        var hit = world.getBlockState(p);
        var plain = DaedalonBlockPick.pick(world,p,hit,false);
        var configured = DaedalonBlockPick.pick(world,p,hit,true);
        if (plain.getItem() != owner.getBlock().asItem() || plain.hasNbt() || configured.getItem() != plain.getItem()) {
            problem.accept("wrong ordinary/configured pick at " + p.toShortString() + " for " + owner);
            return;
        }
        var tag = configured.getSubNbt("BlockStateTag");
        for (var property : owner.getProperties()) {
            if (property == BlockStateProperties.DOUBLE_BLOCK_HALF) continue;
            if (tag == null || !tag.getString(property.getName()).equals(value(owner,property)))
                problem.accept("configured pick lost " + property.getName() + " at " + p.toShortString() + " for " + owner);
        }
    }

    private static <T extends Comparable<T>> String value(BlockState state,Property<T> property) {
        return property.getName(state.getValue(property));
    }
}
