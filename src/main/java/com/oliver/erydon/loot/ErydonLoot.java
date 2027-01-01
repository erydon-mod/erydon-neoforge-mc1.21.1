package com.oliver.erydon.loot;

import com.oliver.erydon.Erydon;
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
            // Only touch our own loot tables
            if (!id.getNamespace().equals(Erydon.MOD_ID)) {
                return null;
            }

            // Only block loot tables: erydon:blocks/<block_name>
            if (!id.getPath().startsWith("blocks/")) {
                return null;
            }

            // If there *is* a real table (from our JSON or a datapack), don't replace it
            if (original != LootTable.EMPTY) {
                return null;
            }

            // Derive the block id: erydon:blocks/aganite_block -> erydon:aganite_block
            String blockPath = id.getPath().substring("blocks/".length());
            ResourceLocation blockId = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, blockPath);
            Block block = BuiltInRegistries.BLOCK.get(blockId);

            // If somehow there is no such block, bail out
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
        // no-op
    }
}
