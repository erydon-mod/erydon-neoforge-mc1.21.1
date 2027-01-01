package com.oliver.erydon.migration;

import com.oliver.erydon.block.GlazingVerticalSlopeBlock;
import com.oliver.erydon.client.migration.IdAliasSearchVocabulary;
import com.oliver.erydon.item.GlazingVerticalDiagonalItem;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.Registry;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.Direction;

import java.util.List;

/** Actual permanent aliases, command lookup and saved block/item data for the four renamed panes. */
public final class GlazingVerticalDiagonalMigrationLaunchChecks {
    public static void run() throws Exception {
        int states = 0;
        for (String finish : List.of("tinted", "silver", "crystal", "bronze")) {
            String oldPath = "glazing_framed_" + finish + "_slope_vertical";
            String path = "glazing_framed_" + finish + "_vertical_diagonal";
            ResourceLocation oldId = ResourceLocation.fromNamespaceAndPath("erydon", oldPath), id = ResourceLocation.fromNamespaceAndPath("erydon", path);
            var entry = ErydonIdMigration.findByCanonicalId(id);
            require(entry != null && entry.permanentAlias() && entry.oldId().equals(oldId), "Missing published glazing migration: " + id);
            Block block;
            if (BuiltInRegistries.BLOCK.containsKey(id)) {
                block = BuiltInRegistries.BLOCK.get(id);
                require(block instanceof GlazingVerticalSlopeBlock, "Vertical diagonal changed its block geometry");
            } else {
                block = Registry.register(BuiltInRegistries.BLOCK, id, new GlazingVerticalSlopeBlock(BlockBehaviour.Properties.ofFullCopy(Blocks.GLASS)));
                Registry.register(BuiltInRegistries.ITEM, id, new GlazingVerticalDiagonalItem(block, new Item.Properties()));
            }
            // Invoke exactly the registration used by the complete production startup loop.
            ErydonIdMigration.registerAlias(entry);
            Item item = BuiltInRegistries.ITEM.get(id);
            require(BuiltInRegistries.BLOCK.get(oldId) == block && BuiltInRegistries.ITEM.get(oldId) == item, "Published block/item alias did not resolve");
            var itemLookup = BuiltInRegistries.ITEM.asLookup();
            require(itemLookup.get(ResourceKey.create(Registries.ITEM, oldId)).orElseThrow().value() == item,
                    "Registry-key lookup lost a published item alias " + oldId);
            require(itemLookup.get(ResourceKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("erydon", oldPath + "_unknown"))).isEmpty(),
                    "Unknown IDs must not resolve to the default item");
            require(!BuiltInRegistries.BLOCK.keySet().contains(oldId) && !BuiltInRegistries.ITEM.keySet().contains(oldId), "Legacy glazing leaked duplicate catalogue entries");
            require(BuiltInRegistries.BLOCK.getKey(block).equals(id) && BuiltInRegistries.ITEM.getKey(item).equals(id), "Alias replaced canonical glazing identity");
            for (Direction facing : Direction.Plane.HORIZONTAL) for (boolean wet : new boolean[]{false, true}) {
                var expected = block.defaultBlockState().setValue(GlazingVerticalSlopeBlock.FACING, facing).setValue(GlazingVerticalSlopeBlock.WATERLOGGED, wet);
                CompoundTag saved = NbtUtils.writeBlockState(expected);
                saved.putString("Name", oldId.toString());
                var restored = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), saved);
                require(restored == expected, "Published world/structure palette lost glazing state: " + saved);
                require(NbtUtils.writeBlockState(restored).getString("Name").equals(id.toString()), "Restored palette did not save canonical ID");
                String command = oldId + "[facing=" + facing.getSerializedName() + ",waterlogged=" + wet + "]";
                require(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), command, false).blockState() == expected,
                        "Published command/tool block state no longer resolves: " + command);
                states++;
            }
            CompoundTag itemNbt = new CompoundTag();
            itemNbt.putString("id", oldId.toString()); itemNbt.putByte("Count", (byte) 7);
            CompoundTag custom = new CompoundTag(); custom.putString("migration_probe", "preserve"); itemNbt.put("tag", custom);
            // Feed a real 1.20.1 inventory entry through Minecraft's component migration.
            var updated = net.minecraft.util.datafix.DataFixers.getDataFixer().update(net.minecraft.util.datafix.fixes.References.ITEM_STACK,
                    new com.mojang.serialization.Dynamic<>(net.minecraft.nbt.NbtOps.INSTANCE, itemNbt), 3465,
                    net.minecraft.SharedConstants.getCurrentVersion().getDataVersion().getVersion());
            var registries = net.minecraft.core.RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY);
            ItemStack stack = ItemStack.parse(registries, updated.getValue()).orElseThrow();
            require(stack.is(item) && stack.getCount() == 7
                            && com.oliver.erydon.util.BlockStateTagHelper.customData(stack).getString("migration_probe").equals("preserve"),
                    "Published inventory item lost identity/count/custom data");
            require(((CompoundTag) stack.save(registries)).getString("id").equals(id.toString()), "Restored inventory did not save canonical ID");
            List<String> vocabulary = IdAliasSearchVocabulary.terms(stack);
            require(vocabulary.containsAll(List.of(oldId.toString(), oldPath, oldPath.replace('_', ' '), entry.oldDisplayName(),
                            id.toString(), path, entry.canonicalDisplayName(), "vertical diagonal", "vertical slope", "ramp", "wedge", "roof", "glass", "pane")),
                    "Creative/item-browser compatibility lost published/current glazing vocabulary: " + id);
        }
        System.out.println("ERYDON_GLAZING_VERTICAL_DIAGONAL_MIGRATION_OK: aliases=4 blockStates=" + states + " itemStacks=4");
    }

    private static void require(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
