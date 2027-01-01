package com.oliver.erydon.mixin;

import com.oliver.erydon.state.GeorgianWindowMigration;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.entity.ai.village.poi.PoiManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
abstract class GeorgianWindowChunkMixin {
    // The decoded chunk identifies the actual block. The original section NBT
    // still distinguishes old palette entries collapsed by the compact codec.
    @Inject(method = "read", at = @At("RETURN"), require = 1)
    private static void erydon$restoreLockedWindows(ServerLevel world, PoiManager poi,
                                                    net.minecraft.world.level.chunk.storage.RegionStorageInfo storage, ChunkPos pos, CompoundTag nbt,
                                                    CallbackInfoReturnable<ProtoChunk> result) {
        GeorgianWindowMigration.capture(world, pos, nbt, result.getReturnValue());
    }
}
