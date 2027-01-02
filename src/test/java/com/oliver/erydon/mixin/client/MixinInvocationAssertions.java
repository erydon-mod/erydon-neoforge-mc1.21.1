package com.oliver.erydon.mixin.client;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

final class MixinInvocationAssertions {
    private MixinInvocationAssertions() {}

    // Verify the compiled selector against the class patched by NeoForge.
    static void assertInvocations(String mixinName, String handler, String annotation, String ownerName,
                                  String invokedName, int expected) throws IOException {
        var mixin = readClass(mixinName + ".class");
        var method = mixin.methods.stream()
                .filter(m -> m.name.equals(handler)).findFirst().orElseThrow();
        var injection = method.visibleAnnotations.stream()
                .filter(a -> a.desc.equals(annotation)).findFirst().orElseThrow();
        var selector = ((List<?>) value(injection, "method")).getFirst();
        var at = (AnnotationNode) ((List<?>) value(injection, "at")).getFirst();
        var target = value(at, "target");

        var owner = readClass("/" + ownerName + ".class");
        int matches = 0;
        for (var enclosing : owner.methods) {
            if (!selector.equals(enclosing.name + enclosing.desc)) continue;
            for (var instruction : enclosing.instructions) {
                if (instruction instanceof MethodInsnNode call
                        && target.equals("L" + call.owner + ";" + call.name + call.desc)) {
                    assertEquals(owner.name, call.owner);
                    assertEquals(invokedName, call.name);
                    matches++;
                }
            }
        }
        assertEquals(expected, matches, mixinName + " must match the patched " + ownerName);
    }

    private static Object value(AnnotationNode annotation, String name) {
        int index = annotation.values.indexOf(name);
        if (index < 0) throw new AssertionError("Missing annotation field " + name);
        return annotation.values.get(index + 1);
    }

    private static ClassNode readClass(String path) throws IOException {
        var node = new ClassNode();
        try (var stream = MixinInvocationAssertions.class.getResourceAsStream(path)) {
            assertNotNull(stream, path);
            new ClassReader(stream).accept(node, 0);
        }
        return node;
    }
}
