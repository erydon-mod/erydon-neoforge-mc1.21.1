package com.oliver.erydon.compat;

import net.neoforged.neoforgespi.language.IModInfo;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Prevents incompatible ERYDON-family compatibility generations from loading
 * together while leaving each product's semantic version independent.
 */
public final class FamilyReleaseCompatibility {
    public static final String COMPATIBILITY_GENERATION_KEY =
            "erydon:family_compatibility_generation";

    private static final List<String> FAMILY_MOD_IDS = List.of(
            "erydon",
            "themelios",
            "erydon_themelios",
            "daedalon"
    );

    private FamilyReleaseCompatibility() {
    }

    public static void enforce(String ownerModId) {
        IModInfo owner = NeoModInfo.find(ownerModId)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing ERYDON-family mod container: " + ownerModId
                ));
        int expectedGeneration = readRequiredGeneration(owner);
        Map<String, String> installedVersions = new LinkedHashMap<>();
        Map<String, Integer> installedGenerations = new LinkedHashMap<>();
        for (String modId : FAMILY_MOD_IDS) {
            NeoModInfo.find(modId).ifPresent(metadata -> {
                installedVersions.put(
                        modId,
                        metadata.getVersion().toString()
                );
                Integer generation = readGeneration(metadata);
                if (generation != null) {
                    installedGenerations.put(modId, generation);
                }
            });
        }

        List<String> mismatches =
                findGenerationMismatches(
                        expectedGeneration,
                        installedVersions,
                        installedGenerations
                );
        if (!mismatches.isEmpty()) {
            throw new IllegalStateException(
                    "Incompatible ERYDON-family compatibility generations. "
                            + owner.getDisplayName() + " "
                            + owner.getVersion().toString()
                            + " uses compatibility generation " + expectedGeneration
                            + " and requires every installed ERYDON-family mod to use "
                            + "that generation; found "
                            + String.join(", ", mismatches)
                            + ". Install ERYDON, ERYDON Themelios and Daedalon builds "
                            + "with the same compat number."
            );
        }
    }

    public static int currentGeneration(String ownerModId) {
        IModInfo metadata = NeoModInfo.find(ownerModId)
                .orElseThrow(() -> new IllegalStateException(
                        "Missing ERYDON-family mod container: " + ownerModId
                ));
        return readRequiredGeneration(metadata);
    }

    static List<String> findGenerationMismatches(
            int expectedGeneration,
            Map<String, String> installedVersions,
            Map<String, Integer> installedGenerations
    ) {
        List<String> mismatches = new ArrayList<>();
        installedVersions.forEach((modId, version) -> {
            Integer generation = installedGenerations.get(modId);
            if (generation == null) {
                mismatches.add(
                        modId + " " + version
                                + " (missing compatibility generation)"
                );
            } else if (generation != expectedGeneration) {
                mismatches.add(
                        modId + " " + version
                                + " (compatibility generation " + generation + ")"
                );
            }
        });
        return List.copyOf(mismatches);
    }

    private static int readRequiredGeneration(IModInfo metadata) {
        Integer generation = readGeneration(metadata);
        if (generation == null) {
            throw new IllegalStateException(
                    metadata.getDisplayName() + " "
                            + metadata.getVersion().toString()
                            + " is missing a valid "
                            + COMPATIBILITY_GENERATION_KEY + " value."
            );
        }
        return generation;
    }

    private static Integer readGeneration(IModInfo metadata) {
        if (!(metadata.getModProperties().get(COMPATIBILITY_GENERATION_KEY) instanceof Number value)) {
            return null;
        }
        int generation = value.intValue();
        return generation > 0 && value.doubleValue() == generation ? generation : null;
    }
}
