package com.oliver.erydon.options;

import com.oliver.erydon.block.*;
import com.oliver.erydon.util.ClusterRecalcSafety;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.InteractionHand;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Only expose settings a player can change without assigning structural roles by hand. */
public final class OptionPolicy {
    private OptionPolicy() {}

    public static BlockPos anchor(BlockGetter world, BlockPos pos) {
        BlockState state = world.getBlockState(pos);
        if (state.getBlock() instanceof DoubleCircularColumnBlock) {
            var corner = pos.offset(-state.getValue(DoubleCircularColumnBlock.X), 0, -state.getValue(DoubleCircularColumnBlock.Z));
            if (world instanceof Level level && !level.hasChunkAt(corner)) return pos;
            var root = world.getBlockState(corner);
            if (root.is(state.getBlock()) && root.getValue(DoubleCircularColumnBlock.X) == 0
                    && root.getValue(DoubleCircularColumnBlock.Z) == 0) return corner;
        }
        if (state.getBlock() instanceof LightPendantBlock) {
            while (pos.getY() > world.getMinBuildHeight() && world.getBlockState(pos.below()).is(state.getBlock()))
                pos = pos.below();
        }
        return pos;
    }

    public static List<Property<?>> controls(BlockGetter world, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        if (block instanceof WindowArchBlock)
            return List.of(WindowArchBlock.GLASS, WindowArchBlock.SILL_ENABLED, WindowArchBlock.OPEN);
        if (block instanceof WindowFrenchGeorgianBlock || block instanceof WindowGothicBlock)
            return List.of(WindowArchBlock.GLASS, WindowFrenchGeorgianBlock.SILL_SIDE, WindowArchBlock.OPEN);
        if (block instanceof DoubleCircularColumnBlock) return List.of(ColumnBlock.CAPITAL, ColumnBlock.BASE);
        if (block instanceof ColumnBlock) {
            var family = ColumnComponents.family(state);
            if (state.getValue(ColumnBlock.PART) == ColumnBlock.ColumnPart.PLINTH)
                return List.of(ColumnComponents.turnsTogether(state) ? ColumnBlock.CAPITAL_ORIENTATION : ColumnBlock.BASE_ORIENTATION);
            if (family == ColumnComponents.Family.GOTHIC)
                return List.of(ColumnBlock.CAPITAL, ColumnBlock.CAPITAL_ORIENTATION);
            if (family == ColumnComponents.Family.SQUARE)
                return List.of(ColumnBlock.CAPITAL, ColumnBlock.BASE, ColumnBlock.CAPITAL_ORIENTATION);
            return state.getValue(ColumnBlock.CAPITAL).hasCapital()
                    ? List.of(ColumnBlock.CAPITAL, ColumnBlock.BASE, ColumnBlock.CAPITAL_ORIENTATION, ColumnBlock.BASE_ORIENTATION)
                    : List.of(ColumnBlock.CAPITAL, ColumnBlock.BASE, ColumnBlock.BASE_ORIENTATION);
        }
        if (block instanceof LightPendantBlock) return List.of(LightBlock.LIT, LightBlock.FRAME, LightPendantBlock.BODY);
        if (block instanceof WallLightBlock) return List.of(LightBlock.LIT, LightBlock.STYLE, LightBlock.FRAME);
        if (block instanceof LightBlock) return List.of(LightBlock.LIT, LightBlock.FRAME);
        if (block instanceof CoverBlock) return List.of(CoverBlock.LIGHT, CoverBlock.FINISH, CoverBlock.SIZE);
        if (block instanceof CeilingBlock) return List.of(CeilingBlock.LIGHT, CeilingBlock.FINISH);
        if (block instanceof OilBurnerBlock) return List.of(OilBurnerBlock.OFFSET, OilBurnerBlock.FACING);
        if (block instanceof SlopeVerticalLayerBlock)
            return List.of(SlopeVerticalLayerBlock.FIRST_LAYERS, SlopeVerticalLayerBlock.SECOND_LAYERS);
        if (block instanceof StackableLayer && state.hasProperty(BlockStateProperties.LAYERS)) return List.of(BlockStateProperties.LAYERS);
        return List.of();
    }

    public static List<BlockState> choices(BlockGetter world, BlockPos pos, BlockState state, Property<?> property) {
        if (!controls(world, pos, state).contains(property)) return List.of();
        if (property == ColumnBlock.CAPITAL && state.getBlock() instanceof ColumnBlock) {
            var family = ColumnComponents.family(state);
            var visible = new ArrayList<BlockState>();
            var seen = new java.util.HashSet<String>();
            String current = ColumnComponents.capitalSuffix(state.getValue(ColumnBlock.CAPITAL), family);
            for (var capital : ColumnBlock.CapitalStyle.values()) {
                String suffix = ColumnComponents.capitalSuffix(capital, family);
                // Retain a saved alias as the representative of its actual model.
                if (seen.add(suffix)) visible.add(suffix.equals(current) ? state : state.setValue(ColumnBlock.CAPITAL, capital));
            }
            return List.copyOf(visible);
        }
        var values = Options.values(state, property);
        if (state.getBlock() instanceof SlopeVerticalLayerBlock) {
            return values.stream().filter(v -> {
                int sum = v.getValue(SlopeVerticalLayerBlock.FIRST_LAYERS) + v.getValue(SlopeVerticalLayerBlock.SECOND_LAYERS);
                return sum > 0 && (sum < 16 || !v.getValue(BlockStateProperties.WATERLOGGED));
            }).toList();
        }
        return values;
    }

    public static BlockState cycle(BlockGetter world, BlockPos pos, BlockState state, Property<?> property, boolean reverse) {
        var values = choices(world, pos, state, property);
        int index = values.indexOf(state);
        return index < 0 ? state : values.get(Math.floorMod(index + (reverse ? -1 : 1), values.size()));
    }

    /** Let the off hand place its matching item when the primary hand is empty. */
    public static boolean primary(BlockState state, Player player, InteractionHand hand) {
        if (hand != InteractionHand.MAIN_HAND || player.isShiftKeyDown()) return false;
        var held = player.getItemInHand(hand);
        return Options.primary(state, held) && (!held.isEmpty() || Options.primary(state, player.getItemInHand(InteractionHand.OFF_HAND)));
    }

    public static boolean apply(ServerPlayer player, BlockPos pos, BlockState expected, BlockState desired) {
        var world = player.serverLevel();
        if (!editable(player, pos) || world.getBlockState(pos) != expected || !desired.is(expected.getBlock())
                || expected == desired) return false;
        var block = expected.getBlock();
        return ClusterRecalcSafety.run(world, () -> {
            if (block instanceof ColumnBlock column) return column.applyOptions(player, pos, expected, desired);
            if (block instanceof DoubleCircularColumnBlock wide) return wide.applyOptions(player, pos, expected, desired);
            if (block instanceof LightPendantBlock pendant) return pendant.applyOptions(player, pos, desired);
            if (block instanceof LightBlock lamp) return lamp.applyOptions(player, pos, expected, desired);
            if (block instanceof WindowArchBlock arch) return arch.applyOptions(player, pos, expected, desired);
            if (block instanceof WindowFrenchGeorgianBlock french) return french.applyOptions(player, pos, desired);
            if (block instanceof WindowGothicBlock gothic) return gothic.applyOptions(player, pos, desired);
            if (!(block instanceof CeilingBlock || block instanceof CoverBlock || block instanceof OilBurnerBlock
                    || block instanceof StackableLayer)) return false;
            return world.setBlock(pos, desired, Block.UPDATE_ALL);
        });
    }

    public static boolean editable(ServerPlayer player, BlockPos pos) {
        var world = player.serverLevel();
        return player.mayBuild() && !world.isOutsideBuildHeight(pos) && world.hasChunkAt(pos)
                && world.getWorldBorder().isWithinBounds(pos) && world.mayInteract(player, pos);
    }

    /** Complete every permission and chunk check before writing the first member. */
    public static boolean editable(ServerPlayer player, Set<BlockPos> members) {
        return !members.isEmpty() && ClusterRecalcSafety.unsafeResult(members) == null
                && members.stream().allMatch(p -> editable(player, p));
    }
}
