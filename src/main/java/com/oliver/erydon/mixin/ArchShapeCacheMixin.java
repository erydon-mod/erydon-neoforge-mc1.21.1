package com.oliver.erydon.mixin;

import com.oliver.erydon.state.ArchShapeCaches;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class ArchShapeCacheMixin {
    @Coerce
    @Redirect(method = "initCache", at = @At(value = "NEW",
            target = "net/minecraft/world/level/block/state/BlockBehaviour$BlockStateBase$Cache"))
    private Object erydon$shareArchGeometry(BlockState state) {
        return ArchShapeCaches.create(state);
    }
}
