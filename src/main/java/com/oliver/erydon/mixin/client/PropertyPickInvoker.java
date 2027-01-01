package com.oliver.erydon.mixin.client;

import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Minecraft.class)
public interface PropertyPickInvoker {
    @Invoker("pickBlock")
    void erydon$pickBlock();
}
