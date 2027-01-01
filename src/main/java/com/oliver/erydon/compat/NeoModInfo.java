package com.oliver.erydon.compat;

import java.util.Optional;
import net.neoforged.fml.loading.LoadingModList;
import net.neoforged.neoforgespi.language.IModInfo;

/** Available during mixin selection, before mod construction and the runtime mod list. */
public final class NeoModInfo {
    private NeoModInfo() {}

    public static Optional<IModInfo> find(String id) {
        var loading = LoadingModList.get();
        if (loading == null) return Optional.empty();
        return loading.getMods().stream().filter(info -> id.equals(info.getModId()))
                .map(IModInfo.class::cast).findFirst();
    }

    public static boolean present(String id) {
        return find(id).isPresent();
    }
}
