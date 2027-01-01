package com.oliver.erydon.perf;

import com.sun.management.ThreadMXBean;
import com.mojang.serialization.Codec;
import net.fabricmc.loader.api.entrypoint.PreLaunchEntrypoint;
import net.minecraft.server.Bootstrap;
import net.minecraft.SharedConstants;
import net.minecraft.nbt.Tag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.core.IdMap;
import net.minecraft.world.level.chunk.PalettedContainer;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.lang.management.ManagementFactory;
import java.util.HexFormat;
import java.util.Iterator;

/** Exercises the actual Minecraft palette codec with and without the save-only cap. */
public final class SavePaletteLaunchProbe implements PreLaunchEntrypoint {
    @Override
    public void onPreLaunch() {
        try {
            SharedConstants.tryDetectVersion();
            Bootstrap.bootStrap();
            StringBuilder results = new StringBuilder();
            run(results, "block-uniform", 16, 1, PalettedContainer.Strategy.SECTION_STATES);
            run(results, "block-local", 16, 4, PalettedContainer.Strategy.SECTION_STATES);
            run(results, "block-global", 16, 257, PalettedContainer.Strategy.SECTION_STATES);
            run(results, "biome-uniform", 9, 1, PalettedContainer.Strategy.SECTION_BIOMES);
            run(results, "biome-global", 9, 64, PalettedContainer.Strategy.SECTION_BIOMES);
            // Repeated global IDs near the registry limit must stay distinct even
            // when only the compacted output indices fit in a short.
            run(results, "block-wide-repeated", 20, 521, PalettedContainer.Strategy.SECTION_STATES, true);
            // The baseline allocates the reported 24-bit temporary table here.
            run(results, "block-24bit-4096", 24, 4096, PalettedContainer.Strategy.SECTION_STATES);
            Files.writeString(Path.of("palette-report.txt"), results, StandardCharsets.UTF_8);
            System.out.println("ERYDON_SAVE_PALETTE_OK: cap="
                    + Boolean.getBoolean("erydon.perf.save_palette_cap") + "\n" + results);
            System.exit(0);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
    }

    private static void run(StringBuilder results, String name, int registryBits, int distinct,
                            PalettedContainer.Strategy provider) throws Exception {
        run(results, name, registryBits, distinct, provider, false);
    }

    private static void run(StringBuilder results, String name, int registryBits, int distinct,
                            PalettedContainer.Strategy provider, boolean highIds) throws Exception {
        var ids = new SyntheticIds(registryBits, distinct, highIds);
        int edge = provider.size() == 4096 ? 16 : 4;
        var container = new PalettedContainer<>(ids, ids.byId(0), provider);
        for (int index = 0; index < provider.size(); index++) {
            container.set(index % edge, index / edge % edge, index / (edge * edge),
                    ids.values[index % distinct]);
        }
        Codec<PalettedContainer<Integer>> codec = PalettedContainer.codecRW(
                ids, Codec.INT, provider, ids.byId(0));
        ThreadMXBean allocations = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        if (!allocations.isThreadAllocatedMemoryEnabled()) allocations.setThreadAllocatedMemoryEnabled(true);
        long before = allocations.getThreadAllocatedBytes(Thread.currentThread().getId());
        Tag encoded = codec.encodeStart(NbtOps.INSTANCE, container)
                .getOrThrow(AssertionError::new);
        long allocated = allocations.getThreadAllocatedBytes(Thread.currentThread().getId()) - before;
        if (name.equals("block-24bit-4096")) {
            boolean cap = Boolean.getBoolean("erydon.perf.save_palette_cap");
            if (cap && allocated > 32L * 1024 * 1024 || !cap && allocated < 200L * 1024 * 1024) {
                throw new AssertionError("Save-palette allocation did not match cap=" + cap + ": " + allocated);
            }
            System.out.println("ERYDON_SAVE_PALETTE_ALLOCATION: cap=" + cap + " bytes=" + allocated);
        }
        PalettedContainer<Integer> decoded = codec.parse(NbtOps.INSTANCE, encoded)
                .getOrThrow(AssertionError::new);
        for (int index = 0; index < provider.size(); index++) {
            int actual = decoded.get(index % edge, index / edge % edge, index / (edge * edge));
            if (actual != ids.values[index % distinct]) {
                throw new AssertionError(name + " changed value at " + index + ": " + actual);
            }
        }
        byte[] digest = MessageDigest.getInstance("SHA-256")
                .digest(encoded.toString().getBytes(StandardCharsets.UTF_8));
        results.append(name).append('=').append(HexFormat.of().formatHex(digest)).append('\n');
    }

    private static final class SyntheticIds implements IdMap<Integer> {
        private final int size;
        private final Integer[] values;

        private final boolean highIds;

        private SyntheticIds(int bits, int distinct, boolean highIds) {
            size = 1 << bits;
            this.highIds = highIds;
            values = new Integer[distinct];
            for (int index = 0; index < distinct; index++) values[index] = highIds && index > 0 ? size - index : index;
        }

        @Override public int getId(Integer value) { return value; }
        @Override public Integer byId(int id) {
            int index = highIds && id > 0 ? size - id : id;
            return index < values.length ? values[index] : Integer.valueOf(id);
        }
        @Override public int size() { return size; }
        @Override public Iterator<Integer> iterator() {
            return new Iterator<>() {
                private int next;
                @Override public boolean hasNext() { return next < size; }
                @Override public Integer next() { return byId(next++); }
            };
        }
    }
}
