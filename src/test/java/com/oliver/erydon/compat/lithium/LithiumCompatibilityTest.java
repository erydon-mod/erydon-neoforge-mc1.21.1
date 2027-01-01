package com.oliver.erydon.compat.lithium;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

import java.io.IOException;
import java.util.Arrays;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.*;

/** Inspect the unmodified NeoForge release supplied to the optional palette checks. */
@EnabledIfEnvironmentVariable(named = "ERYDON_LITHIUM_TEST_JAR", matches = ".+")
class LithiumCompatibilityTest {
    private static final String ROOT = "net/caffeinemc/mods/lithium/";

    @Test void lithiumCachesTheCallbackPerBlockClass() throws IOException {
        var predicate = method("common/block/BlockStateFlags$6", "test");
        assertTrue(calls(predicate, ROOT + "common/reflection/ReflectionUtil", "isBlockStateEntityTouchable"));
        var lookup = method("common/reflection/ReflectionUtil", "isBlockStateEntityTouchable");
        var names = Arrays.stream(lookup.instructions.toArray())
                .filter(MethodInsnNode.class::isInstance).map(MethodInsnNode.class::cast)
                .map(call -> call.name).toList();
        int cached = names.indexOf("get"), reflected = names.indexOf("hasMethodOverride");
        assertTrue(names.contains("getClass") && names.indexOf("getClass") < cached);
        assertTrue(cached < reflected && reflected < names.indexOf("put"));
    }

    @Test void sweeperSkipsThreeAxisCornersAtTheExpectedLocalSlots() throws IOException {
        var next = method("common/entity/movement/ChunkAwareBlockCollisionSweeper", "computeNext");
        var comparisons = Arrays.stream(next.instructions.toArray())
                .filter(insn -> insn.getOpcode() == Opcodes.ICONST_3).toList();
        assertEquals(1, comparisons.size());
        var limit = comparisons.getFirst();
        var edges = assertInstanceOf(VarInsnNode.class, limit.getPrevious());
        assertEquals(Opcodes.ILOAD, edges.getOpcode());
        assertEquals(4, edges.var);
        assertEquals(Opcodes.IF_ICMPNE, limit.getNext().getOpcode());
        assertTrue(next.localVariables.stream().anyMatch(local -> local.index == 2 && local.name.equals("y")));
        assertTrue(calls(next, ROOT + "common/entity/movement/ChunkAwareBlockCollisionSweeper", "canInteractWithBlock"));
    }

    @Test void serializerStillCallsTheWideStorageCompactor() throws IOException {
        var serializer = method("mixin/chunk/serialization/PalettedContainerMixin", "pack");
        assertTrue(calls(serializer, ROOT + "common/world/chunk/CompactingPackedIntegerArray", "lithium$compact"));
        var compact = method("mixin/chunk/serialization/SimpleBitStorageMixin", "lithium$compact");
        assertEquals("(Lnet/minecraft/world/level/chunk/Palette;Lnet/minecraft/world/level/chunk/Palette;[S)V", compact.desc);
        assertTrue(Arrays.stream(compact.instructions.toArray()).anyMatch(insn -> insn.getOpcode() == Opcodes.NEWARRAY));
    }

    private static boolean calls(MethodNode method, String owner, String name) {
        return Arrays.stream(method.instructions.toArray()).anyMatch(insn ->
                insn instanceof MethodInsnNode call && owner.equals(call.owner) && name.equals(call.name));
    }

    private static MethodNode method(String path, String name) throws IOException {
        try (var jar = new ZipFile(System.getenv("ERYDON_LITHIUM_TEST_JAR"));
             var input = jar.getInputStream(jar.getEntry(ROOT + path + ".class"))) {
            var node = new ClassNode();
            new ClassReader(input).accept(node, 0);
            return node.methods.stream().filter(m -> name.equals(m.name) && (m.access & Opcodes.ACC_BRIDGE) == 0)
                    .findFirst().orElseThrow();
        }
    }
}
