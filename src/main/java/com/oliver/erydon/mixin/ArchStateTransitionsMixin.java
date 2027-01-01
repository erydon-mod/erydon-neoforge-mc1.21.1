package com.oliver.erydon.mixin;

import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import com.google.common.collect.Table;
import com.oliver.erydon.state.ArchPropertyMaps;
import com.oliver.erydon.state.ArchStateTransitions;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

@Mixin(value = StateHolder.class, priority = 2000)
public abstract class ArchStateTransitionsMixin<O, S> {
    @Shadow @Final protected O owner;
    @Shadow @Final private Reference2ObjectArrayMap<Property<?>, Comparable<?>> values;
    @Shadow private Table<Property<?>, Comparable<?>, S> neighbours;

    // Only replace vanilla's dense-table construction. An optimizer such as
    // FerriteCore overwrites this method and initializes its own lookup fields;
    // cancelling at HEAD would leave those fields null. The optional call site
    // also lets other replacement initializers run without a mod-ID allowlist.
    @Inject(method = "populateNeighbours", at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/HashBasedTable;create()Lcom/google/common/collect/HashBasedTable;",
            remap = false), cancellable = true, require = 0)
    private void erydon$compactArchTransitions(Map<Map<Property<?>, Comparable<?>>, S> states, CallbackInfo ci) {
        if (ArchPropertyMaps.compact(owner)) {
            if (neighbours != null) throw new IllegalStateException("Shared family transitions already initialized");
            neighbours = ArchStateTransitions.create(owner, states, values);
            ci.cancel();
        }
    }
}
