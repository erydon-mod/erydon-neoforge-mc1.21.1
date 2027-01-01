package com.oliver.erydon.command;

import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

import java.lang.reflect.Method;
import java.util.Optional;
import java.util.function.UnaryOperator;

/** Optional Daedalon assembly support, without a required companion dependency. */
final class ErydonSwapBlockEntitySupport {
    private static final String FOUNTAIN_CLASS = "com.oliver.daedalon.block.FountainBasinBlock";
    private static final ClassValue<Optional<Method>> REFRESH = new ClassValue<>() {
        @Override
        protected Optional<Method> computeValue(Class<?> type) {
            if (!FOUNTAIN_CLASS.equals(type.getName())) {
                return Optional.empty();
            }
            try {
                return Optional.of(type.getMethod("refreshAssembly", Level.class, BlockPos.class, BlockState.class));
            } catch (NoSuchMethodException exception) {
                throw new IllegalStateException("Installed Daedalon is missing fountain assembly refresh support", exception);
            }
        }
    };

    private ErydonSwapBlockEntitySupport() {
    }

    static CompoundTag swapComponents(CompoundTag original, UnaryOperator<ResourceLocation> mapId) {
        if (original == null) {
            return null;
        }
        CompoundTag result = original.copy();
        // A fountain's attached plinth is a stored blockstate, not a separate world block.
        // Keep its authored properties and bowl count; change only a valid material ID.
        if ("daedalon:fountain_basin".equals(result.getString("id")) && result.contains("Plinth", 10)) {
            CompoundTag plinth = result.getCompound("Plinth");
            ResourceLocation id = ResourceLocation.tryParse(plinth.getString("Name"));
            if (id != null) {
                plinth.putString("Name", mapId.apply(id).toString());
            }
        }
        if ("erydon:cornice_assembly".equals(result.getString("id"))) {
            var cornices = result.getList("Cornices", Tag.TAG_COMPOUND);
            for (int index = 0; index < cornices.size(); index++) swapState(cornices.getCompound(index), mapId);
            if (result.contains("Cover", Tag.TAG_COMPOUND)) swapState(result.getCompound("Cover"), mapId);
        }
        return result;
    }

    private static void swapState(CompoundTag state, UnaryOperator<ResourceLocation> mapId) {
        ResourceLocation id = ResourceLocation.tryParse(state.getString("Name"));
        if (id != null) state.putString("Name", mapId.apply(id).toString());
    }

    static void validateRefresh(BlockState state) {
        REFRESH.get(state.getBlock().getClass());
    }

    static void refreshAssembly(ServerLevel world, BlockPos pos, BlockState state) {
        if (state.getBlock() instanceof com.oliver.erydon.block.CorniceAssemblyBlock) {
            com.oliver.erydon.block.CoverBlock.refreshSharedCover(world, pos);
            com.oliver.erydon.block.CorniceAssembly.redraw(world, pos);
            return;
        }
        REFRESH.get(state.getBlock().getClass()).ifPresent(method -> {
            try {
                method.invoke(null, world, pos, state);
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException("Could not refresh swapped Daedalon fountain assembly", exception);
            }
        });
    }
}
