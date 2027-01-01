package com.oliver.erydon.perf;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.LevelChunk;

import java.nio.file.Files;
import java.nio.file.Path;

/** Saves and reloads a disposable real chunk with a global block-state palette. */
public final class SavePaletteWorldProbe implements ModInitializer {
    @Override
    public void onInitialize() {
        ServerLifecycleEvents.SERVER_STARTED.register(SavePaletteWorldProbe::run);
    }

    private static void run(MinecraftServer server) {
        try {
            int registrySize = Block.BLOCK_STATE_REGISTRY.size();
            if (registrySize <= 4096) throw new AssertionError("Block registry did not exceed section capacity");
            LevelChunk chunk = server.overworld().getChunk(0, 0);
            LevelChunkSection section = chunk.getSection(chunk.getSectionIndex(80));
            boolean verify = Boolean.getBoolean("erydon.perf.save_palette_world_verify");
            for (int index = 0; index < 257; index++) {
                int x = index % 16;
                int y = (80 + index / 256) & 15;
                int z = index / 16 % 16;
                BlockState expected = Block.BLOCK_STATE_REGISTRY.byId(index);
                if (expected == null) throw new AssertionError("Missing block state " + index);
                if (verify) {
                    BlockState actual = section.getBlockState(x, y, z);
                    if (actual != expected) {
                        throw new AssertionError("Saved block state " + index + " reloaded as " + actual);
                    }
                } else {
                    section.setBlockState(x, y, z, expected);
                }
            }
            if (!verify) {
                chunk.setUnsaved(true);
                server.saveEverything(false, true, true);
            }
            Files.writeString(Path.of(verify ? "verified.txt" : "saved.txt"),
                    "states=257 registry=" + registrySize + "\n");
            System.out.println("ERYDON_SAVE_PALETTE_WORLD_OK: verify=" + verify
                    + " states=257 registry=" + registrySize);
            server.halt(false);
        } catch (Throwable failure) {
            failure.printStackTrace();
            server.halt(false);
            throw new AssertionError("Disposable world save/reload failed", failure);
        }
    }
}
