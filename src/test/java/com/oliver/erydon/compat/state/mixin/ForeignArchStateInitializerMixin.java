package com.oliver.erydon.compat.state.mixin;

import it.unimi.dsi.fastutil.objects.Reference2ObjectArrayMap;
import com.google.common.collect.Table;
import com.oliver.erydon.block.ArchRomanesqueBlock;
import com.oliver.erydon.block.EktabronBlock;
import com.oliver.erydon.compat.state.ForeignArchStateTable;
import com.oliver.erydon.state.ArchStateTransitions;
import net.minecraft.world.level.block.state.StateHolder;
import net.minecraft.world.level.block.state.properties.Property;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Map;

/** Probe-only optimizer with a separate lookup, deliberately without a known mod ID. */
@Mixin(value = StateHolder.class, priority = 500)
public abstract class ForeignArchStateInitializerMixin<O, S> {
    @Shadow @Final protected O owner;
    @Shadow @Final private Reference2ObjectArrayMap<Property<?>, Comparable<?>> values;
    @Shadow private Table<Property<?>, Comparable<?>, S> neighbours;
    @Unique private Table<Property<?>, Comparable<?>, S> probe$lookup;

    @Inject(method = "populateNeighbours", at = @At("HEAD"), cancellable = true)
    private void probe$initialize(Map<Map<Property<?>, Comparable<?>>, S> states, CallbackInfo ci) {
        if (owner instanceof ArchRomanesqueBlock || owner instanceof EktabronBlock) {
            probe$lookup = new ForeignArchStateTable<>(ArchStateTransitions.create(states, values));
            neighbours = probe$lookup;
            ci.cancel();
        }
    }

    @Redirect(method = "setValue", at = @At(value = "INVOKE",
            target = "Lcom/google/common/collect/Table;get(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;",
            remap = false))
    private Object probe$transition(Table<?, ?, ?> table, Object property, Object value) {
        if (!(owner instanceof ArchRomanesqueBlock) && !(owner instanceof EktabronBlock)) return table.get(property, value);
        if (probe$lookup == null) throw new IllegalStateException("Other optimizer initialization was skipped");
        return probe$lookup.get(property, value);
    }

}
