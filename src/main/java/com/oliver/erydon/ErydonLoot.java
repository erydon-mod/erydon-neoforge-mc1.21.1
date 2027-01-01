package com.oliver.erydon;

import net.fabricmc.fabric.api.loot.v2.LootTableEvents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.predicates.ExplosionCondition;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.providers.number.ConstantValue;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;

public final class ErydonLoot {

    public static void init() {
        LootTableEvents.REPLACE.register((key, original, source) -> {
            ResourceLocation id = key.location();
            // Only touch our own tables
            // Assumes you have public static final String MOD_ID = "erydon" in Erydon.java
            if (!id.getNamespace().equals(Erydon.MOD_ID)) {
                return null;
            }

            // Only block loot tables: erydon:blocks/<block_name>
            if (!id.getPath().startsWith("blocks/")) {
                return null;
            }

            // If a real loot table exists (JSON or datapack), leave it alone
            if (original != LootTable.EMPTY) {
                return null;
            }

            // erydon:blocks/aganite_block -> erydon:aganite_block
            String blockPath = id.getPath().substring("blocks/".length());
            ResourceLocation blockId = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, blockPath);
            Block block = BuiltInRegistries.BLOCK.get(blockId);

            // Unknown id? Don't crash, just skip.
            if (block == Blocks.AIR) {
                return null;
            }

            LootPool.Builder pool = LootPool.lootPool()
                    .setRolls(ConstantValue.exactly(1.0F))
                    .add(LootItem.lootTableItem(block))
                    .when(ExplosionCondition.survivesExplosion());

            return LootTable.lootTable()
                    .setParamSet(LootContextParamSets.BLOCK)
                    .withPool(pool)
                    .build();
        });
    }

    private ErydonLoot() {
        // no instantiation
    }
}
