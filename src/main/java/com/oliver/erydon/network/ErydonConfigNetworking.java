package com.oliver.erydon.network;

import com.oliver.erydon.Erydon;
import com.oliver.erydon.ErydonConfig;
import com.oliver.erydon.util.ErydonLightUpdateQueue;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.resources.ResourceLocation;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Server-authoritative transport for Mod Menu gameplay settings. */
public final class ErydonConfigNetworking {
    public static final CustomPacketPayload.Type<Sync> SYNC_PACKET_ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "server_config_sync"));
    public static final CustomPacketPayload.Type<Update> UPDATE_PACKET_ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "server_config_update"));
    public static final CustomPacketPayload.Type<Request> REQUEST_PACKET_ID =
            new CustomPacketPayload.Type<>(ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "server_config_request"));
    public static final int PROTOCOL_VERSION = 2;
    public static final int UPDATE_MODERN_LIGHT_LEVEL = 1;
    public static final int UPDATE_WALL_LIGHT_LEVEL = 1 << 1;
    public static final int UPDATE_PENDANT_LIGHT_LEVEL = 1 << 2;
    public static final int UPDATE_BRAZIER_LIGHT_LEVEL = 1 << 3;
    public static final int UPDATE_OIL_BURNER_LIGHT_LEVEL = 1 << 4;
    public static final int UPDATE_COFFERED_CEILING_LIGHT_LEVEL = 1 << 5;
    public static final int UPDATE_LOADING_SOCIAL = 1 << 6;
    public static final int UPDATE_LOADING_RECALC = 1 << 7;
    public static final int UPDATE_RECALC_SHORT_COMMAND = 1 << 8;
    public static final int UPDATE_RECALC_DEFAULT_RADIUS = 1 << 9;
    public static final int UPDATE_RECALC_MAX_RADIUS = 1 << 10;
    public static final int UPDATE_LIGHT_SETTINGS = UPDATE_MODERN_LIGHT_LEVEL
            | UPDATE_WALL_LIGHT_LEVEL
            | UPDATE_PENDANT_LIGHT_LEVEL
            | UPDATE_BRAZIER_LIGHT_LEVEL
            | UPDATE_OIL_BURNER_LIGHT_LEVEL
            | UPDATE_COFFERED_CEILING_LIGHT_LEVEL;
    public static final int UPDATE_LOADING_MESSAGES = UPDATE_LOADING_SOCIAL | UPDATE_LOADING_RECALC;
    public static final int UPDATE_RECALC_SETTINGS = UPDATE_RECALC_SHORT_COMMAND
            | UPDATE_RECALC_DEFAULT_RADIUS
            | UPDATE_RECALC_MAX_RADIUS;
    private static final int ALL_UPDATE_FIELDS = UPDATE_LIGHT_SETTINGS
            | UPDATE_LOADING_MESSAGES
            | UPDATE_RECALC_SETTINGS;
    private static final long RATE_WINDOW_NANOS = 1_000_000_000L;
    private static final int MAX_PACKETS_PER_WINDOW = 12;
    private static final int MAX_UPDATES_PER_WINDOW = 4;
    private static final Map<UUID, PacketRate> PACKET_RATES = new ConcurrentHashMap<>();
    private static boolean registered;

    private ErydonConfigNetworking() {
    }

    public static synchronized void registerServer() {
        if (registered) {
            return;
        }
        registered = true;

        PayloadTypeRegistry.playS2C().register(SYNC_PACKET_ID, Sync.CODEC);
        PayloadTypeRegistry.playC2S().register(UPDATE_PACKET_ID, Update.CODEC);
        PayloadTypeRegistry.playC2S().register(REQUEST_PACKET_ID, Request.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(UPDATE_PACKET_ID,
                (update, context) -> receiveUpdate(context.server(), context.player(), update));
        ServerPlayNetworking.registerGlobalReceiver(REQUEST_PACKET_ID,
                (request, context) -> receiveRequest(context.player(), request));
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                sendSnapshot(handler.player, Result.SYNCED, 0));
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) ->
                PACKET_RATES.remove(handler.player.getUUID()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> PACKET_RATES.clear());
    }

    public static void writeSnapshot(FriendlyByteBuf buffer, ErydonConfig.ServerSnapshot snapshot) {
        buffer.writeVarInt(PROTOCOL_VERSION);
        buffer.writeByte(snapshot.modernLightLevel());
        buffer.writeByte(snapshot.wallLightLevel());
        buffer.writeByte(snapshot.pendantLightLevel());
        buffer.writeByte(snapshot.brazierLightLevel());
        buffer.writeByte(snapshot.oilBurnerLightLevel());
        buffer.writeByte(snapshot.cofferedCeilingLightLevel());
        buffer.writeBoolean(snapshot.loadingMessageSocialDiscord());
        buffer.writeBoolean(snapshot.loadingMessageSuggestionsRecalc());
        buffer.writeBoolean(snapshot.recalcShortCommandEnabled());
        buffer.writeVarInt(snapshot.recalcDefaultRadius());
        buffer.writeVarInt(snapshot.recalcMaxRadius());
    }

    public static ErydonConfig.ServerSnapshot readSnapshot(FriendlyByteBuf buffer) {
        int protocol = buffer.readVarInt();
        if (protocol != PROTOCOL_VERSION) {
            throw new IllegalArgumentException("Unsupported ERYDON config protocol " + protocol);
        }
        return new ErydonConfig.ServerSnapshot(
                buffer.readUnsignedByte(),
                buffer.readUnsignedByte(),
                buffer.readUnsignedByte(),
                buffer.readUnsignedByte(),
                buffer.readUnsignedByte(),
                buffer.readUnsignedByte(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                buffer.readBoolean(),
                buffer.readVarInt(),
                buffer.readVarInt()
        );
    }

    // Keep protocol 2's byte layout. Invalid inputs still reach the rate-limited
    // handler so malformed updates receive the same rejection and nonce as before.
    public record Update(int nonce, int fields, ErydonConfig.ServerSnapshot snapshot) implements CustomPacketPayload {
        static final StreamCodec<FriendlyByteBuf, Update> CODEC = StreamCodec.ofMember(Update::write, Update::read);

        @Override public Type<Update> type() { return UPDATE_PACKET_ID; }

        private void write(FriendlyByteBuf buffer) {
            buffer.writeVarInt(nonce);
            buffer.writeVarInt(fields);
            writeSnapshot(buffer, snapshot);
        }

        private static Update read(FriendlyByteBuf buffer) {
            int nonce = 0;
            try {
                nonce = buffer.readVarInt();
                int fields = buffer.readVarInt();
                var snapshot = readSnapshot(buffer);
                if (!buffer.isReadable()) return new Update(nonce, fields, snapshot);
            } catch (RuntimeException ignored) {
                // Invalid or incomplete payload.
            }
            buffer.skipBytes(buffer.readableBytes());
            return new Update(nonce, 0, null);
        }
    }

    public record Request(int nonce, boolean trailingData) implements CustomPacketPayload {
        static final StreamCodec<FriendlyByteBuf, Request> CODEC = StreamCodec.ofMember(Request::write, Request::read);

        public Request(int nonce) { this(nonce, false); }
        @Override public Type<Request> type() { return REQUEST_PACKET_ID; }

        private void write(FriendlyByteBuf buffer) {
            buffer.writeVarInt(nonce);
        }

        private static Request read(FriendlyByteBuf buffer) {
            int nonce;
            try {
                nonce = buffer.readVarInt();
            } catch (RuntimeException ignored) {
                nonce = 0;
            }
            boolean trailing = buffer.isReadable();
            buffer.skipBytes(buffer.readableBytes());
            return new Request(nonce, trailing);
        }
    }

    public record Sync(ErydonConfig.ServerSnapshot snapshot, boolean canEdit, Result result, int nonce)
            implements CustomPacketPayload {
        static final StreamCodec<FriendlyByteBuf, Sync> CODEC = StreamCodec.ofMember(Sync::write, Sync::read);

        @Override public Type<Sync> type() { return SYNC_PACKET_ID; }

        private void write(FriendlyByteBuf buffer) {
            writeSnapshot(buffer, snapshot);
            buffer.writeBoolean(canEdit);
            buffer.writeEnum(result);
            buffer.writeVarInt(nonce);
        }

        private static Sync read(FriendlyByteBuf buffer) {
            try {
                Sync sync = new Sync(readSnapshot(buffer), buffer.readBoolean(),
                        buffer.readEnum(Result.class), buffer.readVarInt());
                if (sync.nonce() >= 0 && !buffer.isReadable()) return sync;
            } catch (RuntimeException ignored) {
                // The client clears its pending requests on a malformed response.
            }
            buffer.skipBytes(buffer.readableBytes());
            return new Sync(null, false, Result.INVALID, 0);
        }
    }

    private static void receiveUpdate(MinecraftServer server, ServerPlayer player, Update update) {
        if (!acceptRequest(player, true, update.nonce())) return;
        if (update.fields() == 0 || (update.fields() & ~ALL_UPDATE_FIELDS) != 0
                || update.snapshot() == null || !isWireValid(update.snapshot())) {
            Erydon.LOGGER.warn("[{}] Rejected malformed settings packet from {}.",
                    Erydon.MOD_ID, player.getGameProfile().getName());
            sendSnapshot(player, Result.INVALID, update.nonce());
            return;
        }
        applyUpdate(server, player, update.nonce(), update.fields(), update.snapshot());
    }

    private static void receiveRequest(ServerPlayer player, Request request) {
        if (!acceptRequest(player, false, request.nonce())) return;
        if (request.trailingData()) {
            Erydon.LOGGER.warn("[{}] Rejected malformed settings request from {}.",
                    Erydon.MOD_ID, player.getGameProfile().getName());
            sendSnapshot(player, Result.INVALID, request.nonce());
            return;
        }
        sendSnapshot(player, Result.SYNCED, request.nonce());
    }

    private static boolean acceptRequest(ServerPlayer player, boolean update, int nonce) {
        RateDecision rateDecision = checkRate(player, update);
        if (rateDecision == RateDecision.REJECT_AND_NOTIFY) {
            sendSnapshot(player, Result.RATE_LIMITED, Math.max(0, nonce));
        }
        if (rateDecision != RateDecision.ALLOW) return false;
        if (nonce <= 0) {
            Erydon.LOGGER.warn("[{}] Rejected malformed settings {} from {}.",
                    Erydon.MOD_ID, update ? "packet" : "request", player.getGameProfile().getName());
            sendSnapshot(player, Result.INVALID, 0);
            return false;
        }
        return true;
    }

    private static void applyUpdate(MinecraftServer server, ServerPlayer player,
                                    int requestNonce, int updateFields,
                                    ErydonConfig.ServerSnapshot requested) {
        if (!player.hasPermissions(2)) {
            sendSnapshot(player, Result.PERMISSION_DENIED, requestNonce);
            return;
        }

        ErydonConfig.ServerSnapshot previous = ErydonConfig.authoritativeServerSettings();
        ErydonConfig.ServerSnapshot merged = mergeUpdate(previous, requested, updateFields);
        if (!ErydonConfig.replaceServerSettings(merged)) {
            sendSnapshot(player, Result.SAVE_FAILED, requestNonce);
            return;
        }

        ErydonConfig.ServerSnapshot saved = ErydonConfig.authoritativeServerSettings();
        if (!previous.sameLightLevels(saved)) {
            ErydonLightUpdateQueue.queueChangedLoadedChunks(server, previous, saved);
        }

        boolean commandTreeChanged = previous.recalcShortCommandEnabled() != saved.recalcShortCommandEnabled();

        for (ServerPlayer onlinePlayer : server.getPlayerList().getPlayers()) {
            sendSnapshot(
                    onlinePlayer,
                    onlinePlayer == player ? Result.SAVED : Result.SYNCED,
                    onlinePlayer == player ? requestNonce : 0
            );
            if (commandTreeChanged) {
                server.getCommands().sendCommands(onlinePlayer);
            }
        }
    }

    private static ErydonConfig.ServerSnapshot mergeUpdate(
            ErydonConfig.ServerSnapshot current,
            ErydonConfig.ServerSnapshot requested,
            int updateFields
    ) {
        return new ErydonConfig.ServerSnapshot(
                selected(updateFields, UPDATE_MODERN_LIGHT_LEVEL) ? requested.modernLightLevel() : current.modernLightLevel(),
                selected(updateFields, UPDATE_WALL_LIGHT_LEVEL) ? requested.wallLightLevel() : current.wallLightLevel(),
                selected(updateFields, UPDATE_PENDANT_LIGHT_LEVEL) ? requested.pendantLightLevel() : current.pendantLightLevel(),
                selected(updateFields, UPDATE_BRAZIER_LIGHT_LEVEL) ? requested.brazierLightLevel() : current.brazierLightLevel(),
                selected(updateFields, UPDATE_OIL_BURNER_LIGHT_LEVEL) ? requested.oilBurnerLightLevel() : current.oilBurnerLightLevel(),
                selected(updateFields, UPDATE_COFFERED_CEILING_LIGHT_LEVEL) ? requested.cofferedCeilingLightLevel() : current.cofferedCeilingLightLevel(),
                selected(updateFields, UPDATE_LOADING_SOCIAL) ? requested.loadingMessageSocialDiscord() : current.loadingMessageSocialDiscord(),
                selected(updateFields, UPDATE_LOADING_RECALC) ? requested.loadingMessageSuggestionsRecalc() : current.loadingMessageSuggestionsRecalc(),
                selected(updateFields, UPDATE_RECALC_SHORT_COMMAND) ? requested.recalcShortCommandEnabled() : current.recalcShortCommandEnabled(),
                selected(updateFields, UPDATE_RECALC_DEFAULT_RADIUS) ? requested.recalcDefaultRadius() : current.recalcDefaultRadius(),
                selected(updateFields, UPDATE_RECALC_MAX_RADIUS) ? requested.recalcMaxRadius() : current.recalcMaxRadius()
        );
    }

    public static int changedFields(
            ErydonConfig.ServerSnapshot baseline,
            ErydonConfig.ServerSnapshot edited
    ) {
        int fields = 0;
        if (baseline.modernLightLevel() != edited.modernLightLevel()) fields |= UPDATE_MODERN_LIGHT_LEVEL;
        if (baseline.wallLightLevel() != edited.wallLightLevel()) fields |= UPDATE_WALL_LIGHT_LEVEL;
        if (baseline.pendantLightLevel() != edited.pendantLightLevel()) fields |= UPDATE_PENDANT_LIGHT_LEVEL;
        if (baseline.brazierLightLevel() != edited.brazierLightLevel()) fields |= UPDATE_BRAZIER_LIGHT_LEVEL;
        if (baseline.oilBurnerLightLevel() != edited.oilBurnerLightLevel()) fields |= UPDATE_OIL_BURNER_LIGHT_LEVEL;
        if (baseline.cofferedCeilingLightLevel() != edited.cofferedCeilingLightLevel()) {
            fields |= UPDATE_COFFERED_CEILING_LIGHT_LEVEL;
        }
        if (baseline.loadingMessageSocialDiscord() != edited.loadingMessageSocialDiscord()) {
            fields |= UPDATE_LOADING_SOCIAL;
        }
        if (baseline.loadingMessageSuggestionsRecalc() != edited.loadingMessageSuggestionsRecalc()) {
            fields |= UPDATE_LOADING_RECALC;
        }
        if (baseline.recalcShortCommandEnabled() != edited.recalcShortCommandEnabled()) {
            fields |= UPDATE_RECALC_SHORT_COMMAND;
        }
        if (baseline.recalcDefaultRadius() != edited.recalcDefaultRadius()) {
            fields |= UPDATE_RECALC_DEFAULT_RADIUS;
        }
        if (baseline.recalcMaxRadius() != edited.recalcMaxRadius()) {
            fields |= UPDATE_RECALC_MAX_RADIUS;
        }
        return fields;
    }

    private static boolean selected(int fields, int field) {
        return (fields & field) != 0;
    }

    private static boolean isWireValid(ErydonConfig.ServerSnapshot snapshot) {
        return inRange(snapshot.modernLightLevel(), ErydonConfig.MIN_LIGHT_LEVEL, ErydonConfig.MAX_LIGHT_LEVEL)
                && inRange(snapshot.wallLightLevel(), ErydonConfig.MIN_LIGHT_LEVEL, ErydonConfig.MAX_LIGHT_LEVEL)
                && inRange(snapshot.pendantLightLevel(), ErydonConfig.MIN_LIGHT_LEVEL, ErydonConfig.MAX_LIGHT_LEVEL)
                && inRange(snapshot.brazierLightLevel(), ErydonConfig.MIN_LIGHT_LEVEL, ErydonConfig.MAX_LIGHT_LEVEL)
                && inRange(snapshot.oilBurnerLightLevel(), ErydonConfig.MIN_LIGHT_LEVEL, ErydonConfig.MAX_LIGHT_LEVEL)
                && inRange(snapshot.cofferedCeilingLightLevel(), ErydonConfig.MIN_LIGHT_LEVEL, ErydonConfig.MAX_LIGHT_LEVEL)
                && inRange(snapshot.recalcDefaultRadius(), ErydonConfig.MIN_RECALC_RADIUS, ErydonConfig.MAX_RECALC_RADIUS)
                && inRange(snapshot.recalcMaxRadius(), ErydonConfig.MIN_RECALC_RADIUS, ErydonConfig.MAX_RECALC_RADIUS)
                && snapshot.recalcDefaultRadius() <= snapshot.recalcMaxRadius();
    }

    private static boolean inRange(int value, int min, int max) {
        return value >= min && value <= max;
    }

    private static void sendSnapshot(ServerPlayer player, Result result, int requestNonce) {
        if (!ServerPlayNetworking.canSend(player, SYNC_PACKET_ID)) {
            return;
        }
        ServerPlayNetworking.send(player, new Sync(ErydonConfig.authoritativeServerSettings(),
                player.hasPermissions(2), result, requestNonce));
    }

    private static RateDecision checkRate(ServerPlayer player, boolean update) {
        PacketRate rate = PACKET_RATES.computeIfAbsent(player.getUUID(), ignored -> new PacketRate());
        RateDecision decision = rate.record(update, System.nanoTime());
        if (decision == RateDecision.REJECT_AND_NOTIFY) {
            Erydon.LOGGER.warn("[{}] Rate-limited settings packets from {}.",
                    Erydon.MOD_ID, player.getGameProfile().getName());
        }
        return decision;
    }

    public enum Result {
        SYNCED,
        SAVED,
        PERMISSION_DENIED,
        SAVE_FAILED,
        INVALID,
        RATE_LIMITED
    }

    private enum RateDecision {
        ALLOW,
        REJECT_AND_NOTIFY,
        REJECT
    }

    private static final class PacketRate {
        private long windowStartedNanos;
        private int packets;
        private int updates;
        private boolean rejectionReported;

        private synchronized RateDecision record(boolean update, long nowNanos) {
            if (windowStartedNanos == 0L || nowNanos - windowStartedNanos >= RATE_WINDOW_NANOS) {
                windowStartedNanos = nowNanos;
                packets = 0;
                updates = 0;
                rejectionReported = false;
            }
            packets++;
            if (update) {
                updates++;
            }
            if (packets <= MAX_PACKETS_PER_WINDOW && updates <= MAX_UPDATES_PER_WINDOW) {
                return RateDecision.ALLOW;
            }
            if (!rejectionReported) {
                rejectionReported = true;
                return RateDecision.REJECT_AND_NOTIFY;
            }
            return RateDecision.REJECT;
        }
    }
}
