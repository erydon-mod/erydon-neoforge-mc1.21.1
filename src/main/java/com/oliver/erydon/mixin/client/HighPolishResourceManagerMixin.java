package com.oliver.erydon.mixin.client;

import com.oliver.erydon.client.ErydonHighPolish;
import com.oliver.erydon.client.HighPolishLabelsPack;
import net.minecraft.server.packs.PackResources;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.MultiPackResourceManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import java.util.List;

@Mixin(MultiPackResourceManager.class)
abstract class HighPolishResourceManagerMixin {
    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static List<PackResources> erydon$stoneFinishLabels(List<PackResources> packs, PackType type, List<PackResources> original) {
        return type == PackType.CLIENT_RESOURCES
                ? HighPolishLabelsPack.append(type, packs, ErydonHighPolish.activeSettings()) : packs;
    }
}
