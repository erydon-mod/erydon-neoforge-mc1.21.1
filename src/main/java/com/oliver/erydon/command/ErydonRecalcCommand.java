package com.oliver.erydon.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.ErydonConfig;
import com.oliver.erydon.util.ClusterRecalcSupport;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayDeque;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ErydonRecalcCommand {
    private static final int MAX_QUEUED_SCANS = 4;
    private static final int CANDIDATES_PER_TICK = 256;
    private static final int PROGRESS_INTERVAL_TICKS = 100;
    private static final ArrayDeque<QueuedScan> QUEUED_SCANS = new ArrayDeque<>();
    private static boolean tickEventsRegistered;

    private ErydonRecalcCommand() {
    }

    public static void register() {
        registerTickEvents();
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {
            // Keep the literal registered so changing the setting at runtime is
            // safe; the live predicate controls whether the alias is visible.
            dispatcher.register(createRecalcCommand(true));
            register(dispatcher);
        });
    }

    private static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(
                literal("erydon")
                        .requires(source -> source.hasPermission(2))
                        .then(ErydonSwapCommand.createCommand())
                        .then(ErydonShowcaseCommand.createCommand())
                        .then(createRecalcCommand(false))
        );
    }

    static LiteralArgumentBuilder<CommandSourceStack> createRecalcCommand(boolean shortAlias) {
        var root = addAreas(literal("recalc"), RecalcType.ALL)
                .requires(source -> source.hasPermission(2)
                        && (!shortAlias || ErydonConfig.recalcShortCommandEnabled()))
                .then(literal("list").executes(ctx -> listTypes(ctx.getSource(), shortAlias)))
                .then(literal("cancel").executes(ctx -> cancelScans(ctx.getSource())));
        for (RecalcType type : RecalcType.values()) {
            if (type != RecalcType.ALL) {
                root.then(addAreas(literal(type.key), type));
            }
        }
        return root;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> addAreas(
            LiteralArgumentBuilder<CommandSourceStack> root, RecalcType type) {
        return root.executes(ctx -> executeRadius(ctx.getSource(), type, ErydonConfig.recalcDefaultRadius()))
                .then(literal("here")
                        .executes(ctx -> executeRadius(ctx.getSource(), type, ErydonConfig.recalcDefaultRadius())))
                .then(literal("chunk").executes(ctx -> executeChunk(ctx.getSource(), type)))
                .then(literal("radius")
                        .then(argument("radius", IntegerArgumentType.integer(
                                ErydonConfig.MIN_RECALC_RADIUS, ErydonConfig.MAX_RECALC_RADIUS))
                                .executes(ctx -> executeRadius(ctx.getSource(), type,
                                        IntegerArgumentType.getInteger(ctx, "radius")))))
                .then(literal("box")
                        .then(argument("from", BlockPosArgument.blockPos())
                                .then(argument("to", BlockPosArgument.blockPos())
                                        .executes(ctx -> executeBox(ctx.getSource(), type,
                                                BlockPosArgument.getSpawnablePos(ctx, "from"),
                                                BlockPosArgument.getSpawnablePos(ctx, "to"))))));
    }

    private static int listTypes(CommandSourceStack source, boolean shortAlias) {
        String prefix = shortAlias ? "/recalc " : "/erydon recalc ";
        var message = Component.translatable("command.erydon.recalc.list").append("\n");
        for (RecalcType type : RecalcType.values()) {
            if (type == RecalcType.ALL) continue;
            String command = prefix + type.key + " ";
            message.append(type.label().withStyle(ChatFormatting.AQUA, ChatFormatting.UNDERLINE)
                    .withStyle(style -> style.withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                            .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT, Component.literal(command)))))
                    .append("  ");
        }
        source.sendSuccess(() -> message, false);
        return 1;
    }

    private static int executeBox(CommandSourceStack source, RecalcType type, BlockPos first, BlockPos second) {
        var box = ClusterRecalcSupport.Box.fromCorners(first, second);
        // Bound even very thin boxes before allocating the queue of intersecting chunks.
        int maxSide = 2 * ErydonConfig.recalcMaxRadius() + 1;
        if (!box.fitsWithin(maxSide)) {
            source.sendFailure(Component.translatable("command.erydon.recalc.box_too_large", maxSide));
            return 0;
        }
        Component scope = Component.translatable("command.erydon.recalc.scope.box", first.toShortString(), second.toShortString());
        return queueScan(source, type, scope, box);
    }

    private static int executeChunk(CommandSourceStack source, RecalcType type) {
        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(source.getPosition()));
        return queueScan(
                source, type,
                Component.translatable("command.erydon.recalc.scope.chunk", chunkPos.x, chunkPos.z),
                new ClusterRecalcSupport.Box(
                        chunkPos.getMinBlockX(),
                        source.getLevel().getMinBuildHeight(),
                        chunkPos.getMinBlockZ(),
                        chunkPos.getMaxBlockX(),
                        source.getLevel().getMaxBuildHeight() - 1,
                        chunkPos.getMaxBlockZ()
                )
        );
    }

    private static int executeRadius(CommandSourceStack source, RecalcType type, int radius) {
        int currentMax = ErydonConfig.recalcMaxRadius();
        if (radius < ErydonConfig.MIN_RECALC_RADIUS || radius > currentMax) {
            source.sendFailure(Component.translatable("command.erydon.recalc.radius_too_large", radius, currentMax));
            return 0;
        }
        BlockPos origin = BlockPos.containing(source.getPosition());
        Component scope = Component.translatable(
                "command.erydon.recalc.scope.radius",
                radius,
                origin.getX(),
                origin.getY(),
                origin.getZ()
        );
        return queueScan(
                source, type,
                scope,
                new ClusterRecalcSupport.Box(
                        origin.getX() - radius,
                        origin.getY() - radius,
                        origin.getZ() - radius,
                        origin.getX() + radius,
                        origin.getY() + radius,
                        origin.getZ() + radius
                )
        );
    }

    private static int queueScan(CommandSourceStack source, RecalcType type, Component area, ClusterRecalcSupport.Box box) {
        String ownerKey = ownerKey(source);
        if (QUEUED_SCANS.stream().anyMatch(queued -> queued.ownerKey().equals(ownerKey))) {
            source.sendFailure(Component.translatable("command.erydon.recalc.already_queued"));
            return 0;
        }
        if (QUEUED_SCANS.size() >= MAX_QUEUED_SCANS) {
            source.sendFailure(Component.translatable("command.erydon.recalc.queue_full"));
            return 0;
        }
        Component scope = type == RecalcType.ALL ? area
                : Component.translatable("command.erydon.recalc.scope.filtered", area, type.label());
        QUEUED_SCANS.addLast(new QueuedScan(
                source,
                ownerKey,
                scope,
                ClusterRecalcSupport.stagedBox(source.getLevel(), box, type.filter)
        ));
        source.sendSuccess(() -> Component.translatable("command.erydon.recalc.queued", scope), false);
        return 1;
    }

    private static int cancelScans(CommandSourceStack source) {
        int before = QUEUED_SCANS.size();
        if (source.getEntity() instanceof ServerPlayer) {
            String ownerKey = ownerKey(source);
            QUEUED_SCANS.removeIf(queued -> queued.ownerKey().equals(ownerKey));
        } else {
            QUEUED_SCANS.clear();
        }
        int cancelled = before - QUEUED_SCANS.size();
        if (cancelled == 0) {
            source.sendFailure(Component.translatable("command.erydon.recalc.cancel_none"));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("command.erydon.recalc.cancelled", cancelled), false);
        return cancelled;
    }

    private static String ownerKey(CommandSourceStack source) {
        if (source.getEntity() instanceof ServerPlayer player) {
            return "player:" + player.getUUID();
        }
        return "source:" + source.getTextName();
    }

    private static synchronized void registerTickEvents() {
        if (tickEventsRegistered) {
            return;
        }
        tickEventsRegistered = true;
        ServerTickEvents.END_SERVER_TICK.register(server -> tickQueuedScan());
        ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
            String ownerKey = "player:" + handler.getPlayer().getUUID();
            QUEUED_SCANS.removeIf(queued -> queued.ownerKey().equals(ownerKey));
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> QUEUED_SCANS.clear());
    }

    static void tickQueuedScan() {
        QueuedScan queued = QUEUED_SCANS.peekFirst();
        if (queued == null) {
            return;
        }
        try {
            queued.scan().advance(1, CANDIDATES_PER_TICK);
        } catch (RuntimeException exception) {
            QUEUED_SCANS.removeFirst();
            Erydon.LOGGER.error("[{}] Recalculation failed for {}.",
                    Erydon.MOD_ID, queued.ownerKey(), exception);
            queued.source().sendFailure(Component.translatable("command.erydon.recalc.failed", queued.scope()));
            return;
        }
        queued.ticks++;

        if (queued.scan().isComplete()) {
            QUEUED_SCANS.removeFirst();
            sendSummary(queued.source(), queued.scope(), queued.scan().outcome());
        } else if (queued.ticks % PROGRESS_INTERVAL_TICKS == 0) {
            queued.source().sendSuccess(() -> Component.translatable(
                    "command.erydon.recalc.progress",
                    queued.scope(),
                    queued.scan().scannedChunks(),
                    queued.scan().totalChunks(),
                    queued.scan().pendingCandidates()
            ), false);
        }
    }

    private static void sendSummary(CommandSourceStack source, Component scope, ClusterRecalcSupport.ScanOutcome outcome) {
        Component message;
        if (outcome.skippedClusters() > 0 || outcome.unloadedChunks() > 0) {
            message = Component.translatable(
                    "command.erydon.recalc.summary_with_reasons",
                    outcome.rebuiltClusters(),
                    scope,
                    outcome.touchedBlocks(),
                    outcome.manualLockedClusters(),
                    outcome.unloadedEdgeClusters(),
                    outcome.oversizedClusters(),
                    outcome.unloadedChunks()
            );
        } else {
            message = Component.translatable(
                    "command.erydon.recalc.summary",
                    outcome.rebuiltClusters(),
                    scope,
                    outcome.touchedBlocks()
            );
        }
        Component finalMessage = message;
        source.sendSuccess(() -> finalMessage, false);
    }

    private static final class QueuedScan {
        private final CommandSourceStack source;
        private final String ownerKey;
        private final Component scope;
        private final ClusterRecalcSupport.StagedScan scan;
        private int ticks;

        private QueuedScan(CommandSourceStack source, String ownerKey, Component scope,
                           ClusterRecalcSupport.StagedScan scan) {
            this.source = source;
            this.ownerKey = ownerKey;
            this.scope = scope;
            this.scan = scan;
        }

        private CommandSourceStack source() {
            return source;
        }

        private Component scope() {
            return scope;
        }

        private String ownerKey() {
            return ownerKey;
        }

        private ClusterRecalcSupport.StagedScan scan() {
            return scan;
        }
    }
}
