package com.oliver.erydon.mixin.client;

import net.minecraft.client.renderer.block.model.multipart.AndCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(AndCondition.class)
public interface AndSelectorAccessor {
    @Accessor("conditions") Iterable<?> erydon$andChildren();
}
