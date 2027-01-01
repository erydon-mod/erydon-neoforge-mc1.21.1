package com.oliver.erydon.command;

import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import com.oliver.erydon.Erydon;
import com.oliver.erydon.util.ClusterRecalcSupport;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.commands.arguments.coordinates.BlockPosArgument;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;

/** Keep the exact template used for the warning until that placement is confirmed. */
record ErydonBlockTypeShowcase(StructureTemplate template, int displayCount) implements ShowcasePlacementPlan {
    enum Style {
        GEORGIAN("georgian", 29, 12, 21, 9),
        GOTHIC("gothic", 21, 17, 25, 6);

        final String key;
        final int width, height, depth, displays;
        private final ResourceLocation id;

        Style(String key, int width, int height, int depth, int displays) {
            this.key = key;
            this.width = width;
            this.height = height;
            this.depth = depth;
            this.displays = displays;
            this.id = ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "showcase/blocktypes/" + key);
        }

        Component title() {
            return Component.translatable("showcase.erydon.blocktypes." + key + ".name");
        }

        ErydonBlockTypeShowcase prepare(ServerLevel world, int floorY) throws CommandSyntaxException {
            StructureTemplate structure = world.getStructureManager().get(id).orElse(null);
            // Missing registry entries decode as air. Reject a stale or incomplete template
            // before offering to clear any space, including after a data pack reload.
            var placement = new StructurePlaceSettings();
            if (structure == null || structure.getSize().getX() != width || structure.getSize().getY() != height
                    || structure.getSize().getZ() != depth
                    || !structure.filterBlocks(BlockPos.ZERO, placement, Blocks.AIR).isEmpty()
                    || structure.filterBlocks(BlockPos.ZERO, placement, Blocks.DARK_OAK_SIGN).size() != displays + 1) {
                throw new SimpleCommandExceptionType(Component.translatable(
                        "showcase.erydon.blocktypes.unavailable", title())).create();
            }
            if (floorY < world.getMinBuildHeight() || floorY + height > world.getMaxBuildHeight()) {
                throw BlockPosArgument.ERROR_OUT_OF_WORLD.create();
            }
            return new ErydonBlockTypeShowcase(structure, displays);
        }
    }

    @Override public int width() { return template.getSize().getX(); }
    @Override public int height() { return template.getSize().getY(); }
    @Override public int depth() { return template.getSize().getZ(); }

    @Override
    public void place(ServerLevel world, BlockPos origin) {
        var placement = new StructurePlaceSettings().setIgnoreEntities(true).setLiquidSettings(net.minecraft.world.level.levelgen.structure.templatesystem.LiquidSettings.APPLY_WATERLOGGING).setKnownShape(true);
        if (!template.placeInWorld(world, origin, origin, placement, world.getRandom(), Block.UPDATE_ALL)) {
            throw new IllegalStateException("Could not place block showcase at " + origin);
        }
        ClusterRecalcSupport.scanBox(world, new ClusterRecalcSupport.Box(
                origin.getX(), origin.getY(), origin.getZ(),
                origin.getX() + width() - 1, origin.getY() + height() - 1, origin.getZ() + depth() - 1));
    }
}
