package com.oliver.erydon.mixin;

import com.oliver.erydon.compat.ReiTagCompatibility;
import com.oliver.erydon.client.pom.InlaySubstrateVertexFormat;
import com.oliver.erydon.client.compat.sodium.SodiumArenaUploadCompat;
import com.oliver.erydon.client.compat.sodium.SodiumChunkBufferDiagnostics;
import com.oliver.erydon.compat.NeoModInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

public final class ErydonMixinPlugin implements IMixinConfigPlugin {
    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if (mixinClassName.endsWith(".ReiTagNodesMixin")) {
            return ReiTagCompatibility.isOwner();
        }
        if (mixinClassName.equals("com.oliver.erydon.mixin.ArchPropertyMapMixin")) {
            return Boolean.parseBoolean(System.getProperty("erydon.arch.sharePropertyMaps", "true"))
                    && !NeoModInfo.present("ferritecore");
        }
        if (mixinClassName.equals("com.oliver.erydon.mixin.client.compat.sodium.SodiumChunkBufferAllocationMixin")) {
            return !Boolean.getBoolean(SodiumChunkBufferDiagnostics.DISABLE_PROPERTY) && SodiumChunkBufferHooks.SUPPORTED;
        }
        if (mixinClassName.equals("com.oliver.erydon.mixin.client.compat.sodium.PendingRebuildMixin")) {
            return NeoModInfo.find("sodium")
                    .map(mod -> mod.getVersion().toString().equals("0.6.13+mc1.21.1"))
                    .orElse(false);
        }
        if (mixinClassName.contains(".compat.sodium.")) {
            return !Boolean.getBoolean(SodiumArenaUploadCompat.DISABLE_PROPERTY) && SodiumArenaHooks.SUPPORTED;
        }
        if (mixinClassName.contains(".compat.conquest.")) {
            return NeoModInfo.present("conquest");
        }
        if (mixinClassName.contains(".compat.axiom.")) {
            return NeoModInfo.present("axiom") && switch (mixinClassName.substring(mixinClassName.lastIndexOf('.') + 1)) {
                case "ApplyAuthoredSettingsMixin", "RequestAuthoredSettingsMixin", "AuthoredRegionMixin" -> !AxiomChunkHandlers.PRESENT;
                case "ApplyAuthoredSettingsChunkMixin", "RequestAuthoredSettingsChunkMixin" -> AxiomChunkHandlers.PRESENT;
                default -> true;
            };
        }
        if (mixinClassName.contains(".compat.iris.")) {
            if (!NeoModInfo.present("iris")) return false;
            if (mixinClassName.equals("com.oliver.erydon.mixin.client.compat.iris.InlaySubstrateVertexMixin")
                    || mixinClassName.equals("com.oliver.erydon.mixin.client.compat.iris.SodiumEntityMixin")) {
                return IrisTerrainHooks.SUPPORTED;
            }
            return true;
        }
        if (mixinClassName.contains(".compat.continuity.")) {
            return NeoModInfo.present("continuity");
        }
        if (mixinClassName.contains(".compat.starlight.")) {
            return NeoModInfo.find("starlight")
                    .map(mod -> mod.getVersion().toString()
                            .equals("1.1.3-1.20.1+fabric.981937a"))
                    .orElse(false);
        }
        if (mixinClassName.contains(".compat.lithium.")) {
            return NeoModInfo.find("lithium")
                    .map(mod -> switch (mod.getVersion().toString()) {
                        // All five Fabric builds have identical sweeper and serialization bytecode.
                        // Lithium also caches isBlockStateEntityTouchable itself on these versions.
                        case "0.15.0+mc1.21.1", "0.15.1+mc1.21.1", "0.15.2+mc1.21.1",
                             "0.15.3+mc1.21.1", "0.15.4+mc1.21.1" -> true;
                        default -> false;
                    })
                    .orElse(false);
        }
        if (mixinClassName.contains(".compat.rei.")) {
            return NeoModInfo.present("roughlyenoughitems");
        }
        if (mixinClassName.contains(".compat.worldedit.")) {
            return NeoModInfo.present("worldedit");
        }
        if (mixinClassName.contains(".client.frapi.")) {
            return NeoModInfo.find("sodium").map(mod -> mod.getVersion().toString().equals("0.6.13+mc1.21.1")).orElse(false);
        }
        if (mixinClassName.contains(".client.indigo.")) {
            return NeoModInfo.present("fabric_renderer_indigo");
        }
        return true;
    }

    private static final class IrisTerrainHooks {
        private static final boolean SUPPORTED = InlaySubstrateVertexFormat.supported();
    }

    private static final class AxiomChunkHandlers {
        private static final boolean PRESENT = NeoModInfo.find("axiom")
                .map(axiom -> axiom.getOwningFile().getFile().findResource("com/moulberry/axiom/packets/AxiomServerboundSetBuffer$SetBlockBufferChunkProcessHandler.class"))
                .filter(java.nio.file.Files::isRegularFile).isPresent();
    }

    private static final class SodiumArenaHooks {
        private static final boolean SUPPORTED = NeoModInfo.find("sodium")
                .map(mod -> SodiumArenaUploadCompat.supported(mod.getVersion().toString()))
                .orElse(false);
    }

    private static final class SodiumChunkBufferHooks {
        private static final boolean SUPPORTED = NeoModInfo.find("sodium")
                .map(mod -> SodiumChunkBufferDiagnostics.supported(mod.getVersion().toString()))
                .orElse(false);
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
