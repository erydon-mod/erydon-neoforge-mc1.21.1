package com.oliver.erydon.mixin.client;

import net.minecraft.client.renderer.block.model.multipart.Selector;
import net.minecraft.client.renderer.block.model.multipart.Condition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Selector.class)
public interface ComponentSelectorAccessor {
    @Accessor("condition") Condition erydon$selector();
}
