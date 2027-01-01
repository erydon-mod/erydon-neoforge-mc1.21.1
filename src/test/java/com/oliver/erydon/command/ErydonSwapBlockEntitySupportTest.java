package com.oliver.erydon.command;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ErydonSwapBlockEntitySupportTest {
    @Test
    void overlayPlanSwapsSharedMetalCoversBothWaysWithoutChangingCornicesOrCoverSettings() throws Exception {
        for (String metal : new String[]{"bronze", "silver"}) {
            String target = metal.equals("bronze") ? "silver" : "bronze";
            var forward = ErydonSwapCommand.resolveOverlayPlan(metal, target);
            var reverse = ErydonSwapCommand.resolveOverlayPlan(target, metal);
            CompoundTag original = new CompoundTag();
            original.putString("id", "erydon:cornice_assembly");
            original.putInt("Version", 1);
            ListTag cornices = new ListTag();
            CompoundTag cornice = new CompoundTag();
            cornice.putString("Name", "erydon:aganite_cornice_modern");
            CompoundTag corniceProperties = new CompoundTag();
            corniceProperties.putString("facing", "west");
            corniceProperties.putString("shape", "diagonal_primary");
            cornice.put("Properties", corniceProperties);
            cornices.add(cornice);
            original.put("Cornices", cornices);
            CompoundTag cover = new CompoundTag();
            cover.putString("Name", "erydon:cover_" + metal);
            CompoundTag properties = new CompoundTag();
            properties.putString("facing", "up");
            properties.putString("size", "large");
            properties.putString("finish", "gloss");
            properties.putString("light", "bright");
            properties.putString("waterlogged", "true");
            properties.putString("ext", "5");
            cover.put("Properties", properties);
            original.put("Cover", cover);

            CompoundTag swapped = ErydonSwapBlockEntitySupport.swapComponents(original,
                    id -> forward.targetId().apply(id).orElse(id));
            assertEquals("erydon:cover_" + target, swapped.getCompound("Cover").getString("Name"));
            assertEquals(properties, swapped.getCompound("Cover").getCompound("Properties"));
            assertEquals(cornices, swapped.getList("Cornices", 10));
            assertEquals("erydon:cover_" + metal, original.getCompound("Cover").getString("Name"));
            assertEquals(original, ErydonSwapBlockEntitySupport.swapComponents(swapped,
                    id -> reverse.targetId().apply(id).orElse(id)));
        }
    }

    @Test
    void sharedCornicesSwapEveryPaidPartAndKeepCoverSettingsAndUndoSource() {
        CompoundTag original = new CompoundTag();
        original.putString("id", "erydon:cornice_assembly");
        original.putInt("Version", 1);
        ListTag parts = new ListTag();
        for (String shape : new String[]{"diagonal_primary", "broad_left_secondary"}) {
            CompoundTag part = new CompoundTag();
            part.putString("Name", "erydon:aganite_cornice_modern");
            CompoundTag properties = new CompoundTag();
            properties.putString("shape", shape);
            properties.putString("facing", "west");
            part.put("Properties", properties);
            parts.add(part);
        }
        original.put("Cornices", parts);
        CompoundTag cover = new CompoundTag();
        cover.putString("Name", "erydon:cover_bronze");
        CompoundTag properties = new CompoundTag();
        properties.putString("finish", "gloss");
        properties.putString("light", "bright");
        cover.put("Properties", properties);
        original.put("Cover", cover);

        CompoundTag swapped = ErydonSwapBlockEntitySupport.swapComponents(original, id ->
                id.getPath().equals("aganite_cornice_modern")
                        ? ResourceLocation.fromNamespaceAndPath("erydon", "aganite_aged_cornice_modern") : id);
        ListTag actual = swapped.getList("Cornices", 10);
        assertEquals(2, actual.size());
        for (int index = 0; index < actual.size(); index++) {
            assertEquals("erydon:aganite_aged_cornice_modern", actual.getCompound(index).getString("Name"));
            assertEquals(parts.getCompound(index).getCompound("Properties"), actual.getCompound(index).getCompound("Properties"));
            assertEquals("erydon:aganite_cornice_modern", parts.getCompound(index).getString("Name"));
        }
        assertEquals(cover, swapped.getCompound("Cover"));
        assertEquals(original, ErydonSwapBlockEntitySupport.swapComponents(swapped,
                id -> id.getPath().equals("aganite_aged_cornice_modern")
                        ? ResourceLocation.fromNamespaceAndPath("erydon", "aganite_cornice_modern") : id));
    }

    @Test
    void fountainPlinthConversionPreservesPropertiesBowlsAndOriginalUndoData() {
        CompoundTag original = new CompoundTag();
        original.putString("id", "daedalon:fountain_basin");
        original.putInt("BowlCount", 3);
        CompoundTag plinth = new CompoundTag();
        plinth.putString("Name", "daedalon:aganite_kion_plinth");
        CompoundTag properties = new CompoundTag();
        properties.putString("facing", "west");
        properties.putString("size", "large");
        plinth.put("Properties", properties);
        original.put("Plinth", plinth);

        CompoundTag swapped = ErydonSwapBlockEntitySupport.swapComponents(original,
                id -> ResourceLocation.fromNamespaceAndPath("daedalon", "aganite_aged_kion_plinth"));
        assertEquals("daedalon:aganite_aged_kion_plinth", swapped.getCompound("Plinth").getString("Name"));
        assertEquals(properties, swapped.getCompound("Plinth").getCompound("Properties"));
        assertEquals(3, swapped.getInt("BowlCount"));
        assertEquals("daedalon:aganite_kion_plinth", original.getCompound("Plinth").getString("Name"));
        assertEquals(original, ErydonSwapBlockEntitySupport.swapComponents(original, id -> id));
    }

    @Test
    void unrelatedBlockEntityDataIsNeverInterpretedAsAFountain() {
        CompoundTag original = new CompoundTag();
        original.putString("id", "minecraft:chest");
        original.putString("CustomName", "Test");
        assertEquals(original, ErydonSwapBlockEntitySupport.swapComponents(original, id -> {
            fail("Unrelated data must not be remapped");
            return id;
        }));
        assertNull(ErydonSwapBlockEntitySupport.swapComponents(null, id -> id));
    }
}
