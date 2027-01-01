package com.oliver.erydon.state;

import com.oliver.erydon.block.WindowFrenchGeorgianBlock;
import com.oliver.erydon.block.WindowFrenchGeorgianBlock.Piece;
import com.oliver.erydon.migration.ErydonIdMigration;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.ListTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.ProtoChunk;

import java.util.function.Function;

/** Recover only manually authored rows from pre-compact 1.20.1 chunk palettes. */
public final class GeorgianWindowMigration {
    private static final Piece[] PIECES = Piece.values();

    private GeorgianWindowMigration() {}

    public static void capture(ServerLevel world, ChunkPos pos, CompoundTag nbt, ProtoChunk chunk) {
        // Vanilla decodes on the server executor. Keep persistent-state access
        // confined to it even when a mod has moved decoding to a worker.
        if (!world.getServer().isSameThread()) {
            world.getServer().execute(() -> capture(world, pos, nbt, chunk));
            return;
        }
        ClusterManualLockState locks = ClusterManualLockState.get(world);
        if (!locks.hasGeorgianLocks()) return;
        capture(locks, pos, nbt, chunk::getBlockState);
    }

    public static void capture(ClusterManualLockState locks, ChunkPos pos, CompoundTag nbt,
                               Function<BlockPos, BlockState> decoded) {
        var positions = locks.authoredInChunk(pos.toLong());
        if (positions.isEmpty()) return;
        ListTag sections = nbt.getList("sections", Tag.TAG_COMPOUND);
        var entries = positions.iterator();
        while (entries.hasNext()) {
            BlockPos at = BlockPos.of(entries.nextLong());
            // Already migrated rows are authoritative, including after a partial save.
            if (locks.georgianLayout(at) != 17) continue;
            BlockState state = decoded.apply(at);
            if (!(state.getBlock() instanceof WindowFrenchGeorgianBlock)) continue;
            for (int i = 0; i < sections.size(); i++) {
                CompoundTag section = sections.getCompound(i);
                if (!section.contains("Y", Tag.TAG_ANY_NUMERIC) || section.getByte("Y") != (at.getY() >> 4)) continue;
                int value = read(section.getCompound("block_states"), at, state);
                if (value != 0) locks.rememberGeorgianLayout(at, value);
                break;
            }
        }
    }

    private static int read(CompoundTag states, BlockPos pos, BlockState decoded) {
        ListTag palette = states.getList("palette", Tag.TAG_COMPOUND);
        int count = palette.size();
        if (count < 1 || count > 4096) return 0;
        int index = 0;
        if (count > 1) {
            // 1.20.1 packs X fastest, then Z, then Y. Each long is padded
            // independently, even for the local palette of a global container.
            int bits = Math.max(4, Mth.ceillog2(count));
            int perWord = 64 / bits;
            long[] words = states.getLongArray("data");
            if (words.length != (4096 + perWord - 1) / perWord) return 0;
            int cell = (pos.getY() & 15) << 8 | (pos.getZ() & 15) << 4 | (pos.getX() & 15);
            index = (int) (words[cell / perWord] >>> (cell % perWord * bits)) & ((1 << bits) - 1);
            if (index >= count) return 0;
        }
        CompoundTag entry = palette.getCompound(index);
        CompoundTag properties = entry.getCompound("Properties");
        String piece = properties.getString("piece");
        String sill = properties.getString("sill");
        if (piece.isEmpty() || !("true".equals(sill) || "false".equals(sill))) return 0;
        ResourceLocation old = ResourceLocation.tryParse(entry.getString("Name"));
        ResourceLocation actual = BuiltInRegistries.BLOCK.getKey(decoded.getBlock());
        if (old == null || !actual.getNamespace().equals(old.getNamespace())
                || !actual.getPath().equals(ErydonIdMigration.canonicalPath(old.getPath()))) return 0;
        for (Piece value : PIECES) {
            if (value.getSerializedName().equals(piece)) {
                return WindowFrenchGeorgianBlock.layout(value, "true".equals(sill)).code();
            }
        }
        return 0;
    }
}
