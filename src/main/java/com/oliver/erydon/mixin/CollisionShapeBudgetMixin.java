package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.block.CollisionShapeBudget;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.phys.shapes.Shapes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(BlockBehaviour.BlockStateBase.class)
abstract class CollisionShapeBudgetMixin {
    // The two-argument overload can return vanilla's cached shape directly.
    @ModifyReturnValue(method = {
            "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;",
            "getCollisionShape(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;"
    }, at = @At("RETURN"))
    private VoxelShape erydon$limitCollision(VoxelShape shape) {
        if (shape == Shapes.empty() || shape == Shapes.block()) return shape;
        BlockState state = (BlockState) (Object) this;
        if (!Erydon.MOD_ID.equals(BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace())) return shape;
        return CollisionShapeBudget.limit(shape);
    }
}
