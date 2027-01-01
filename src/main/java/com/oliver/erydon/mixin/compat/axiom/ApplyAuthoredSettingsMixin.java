package com.oliver.erydon.mixin.compat.axiom;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.erydon.compat.axiom.AxiomAuthoredSettings;
import it.unimi.dsi.fastutil.shorts.Short2ObjectMap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "com.moulberry.axiom.packets.AxiomServerboundSetBuffer")
abstract class ApplyAuthoredSettingsMixin {
    @WrapOperation(method = "applyBlockBufferServer", remap = false, at = @At(value = "INVOKE", remap = true,
            target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;"))
    private static BlockState erydon$applyControls(LevelChunkSection section, int x, int y, int z, BlockState next, boolean lock,
                                                   Operation<BlockState> original, @Local(argsOnly = true) ServerLevel world,
                                                   @Local(name = "blockEntityChunkMap") Short2ObjectMap<?> editableData,
                                                   @Local(name = "bx") int bx, @Local(name = "by") int by, @Local(name = "bz") int bz) {
        BlockState old = original.call(section, x, y, z, next, lock);
        AxiomAuthoredSettings.edited(world, bx, by, bz, old, next, editableData, (short)(x | y << 4 | z << 8), null);
        return old;
    }
}
