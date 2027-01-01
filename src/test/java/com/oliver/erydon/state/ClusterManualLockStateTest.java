package com.oliver.erydon.state;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClusterManualLockStateTest {
    @Test
    void publishedPositionDataIsIndexedWithoutChangingItsSaveFormat() {
        BlockPos column = new BlockPos(-17, 80, 15);
        BlockPos wall = new BlockPos(-16, 48, 16);
        CompoundTag locks = new CompoundTag();
        locks.putLongArray("column", new long[]{column.asLong()});
        CompoundTag spacing = new CompoundTag();
        spacing.putLongArray("positions", new long[]{wall.asLong()});
        spacing.putIntArray("values", new int[]{5});
        CompoundTag numbers = new CompoundTag();
        numbers.put("georgian_wall_corner_spacing", spacing);
        CompoundTag saved = new CompoundTag();
        saved.put("locks", locks);
        saved.put("int_values", numbers);

        ClusterManualLockState loaded = ClusterManualLockState.fromNbt(saved);
        assertTrue(loaded.authoredInChunk(ChunkPos.asLong(-2, 0)).contains(column.asLong()));
        assertTrue(loaded.authoredInChunk(ChunkPos.asLong(-1, 1)).contains(wall.asLong()));
        assertTrue(loaded.authoredInChunk(ChunkPos.asLong(-1, 0)).isEmpty());
        assertTrue(loaded.changedByChunk().isEmpty());
        assertTrue(loaded.isLocked("column", column));
        assertEquals(5, loaded.getIntInternal("georgian_wall_corner_spacing", wall));
        assertEquals(saved, loaded.save(new CompoundTag(), net.minecraft.core.RegistryAccess.EMPTY));
    }
}
