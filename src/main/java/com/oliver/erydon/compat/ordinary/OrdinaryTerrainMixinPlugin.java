package com.oliver.erydon.compat.ordinary;

import com.oliver.erydon.compat.NeoModInfo;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

import java.util.List;
import java.util.Set;

/** Keep optional renderer classes out of the classloader unless their supported versions are present. */
public final class OrdinaryTerrainMixinPlugin implements IMixinConfigPlugin {
    private static final boolean COMPATIBLE = exact("sodium", "0.6.13+mc1.21.1")
            && exact("iris", "1.8.8+mc1.21.1")
            && !NeoModInfo.present("daedalon_lab_ordinary_route")
            && !Boolean.getBoolean("erydon.disableOrdinaryTerrainRouting");

    private static boolean exact(String id, String version) {
        return NeoModInfo.find(id)
                .map(mod -> version.equals(mod.getVersion().toString())).orElse(false);
    }

    @Override public boolean shouldApplyMixin(String targetClass, String mixinClass) { return COMPATIBLE; }
    @Override public void onLoad(String mixinPackage) {}
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> ours, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
    @Override public void postApply(String target, ClassNode node, String mixin, IMixinInfo info) {}
}
