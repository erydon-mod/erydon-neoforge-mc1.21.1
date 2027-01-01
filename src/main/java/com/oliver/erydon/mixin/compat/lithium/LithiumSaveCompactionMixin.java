package com.oliver.erydon.mixin.compat.lithium;

import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.util.SimpleBitStorage;
import net.minecraft.world.level.chunk.GlobalPalette;
import net.minecraft.world.level.chunk.Palette;
import net.minecraft.world.level.chunk.PalettedContainer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/** Lithium 0.15 only. Its optional serializer may be disabled in lithium.properties. */
@Mixin(value = PalettedContainer.class, priority = 1100)
abstract class LithiumSaveCompactionMixin {
    private static final boolean CAP_LITHIUM_COMPACTION =
            Boolean.parseBoolean(System.getProperty("erydon.perf.save_palette_cap", "true"));

    // Lithium's short[mask + 1] costs 32 MiB for a 24-bit registry, even though
    // the section contains only 4096 blocks. For wide global IDs the temporary
    // palette is already a bounded identity map. Populate it in storage order.
    @WrapWithCondition(method = "pack", require = 0, allow = 1, at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/lithium/common/world/chunk/CompactingPackedIntegerArray;lithium$compact",
            remap = false))
    private <T> boolean erydon$compactWideBlockIds(@Coerce Object storage, Palette<T> source,
                                                  Palette<T> destination, short[] indices) {
        if (!CAP_LITHIUM_COMPACTION || !(storage instanceof SimpleBitStorage packed)
                || !(source instanceof GlobalPalette<?>) || packed.getBits() < 20
                || indices.length != 4096 || packed.getSize() != indices.length) {
            return true;
        }
        for (int i = 0; i < indices.length; i++) {
            indices[i] = (short) destination.idFor(source.valueFor(packed.get(i)));
        }
        return false;
    }
}
