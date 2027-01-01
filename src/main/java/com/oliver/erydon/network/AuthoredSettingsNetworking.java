package com.oliver.erydon.network;

import com.oliver.erydon.state.AuthoredBlockSettings;
import com.oliver.erydon.state.ClusterManualLockState;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSet;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.Collection;
import java.util.List;

public final class AuthoredSettingsNetworking {
    public static final CustomPacketPayload.Type<Update> UPDATE =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath("erydon", "authored_block_settings"));
    public static final int MAX_ENTRIES = 4096;

    private AuthoredSettingsNetworking() {}

    public record Update(ResourceLocation dimension, long[] positions, int[] values) implements CustomPacketPayload {
        static final StreamCodec<FriendlyByteBuf, Update> CODEC = StreamCodec.ofMember(Update::write, Update::read);

        @Override
        public Type<Update> type() {
            return UPDATE;
        }

        private void write(FriendlyByteBuf buf) {
            buf.writeResourceLocation(dimension);
            buf.writeVarInt(positions.length);
            for (int i = 0; i < positions.length; i++) {
                buf.writeLong(positions[i]);
                buf.writeShort(values[i]);
            }
        }

        private static Update read(FriendlyByteBuf buf) {
            ResourceLocation dimension = buf.readResourceLocation();
            int count = buf.readVarInt();
            if (count < 0 || count > MAX_ENTRIES || buf.readableBytes() != count * (Long.BYTES + Short.BYTES)) {
                buf.skipBytes(buf.readableBytes());
                return new Update(dimension, new long[0], new int[0]);
            }
            long[] positions = new long[count];
            int[] values = new int[count];
            for (int i = 0; i < count; i++) {
                positions[i] = buf.readLong();
                values[i] = buf.readUnsignedShort();
            }
            return new Update(dimension, positions, values);
        }
    }

    public static void register() {
        PayloadTypeRegistry.playS2C().register(UPDATE, Update.CODEC);
        ServerTickEvents.END_WORLD_TICK.register(world -> {
            var changes = ClusterManualLockState.get(world).changedByChunk();
            for (Long2ObjectMap.Entry<LongSet> entry : changes.long2ObjectEntrySet()) {
                send(world, entry.getValue(), PlayerLookup.tracking(world, new ChunkPos(entry.getLongKey())));
            }
            changes.clear();
        });
    }

    public static void onChunkSent(ServerPlayer player, ChunkPos chunk) {
        ServerLevel world = player.serverLevel();
        send(world, ClusterManualLockState.get(world).authoredInChunk(chunk.toLong()), List.of(player));
    }

    private static void send(ServerLevel world, LongSet positions, Collection<ServerPlayer> players) {
        if (positions.isEmpty() || players.isEmpty()) return;
        List<ServerPlayer> receivers = players.stream()
                .filter(player -> ServerPlayNetworking.canSend(player, UPDATE)).toList();
        if (receivers.isEmpty()) return;
        LongIterator it = positions.iterator();
        int remaining = positions.size();
        while (remaining > 0) {
            int count = Math.min(MAX_ENTRIES, remaining);
            long[] batch = new long[count];
            int[] values = new int[count];
            for (int i = 0; i < count; i++) {
                batch[i] = it.nextLong();
                values[i] = AuthoredBlockSettings.packed(world, BlockPos.of(batch[i])) & 0xffff;
            }
            Update update = new Update(world.dimension().location(), batch, values);
            receivers.forEach(player -> ServerPlayNetworking.send(player, update));
            remaining -= count;
        }
    }
}
