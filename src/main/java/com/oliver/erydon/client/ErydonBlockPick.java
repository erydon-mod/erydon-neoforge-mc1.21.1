package com.oliver.erydon.client;

import com.oliver.erydon.block.CorniceAssembly;
import com.oliver.erydon.block.CorniceAssemblyBlock;
import com.oliver.erydon.item.PickedBlockProperties;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.Nullable;

public final class ErydonBlockPick {
    private ErydonBlockPick() { }

    public static ItemStack pick(BlockGetter world, BlockPos pos, BlockState state, boolean copy) {
        if (state.getBlock() instanceof CorniceAssemblyBlock) {
            var player = Minecraft.getInstance().player;
            if (player == null) return ItemStack.EMPTY;
            Vec3 start = player.getEyePosition();
            state = cornicePart(world, pos, start, player.getViewVector(1));
            if (state == null) return ItemStack.EMPTY;
        }
        return PickedBlockProperties.stackFor(world, pos, state, copy);
    }

    public static @Nullable BlockState cornicePart(BlockGetter world, BlockPos pos, Vec3 start, Vec3 direction) {
        double reach = start.distanceTo(Vec3.atCenterOf(pos)) + 2;
        int index = CorniceAssembly.partIndexAt(world, pos, start, start.add(direction.normalize().scale(reach)));
        return index < 0 ? null : CorniceAssembly.contents(world, pos).parts().get(index);
    }
}
