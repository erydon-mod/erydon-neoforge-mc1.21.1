package com.oliver.erydon.client.model;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.oliver.erydon.mixin.client.AndSelectorAccessor;
import com.oliver.erydon.mixin.client.ComponentSelectorAccessor;
import com.oliver.erydon.mixin.client.OrSelectorAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.block.model.multipart.MultiPart;
import net.minecraft.client.renderer.block.model.multipart.AndCondition;
import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import net.minecraft.client.renderer.block.model.multipart.OrCondition;
import net.minecraft.client.renderer.block.model.multipart.KeyValueCondition;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.resources.ResourceLocation;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.function.Predicate;

/** Reuse predicate construction only for the current block's vanilla grouping pass. */
public final class MultipartGrouping {
    /** Only the original single-resource parse result carries this marker. */
    public interface Source {
        void erydon$markBundled(ResourceLocation file);
        ResourceLocation erydon$bundledFile();
    }

    // A nested or parallel load must never see entries from another block or reload.
    private static final ThreadLocal<MultipartGrouping> ACTIVE = new ThreadLocal<>();
    private final StateDefinition<Block, BlockState> manager;
    private final IdentityHashMap<Selector, Entry> entries = new IdentityHashMap<>();

    private static final class Entry {
        final Condition selector;
        Predicate<BlockState> predicate;
        Entry(Condition selector) { this.selector = selector; }
    }

    private MultipartGrouping(StateDefinition<Block, BlockState> manager) { this.manager = manager; }

    public static void load(StateDefinition<Block, BlockState> manager, boolean bundled, Runnable original) {
        MultipartGrouping previous = ACTIVE.get();
        if (bundled) ACTIVE.set(new MultipartGrouping(manager));
        else if (previous != null) ACTIVE.remove();
        try {
            original.run();
        } finally {
            if (previous != null) ACTIVE.set(previous);
            else ACTIVE.remove();
        }
    }

    // Vanilla JSON builds ArrayLists of simple conditions and AND/OR groups.
    // Accept only the forms and nesting depth present in the bundled definitions.
    private static boolean known(Condition selector, int depth) {
        if (selector == null) return false;
        if (selector.getClass() == KeyValueCondition.class) return true;
        if (depth >= 2) return false;
        Iterable<?> children;
        if (selector.getClass() == AndCondition.class && selector instanceof AndSelectorAccessor and)
            children = and.erydon$andChildren();
        else if (selector.getClass() == OrCondition.class && selector instanceof OrSelectorAccessor or)
            children = or.erydon$orChildren();
        else return false;
        if (children == null || children.getClass() != ArrayList.class) return false;
        for (Object child : children) {
            if (!(child instanceof Condition part) || !known(part, depth + 1)) return false;
        }
        return true;
    }

    public static void observe(MultiPart model) {
        MultipartGrouping active = ACTIVE.get();
        if (active == null || model == null || model.getClass() != MultiPart.class) return;
        for (Selector component : model.getSelectors()) {
            if (component instanceof ComponentSelectorAccessor a && component.getClass() == Selector.class) {
                Condition selector = a.erydon$selector();
                if (known(selector, 0)) active.entries.put(component, new Entry(selector));
            }
        }
    }

    public static Predicate<BlockState> get(Selector component, StateDefinition<Block, BlockState> manager,
                                             Operation<Predicate<BlockState>> original) {
        MultipartGrouping active = ACTIVE.get();
        if (active != null && active.manager == manager) {
            Entry entry = active.entries.get(component);
            if (entry != null && ((ComponentSelectorAccessor) component).erydon$selector() == entry.selector) {
                // The first factory call still goes through Fabric and any FerriteCore hooks.
                if (entry.predicate == null) entry.predicate = original.call(component, manager);
                return entry.predicate;
            }
        }
        return original.call(component, manager);
    }
}
