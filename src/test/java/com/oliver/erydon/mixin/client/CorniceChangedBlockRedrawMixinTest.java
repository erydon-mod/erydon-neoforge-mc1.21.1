package com.oliver.erydon.mixin.client;

import org.junit.jupiter.api.Test;

import java.io.IOException;

import static com.oliver.erydon.mixin.client.MixinInvocationAssertions.assertInvocations;

class CorniceChangedBlockRedrawMixinTest {
    @Test
    void wrapperMatchesOneNotificationInThePatchedNeoForgeLevel() throws IOException {
        assertInvocations("CorniceChangedBlockRedrawMixin", "erydon$redrawAppliedCorniceChange",
                "Lcom/llamalad7/mixinextras/injector/wrapoperation/WrapOperation;",
                "net/minecraft/world/level/Level", "onBlockStateChange", 1);
    }
}
