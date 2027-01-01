package com.oliver.erydon.command;

import com.oliver.erydon.Erydon;
import net.minecraft.resources.ResourceLocation;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Changes the metal of recognized stone inlays and surface covers, never solid-metal decoration. */
enum ErydonSwapOverlay {
    BRONZE,
    SILVER;

    private static final List<String> MOTIFS = List.of("trim", "guilloche", "quatrefoil", "rosette");

    String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    static Optional<ErydonSwapOverlay> parse(String value) {
        for (ErydonSwapOverlay metal : values()) {
            if (metal.key().equalsIgnoreCase(value)) {
                return Optional.of(metal);
            }
        }
        return Optional.empty();
    }

    Optional<ResourceLocation> targetId(ResourceLocation sourceId, ErydonSwapOverlay target) {
        if (Erydon.MOD_ID.equals(sourceId.getNamespace()) && ("cover_" + key()).equals(sourceId.getPath())) {
            return Optional.of(ResourceLocation.fromNamespaceAndPath(Erydon.MOD_ID, "cover_" + target.key()));
        }
        return ErydonSwapFamilyDatabase.match(sourceId).flatMap(match -> {
            String sourceKey = match.family().canonicalKey();
            if (MOTIFS.stream().noneMatch(motif -> sourceKey.endsWith("_" + motif + "_" + key()))) {
                return Optional.empty();
            }
            String targetKey = sourceKey.substring(0, sourceKey.length() - key().length()) + target.key();
            return ErydonSwapFamilyDatabase.findFamily(targetKey).map(match::targetId);
        });
    }
}
