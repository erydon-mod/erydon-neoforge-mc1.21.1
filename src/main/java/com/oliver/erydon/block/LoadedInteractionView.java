package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.chunk.LevelChunk;

/** A synchronous shape query can inspect already available neighbours, even when another mod
 * reads the supplied view from inside getCollisionShape. Never request or wait for a chunk. */
public final class LoadedInteractionView implements BlockGetter {
    private final ServerLevel world;
    private int chunkX;
    private int chunkZ;
    private boolean lookedUp;
    private LevelChunk chunk;
    private final boolean trackMissing;
    private boolean incomplete;

    private LoadedInteractionView(ServerLevel world, boolean trackMissing) {
        this.world = world;
        this.trackMissing = trackMissing;
    }

    public static BlockGetter of(BlockGetter view) {
        if (!(view instanceof ServerLevel world)) return view;
        return world.getServer().isSameThread() ? new LoadedInteractionView(world, false) : EmptyBlockGetter.INSTANCE;
    }

    /** Server-thread mutation decisions must distinguish unavailable data from real air. */
    static LoadedInteractionView tracking(ServerLevel world) { return new LoadedInteractionView(world, true); }
    boolean incomplete() { return incomplete; }
    boolean ready(int x, int z) { return chunk(x, z) != null; }

    private LevelChunk chunk(BlockPos pos) {
        return chunk(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private LevelChunk chunk(int x, int z) {
        if (!lookedUp || x != chunkX || z != chunkZ) {
            chunk = world.getChunkSource().getChunkNow(x, z);
            chunkX = x;
            chunkZ = z;
            lookedUp = true;
            if (chunk == null && trackMissing) incomplete = true;
        }
        return chunk;
    }

    @Override public BlockState getBlockState(BlockPos pos) {
        LevelChunk ready = chunk(pos);
        return ready == null ? Blocks.AIR.defaultBlockState() : ready.getBlockState(pos);
    }

    @Override public FluidState getFluidState(BlockPos pos) {
        LevelChunk ready = chunk(pos);
        return ready == null ? Fluids.EMPTY.defaultFluidState() : ready.getFluidState(pos);
    }

    @Override public BlockEntity getBlockEntity(BlockPos pos) {
        LevelChunk ready = chunk(pos);
        return ready == null ? null : ready.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
    }

    @Override public int getMinBuildHeight() { return world.getMinBuildHeight(); }
    @Override public int getHeight() { return world.getHeight(); }
}
