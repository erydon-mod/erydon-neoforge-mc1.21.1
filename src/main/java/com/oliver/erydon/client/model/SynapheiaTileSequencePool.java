package com.oliver.erydon.client.model;

import net.minecraft.resources.ResourceLocation;

import java.util.AbstractList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.RandomAccess;

/** Reload-local canonical pool for ordered CTM tile identifier sequences. */
final class SynapheiaTileSequencePool {
    private final Map<List<ResourceLocation>, List<ResourceLocation>> sequences = new HashMap<>();

    List<ResourceLocation> intern(List<ResourceLocation> input) {
        List<ResourceLocation> immutable = List.copyOf(input);
        List<ResourceLocation> existing = sequences.get(immutable);
        if (existing != null) {
            return existing;
        }
        List<ResourceLocation> canonical = new InternedSequence(immutable);
        sequences.put(canonical, canonical);
        return canonical;
    }

    int size() {
        return sequences.size();
    }

    static List<ResourceLocation> stableCacheKey(List<ResourceLocation> input) {
        return input instanceof InternedSequence ? input : List.copyOf(input);
    }

    /** Immutable list with the ordered-content hash calculated once at reload. */
    private static final class InternedSequence extends AbstractList<ResourceLocation>
            implements RandomAccess {
        private final List<ResourceLocation> values;
        private final int hashCode;

        private InternedSequence(List<ResourceLocation> values) {
            this.values = values;
            this.hashCode = values.hashCode();
        }

        @Override
        public ResourceLocation get(int index) {
            return values.get(index);
        }

        @Override
        public int size() {
            return values.size();
        }

        @Override
        public int hashCode() {
            return hashCode;
        }
    }
}
