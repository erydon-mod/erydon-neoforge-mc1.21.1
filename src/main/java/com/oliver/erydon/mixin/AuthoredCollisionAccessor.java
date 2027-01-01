package com.oliver.erydon.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Invoke the virtual block method before state movement and cache hooks run. */
@Mixin(BlockBehaviour.class)
public interface AuthoredCollisionAccessor {
    @Invoker("getCollisionShape")
    VoxelShape erydon$authoredCollision(BlockState state, BlockGetter view, BlockPos pos, CollisionContext context);
}
