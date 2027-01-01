package com.oliver.erydon.block;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

// Inspect untransformed client bytecode on the renderer test classpath.
// The server test module cannot read the raw client class as a resource.
class WindowArchParticleHookTest {
    @Test
    void particleHookMatchesTheMinecraftMethodAndIsClientOnly() throws Exception {
        var node = new org.objectweb.asm.tree.ClassNode();
        try (var input = getClass().getResourceAsStream("/net/minecraft/client/particle/ParticleEngine.class")) {
            assertNotNull(input);
            new org.objectweb.asm.ClassReader(input).accept(node, 0);
        }
        int matches = 0;
        for (var method : node.methods) {
            if (!method.name.equals("destroy")) continue;
            for (var instruction : method.instructions) {
                if (instruction instanceof org.objectweb.asm.tree.MethodInsnNode call
                        && call.owner.equals("net/minecraft/world/level/block/state/BlockState")
                        && call.name.equals("getShape")
                        && call.desc.equals("(Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/phys/shapes/VoxelShape;")) {
                    matches++;
                }
            }
        }
        assertEquals(1, matches, "The particle hook must match exactly one Minecraft call site");
        var config = com.google.gson.JsonParser.parseString(java.nio.file.Files.readString(
                java.nio.file.Path.of("src/main/resources/erydon.mixins.json"))).getAsJsonObject();
        var hook = new com.google.gson.JsonPrimitive("client.WindowArchBreakParticlesMixin");
        assertTrue(config.getAsJsonArray("client").contains(hook));
        assertFalse(config.getAsJsonArray("mixins").contains(hook));
    }
}
