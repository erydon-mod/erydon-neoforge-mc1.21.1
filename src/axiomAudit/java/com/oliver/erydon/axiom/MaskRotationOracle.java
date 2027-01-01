package com.oliver.erydon.axiom;

import com.oliver.erydon.block.CeilingBlock;
import com.oliver.erydon.block.CoverBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

final class MaskRotationOracle {
    private MaskRotationOracle() {}

    /** Serialized mask after a clockwise world Y turn, or null for an unrelated property. */
    static String expected(BlockState original, Property<?> property) {
        if (original.getBlock() instanceof CeilingBlock && property == CeilingBlock.UNUSED) {
            int mask = original.getValue(CeilingBlock.UNUSED).mask();
            // N/E/S/W walls and NE/SE/SW/NW corners form separate clockwise rings.
            int rotated = (turnRing(mask >>> 4, 1) << 4) | turnRing(mask, 1);
            return CeilingBlock.CeilingHiddenState.fromMask(rotated).getSerializedName();
        }
        if (original.getBlock() instanceof CoverBlock && property == CoverBlock.EXT) {
            int mask = original.getValue(CoverBlock.EXT).mask;
            if (original.getValue(CoverBlock.SIZE) == CoverBlock.CoverSize.LARGE) {
                // Project the quarter-turn into the model frames from the cover blockstate JSON.
                // UP reverses the horizontal plane. NORTH is the only wall using x=270
                // instead of x=90, so entering or leaving it reverses both local axes.
                int quarters = switch (original.getValue(CoverBlock.ATTACH)) {
                    case DOWN -> 1;
                    case UP -> 3;
                    case NORTH, WEST -> 2;
                    case SOUTH, EAST -> 0;
                };
                mask = turnRing(mask, quarters);
            }
            return CoverBlock.CoverExt.fromMask(mask).getSerializedName();
        }
        return null;
    }

    private static int turnRing(int bits, int quarters) {
        int ring = bits & 15;
        return ((ring << quarters) | (ring >>> (4 - quarters))) & 15;
    }
}
