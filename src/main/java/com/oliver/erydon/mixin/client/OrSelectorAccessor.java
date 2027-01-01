package com.oliver.erydon.mixin.client;

import net.minecraft.client.renderer.block.model.multipart.OrCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(OrCondition.class)
public interface OrSelectorAccessor {
    @Accessor("conditions") Iterable<?> erydon$orChildren();
}
