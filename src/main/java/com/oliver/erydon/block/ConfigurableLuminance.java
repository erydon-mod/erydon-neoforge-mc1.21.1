package com.oliver.erydon.block;

import net.minecraft.world.level.block.state.BlockState;

/** Light families whose emission follows the current server preference. */
public interface ConfigurableLuminance {
    int configuredLuminance(BlockState state);
}
