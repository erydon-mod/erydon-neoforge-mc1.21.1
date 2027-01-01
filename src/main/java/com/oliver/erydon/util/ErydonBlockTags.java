package com.oliver.erydon.util;

import com.oliver.erydon.Erydon;
import net.minecraft.world.level.block.Block;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.ResourceLocation;

/** Functional block tags; these are not player-facing item catalogue categories. */
public final class ErydonBlockTags {
    public static final TagKey<Block> IMPERMEABLE = TagKey.create(
            Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "internal/impermeable"));

    private ErydonBlockTags() { }
}
