package com.oliver.erydon.compat;

import java.util.List;
import java.util.function.Function;

/** Each standalone mod advertises the exact REI builds its tag hook supports. */
public final class ReiTagCompatibility {
    private static final String CAPABILITY = "erydon:rei_tag_loading";
    private static final List<String> PRIORITY = List.of("erydon", "themelios", "daedalon");

    private ReiTagCompatibility() {}

    public static boolean isOwner() {
        String version = NeoModInfo.find("roughlyenoughitems")
                .map(mod -> mod.getVersion().toString()).orElse(null);
        return "erydon".equals(owner(version, id -> NeoModInfo.find(id)
                .map(mod -> supportedVersions(mod.getModProperties().get(CAPABILITY)))
                .orElse(List.of())));
    }

    static String owner(String version, Function<String, List<String>> versions) {
        if (version == null) return null;
        for (String id : PRIORITY) {
            if (versions.apply(id).contains(version)) return id;
        }
        return null;
    }

    private static List<String> supportedVersions(Object value) {
        if (!(value instanceof List<?> versions)) return List.of();
        return versions.stream().filter(String.class::isInstance).map(String.class::cast).toList();
    }
}
