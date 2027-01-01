package com.oliver.erydon.command;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.BlockPos;

interface ShowcasePlacementPlan {
    int width();

    int height();

    int depth();

    int displayCount();

    void place(ServerLevel world, BlockPos outerMin);
}
