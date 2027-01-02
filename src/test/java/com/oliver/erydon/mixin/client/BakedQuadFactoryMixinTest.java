package com.oliver.erydon.mixin.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.oliver.erydon.mixin.client.MixinInvocationAssertions.assertInvocations;

class BakedQuadFactoryMixinTest {
    @Test
    void projectionMatchesBothCulledAndUnculledFacesOnNeoForge() throws IOException {
        assertInvocations("BakedQuadFactoryMixin", "erydon$projectFlatHorizontalUvs",
                "Lcom/llamalad7/mixinextras/injector/ModifyExpressionValue;",
                "net/minecraft/client/renderer/block/model/BlockModel", "bakeFace", 2);
    }
}
