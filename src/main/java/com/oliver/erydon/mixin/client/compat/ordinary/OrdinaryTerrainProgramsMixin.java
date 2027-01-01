package com.oliver.erydon.mixin.client.compat.ordinary;

import com.google.common.collect.ImmutableSet;
import com.oliver.erydon.client.pom.ordinary.OrdinaryTerrainRoute;
import com.oliver.erydon.client.pom.ordinary.OrdinaryTerrainShaders;
import com.oliver.erydon.client.pom.ordinary.TerrainRouteProfile;
import net.caffeinemc.mods.sodium.client.gl.shader.GlProgram;
import net.caffeinemc.mods.sodium.client.gl.shader.GlShader;
import net.caffeinemc.mods.sodium.client.render.chunk.shader.ChunkShaderInterface;
import net.irisshaders.iris.gl.blending.AlphaTest;
import net.irisshaders.iris.gl.framebuffer.GlFramebuffer;
import net.irisshaders.iris.pipeline.IrisRenderingPipeline;
import net.irisshaders.iris.pipeline.programs.SodiumPrograms;
import net.irisshaders.iris.pipeline.programs.SodiumPrograms.Pass;
import net.irisshaders.iris.pipeline.transform.PatchShaderType;
import net.irisshaders.iris.shaderpack.programs.ProgramFallbackResolver;
import net.irisshaders.iris.shaderpack.programs.ProgramSet;
import net.irisshaders.iris.shaderpack.programs.ProgramSource;
import net.irisshaders.iris.shadows.ShadowRenderTargets;
import net.irisshaders.iris.targets.RenderTargets;
import net.irisshaders.iris.uniforms.custom.CustomUniforms;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.gen.Invoker;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

@Mixin(value = SodiumPrograms.class, remap = false)
abstract class OrdinaryTerrainProgramsMixin implements OrdinaryTerrainRoute.ProgramOwner {
    @Shadow @Final private EnumMap<Pass, GlProgram<ChunkShaderInterface>> shaders;
    @Shadow @Final private EnumMap<Pass, GlFramebuffer> framebuffers;
    @Unique private GlProgram<ChunkShaderInterface> erydon$ordinary;

    @Invoker("getAlphaTest") abstract AlphaTest erydon$alpha(Pass pass, ProgramSource source);
    @Invoker("getFlipState") abstract Supplier<ImmutableSet<Integer>> erydon$flips(
            IrisRenderingPipeline pipeline, Pass pass, boolean shadow);
    @Invoker("transformShaders") abstract Map<PatchShaderType, String> erydon$transform(
            ProgramSource source, AlphaTest alphaTest, ProgramSet programs);
    @Invoker("createGlShaders") abstract Map<PatchShaderType, GlShader> erydon$compile(
            String name, Map<PatchShaderType, String> stages);
    @Invoker("createShader") abstract GlProgram<ChunkShaderInterface> erydon$link(
            IrisRenderingPipeline pipeline, Pass pass, ProgramSource source, AlphaTest alpha,
            CustomUniforms uniforms, Supplier<ImmutableSet<Integer>> flipState, Map<PatchShaderType, GlShader> stages);

    @Inject(method = "<init>", at = @At("RETURN"))
    private void erydon$tryMaterialProgram(IrisRenderingPipeline pipeline, ProgramSet set, ProgramFallbackResolver resolver,
            RenderTargets targets, Supplier<ShadowRenderTargets> shadows, CustomUniforms uniforms, CallbackInfo ci) {
        try {
            if (!TerrainRouteProfile.enabled() || framebuffers.get(Pass.TERRAIN) == null) return;
            ProgramSource source = resolver.resolveNullable(Pass.TERRAIN.getOriginalId());
            if (source == null) return;
            AlphaTest alpha = erydon$alpha(Pass.TERRAIN, source);
            var stages = erydon$transform(source, alpha, set);
            var candidate = OrdinaryTerrainShaders.prepare(source, stages);
            if (candidate == null) return;
            // Iris may cache the transformed source. Never replace its original fragment.
            var alternate = new EnumMap<PatchShaderType, String>(PatchShaderType.class);
            alternate.putAll(stages);
            alternate.put(PatchShaderType.FRAGMENT, candidate.alternative());
            erydon$ordinary = erydon$link(pipeline, Pass.TERRAIN, source, alpha, uniforms,
                    erydon$flips(pipeline, Pass.TERRAIN, false), erydon$compile("terrain", alternate));
            if (!OrdinaryTerrainRoute.install((SodiumPrograms) (Object) this, shaders.get(Pass.TERRAIN),
                    erydon$ordinary, candidate)) erydon$releaseOrdinary();
        } catch (RuntimeException refused) {
            erydon$releaseOrdinary();
            OrdinaryTerrainRoute.fallback(refused.toString());
        }
    }

    @Override
    public void erydon$releaseOrdinary() {
        OrdinaryTerrainRoute.delete(erydon$ordinary);
        erydon$ordinary = null;
    }
}
