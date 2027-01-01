package com.oliver.erydon.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.Dynamic2CommandExceptionType;
import com.mojang.brigadier.exceptions.DynamicCommandExceptionType;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import com.oliver.erydon.state.ClusterManualLockState;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ErydonSwapCommand {

    private static final int MAX_RADIUS = 32;
    private static final long MAX_BOX_VOLUME = 524_288L;
    // Builders and Axiom can intentionally place unsupported architectural states.
    // A material swap must preserve those placements instead of re-running survival checks.
    private static final int MATERIAL_SWAP_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
    private static final String SOURCE_ARGUMENT = "source";
    private static final String TARGET_ARGUMENT = "target";
    private static final Map<ServerLevel, LastSwapUndo> LAST_UNDO_BY_WORLD = new WeakHashMap<>();

    private static final SimpleCommandExceptionType SAME_FAMILY =
            new SimpleCommandExceptionType(Component.literal("Source and target families must be different."));
    private static final SimpleCommandExceptionType SAME_OVERLAY =
            new SimpleCommandExceptionType(Component.translatable("command.erydon.swap.overlay.same"));
    private static final DynamicCommandExceptionType INVALID_OVERLAY =
            new DynamicCommandExceptionType(metal -> Component.translatable("command.erydon.swap.overlay.invalid", metal));
    private static final SimpleCommandExceptionType ALL_ERYDON_BLOCKS_TARGET =
            new SimpleCommandExceptionType(Component.literal("All-block selectors can only be used as the source."));
    private static final SimpleCommandExceptionType NO_SWAP_TO_UNDO =
            new SimpleCommandExceptionType(Component.literal("There is no swap to undo in this world."));
    private static final DynamicCommandExceptionType NO_MATCHING_BLOCKS =
            new DynamicCommandExceptionType(family ->
                    Component.literal("No ERYDON-family blocks in family '")
                            .append(family instanceof Component text ? text : Component.literal(String.valueOf(family)))
                            .append("' were found in the selected area."));
    private static final DynamicCommandExceptionType INVALID_FAMILY =
            new DynamicCommandExceptionType(family ->
                    Component.literal("Invalid family '" + family + "'. Use a name such as Aganite, \"Aganite Family\", \"Aganite Aged\", or \"Borealis Rusticated\"."));
    private static final DynamicCommandExceptionType INVALID_NAMESPACE =
            new DynamicCommandExceptionType(family ->
                    Component.literal("Only ERYDON, Daedalon, and Themelios families are supported here: '" + family + "'."));
    private static final Dynamic2CommandExceptionType BOX_TOO_LARGE =
            new Dynamic2CommandExceptionType((actual, limit) ->
                    Component.literal("Selected volume is " + actual + " blocks, which exceeds the limit of " + limit + "."));

    private ErydonSwapCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> createCommand() {
        var root = literal("swap")
                .executes(ctx -> sendHelp(ctx.getSource()))
                .then(literal("help").executes(ctx -> sendHelp(ctx.getSource())))
                .then(literal("undolast").executes(ctx -> executeUndoLast(ctx.getSource())));
        for (String scope : List.of("chunk", "radius", "box")) {
            root.then(addSwapArguments(literal(scope), scope, false)
                    .then(addSwapArguments(literal("metal")
                            .executes(ctx -> sendOverlayHelp(ctx.getSource())), scope, true)));
        }

        // Keep published syntax available for existing commands and scripts.
        return root.then(addScopes(literal("overlay")
                .executes(ctx -> sendOverlayHelp(ctx.getSource()))
                .then(literal("help").executes(ctx -> sendOverlayHelp(ctx.getSource()))), true));
    }

    private static LiteralArgumentBuilder<CommandSourceStack> addScopes(
            LiteralArgumentBuilder<CommandSourceStack> root, boolean overlay) {
        for (String scope : List.of("chunk", "radius", "box")) {
            root.then(addSwapArguments(literal(scope), scope, overlay));
        }
        return root;
    }

    private static LiteralArgumentBuilder<CommandSourceStack> addSwapArguments(
            LiteralArgumentBuilder<CommandSourceStack> root, String scope, boolean overlay) {
        var target = argument(TARGET_ARGUMENT, StringArgumentType.string())
                .suggests((context, builder) -> suggestTargets(context, builder, overlay));
        switch (scope) {
            case "chunk" -> target.executes(ctx -> executeChunk(ctx.getSource(), resolvePlan(ctx, overlay)));
            case "radius" -> target.then(argument("radius", IntegerArgumentType.integer(1, MAX_RADIUS))
                    .executes(ctx -> executeRadius(ctx.getSource(), resolvePlan(ctx, overlay),
                            IntegerArgumentType.getInteger(ctx, "radius"))));
            case "box" -> target.then(argument("from", BlockPosArgument.blockPos())
                    .then(argument("to", BlockPosArgument.blockPos())
                            .executes(ctx -> executeBox(ctx.getSource(), resolvePlan(ctx, overlay),
                                    BlockPosArgument.getBlockPos(ctx, "from"),
                                    BlockPosArgument.getBlockPos(ctx, "to")))));
            default -> throw new IllegalArgumentException("Unknown swap area: " + scope);
        }
        return root.then(argument(SOURCE_ARGUMENT, StringArgumentType.string())
                .suggests((context, builder) -> suggestSources(builder, overlay))
                .then(target));
    }

    private static int sendOverlayHelp(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("command.erydon.swap.overlay.help"), false);
        return 1;
    }

    private static SwapPlan resolvePlan(CommandContext<CommandSourceStack> context, boolean overlay)
            throws CommandSyntaxException {
        String from = StringArgumentType.getString(context, SOURCE_ARGUMENT);
        String to = StringArgumentType.getString(context, TARGET_ARGUMENT);
        if (overlay) {
            return resolveOverlayPlan(from, to);
        }
        FamilyPair families = resolveFamilies(from, to);
        return new SwapPlan(
                ErydonSwapFamilyDatabase.displayText(families.fromFamily().canonicalKey()),
                ErydonSwapFamilyDatabase.displayText(families.toFamily().canonicalKey()),
                id -> ErydonSwapFamilyDatabase.match(id, families.fromFamily(), families.toFamily())
                        .map(match -> match.targetId(families.toFamily())));
    }

    static SwapPlan resolveOverlayPlan(String from, String to) throws CommandSyntaxException {
        ErydonSwapOverlay source = ErydonSwapOverlay.parse(from).orElseThrow(() -> INVALID_OVERLAY.create(from));
        ErydonSwapOverlay target = ErydonSwapOverlay.parse(to).orElseThrow(() -> INVALID_OVERLAY.create(to));
        if (source == target) {
            throw SAME_OVERLAY.create();
        }
        return new SwapPlan(Component.translatable("command.erydon.swap.overlay." + source.key()),
                Component.translatable("command.erydon.swap.overlay." + target.key()),
                id -> source.targetId(id, target));
    }

    private static CompletableFuture<Suggestions> suggestSources(SuggestionsBuilder builder, boolean overlay) {
        return overlay ? suggestMetals(builder, Optional.empty())
                : suggestFamilies(ErydonSwapFamilyDatabase.sourceKeys(), builder);
    }

    private static CompletableFuture<Suggestions> suggestTargets(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder, boolean overlay)
            throws CommandSyntaxException {
        return overlay ? suggestMetals(builder, ErydonSwapOverlay.parse(StringArgumentType.getString(context, SOURCE_ARGUMENT)))
                : suggestTargetFamilies(context, builder);
    }

    private static CompletableFuture<Suggestions> suggestMetals(
            SuggestionsBuilder builder, Optional<ErydonSwapOverlay> source) {
        String remaining = builder.getRemaining().toLowerCase(Locale.ROOT);
        for (ErydonSwapOverlay metal : ErydonSwapOverlay.values()) {
            if (source.orElse(null) != metal && metal.key().startsWith(remaining)) {
                builder.suggest(metal.key());
            }
        }
        return builder.buildFuture();
    }

    private static int sendHelp(CommandSourceStack source) {
        source.sendSuccess(() -> Component.translatable("command.erydon.swap.help"), false);
        return 1;
    }

    private static int executeChunk(CommandSourceStack source, SwapPlan plan) throws CommandSyntaxException {
        ServerLevel world = source.getLevel();
        ChunkPos chunkPos = new ChunkPos(BlockPos.containing(source.getPosition()));
        Box box = new Box(
                chunkPos.getMinBlockX(),
                world.getMinBuildHeight(),
                chunkPos.getMinBlockZ(),
                chunkPos.getMaxBlockX(),
                world.getMaxBuildHeight() - 1,
                chunkPos.getMaxBlockZ()
        );
        SwapOutcome outcome = swapInBox(world, box, plan);
        sendSummary(source, "chunk " + chunkPos.x + "," + chunkPos.z, plan, outcome);
        return outcome.replacedBlocks();
    }

    private static int executeRadius(CommandSourceStack source, SwapPlan plan, int radius)
            throws CommandSyntaxException {
        BlockPos origin = BlockPos.containing(source.getPosition());
        Box box = new Box(
                origin.getX() - radius,
                origin.getY() - radius,
                origin.getZ() - radius,
                origin.getX() + radius,
                origin.getY() + radius,
                origin.getZ() + radius
        );
        SwapOutcome outcome = swapInBox(source.getLevel(), box, plan);
        sendSummary(source, "radius " + radius + " around " + formatPos(origin), plan, outcome);
        return outcome.replacedBlocks();
    }

    private static int executeBox(CommandSourceStack source, SwapPlan plan, BlockPos first, BlockPos second)
            throws CommandSyntaxException {
        Box box = Box.fromCorners(first, second);
        SwapOutcome outcome = swapInBox(source.getLevel(), box, plan);
        sendSummary(source, "box " + formatPos(box.minPos()) + " to " + formatPos(box.maxPos()), plan, outcome);
        return outcome.replacedBlocks();
    }

    private static int executeUndoLast(CommandSourceStack source) throws CommandSyntaxException {
        ServerLevel world = source.getLevel();
        LastSwapUndo undo = LAST_UNDO_BY_WORLD.get(world);
        if (undo == null || undo.entries().isEmpty()) {
            throw NO_SWAP_TO_UNDO.create();
        }

        UndoOutcome outcome = undoSwap(world, undo);
        LAST_UNDO_BY_WORLD.remove(world, undo);
        sendUndoSummary(source, outcome);
        return outcome.restoredBlocks();
    }

    static FamilyPair resolveFamilies(String rawFromFamily, String rawToFamily) throws CommandSyntaxException {
        ErydonSwapFamilyDatabase.FamilySpec fromFamily = resolveFamily(rawFromFamily);
        ErydonSwapFamilyDatabase.FamilySpec toFamily = resolveFamily(rawToFamily);

        if (toFamily.isAllBlocks()) {
            throw ALL_ERYDON_BLOCKS_TARGET.create();
        }
        if (fromFamily.canonicalKey().equals(toFamily.canonicalKey())) {
            throw SAME_FAMILY.create();
        }

        return new FamilyPair(fromFamily, toFamily);
    }

    private static ErydonSwapFamilyDatabase.FamilySpec resolveFamily(String rawFamily) throws CommandSyntaxException {
        String normalized = normalizeFamilyKey(rawFamily);
        if (normalized.isEmpty()) {
            throw INVALID_FAMILY.create(rawFamily);
        }

        return ErydonSwapFamilyDatabase.findFamily(normalized)
                .orElseThrow(() -> INVALID_FAMILY.create(rawFamily));
    }

    static String normalizeFamilyKey(String rawFamily) throws CommandSyntaxException {
        String normalized = rawFamily.toLowerCase(Locale.ROOT).trim();
        if (normalized.isEmpty()) {
            return normalized;
        }

        if (normalized.length() >= 2 && normalized.startsWith("\"") && normalized.endsWith("\"")) {
            normalized = normalized.substring(1, normalized.length() - 1).trim();
        }

        int namespaceSeparator = normalized.indexOf(':');
        if (namespaceSeparator >= 0) {
            String namespace = normalized.substring(0, namespaceSeparator);
            if (!ErydonSwapFamilyDatabase.isSupportedNamespace(namespace)) {
                throw INVALID_NAMESPACE.create(rawFamily);
            }
            normalized = normalized.substring(namespaceSeparator + 1);
        }

        normalized = normalized.replace('-', '_').replaceAll("\\s+", "_");
        while (normalized.contains("__")) {
            normalized = normalized.replace("__", "_");
        }

        while (normalized.startsWith("_")) {
            normalized = normalized.substring(1);
        }
        while (normalized.endsWith("_")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }

        if (normalized.isEmpty() || !normalized.matches("[a-z0-9_]+")) {
            throw INVALID_FAMILY.create(rawFamily);
        }

        return normalized;
    }

    static int materialSwapFlags() {
        return MATERIAL_SWAP_FLAGS;
    }

    private static CompletableFuture<Suggestions> suggestTargetFamilies(
            CommandContext<CommandSourceStack> context, SuggestionsBuilder builder) throws CommandSyntaxException {
        String sourceKey = normalizeFamilyKey(StringArgumentType.getString(context, SOURCE_ARGUMENT));
        return suggestFamilies(ErydonSwapFamilyDatabase.targetKeysForSource(sourceKey), builder);
    }

    private static CompletableFuture<Suggestions> suggestFamilies(
            Iterable<String> canonicalKeys, SuggestionsBuilder builder) {
        String remaining = normalizeSuggestionFragment(builder.getRemaining());
        for (String canonicalKey : canonicalKeys) {
            String displayKey = normalizeSuggestionFragment(ErydonSwapFamilyDatabase.displayName(canonicalKey));
            if (remaining.isEmpty() || canonicalKey.startsWith(remaining) || displayKey.startsWith(remaining)
                    || displayKey.replace("_honed", "_polished").startsWith(remaining)
                    || displayKey.replace("_polished", "_honed").startsWith(remaining)
                    || displayKey.replace("_polished", "_mirror").replace("_honed", "_mirror").startsWith(remaining)
                    || displayKey.replace("_polished", "_ganosis").replace("_honed", "_ganosis").startsWith(remaining)) {
                builder.suggest(ErydonSwapFamilyDatabase.commandSuggestion(canonicalKey));
            }
        }
        return builder.buildFuture();
    }

    private static String normalizeSuggestionFragment(String raw) {
        String normalized = raw.toLowerCase(Locale.ROOT).trim().replace("\"", "");
        int namespaceSeparator = normalized.indexOf(':');
        if (namespaceSeparator >= 0) {
            normalized = normalized.substring(namespaceSeparator + 1);
        }
        return normalized.replace('-', '_').replaceAll("\\s+", "_");
    }

    private static SwapOutcome swapInBox(ServerLevel world, Box requestedBox, SwapPlan plan)
            throws CommandSyntaxException {
        Box box = requestedBox.clampY(world);
        if (box.isEmpty()) {
            throw NO_MATCHING_BLOCKS.create(plan.fromLabel());
        }
        ensureVolumeWithinLimit(box.volume());

        List<Replacement> replacements = new ArrayList<>();
        Map<ResourceLocation, Optional<Block>> counterpartCache = new HashMap<>();
        Map<ResourceLocation, Optional<ResourceLocation>> matchCache = new HashMap<>();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();

        int matchingBlocks = 0;
        int missingCounterparts = 0;

        for (int y = box.minY(); y <= box.maxY(); y++) {
            for (int z = box.minZ(); z <= box.maxZ(); z++) {
                for (int x = box.minX(); x <= box.maxX(); x++) {
                    mutable.set(x, y, z);
                    BlockState sourceState = world.getBlockState(mutable);
                    if (sourceState.getBlock() instanceof com.oliver.erydon.block.CorniceAssemblyBlock) {
                        BlockPos pos = mutable.immutable();
                        CompoundTag previousNbt = createBlockEntityNbt(world, pos);
                        int[] componentCounts = {0, 0};
                        CompoundTag targetNbt = ErydonSwapBlockEntitySupport.swapComponents(previousNbt, componentId -> {
                            var mapped = plan.targetId().apply(componentId);
                            if (mapped.isEmpty()) return componentId;
                            componentCounts[0]++;
                            if (resolveTargetBlock(mapped.get(), counterpartCache) == null) {
                                componentCounts[1]++;
                                return componentId;
                            }
                            return mapped.get();
                        });
                        if (componentCounts[0] > 0) matchingBlocks++;
                        if (componentCounts[1] > 0) missingCounterparts++;
                        if (!java.util.Objects.equals(previousNbt, targetNbt)) {
                            replacements.add(new Replacement(pos, sourceState, sourceState, previousNbt, targetNbt));
                        }
                        continue;
                    }
                    ResourceLocation sourceId = BuiltInRegistries.BLOCK.getKey(sourceState.getBlock());
                    Optional<ResourceLocation> match = matchCache.computeIfAbsent(sourceId, plan.targetId());
                    if (match.isEmpty()) {
                        continue;
                    }

                    matchingBlocks++;
                    ResourceLocation targetId = match.get();
                    Block targetBlock = resolveTargetBlock(targetId, counterpartCache);
                    if (targetBlock == null) {
                        missingCounterparts++;
                        continue;
                    }

                    BlockState targetState = copySharedProperties(sourceState, targetBlock);
                    if (targetState.equals(sourceState)) {
                        continue;
                    }
                    ErydonSwapBlockEntitySupport.validateRefresh(targetState);
                    BlockPos pos = mutable.immutable();
                    CompoundTag previousNbt = createBlockEntityNbt(world, pos);
                    CompoundTag targetNbt = ErydonSwapBlockEntitySupport.swapComponents(previousNbt, componentId ->
                            plan.targetId().apply(componentId)
                                    .filter(id -> resolveTargetBlock(id, counterpartCache) != null)
                                    .orElse(componentId));
                    replacements.add(new Replacement(
                            pos,
                            targetState,
                            sourceState,
                            previousNbt,
                            targetNbt
                    ));
                }
            }
        }

        if (matchingBlocks == 0) {
            throw NO_MATCHING_BLOCKS.create(plan.fromLabel());
        }

        int replacedBlocks = 0;
        List<UndoEntry> undoEntries = new ArrayList<>();
        try (ClusterManualLockState.SwapPreservation ignored =
                     ClusterManualLockState.beginSwapPreservation(positionsOf(replacements))) {
            for (Replacement replacement : replacements) {
                if (replacement.state() == replacement.previousState()
                        || world.setBlock(replacement.pos(), replacement.state(), MATERIAL_SWAP_FLAGS)) {
                    try {
                        restoreBlockEntityNbt(world, replacement.pos(), replacement.targetBlockEntityNbt());
                    } finally {
                        // Keep undo available even if a companion callback fails after a world write.
                        undoEntries.add(new UndoEntry(
                                replacement.pos(),
                                replacement.previousState(),
                                replacement.previousBlockEntityNbt(),
                                replacement.state(),
                                createBlockEntityNbt(world, replacement.pos())
                        ));
                    }
                    replacedBlocks++;
                }
            }
        } finally {
            if (!undoEntries.isEmpty()) {
                // A later replacement can settle an earlier shared cover's EXT
                // or a native neighbour's derived state. Guard undo against the
                // final batch result, rather than that temporary intermediate.
                List<UndoEntry> settled = new ArrayList<>(undoEntries.size());
                for (UndoEntry entry : undoEntries) {
                    settled.add(new UndoEntry(entry.pos(), entry.state(), entry.blockEntityNbt(),
                            world.getBlockState(entry.pos()), createBlockEntityNbt(world, entry.pos())));
                }
                LAST_UNDO_BY_WORLD.put(world, new LastSwapUndo(List.copyOf(settled)));
            }
        }

        return new SwapOutcome(replacedBlocks, missingCounterparts);
    }

    private static void sendSummary(CommandSourceStack source, String scope, SwapPlan plan, SwapOutcome outcome) {
        StringBuilder message = new StringBuilder();
        message.append("Swapped ")
                .append(outcome.replacedBlocks())
                .append(" ERYDON-family block")
                .append(outcome.replacedBlocks() == 1 ? "" : "s")
                .append(" in ")
                .append(scope)
                .append(" (");
        Component prefix = Component.literal(message.toString()).append(plan.fromLabel()).append(" -> ").append(plan.toLabel());
        message.setLength(0);

        if (outcome.missingCounterparts() > 0) {
            message.append(", ")
                    .append(outcome.missingCounterparts())
                    .append(" matching block")
                    .append(outcome.missingCounterparts() == 1 ? "" : "s")
                    .append(" had no counterpart");
        }

        message.append(").");
        source.sendSuccess(() -> prefix.copy().append(message.toString()), false);
    }

    private static void sendUndoSummary(CommandSourceStack source, UndoOutcome outcome) {
        StringBuilder message = new StringBuilder();
        message.append("Undid last swap: restored ")
                .append(outcome.restoredBlocks())
                .append(" block")
                .append(outcome.restoredBlocks() == 1 ? "" : "s");

        if (outcome.restoredBlocks() != outcome.totalBlocks()) {
            message.append(" of ").append(outcome.totalBlocks());
        }

        message.append(".");
        source.sendSuccess(() -> Component.literal(message.toString()), false);
    }

    private static UndoOutcome undoSwap(ServerLevel world, LastSwapUndo undo) {
        int restoredBlocks = 0;
        // Restoring one cell may update a neighbouring assembly's extension
        // metadata. Establish eligibility before any restoration changes it.
        List<UndoEntry> eligible = undo.entries().stream().filter(entry ->
                world.getBlockState(entry.pos()).equals(entry.swappedState())
                        && java.util.Objects.equals(createBlockEntityNbt(world, entry.pos()), entry.swappedBlockEntityNbt()))
                .toList();
        try (ClusterManualLockState.SwapPreservation ignored =
                     ClusterManualLockState.beginSwapPreservation(eligible.stream()
                             .map(UndoEntry::pos)
                             .toList())) {
            for (UndoEntry entry : eligible) {
                if (entry.state() == entry.swappedState()
                        || world.setBlock(entry.pos(), entry.state(), MATERIAL_SWAP_FLAGS)) {
                    restoredBlocks++;
                }
                restoreBlockEntityNbt(world, entry.pos(), entry.blockEntityNbt());
            }
        }

        return new UndoOutcome(restoredBlocks, undo.entries().size());
    }

    private static void ensureVolumeWithinLimit(long volume) throws CommandSyntaxException {
        if (volume > MAX_BOX_VOLUME) {
            throw BOX_TOO_LARGE.create(volume, MAX_BOX_VOLUME);
        }
    }

    private static Block resolveTargetBlock(
            ResourceLocation targetId, Map<ResourceLocation, Optional<Block>> counterpartCache) {
        Optional<Block> cached = counterpartCache.get(targetId);
        if (cached != null) {
            return cached.orElse(null);
        }

        Optional<Block> resolved = BuiltInRegistries.BLOCK.containsKey(targetId)
                ? Optional.of(BuiltInRegistries.BLOCK.get(targetId))
                : Optional.empty();
        counterpartCache.put(targetId, resolved);
        return resolved.orElse(null);
    }

    private static BlockState copySharedProperties(BlockState sourceState, Block targetBlock) {
        BlockState targetState = targetBlock.defaultBlockState();
        for (Property<?> sourceProperty : sourceState.getProperties()) {
            Property<?> targetProperty = findProperty(targetState, sourceProperty.getName());
            if (targetProperty == null) {
                continue;
            }
            targetState = copyProperty(sourceState, targetState, sourceProperty, targetProperty);
        }
        return targetState;
    }

    private static Property<?> findProperty(BlockState state, String name) {
        for (Property<?> property : state.getProperties()) {
            if (property.getName().equals(name)) {
                return property;
            }
        }
        return null;
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    private static BlockState copyProperty(BlockState sourceState, BlockState targetState,
                                           Property sourceProperty, Property targetProperty) {
        Comparable value = sourceState.getValue(sourceProperty);
        Optional parsed = targetProperty.getValue(sourceProperty.getName(value));
        if (parsed.isEmpty()) {
            return targetState;
        }
        return targetState.setValue(targetProperty, (Comparable) parsed.get());
    }

    private static CompoundTag createBlockEntityNbt(ServerLevel world, BlockPos pos) {
        BlockEntity blockEntity = world.getBlockEntity(pos);
        return blockEntity == null ? null : blockEntity.saveWithId(world.registryAccess()).copy();
    }

    private static void restoreBlockEntityNbt(ServerLevel world, BlockPos pos, CompoundTag nbt) {
        if (nbt == null) {
            return;
        }

        BlockEntity blockEntity = world.getBlockEntity(pos);
        if (blockEntity == null || !nbt.getString("id").equals(
                String.valueOf(BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType())))) {
            return;
        }

        blockEntity.loadWithComponents(nbt.copy(), world.registryAccess());
        blockEntity.setChanged();
        BlockState state = world.getBlockState(pos);
        ErydonSwapBlockEntitySupport.refreshAssembly(world, pos, state);
        world.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
    }

    private static List<BlockPos> positionsOf(List<Replacement> replacements) {
        List<BlockPos> changedPositions = new ArrayList<>(replacements.size());
        for (Replacement replacement : replacements) {
            changedPositions.add(replacement.pos());
        }
        return changedPositions;
    }

    private static String formatPos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    record FamilyPair(ErydonSwapFamilyDatabase.FamilySpec fromFamily,
                              ErydonSwapFamilyDatabase.FamilySpec toFamily) {
    }

    record SwapPlan(Component fromLabel, Component toLabel, Function<ResourceLocation, Optional<ResourceLocation>> targetId) {
    }

    private record Replacement(BlockPos pos, BlockState state,
                               BlockState previousState, CompoundTag previousBlockEntityNbt,
                               CompoundTag targetBlockEntityNbt) {
    }

    private record UndoEntry(BlockPos pos, BlockState state, CompoundTag blockEntityNbt,
                             BlockState swappedState, CompoundTag swappedBlockEntityNbt) {
    }

    private record LastSwapUndo(List<UndoEntry> entries) {
    }

    private record SwapOutcome(int replacedBlocks, int missingCounterparts) {
    }

    private record UndoOutcome(int restoredBlocks, int totalBlocks) {
    }

    private record Box(int minX, int minY, int minZ, int maxX, int maxY, int maxZ) {

        private static Box fromCorners(BlockPos first, BlockPos second) {
            return new Box(
                    Math.min(first.getX(), second.getX()),
                    Math.min(first.getY(), second.getY()),
                    Math.min(first.getZ(), second.getZ()),
                    Math.max(first.getX(), second.getX()),
                    Math.max(first.getY(), second.getY()),
                    Math.max(first.getZ(), second.getZ())
            );
        }

        private Box clampY(ServerLevel world) {
            return new Box(
                    minX,
                    Math.max(minY, world.getMinBuildHeight()),
                    minZ,
                    maxX,
                    Math.min(maxY, world.getMaxBuildHeight() - 1),
                    maxZ
            );
        }

        private boolean isEmpty() {
            return minX > maxX || minY > maxY || minZ > maxZ;
        }

        private long volume() {
            if (isEmpty()) {
                return 0L;
            }
            long width = (long) maxX - minX + 1L;
            long height = (long) maxY - minY + 1L;
            long depth = (long) maxZ - minZ + 1L;
            try {
                return Math.multiplyExact(Math.multiplyExact(width, height), depth);
            } catch (ArithmeticException overflow) {
                return Long.MAX_VALUE;
            }
        }

        private BlockPos minPos() {
            return new BlockPos(minX, minY, minZ);
        }

        private BlockPos maxPos() {
            return new BlockPos(maxX, maxY, maxZ);
        }
    }
}
