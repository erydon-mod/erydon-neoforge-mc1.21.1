package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.datafixers.util.Pair;
import com.oliver.erydon.state.ArchPropertyMaps;
import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

import java.util.List;

/** Pool only the completed property map retained by the owner-specific state. */
@Mixin(StateDefinition.class)
public abstract class ArchPropertyMapMixin {
    @ModifyArg(method = "lambda$new$3", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/StateDefinition$Factory;create(Ljava/lang/Object;Lit/unimi/dsi/fastutil/objects/Reference2ObjectArrayMap;Lcom/mojang/serialization/MapCodec;)Ljava/lang/Object;"),
            index = 1, require = 0)
    private static Reference2ObjectArrayMap<Property<?>, Comparable<?>> erydon$shareArchProperties(
            Reference2ObjectArrayMap<Property<?>, Comparable<?>> properties,
            @Local(argsOnly = true) Object owner,
            @Local(argsOnly = true, ordinal = 1) List<Pair<Property<?>, Comparable<?>>> tuple) {
        var pool = ArchPropertyMaps.pool(owner, tuple);
        int key = pool == null ? -1 : pool.key(tuple);
        return key < 0 ? properties : pool.remember(key, properties);
    }
}
