package com.oliver.erydon.command;

import com.mojang.authlib.GameProfile;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.oliver.erydon.util.ClusterRecalcSupport;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.Vec2;
import net.minecraft.world.phys.Vec3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import java.util.function.Supplier;

/** Opt-in authoring tool. Only writes to the disposable gallery, never to source resources. */
public final class ShowcaseGallery implements ModInitializer {
    @Override public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(this::build);
    }

    private void build(MinecraftServer server) {
        try {
            var world = server.overworld();
            for (var style : ErydonBlockTypeShowcase.Style.values()) {
                generate(world, new BlockPos(8 + 48 * style.ordinal(), 4, 8), style);
            }
            Files.writeString(Path.of("verified.txt"), "Both showcase templates verified.\n");
        } catch (Exception error) {
            throw new IllegalStateException("Could not generate the showcase templates", error);
        } finally {
            server.halt(false);
        }
    }

    private static void generate(ServerLevel world, BlockPos origin, ErydonBlockTypeShowcase.Style style) throws Exception {
        var design = ShowcaseLayouts.design(style);
        var size = new BlockPos(style.width, style.height, style.depth);
        var end = origin.offset(size).offset(-1, -1, -1);
        clear(world, origin, end);
        // Put full supports in first. The same cluster pass runs after a command placement.
        for (boolean solid : new boolean[]{true, false}) {
            design.cells.forEach((offset, state) -> {
                BlockPos pos = origin.offset(offset);
                if (state.isSolidRender(world, pos) == solid) world.setBlock(pos, state, Block.UPDATE_ALL);
            });
        }
        var result = ClusterRecalcSupport.scanBox(world, new ClusterRecalcSupport.Box(
                origin.getX(), origin.getY(), origin.getZ(), end.getX(), end.getY(), end.getZ()));
        System.out.println(style + " " + result);
        if (result.skippedClusters() != 0 || result.unloadedChunks() != 0) throw new AssertionError(result);
        design.labels.forEach((offset, label) -> {
            var sign = (SignBlockEntity) world.getBlockEntity(origin.offset(offset));
            SignText text = new SignText().setColor(DyeColor.YELLOW).setHasGlowingText(true);
            String prefix = "showcase.erydon.blocktypes." + style.key + "." + label;
            int lines = switch (label) {
                case "title", "ceiling", "grand" -> 3;
                case "window" -> style == ErydonBlockTypeShowcase.Style.GEORGIAN ? 3 : 2;
                case "surround" -> style == ErydonBlockTypeShowcase.Style.GOTHIC ? 3 : 2;
                default -> 2;
            };
            for (int i = 1; i <= lines; i++) {
                int row = lines == 2 ? i : i - 1;
                text = text.setMessage(row, Component.translatable(prefix + ".line" + i));
            }
            sign.setText(text, true);
            sign.setText(text, false);
            sign.setChanged();
        });
        var template = new StructureTemplate();
        template.fillFromWorld(world, origin, size, false, Blocks.AIR);
        NbtIo.writeCompressed(template.save(new CompoundTag()), Path.of(style.key + ".nbt"));
        verify(world, origin, design);
        BlockPos copy = origin.offset(0, 0, 48);
        clear(world, copy, end.offset(0, 0, 48));
        placeByCommand(world, copy, style);
        verify(world, copy, design);
        export(world, copy, design, style);
        System.out.println(style + " verified " + design.cells.size() + " blocks and " + design.labels.size() + " signs");
    }

    private static void placeByCommand(ServerLevel world, BlockPos origin, ErydonBlockTypeShowcase.Style style)
            throws Exception {
        // Load the exported file back through Minecraft. Only the disposable server's in-memory
        // copy is replaced, so a new design can be tested before it is added to the source tree.
        var manager = world.getStructureManager();
        var template = manager.getOrCreate(ResourceLocation.fromNamespaceAndPath("erydon", "showcase/blocktypes/" + style.key));
        template.load(BuiltInRegistries.BLOCK.asLookup(), NbtIo.readCompressed(Path.of(style.key + ".nbt"), net.minecraft.nbt.NbtAccounter.unlimitedHeap()));
        var server = world.getServer();
        var dispatcher = server.getCommands().getDispatcher();
        var player = new ServerPlayer(server, world, new GameProfile(UUID.randomUUID(), "Visitor"), net.minecraft.server.level.ClientInformation.createDefault());
        var source = new CommandSourceStack(CommandSource.NULL, Vec3.atLowerCornerOf(origin.offset(-1, 0, -1)), Vec2.ZERO,
                world, 2, "Visitor", Component.literal("Visitor"), server, player) {
            String suggestion;
            @Override public void sendSuccess(Supplier<Component> message, boolean broadcast) {
                var click = message.get().getStyle().getClickEvent();
                if (click != null && click.getAction() == ClickEvent.Action.SUGGEST_COMMAND) suggestion = click.getValue();
            }
        };
        world.setBlockAndUpdate(origin, Blocks.GOLD_BLOCK.defaultBlockState());
        String base = "erydon showcase blocktypes " + style.key;
        if (dispatcher.execute(base, source) != style.displays || source.suggestion == null
                || !source.suggestion.matches("/" + base + " [1-9][0-9]")) {
            throw new AssertionError("Missing confirmation for " + base);
        }
        String confirmation = source.suggestion.substring(1);
        String other = style == ErydonBlockTypeShowcase.Style.GOTHIC ? "georgian" : "gothic";
        try {
            dispatcher.execute(confirmation.replace(style.key, other), source);
            throw new AssertionError("Accepted a confirmation for the wrong showcase");
        } catch (CommandSyntaxException expected) {
            if (!world.getBlockState(origin).is(Blocks.GOLD_BLOCK)) throw new AssertionError("Premature placement");
        }
        if (dispatcher.execute(confirmation, source) != style.displays) throw new AssertionError("Wrong display count");
    }

    private static void clear(ServerLevel world, BlockPos min, BlockPos max) {
        for (BlockPos pos : BlockPos.betweenClosed(min, max)) world.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
    }

    private static void verify(ServerLevel world, BlockPos origin, ShowcaseLayouts design) {
        design.cells.forEach((offset, expected) -> {
            BlockPos pos = origin.offset(offset);
            BlockState found = world.getBlockState(pos);
            if (found.getBlock() != expected.getBlock() || !found.canSurvive(world, pos)) {
                throw new AssertionError("At " + offset + " expected " + expected + " but found " + found);
            }
            if (design.labels.containsKey(offset)) {
                var sign = (SignBlockEntity) world.getBlockEntity(pos);
                if (sign.getText(true).getMessage(1, false).getString().isEmpty()
                        || !sign.getText(true).getMessage(1, false).equals(sign.getText(false).getMessage(1, false))) {
                    throw new AssertionError("Missing sign label at " + pos);
                }
            }
        });
    }

    // Preserve local origins and block states alongside the outline boxes for offline previews.
    private static void export(ServerLevel world, BlockPos origin, ShowcaseLayouts design, ErydonBlockTypeShowcase.Style style)
            throws IOException {
        var lines = new StringBuilder();
        design.cells.forEach((offset, expected) -> {
            var pos = origin.offset(offset);
            var state = world.getBlockState(pos);
            var name = BlockStateParser.serialize(state);
            state.getShape(world, pos).forAllBoxes((a, b, c, d, e, f) -> {
                int x = offset.getX(), y = offset.getY(), z = offset.getZ();
                lines.append(name).append('\t').append(x + a).append('\t').append(y + b).append('\t').append(z + c)
                        .append('\t').append(x + d).append('\t').append(y + e).append('\t').append(z + f)
                        .append('\t').append(x).append('\t').append(y).append('\t').append(z).append('\n');
            });
        });
        Files.writeString(Path.of(style.key + ".tsv"), lines.toString());
    }
}
