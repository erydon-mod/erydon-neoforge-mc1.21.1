package com.oliver.erydon.mixin.client;

import net.minecraft.server.packs.resources.CloseableResourceManager;
import net.minecraft.server.packs.resources.ReloadableResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ReloadableResourceManager.class)
public interface ActiveResourceManagerAccessor {
    @Accessor("resources")
    CloseableResourceManager erydon$activeManager();
}
