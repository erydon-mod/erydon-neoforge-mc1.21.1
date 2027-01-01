package com.oliver.erydon.mixin.client.texturealias;

import com.oliver.erydon.client.texturealias.FamilyTextureAliasCoordinator;
import com.oliver.erydon.client.texturealias.TextureAliasResourcePack;
import net.fabricmc.fabric.api.resource.ModResourcePack;
import net.fabricmc.fabric.impl.resource.loader.ModResourcePackCreator;
import net.minecraft.server.packs.PackType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import java.util.List;

@Mixin(ModResourcePackCreator.class)
abstract class ModResourcePackCreatorMixin {
    @Shadow
    @Final
    private PackType type;

    @ModifyVariable(
            method = "registerModPack",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/fabricmc/fabric/impl/resource/loader/ModResourcePackUtil;"
                            + "appendModResourcePacks(Ljava/util/List;Lnet/minecraft/server/packs/PackType;"
                            + "Ljava/lang/String;)V",
                    shift = At.Shift.AFTER
            ),
            ordinal = 0
    )
    private List<ModResourcePack> erydon$wrapModResourcePacks(
            List<ModResourcePack> packs
    ) {
        if (type != PackType.CLIENT_RESOURCES
                || !FamilyTextureAliasCoordinator.isLeader()) {
            return packs;
        }
        return TextureAliasResourcePack.wrapAllFamilyModPacks(packs);
    }
}
