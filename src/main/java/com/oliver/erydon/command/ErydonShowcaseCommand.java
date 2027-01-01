package com.oliver.erydon.command;

import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.command.ErydonBlockTypeShowcase.Style;
import com.oliver.erydon.migration.ErydonIdMigration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.HoverEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.TreeMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.UUID;

import static net.minecraft.commands.Commands.argument;
import static net.minecraft.commands.Commands.literal;

public final class ErydonShowcaseCommand {

    private static final int PAD_SIZE = 6;
    private static final int CELL_STRIDE = PAD_SIZE + 1;
    private static final int SECTION_GAP_ROWS = 1;
    private static final long CONFIRMATION_WINDOW_MILLIS = 300_000L;
    private static final SuggestionProvider<CommandSourceStack> NO_SUGGESTIONS =
            (context, builder) -> builder.buildFuture();

    private static final Map<String, Integer> VARIANT_ORDER = createVariantOrder();
    private static final Map<String, Integer> GLAZING_ORDER = createGlazingOrder();
    private static final Map<UUID, PendingShowcase> PENDING_SHOWCASES = new HashMap<>();

    private static final SimpleCommandExceptionType NO_TEXTURE_BLOCKS =
            new SimpleCommandExceptionType(Component.literal("No ERYDON texture blocks were found for the showcase."));
    private static final SimpleCommandExceptionType NO_PENDING_SHOWCASE =
            new SimpleCommandExceptionType(Component.literal("No matching showcase placement is pending. Run the showcase command again."));
    private static final SimpleCommandExceptionType SHOWCASE_CONFIRMATION_EXPIRED =
            new SimpleCommandExceptionType(Component.literal("Showcase confirmation expired. Run the showcase command again."));
    private static final SimpleCommandExceptionType SHOWCASE_WRONG_WORLD =
            new SimpleCommandExceptionType(Component.literal("Confirm the showcase in the same world where it was prepared."));
    private static final SimpleCommandExceptionType SHOWCASE_WRONG_CODE =
            new SimpleCommandExceptionType(Component.literal("Incorrect confirmation code. Use the code from the warning, or run the showcase command again."));

    private ErydonShowcaseCommand() {
    }

    public static LiteralArgumentBuilder<CommandSourceStack> createCommand() {
        var blockTypes = literal("blocktypes");
        for (Style style : Style.values()) {
            blockTypes.then(choice(style.key, style));
        }
        return literal("showcase").then(choice("texture", null)).then(blockTypes);
    }

    // Only the material grid has no architectural style.
    private static LiteralArgumentBuilder<CommandSourceStack> choice(String name, @Nullable Style style) {
        return literal(name)
                .executes(ctx -> style == null ? prepareTextureShowcase(ctx.getSource())
                        : prepareBlockTypes(ctx.getSource(), style))
                .then(argument("confirmation_code", IntegerArgumentType.integer(10, 99))
                        .suggests(NO_SUGGESTIONS)
                        .executes(ctx -> confirmShowcase(ctx.getSource(),
                                IntegerArgumentType.getInteger(ctx, "confirmation_code"), style)));
    }

    private static int prepareTextureShowcase(CommandSourceStack source) throws CommandSyntaxException {
        TextureShowcasePlan plan = buildTexturePlan();
        if (plan.totalPads() == 0) {
            throw NO_TEXTURE_BLOCKS.create();
        }

        String details = "Footprint: "
                + plan.width() + "x" + plan.depth()
                + " blocks, " + plan.familyColumns() + " columns x " + plan.textureRows() + " variant rows"
                + (plan.includesGlazing() ? " plus glazing." : ".");
        String note = "Empty white cells mean that variant does not exist for that material.";
        return prepareShowcase(source, null, plan, Component.literal(details), Component.literal(note));
    }

    private static int prepareBlockTypes(CommandSourceStack source, Style style) throws CommandSyntaxException {
        var plan = style.prepare(source.getLevel(), BlockPos.containing(source.getPosition()).getY());
        return prepareShowcase(source, style, plan, Component.translatable("showcase.erydon.blocktypes.details",
                        plan.width(), plan.height(), plan.depth(), plan.displayCount()),
                Component.translatable("showcase.erydon.blocktypes.note"));
    }

    private static int prepareShowcase(CommandSourceStack source,
                                       @Nullable Style type,
                                       ShowcasePlacementPlan plan,
                                       Component detailsMessage,
                                       Component noteMessage) throws CommandSyntaxException {
        pruneExpiredPendingShowcases();

        int confirmationCode = ThreadLocalRandom.current().nextInt(10, 100);
        ServerPlayer player = source.getPlayerOrException();
        BlockPos outerMin = BlockPos.containing(source.getPosition()).offset(1, 0, 1);
        int replacedBlocks = countOccupiedBlocksInFootprint(source.getLevel(), outerMin, plan);
        PENDING_SHOWCASES.put(player.getUUID(), new PendingShowcase(
                type,
                source.getLevel().dimension(),
                outerMin,
                plan,
                confirmationCode,
                System.currentTimeMillis()
        ));

        BlockPos outerMax = outerMin.offset(plan.width() - 1, plan.height() - 1, plan.depth() - 1);
        String command = "/erydon showcase " + (type == null ? "texture" : "blocktypes " + type.key)
                + " " + confirmationCode;
        Component header = (type == null ? Component.literal("Texture showcase ready.")
                : Component.translatable("showcase.erydon.blocktypes.ready", type.title())).withStyle(ChatFormatting.GOLD);
        Component details = detailsMessage.copy().withStyle(ChatFormatting.YELLOW);
        Component bounds = Component.literal("Area: " + formatPos(outerMin) + " to " + formatPos(outerMax)
                + ". Existing non-air blocks replaced in this volume: " + replacedBlocks + ".")
                .withStyle(ChatFormatting.YELLOW);
        Component note = noteMessage.copy().withStyle(ChatFormatting.YELLOW);
        Component confirm = Component.literal("To place within 5 minutes: " + command)
                .withStyle(ChatFormatting.GREEN)
                .withStyle(style -> style
                        .withClickEvent(new ClickEvent(ClickEvent.Action.SUGGEST_COMMAND, command))
                        .withHoverEvent(new HoverEvent(HoverEvent.Action.SHOW_TEXT,
                                Component.literal("Click to insert the exact confirmation command."))));

        source.sendSuccess(() -> header, false);
        source.sendSuccess(() -> details, false);
        source.sendSuccess(() -> bounds, false);
        source.sendSuccess(() -> note, false);
        source.sendSuccess(() -> confirm, false);
        return plan.displayCount();
    }

    private static int confirmShowcase(CommandSourceStack source,
                                       int confirmationCode,
                                       @Nullable Style expectedType) throws CommandSyntaxException {
        pruneExpiredPendingShowcases();

        ServerPlayer player = source.getPlayerOrException();
        PendingShowcase pending = PENDING_SHOWCASES.get(player.getUUID());
        if (pending == null || pending.type() != expectedType) {
            throw NO_PENDING_SHOWCASE.create();
        }
        if (isExpired(pending)) {
            PENDING_SHOWCASES.remove(player.getUUID());
            throw SHOWCASE_CONFIRMATION_EXPIRED.create();
        }
        if (!pending.worldKey().equals(source.getLevel().dimension())) {
            throw SHOWCASE_WRONG_WORLD.create();
        }
        if (pending.confirmationCode() != confirmationCode) {
            throw SHOWCASE_WRONG_CODE.create();
        }

        PENDING_SHOWCASES.remove(player.getUUID());
        clearShowcaseVolume(source.getLevel(), pending.outerMin(), pending.plan());
        pending.plan().place(source.getLevel(), pending.outerMin());

        BlockPos outerMax = pending.outerMin().offset(
                pending.plan().width() - 1,
                pending.plan().height() - 1,
                pending.plan().depth() - 1);
        int count = pending.plan().displayCount();
        Component message = expectedType == null
                ? Component.literal("Placed texture showcase with " + count + " pads from "
                        + formatPos(pending.outerMin()) + " to " + formatPos(outerMax) + ".")
                : Component.translatable("showcase.erydon.blocktypes.placed", expectedType.title(), count,
                        formatPos(pending.outerMin()), formatPos(outerMax));
        source.sendSuccess(() -> message, false);
        return count;
    }

    private static TextureShowcasePlan buildTexturePlan() {
        TreeSet<String> families = new TreeSet<>();
        Map<String, Map<String, ShowcaseEntry>> entriesByVariant = new TreeMap<>();
        List<ShowcaseEntry> glazingEntries = new ArrayList<>();

        for (ResourceLocation id : BuiltInRegistries.BLOCK.keySet()) {
            if (!Erydon.MOD_ID.equals(id.getNamespace())) {
                continue;
            }

            String path = id.getPath();
            String resourcePath = ErydonIdMigration.legacyResourcePath(path);
            if (!isTextureBlockPath(resourcePath)) {
                continue;
            }

            Block block = BuiltInRegistries.BLOCK.get(id);
            ShowcaseEntry entry = new ShowcaseEntry(
                    path, block.defaultBlockState(), normalizeVariant(resourcePath));
            if (resourcePath.startsWith("glazing_")) {
                glazingEntries.add(entry);
                continue;
            }

            String family = extractFamily(resourcePath);
            families.add(family);
            String partnerFamily = extractWeavePartnerFamily(resourcePath);
            if (partnerFamily != null) {
                families.add(partnerFamily);
            }

            placeEntryInVariantRow(entriesByVariant.computeIfAbsent(entry.variant(), key -> new HashMap<>()),
                    family, partnerFamily, entry);
        }

        List<ShowcaseRow> placedRows = new ArrayList<>();
        int gridRow = 0;
        int totalPads = 0;
        int familyColumns = families.size();
        int textureRows = 0;

        List<String> orderedFamilies = List.copyOf(families);
        List<Map.Entry<String, Map<String, ShowcaseEntry>>> orderedVariants = new ArrayList<>(entriesByVariant.entrySet());
        orderedVariants.sort(variantRowComparator(familyColumns));

        for (Map.Entry<String, Map<String, ShowcaseEntry>> variantEntry : orderedVariants) {
            Map<String, ShowcaseEntry> rowEntries = variantEntry.getValue();
            List<ShowcaseCell> cells = new ArrayList<>(familyColumns);
            for (int column = 0; column < orderedFamilies.size(); column++) {
                String family = orderedFamilies.get(column);
                ShowcaseEntry entry = rowEntries.get(family);
                if (entry != null) {
                    cells.add(new ShowcaseCell(column, entry));
                    totalPads++;
                }
            }
            placedRows.add(new ShowcaseRow(variantEntry.getKey(), gridRow, List.copyOf(cells)));
            gridRow++;
            textureRows++;
        }

        boolean includesGlazing = !glazingEntries.isEmpty();
        int totalRows = gridRow;

        if (includesGlazing) {
            List<ShowcaseEntry> sortedGlazing = new ArrayList<>(glazingEntries);
            sortedGlazing.sort(glazingVariantComparator());
            List<ShowcaseCell> glazingCells = new ArrayList<>(sortedGlazing.size());
            for (int column = 0; column < sortedGlazing.size(); column++) {
                glazingCells.add(new ShowcaseCell(column, sortedGlazing.get(column)));
            }
            gridRow += SECTION_GAP_ROWS;
            placedRows.add(new ShowcaseRow("glazing", gridRow, List.copyOf(glazingCells)));
            gridRow++;
            totalPads += sortedGlazing.size();
            familyColumns = Math.max(familyColumns, sortedGlazing.size());
            totalRows = gridRow;
        }

        if (placedRows.isEmpty() || familyColumns == 0 || totalRows == 0) {
            return new TextureShowcasePlan(List.of(), 0, 0, 0, false, 0, 0);
        }

        int width = (familyColumns * CELL_STRIDE) + 1;
        int depth = (totalRows * CELL_STRIDE) + 1;
        return new TextureShowcasePlan(List.copyOf(placedRows), width, depth, totalPads, includesGlazing, familyColumns, textureRows);
    }

    private static void placeTextureShowcase(ServerLevel world, BlockPos outerMin, TextureShowcasePlan plan) {
        BlockState borderState = Blocks.WHITE_WOOL.defaultBlockState();
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        int minX = outerMin.getX();
        int minY = outerMin.getY();
        int minZ = outerMin.getZ();
        int maxX = minX + plan.width() - 1;
        int maxZ = minZ + plan.depth() - 1;

        for (int z = minZ; z <= maxZ; z++) {
            for (int x = minX; x <= maxX; x++) {
                mutable.set(x, minY, z);
                world.setBlock(mutable, borderState, Block.UPDATE_ALL);
            }
        }

        for (ShowcaseRow row : plan.rows()) {
            int startZ = minZ + 1 + (row.gridRow() * CELL_STRIDE);
            for (ShowcaseCell cell : row.cells()) {
                int startX = minX + 1 + (cell.column() * CELL_STRIDE);
                fillPad(world, mutable, startX, minY, startZ, cell.entry().state());
            }
        }
    }

    private static void fillPad(ServerLevel world, BlockPos.MutableBlockPos mutable, int startX, int y, int startZ, BlockState state) {
        for (int dz = 0; dz < PAD_SIZE; dz++) {
            for (int dx = 0; dx < PAD_SIZE; dx++) {
                mutable.set(startX + dx, y, startZ + dz);
                world.setBlock(mutable, state, Block.UPDATE_ALL);
            }
        }
    }

    private static void pruneExpiredPendingShowcases() {
        long now = System.currentTimeMillis();
        PENDING_SHOWCASES.entrySet().removeIf(entry -> now - entry.getValue().createdAtMillis() > CONFIRMATION_WINDOW_MILLIS);
    }

    private static boolean isExpired(PendingShowcase pending) {
        return System.currentTimeMillis() - pending.createdAtMillis() > CONFIRMATION_WINDOW_MILLIS;
    }

    private static boolean isTextureBlockPath(String path) {
        return path.endsWith("_block") || path.contains("_block_");
    }

    private static int countOccupiedBlocksInFootprint(ServerLevel world,
                                                      BlockPos outerMin,
                                                      ShowcasePlacementPlan plan) {
        int occupied = 0;
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        int minX = outerMin.getX();
        int minY = outerMin.getY();
        int minZ = outerMin.getZ();
        int maxX = minX + plan.width() - 1;
        int maxY = minY + plan.height() - 1;
        int maxZ = minZ + plan.depth() - 1;

        for (int y = minY; y <= maxY; y++) {
            for (int z = minZ; z <= maxZ; z++) {
                for (int x = minX; x <= maxX; x++) {
                    mutable.set(x, y, z);
                    if (!world.getBlockState(mutable).isAir()) {
                        occupied++;
                    }
                }
            }
        }

        return occupied;
    }

    private static void clearShowcaseVolume(ServerLevel world,
                                            BlockPos outerMin,
                                            ShowcasePlacementPlan plan) {
        BlockPos.MutableBlockPos mutable = new BlockPos.MutableBlockPos();
        int maxX = outerMin.getX() + plan.width() - 1;
        int maxY = outerMin.getY() + plan.height() - 1;
        int maxZ = outerMin.getZ() + plan.depth() - 1;

        for (int y = outerMin.getY(); y <= maxY; y++) {
            for (int z = outerMin.getZ(); z <= maxZ; z++) {
                for (int x = outerMin.getX(); x <= maxX; x++) {
                    mutable.set(x, y, z);
                    world.setBlock(mutable, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                }
            }
        }
    }

    private static String extractFamily(String path) {
        int firstSeparator = path.indexOf('_');
        return firstSeparator < 0 ? path : path.substring(0, firstSeparator);
    }

    private static String normalizeVariant(String path) {
        String family = extractFamily(path);
        if (family.length() + 1 >= path.length()) {
            return path;
        }
        String variant = path.substring(family.length() + 1);
        if (variant.endsWith("_weave_bronze_block")) {
            return "weave_bronze_block";
        }
        if (variant.endsWith("_weave_grout_block")) {
            return "weave_grout_block";
        }
        return variant;
    }

    private static String extractWeavePartnerFamily(String path) {
        String family = extractFamily(path);
        if (!path.endsWith("_weave_bronze_block") && !path.endsWith("_weave_grout_block")) {
            return null;
        }

        String withoutFamily = path.substring(family.length() + 1);
        int weaveIndex = withoutFamily.indexOf("_weave_");
        if (weaveIndex <= 0) {
            return null;
        }
        return withoutFamily.substring(0, weaveIndex);
    }

    private static void placeEntryInVariantRow(Map<String, ShowcaseEntry> rowEntries,
                                               String family,
                                               String partnerFamily,
                                               ShowcaseEntry entry) {
        if (!rowEntries.containsKey(family)) {
            rowEntries.put(family, entry);
            return;
        }
        if (partnerFamily != null && !rowEntries.containsKey(partnerFamily)) {
            rowEntries.put(partnerFamily, entry);
        }
    }

    private static Comparator<Map.Entry<String, Map<String, ShowcaseEntry>>> variantRowComparator(int familyCount) {
        return Comparator
                .comparingInt((Map.Entry<String, Map<String, ShowcaseEntry>> entry) -> entry.getValue().size() == familyCount ? 0 : 1)
                .thenComparingInt(entry -> variantRank(entry.getKey()))
                .thenComparing(Map.Entry::getKey);
    }

    private static Comparator<ShowcaseEntry> glazingVariantComparator() {
        return Comparator
                .comparingInt((ShowcaseEntry entry) -> GLAZING_ORDER.getOrDefault(entry.variant(), 100))
                .thenComparing(ShowcaseEntry::path);
    }

    private static int variantRank(String variant) {
        Integer exact = VARIANT_ORDER.get(variant);
        if (exact != null) {
            return exact;
        }
        if (variant.endsWith("_weave_bronze_block")) {
            return 6;
        }
        if (variant.endsWith("_weave_grout_block")) {
            return 7;
        }
        if (variant.endsWith("_block")) {
            return 50;
        }
        return 100;
    }

    private static Map<String, Integer> createVariantOrder() {
        Map<String, Integer> order = new HashMap<>();
        order.put("block", 0);
        order.put("rock_block", 1);
        order.put("block_aged", 2);
        order.put("ashlar_block", 3);
        order.put("herringbone_bronze_block", 4);
        order.put("herringbone_grout_block", 5);
        order.put("weave_bronze_block", 6);
        order.put("weave_grout_block", 7);
        order.put("diaphanes_block", 8);
        order.put("rusticated_block", 9);
        order.put("hewn_block", 10);
        order.put("block_bronzetrim", 11);
        order.put("block_silvertrim", 12);
        order.put("block_bronzeguilloche", 13);
        order.put("block_silverguilloche", 14);
        order.put("block_bronzequatrefoil", 15);
        order.put("block_silverquatrefoil", 16);
        order.put("block_bronzerose", 17);
        order.put("block_silverrose", 18);
        return Map.copyOf(order);
    }

    private static Map<String, Integer> createGlazingOrder() {
        Map<String, Integer> order = new HashMap<>();
        order.put("bronze_block", 0);
        order.put("silver_block", 1);
        order.put("crystal_block", 2);
        order.put("tinted_block", 3);
        return Map.copyOf(order);
    }

    private static String formatPos(BlockPos pos) {
        return pos.getX() + ", " + pos.getY() + ", " + pos.getZ();
    }

    private record PendingShowcase(@Nullable Style type,
                                   ResourceKey<Level> worldKey,
                                   BlockPos outerMin,
                                   ShowcasePlacementPlan plan,
                                   int confirmationCode,
                                   long createdAtMillis) {
    }

    private record TextureShowcasePlan(List<ShowcaseRow> rows,
                                       int width,
                                       int depth,
                                       int totalPads,
                                       boolean includesGlazing,
                                       int familyColumns,
                                       int textureRows) implements ShowcasePlacementPlan {
        @Override
        public int height() {
            return 1;
        }

        @Override
        public int displayCount() {
            return totalPads;
        }

        @Override
        public void place(ServerLevel world, BlockPos outerMin) {
            placeTextureShowcase(world, outerMin, this);
        }
    }

    private record ShowcaseRow(String variant, int gridRow, List<ShowcaseCell> cells) {
    }

    private record ShowcaseCell(int column, ShowcaseEntry entry) {
    }

    private record ShowcaseEntry(String path, BlockState state, String variant) {
    }
}
