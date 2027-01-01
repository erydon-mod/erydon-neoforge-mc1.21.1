package com.oliver.erydon.item;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.DoubleCircularColumnBlock;
import com.oliver.erydon.block.EktabronBlock;
import com.oliver.erydon.block.EktabronLayout;
import com.oliver.erydon.block.LayerMultifaceBlock;
import com.oliver.erydon.block.StairsSpiralLargeBlock;
import com.oliver.erydon.state.AuthoredBlockSettings;
import com.oliver.erydon.util.BlockStateTagHelper;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;

public final class PickedBlockProperties {
    private static final String SETTINGS = "erydon:authored_settings";
    private static final String COPIED_FACES = "erydon:copied_faces";
    private static final String DIAMETER = "erydon:ektabron_diameter";

    private PickedBlockProperties() { }

    public static boolean owns(BlockState state) {
        return Erydon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace());
    }

    public static ItemStack stackFor(BlockGetter world, BlockPos pos, BlockState state, boolean copy) {
        ItemStack stack = new ItemStack(state.getBlock());
        if (!copy || stack.isEmpty()) return stack;
        BlockItemStateProperties properties = BlockItemStateProperties.EMPTY;
        for (Property<?> property : state.getProperties()) {
            if (canPlace(state.getBlock(), property)) properties = properties.with(property, state);
        }
        if (!properties.isEmpty()) stack.set(DataComponents.BLOCK_STATE, properties);
        if (state.getBlock() instanceof LayerMultifaceBlock) CustomData.update(DataComponents.CUSTOM_DATA, stack, nbt -> nbt.putBoolean(COPIED_FACES, true));
        if (state.getBlock() instanceof EktabronBlock) {
            CustomData.update(DataComponents.CUSTOM_DATA, stack, nbt -> nbt.putByte(DIAMETER, (byte) EktabronLayout.part(state.getValue(EktabronBlock.PART)).diameter()));
        }
        CompoundTag settings = AuthoredBlockSettings.capture(world, pos, state);
        if (settings != null) CustomData.update(DataComponents.CUSTOM_DATA, stack, nbt -> nbt.put(SETTINGS, settings));
        return stack;
    }

    // These coordinates belong to the structure assembled at the destination.
    private static boolean canPlace(Block block, Property<?> property) {
        if (block instanceof DoubleCircularColumnBlock) return property != DoubleCircularColumnBlock.X
                && property != DoubleCircularColumnBlock.Z && property != DoubleCircularColumnBlock.SECTION;
        if (block instanceof EktabronBlock) return property != EktabronBlock.PART && property != EktabronBlock.SECTION;
        return !(block instanceof StairsSpiralLargeBlock) || property != StairsSpiralLargeBlock.PART;
    }


    public static boolean copiedFaces(ItemStack stack) {
        return BlockStateTagHelper.customData(stack).getBoolean(COPIED_FACES);
    }

    public static int ektabronDiameter(ItemStack stack) {
        return BlockStateTagHelper.customData(stack).getByte(DIAMETER);
    }

    public static void restoreSettings(ServerLevel world, BlockPos pos, ItemStack stack) {
        CompoundTag nbt = BlockStateTagHelper.customData(stack);
        if (nbt == null || !nbt.contains(SETTINGS, Tag.TAG_COMPOUND)) return;
        BlockState placed = world.getBlockState(pos);
        if (!(stack.getItem() instanceof BlockItem item) || !placed.is(item.getBlock()) || !owns(placed)) return;
        BlockState picked = BlockStateTagHelper.applyBlockStateTag(placed, stack);
        // Several families settle their shape in onPlaced. Install the copied lock
        // before exposing the selected shape to neighbours, including in Axiom.
        AuthoredBlockSettings.apply(world, pos, picked, nbt.getCompound(SETTINGS));
        if (picked != placed) world.setBlock(pos, picked, Block.UPDATE_ALL);
    }
}
