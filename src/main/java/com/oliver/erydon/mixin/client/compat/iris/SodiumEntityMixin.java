package com.oliver.erydon.mixin.client.compat.iris;

import com.oliver.erydon.client.pom.ErydonCuPomRuntimeState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** Restore the signed second component for tagged terrain, including the shadow pass. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.pipeline.transform.transformer.SodiumTransformer", remap = false)
abstract class SodiumEntityMixin {
    @ModifyConstant(method = "replaceMCEntity", require = 8, allow = 8, remap = false, constant = {
            @Constant(stringValue = "float iris_Entity = int(mc_Entity >> 1u) - 1;"),
            @Constant(stringValue = "uint iris_Entity = int(mc_Entity >> 1u) - 1;"),
            @Constant(stringValue = "vec2 iris_Entity = vec2(int(mc_Entity >> 1u) - 1, mc_Entity & 1u);"),
            @Constant(stringValue = "vec3 iris_Entity = vec3(int(mc_Entity >> 1u) - 1, mc_Entity & 1u, 0.0);"),
            @Constant(stringValue = "vec4 iris_Entity = vec4(int(mc_Entity >> 1u) - 1, mc_Entity & 1u, 0.0, 1.0);"),
            @Constant(stringValue = "ivec2 iris_Entity = ivec2(int(mc_Entity >> 1u) - 1, mc_Entity & 1u);"),
            @Constant(stringValue = "ivec3 iris_Entity = ivec3(int(mc_Entity >> 1u) - 1, mc_Entity & 1u, 0);"),
            @Constant(stringValue = "ivec4 iris_Entity = ivec4(int(mc_Entity >> 1u) - 1, mc_Entity & 1u, 0, 1);")
    })
    private static String erydon$decodeTaggedEntity(String declaration) {
        var state = ErydonCuPomRuntimeState.state();
        if (state != ErydonCuPomRuntimeState.State.SOURCE_READY
                && state != ErydonCuPomRuntimeState.State.EXACT_BOUNDS) return declaration;
        return declaration.replace("int(mc_Entity >> 1u) - 1",
                        "int((mc_Entity & 0x80000000u) == 0u ? mc_Entity >> 1u : mc_Entity & 32767u) - 1")
                .replace("mc_Entity & 1u",
                        "((mc_Entity & 0x80000000u) == 0u ? int(mc_Entity & 1u) : (int(mc_Entity << 1u) >> 16))");
    }
}
