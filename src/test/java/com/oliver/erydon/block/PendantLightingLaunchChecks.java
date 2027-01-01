package com.oliver.erydon.block;

import com.oliver.erydon.ErydonConfig;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;

/** Complete saved pendant-state matrix, including changes to already-created states. */
public final class PendantLightingLaunchChecks {
    private PendantLightingLaunchChecks() { }

    public static void run() {
        var snapshot = ErydonConfig.serverSettings();
        boolean mirrored = ErydonConfig.hasServerSettingsMirror();
        boolean editable = ErydonConfig.canEditServerSettings();
        int checked = 0;
        var pendant = new LightPendantBlock(Block.Properties.ofFullCopy(Blocks.STONE).noOcclusion()
                .lightLevel(LightPendantBlock::luminance));
        var halo = new LightPendantHaloBlock(Block.Properties.ofFullCopy(Blocks.LIGHT)
                .lightLevel(LightPendantHaloBlock::luminance));
        try {
            for (int level : new int[]{0, 1, 7, 15}) {
                ErydonConfig.installServerSettingsMirror(snapshot.withPendantLightLevel(level), false);
                for (BlockState state : pendant.getStateDefinition().getPossibleStates()) {
                    var part = state.getValue(LightPendantBlock.PART);
                    boolean body = part == LightPendantBlock.Part.SINGLE || part == LightPendantBlock.Part.BOTTOM;
                    int expected = body && state.getValue(LightPendantBlock.LIT) ? level : 0;
                    require(LightPendantBlock.luminance(state) == expected, "Wrong pendant callback: " + state);
                    require(state.getLightEmission() == expected, "Existing pendant state retained stale emission: " + state);
                    checked++;
                }
                for (BlockState state : halo.getStateDefinition().getPossibleStates()) {
                    int expected = state.getValue(LightPendantHaloBlock.LIT) ? level : 0;
                    require(state.getLightEmission() == expected, "Large body halo changed: " + state);
                }
            }
        } finally {
            if (mirrored) ErydonConfig.installServerSettingsMirror(snapshot, editable);
            else ErydonConfig.clearServerSettingsMirror();
        }
        System.out.println("ERYDON_PENDANT_LIGHTING_OK: " + checked
                + " frame/body/part/lit/level states; TOP and ROD emit zero; SINGLE/BOTTOM and body halo preserve configured light");
    }

    private static void require(boolean value, String message) { if (!value) throw new AssertionError(message); }
}
