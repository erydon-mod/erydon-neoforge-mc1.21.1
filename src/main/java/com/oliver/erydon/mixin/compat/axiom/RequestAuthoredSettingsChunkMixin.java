package com.oliver.erydon.mixin.compat.axiom;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.oliver.erydon.compat.axiom.AxiomAuthoredSettings;
import com.oliver.erydon.state.AuthoredBlockSettings;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.HolderLookup;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import java.util.function.Predicate;

@Pseudo
@Mixin(targets = "com.moulberry.axiom.packets.AxiomServerboundRequestChunkData$RequestChunkDataChunkProcessHandler")
abstract class RequestAuthoredSettingsChunkMixin {
    @Unique
    private CompoundTag erydon$authoredTag;

    @Shadow(remap = false)
    private void sendBlockEntity(ServerPlayer player, long now, BlockEntity entity) {
        throw new AssertionError();
    }

    // Axiom reaches this section scan only after approving the NBT request.
    @WrapOperation(method = "processChunk", remap = false,
            at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;maybeHas(Ljava/util/function/Predicate;)Z"))
    private boolean erydon$scanSectionsWithAuthoredControls(LevelChunkSection section, Predicate<BlockState> hasData,
                                                          Operation<Boolean> original) {
        return original.call(section, hasData.or(state -> AuthoredBlockSettings.supports(state.getBlock())));
    }

    @WrapOperation(method = "processChunk", remap = false,
            at = @At(value = "INVOKE", remap = true, target = "Lnet/minecraft/world/level/block/state/BlockState;hasBlockEntity()Z"))
    private boolean erydon$visitAuthoredControls(BlockState state, Operation<Boolean> original) {
        return original.call(state) || AuthoredBlockSettings.supports(state.getBlock());
    }

    // Both the requested positions and the section scan use this loaded chunk lookup.
    @WrapOperation(method = "processChunk", remap = false, require = 2,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/chunk/LevelChunk;getBlockEntity(Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/chunk/LevelChunk$EntityCreationType;)Lnet/minecraft/world/level/block/entity/BlockEntity;"))
    private BlockEntity erydon$sendAuthoredControls(LevelChunk chunk, BlockPos pos, LevelChunk.EntityCreationType creation,
                                                    Operation<BlockEntity> original,
                                                    @Local(argsOnly = true) ServerPlayer player,
                                                    @Local(argsOnly = true) long now) {
        BlockEntity entity = original.call(chunk, pos, creation);
        if (entity != null || !(chunk.getLevel() instanceof ServerLevel world)) return entity;

        CompoundTag tag = AxiomAuthoredSettings.envelope(world, pos, chunk.getBlockState(pos));
        if (tag != null) {
            erydon$authoredTag = tag;
            try {
                sendBlockEntity(player, now, null);
            } finally {
                erydon$authoredTag = null;
            }
        }
        return null;
    }

    @WrapOperation(method = "sendBlockEntity", remap = false,
            at = @At(value = "INVOKE", remap = true,
                    target = "Lnet/minecraft/world/level/block/entity/BlockEntity;saveWithoutMetadata(Lnet/minecraft/core/HolderLookup$Provider;)Lnet/minecraft/nbt/CompoundTag;"))
    private CompoundTag erydon$writeAuthoredControls(BlockEntity entity, HolderLookup.Provider registries,
                                                     Operation<CompoundTag> original) {
        return entity == null && erydon$authoredTag != null ? erydon$authoredTag : original.call(entity, registries);
    }
}
