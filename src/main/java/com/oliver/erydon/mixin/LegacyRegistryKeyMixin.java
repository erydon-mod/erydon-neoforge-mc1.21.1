package com.oliver.erydon.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.resources.ResourceKey;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.MappedRegistry;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Optional;

/** Keep Fabric's registered aliases visible to structure palettes and command lookups. */
@Mixin(MappedRegistry.class)
public abstract class LegacyRegistryKeyMixin<T> {
    @Shadow public abstract Optional<Holder.Reference<T>> getHolder(ResourceLocation id);

    // On 1.21.1 the read-only wrapper calls the RegistryKey overload, which reads
    // the key map directly. Fabric registry sync 5.3.2 aliases the Identifier overload.
    @ModifyReturnValue(method = "getHolder(Lnet/minecraft/resources/ResourceKey;)Ljava/util/Optional;",
            at = @At("RETURN"), require = 1)
    private Optional<Holder.Reference<T>> erydon$resolveLegacyKey(
            Optional<Holder.Reference<T>> entry, ResourceKey<T> key) {
        if (entry.isPresent() || key == null || !"erydon".equals(key.location().getNamespace())
                || !(key.isFor(Registries.BLOCK) || key.isFor(Registries.ITEM))) return entry;
        return getHolder(key.location());
    }
}
