package com.oliver.erydon.network;

import com.oliver.erydon.ErydonConfig;
import io.netty.buffer.Unpooled;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SettingsPayloadTest {
    private final FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
    private final ErydonConfig.ServerSnapshot settings = new ErydonConfig.ServerSnapshot(
            15, 14, 13, 12, 11, 10, true, false, true, 8, 64);

    @AfterEach
    void releaseBuffer() {
        buffer.release();
    }

    @Test
    void protocolTwoRetainsTheWireLayoutAndNonces() {
        var request = new ErydonConfigNetworking.Request(256);
        assertEquals("erydon:server_config_request", request.type().id().toString());
        ErydonConfigNetworking.Request.CODEC.encode(buffer, request);
        assertEquals(request, ErydonConfigNetworking.Request.CODEC.decode(buffer));

        var update = new ErydonConfigNetworking.Update(7, ErydonConfigNetworking.UPDATE_WALL_LIGHT_LEVEL, settings);
        assertEquals("erydon:server_config_update", update.type().id().toString());
        buffer.clear();
        ErydonConfigNetworking.Update.CODEC.encode(buffer, update);
        byte[] encoded = new byte[buffer.readableBytes()];
        buffer.getBytes(0, encoded);
        assertArrayEquals(new byte[] {7, 2, 2, 15, 14, 13, 12, 11, 10, 1, 0, 1, 8, 64}, encoded);
        assertEquals(update, ErydonConfigNetworking.Update.CODEC.decode(buffer));

        for (var result : ErydonConfigNetworking.Result.values()) {
            var sync = new ErydonConfigNetworking.Sync(settings, true, result, 256);
            assertEquals("erydon:server_config_sync", sync.type().id().toString());
            ErydonConfigNetworking.Sync.CODEC.encode(buffer, sync);
            assertEquals(sync, ErydonConfigNetworking.Sync.CODEC.decode(buffer));
        }
        assertFalse(buffer.isReadable());
    }

    @Test
    void malformedInputsReachTheExistingRejectionPaths() {
        buffer.writeVarInt(55);
        buffer.writeVarInt(1);
        buffer.writeVarInt(999);
        var update = ErydonConfigNetworking.Update.CODEC.decode(buffer);
        assertEquals(55, update.nonce());
        assertNull(update.snapshot());

        buffer.writeVarInt(17);
        buffer.writeByte(0);
        assertTrue(ErydonConfigNetworking.Request.CODEC.decode(buffer).trailingData());
        assertFalse(buffer.isReadable());

        var sync = new ErydonConfigNetworking.Sync(settings, false, ErydonConfigNetworking.Result.SYNCED, 17);
        ErydonConfigNetworking.Sync.CODEC.encode(buffer, sync);
        buffer.writeByte(1);
        assertNull(ErydonConfigNetworking.Sync.CODEC.decode(buffer).snapshot());
        assertFalse(buffer.isReadable());
    }

    @Test
    void authoredLayoutsKeepUnsignedValuesAndBoundTheBatch() {
        var dimension = ResourceLocation.fromNamespaceAndPath("minecraft", "overworld");
        var update = new AuthoredSettingsNetworking.Update(dimension,
                new long[] {-1, Long.MIN_VALUE, 0}, new int[] {65535, 32768, 0});
        assertEquals("erydon:authored_block_settings", update.type().id().toString());
        AuthoredSettingsNetworking.Update.CODEC.encode(buffer, update);
        var decoded = AuthoredSettingsNetworking.Update.CODEC.decode(buffer);
        assertEquals(dimension, decoded.dimension());
        assertArrayEquals(update.positions(), decoded.positions());
        assertArrayEquals(update.values(), decoded.values());

        buffer.writeResourceLocation(dimension);
        buffer.writeVarInt(AuthoredSettingsNetworking.MAX_ENTRIES + 1);
        buffer.writeLong(0);
        assertEquals(0, AuthoredSettingsNetworking.Update.CODEC.decode(buffer).positions().length);
        assertFalse(buffer.isReadable());
    }
}
