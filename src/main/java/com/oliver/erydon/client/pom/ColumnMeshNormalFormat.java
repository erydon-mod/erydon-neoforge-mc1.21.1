package com.oliver.erydon.client.pom;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Independent fail-closed contract for Iris's normal field, packing, and synchronous staged vertex order. */
public final class ColumnMeshNormalFormat {
    static final String FORMAT = InlaySubstrateVertexFormat.ATTRIBUTES;
    static final String PACKING = "net/irisshaders/iris/vertices/NormI8";
    static final String TERRAIN = "net/caffeinemc/mods/sodium/client/render/chunk/compile/pipeline/BlockRenderer";
    static final String BUILDER = "net/caffeinemc/mods/sodium/client/render/chunk/vertex/builder/ChunkMeshBufferBuilder";
    static final String VERTEX = "net/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex";
    static final String MATERIAL = "net/caffeinemc/mods/sodium/client/render/chunk/terrain/material/Material";
    static final String PUSH = "([L" + VERTEX + ";I)V";
    private static final String ORIENTATION = "net/caffeinemc/mods/sodium/client/model/quad/properties/ModelQuadOrientation";
    private static final String QUAD = "net/caffeinemc/mods/sodium/client/render/frapi/mesh/MutableQuadViewImpl";
    private static final String NORMALS = "net/irisshaders/iris/vertices/NormalHelper";

    private ColumnMeshNormalFormat() { }

    /** Reads class resources only; optional renderer classes are never loaded during the guard. */
    public static boolean supported() {
        try {
            return matchesEncoder(InlaySubstrateVertexFormat.read(InlaySubstrateVertexFormat.ENCODER))
                    && matchesFormat(InlaySubstrateVertexFormat.read(FORMAT))
                    && matchesPacking(InlaySubstrateVertexFormat.read(PACKING))
                    && matchesTerrain(InlaySubstrateVertexFormat.read(TERRAIN))
                    && matchesPush(InlaySubstrateVertexFormat.read(BUILDER));
        } catch (IOException | RuntimeException incompatible) { return false; }
    }

    /** A changed tangent layout disables only tangent overrides, retaining the normal-only contract. */
    public static boolean supportsTangents() {
        try {
            return supported()
                    && matchesTangentEncoder(InlaySubstrateVertexFormat.read(InlaySubstrateVertexFormat.ENCODER))
                    && matchesTangentFormat(InlaySubstrateVertexFormat.read(FORMAT));
        } catch (IOException | RuntimeException incompatible) { return false; }
    }

    static boolean matchesTangentEncoder(ClassNode type) {
        if (!matchesEncoder(type)) return false;
        List<AbstractInsnNode> code = instructions(method(type, "write", InlaySubstrateVertexFormat.WRITE_DESCRIPTOR));
        return code.stream().filter(op -> call(op, NORMALS, "tangentEncode",
                "(Lorg/joml/Vector2f;Lorg/joml/Vector4f;)V")).count() == 1
                && code.stream().filter(op -> call(op, type.name, "computeTangentForQuad",
                "(Lorg/joml/Vector3f;[L" + VERTEX + ";)I")).count() == 1;
    }

    static boolean matchesTangentFormat(ClassNode type) {
        // Iris 1.8 packs both octahedral vectors into the same signed byte4.
        return matchesFormat(type);
    }

    static boolean matchesEncoder(ClassNode type) {
        if (!InlaySubstrateVertexFormat.ENCODER.equals(type.name)) return false;
        MethodNode write = method(type, "write", InlaySubstrateVertexFormat.WRITE_DESCRIPTOR);
        if (write == null || (write.access & Opcodes.ACC_STATIC) != 0) return false;
        List<AbstractInsnNode> code = instructions(write);
        int normal = 0, encode = 0, pack = 0, stride = 0, returns = 0, writes = 0, increment = 0;
        for (int i = 0; i < code.size(); i++) {
            var instruction = code.get(i);
            if (call(instruction, "org/lwjgl/system/MemoryUtil", "memPutInt", "(JI)V")) {
                writes++;
                if (i >= 6 && InlaySubstrateVertexFormat.offset(code, i - 4, "normalOffset")
                        && variable(code.get(i - 1), Opcodes.ILOAD, 9)) normal++;
            }
            if (call(instruction, NORMALS, "octahedronEncode", "(Lorg/joml/Vector2f;FFF)V")) encode++;
            if (call(instruction, PACKING, "pack", "(FFFF)I") && i + 1 < code.size()
                    && variable(code.get(i + 1), Opcodes.ISTORE, 9)) pack++;
            if (variable(instruction, Opcodes.LSTORE, 1)
                    && InlaySubstrateVertexFormat.offset(code, i - 3, "stride")) stride++;
            if (writes == 9 && instruction instanceof IincInsnNode step && step.var == 10 && step.incr == 1) increment++;
            if (instruction.getOpcode() == Opcodes.LRETURN) {
                if (i == 0 || !variable(code.get(i - 1), Opcodes.LLOAD, 1)) return false;
                returns++;
            }
        }
        return normal == 1 && encode == 1 && pack == 1 && writes == 9 && stride == 1 && returns == 1 && increment == 1;
    }

    static boolean matchesFormat(ClassNode type) {
        return InlaySubstrateVertexFormat.attribute(type, "NORMAL", "BYTE", 4, true, false);
    }

    static boolean matchesPacking(ClassNode type) {
        if (!PACKING.equals(type.name)) return false;
        MethodNode pack = method(type, "pack", "(FFFF)I");
        MethodNode vector = method(type, "pack", "(Lorg/joml/Vector3f;)I");
        if (pack == null || vector == null) return false;
        List<AbstractInsnNode> expected = new ArrayList<>();
        for (int component = 0; component < 4; component++) {
            expected.add(new VarInsnNode(Opcodes.FLOAD, component)); expected.add(new LdcInsnNode(127f));
            expected.add(new InsnNode(Opcodes.FMUL)); expected.add(new InsnNode(Opcodes.F2I));
            expected.add(new IntInsnNode(Opcodes.SIPUSH, 255)); expected.add(new InsnNode(Opcodes.IAND));
            if (component > 0) {
                expected.add(new IntInsnNode(Opcodes.BIPUSH, component * 8)); expected.add(new InsnNode(Opcodes.ISHL));
                expected.add(new InsnNode(Opcodes.IOR));
            }
        }
        expected.add(new InsnNode(Opcodes.IRETURN));
        if (!tokens(instructions(pack)).equals(tokens(expected))) return false;
        expected.clear();
        for (String component : List.of("x", "y", "z")) {
            expected.add(new VarInsnNode(Opcodes.ALOAD, 0));
            expected.add(new MethodInsnNode(Opcodes.INVOKEVIRTUAL, "org/joml/Vector3f", component, "()F", false));
        }
        expected.add(new InsnNode(Opcodes.FCONST_0));
        expected.add(new MethodInsnNode(Opcodes.INVOKESTATIC, PACKING, "pack", "(FFFF)I", false));
        expected.add(new InsnNode(Opcodes.IRETURN));
        return tokens(instructions(vector)).equals(tokens(expected));
    }

    static boolean matchesTerrain(ClassNode type) {
        if (!TERRAIN.equals(type.name)) return false;
        MethodNode buffer = method(type, "bufferQuad", "(L" + QUAD + ";[FL" + MATERIAL + ";)V");
        if (buffer == null) return false;
        List<AbstractInsnNode> code = instructions(buffer);
        int orientation = 0, order = 0, push = 0, staging = 0;
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i) instanceof FieldInsnNode orderField && orderField.owner.equals(ORIENTATION)
                    && orderField.name.equals("NORMAL") && orderField.getOpcode() == Opcodes.GETSTATIC
                    && i + 1 < code.size() && variable(code.get(i + 1), Opcodes.ASTORE, 4)) orientation++;
            if (call(code.get(i), ORIENTATION, "getVertexIndex", "(I)I") && i >= 2 && i + 1 < code.size()
                    && variable(code.get(i - 2), Opcodes.ALOAD, 4) && variable(code.get(i - 1), Opcodes.ILOAD, 7)
                    && variable(code.get(i + 1), Opcodes.ISTORE, 8)) order++;
            if (code.get(i) instanceof FieldInsnNode field && field.getOpcode() == Opcodes.GETFIELD && field.owner.equals(TERRAIN)
                    && field.name.equals("vertices") && field.desc.equals("[L" + VERTEX + ";")
                    && i + 1 < code.size() && variable(code.get(i + 1), Opcodes.ASTORE, 5)) staging++;
            if (call(code.get(i), BUILDER, "push", PUSH)) {
                if (i < 3 || !variable(code.get(i - 3), Opcodes.ALOAD, 13)
                        || !variable(code.get(i - 2), Opcodes.ALOAD, 5) || !variable(code.get(i - 1), Opcodes.ILOAD, 8)) return false;
                push++;
            }
        }
        return orientation == 1 && order == 1 && staging == 1 && push == 1;
    }

    static boolean matchesPush(ClassNode type) {
        if (!BUILDER.equals(type.name)) return false;
        MethodNode push = method(type, "push", PUSH);
        if (push == null) return false;
        List<AbstractInsnNode> code = instructions(push);
        int writes = 0;
        for (int i = 0; i < code.size(); i++) if (call(code.get(i),
                "net/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder", "write",
                InlaySubstrateVertexFormat.WRITE_DESCRIPTOR)) {
            if (i < 4 || !variable(code.get(i - 4), Opcodes.ILOAD, 2) || !variable(code.get(i - 3), Opcodes.ALOAD, 1)
                    || !variable(code.get(i - 2), Opcodes.ALOAD, 0)
                    || !(code.get(i - 1) instanceof FieldInsnNode field) || field.getOpcode() != Opcodes.GETFIELD || !field.owner.equals(BUILDER)
                    || !field.name.equals("sectionIndex") || !field.desc.equals("I")
                    || i + 1 >= code.size() || code.get(i + 1).getOpcode() != Opcodes.POP2) return false;
            writes++;
        }
        return writes == 1;
    }

    private static MethodNode method(ClassNode type, String name, String descriptor) {
        var methods = type.methods.stream().filter(method -> method.name.equals(name) && method.desc.equals(descriptor)).toList();
        return methods.size() == 1 ? methods.get(0) : null;
    }

    private static List<AbstractInsnNode> instructions(MethodNode method) {
        List<AbstractInsnNode> code = new ArrayList<>();
        for (var instruction : method.instructions) if (instruction.getOpcode() >= 0) code.add(instruction);
        return code;
    }

    private static List<String> tokens(List<AbstractInsnNode> code) {
        return code.stream().map(instruction -> {
            String token = Integer.toString(instruction.getOpcode());
            if (instruction instanceof VarInsnNode variable) token += ":" + variable.var;
            if (instruction instanceof IntInsnNode integer) token += ":" + integer.operand;
            if (instruction instanceof LdcInsnNode constant) token += ":" + constant.cst;
            if (instruction instanceof MethodInsnNode call) token += ":" + call.owner + ":" + call.name + ":" + call.desc;
            return token;
        }).toList();
    }

    private static boolean variable(AbstractInsnNode instruction, int opcode, int slot) {
        return instruction instanceof VarInsnNode variable && variable.getOpcode() == opcode && variable.var == slot;
    }

    private static boolean call(AbstractInsnNode instruction, String owner, String name, String descriptor) {
        return instruction instanceof MethodInsnNode call && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor);
    }
}
