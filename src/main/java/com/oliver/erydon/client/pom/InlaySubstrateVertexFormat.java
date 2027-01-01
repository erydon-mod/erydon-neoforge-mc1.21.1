package com.oliver.erydon.client.pom;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.*;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Inspect raw classes before loading any optional renderer or game types. */
public final class InlaySubstrateVertexFormat {
    static final String ENCODER = "net/irisshaders/iris/vertices/sodium/terrain/XHFPTerrainVertex";
    static final String CONTEXT = "net/irisshaders/iris/shaderpack/materialmap/WorldRenderingSettings";
    static final String ATTRIBUTES = "net/irisshaders/iris/vertices/sodium/terrain/IrisChunkMeshAttributes";
    static final String WRITE_DESCRIPTOR = "(JI[Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/ChunkVertexEncoder$Vertex;I)J";
    private static final String FRAPI = "net/caffeinemc/mods/sodium/client/render/frapi/";
    private static final String HOLDER = "net/irisshaders/iris/vertices/sodium/terrain/BlockContextHolder";

    private InlaySubstrateVertexFormat() { }

    public static boolean supported() {
        try {
            return matchesEncoder(read(ENCODER)) && matchesContextStateMap(read(CONTEXT))
                    && packedEntity(read(ATTRIBUTES))
                    && immediateEmitter(read(FRAPI + "render/AbstractBlockRenderContext$1"));
        } catch (IOException | RuntimeException incompatible) {
            return false;
        }
    }

    static ClassNode read(String name) throws IOException {
        try (var input = InlaySubstrateVertexFormat.class.getClassLoader().getResourceAsStream(name + ".class")) {
            if (input == null) throw new IOException("Missing renderer class " + name);
            ClassNode node = new ClassNode();
            new ClassReader(input).accept(node, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return node;
        }
    }

    static boolean matchesEncoder(ClassNode type) {
        if (!ENCODER.equals(type.name) || !instanceField(type, "contextHolder", "L" + HOLDER + ";")) return false;
        for (String field : List.of("stride", "blockIdOffset", "normalOffset", "midBlockOffset")) {
            if (!instanceField(type, field, "I")) return false;
        }
        var methods = type.methods.stream().filter(m -> m.name.equals("write") && m.desc.equals(WRITE_DESCRIPTOR)).toList();
        if (methods.size() != 1) return false;
        List<AbstractInsnNode> code = instructions(methods.getFirst());
        int ids = 0, emissions = 0, stride = 0, returns = 0;
        for (int i = 0; i < code.size(); i++) {
            if (code.get(i).getOpcode() == Opcodes.LRETURN) returns++;
            if (i >= 4 && variable(code.get(i), Opcodes.LSTORE, 1)
                    && offset(code, i - 3, "stride")) stride++;
            if (!(code.get(i) instanceof MethodInsnNode call) || !call.owner.equals("org/lwjgl/system/MemoryUtil")) continue;
            if (call.name.equals("memPutInt") && call.desc.equals("(JI)V") && i >= 9
                    && offset(code, i - 7, "blockIdOffset")
                    && code.get(i - 1) instanceof MethodInsnNode pack && pack.owner.equals(ENCODER)
                    && pack.name.equals("packBlockId") && pack.desc.equals("(L" + HOLDER + ";)I")) ids++;
            if (call.name.equals("memPutByte") && call.desc.equals("(JB)V") && i >= 10
                    && offset(code, i - 8, "midBlockOffset")
                    && code.get(i - 5) instanceof LdcInsnNode value && Long.valueOf(3).equals(value.cst)
                    && code.get(i - 4).getOpcode() == Opcodes.LADD
                    && code.get(i - 1) instanceof MethodInsnNode light && light.owner.equals(HOLDER)
                    && light.name.equals("getBlockEmission") && light.desc.equals("()B")) emissions++;
        }
        return ids == 1 && emissions == 1 && stride == 1 && returns == 1;
    }

    static boolean offset(List<AbstractInsnNode> code, int index, String field) {
        return index >= 2 && variable(code.get(index - 2), Opcodes.LLOAD, 1)
                && variable(code.get(index - 1), Opcodes.ALOAD, 0)
                && code.get(index) instanceof FieldInsnNode read && read.getOpcode() == Opcodes.GETFIELD
                && read.owner.equals(ENCODER) && read.name.equals(field) && read.desc.equals("I")
                && code.get(index + 1).getOpcode() == Opcodes.I2L
                && code.get(index + 2).getOpcode() == Opcodes.LADD;
    }

    static boolean matchesContextStateMap(ClassNode type) {
        String map = "Lit/unimi/dsi/fastutil/objects/Object2IntMap;";
        return CONTEXT.equals(type.name) && instanceField(type, "blockStateIds", map)
                && type.methods.stream().anyMatch(m -> m.name.equals("getBlockStateIds")
                && m.desc.equals("()" + map) && (m.access & Opcodes.ACC_PUBLIC) != 0);
    }

    private static boolean instanceField(ClassNode type, String name, String descriptor) {
        return type.fields.stream().filter(field -> field.name.equals(name) && field.desc.equals(descriptor)
                && (field.access & Opcodes.ACC_STATIC) == 0).count() == 1;
    }

    static boolean immediateEmitter(ClassNode type) {
        var methods = type.methods.stream().filter(m -> m.name.equals("emitDirectly") && m.desc.equals("()V")).toList();
        if (methods.size() != 1) return false;
        List<AbstractInsnNode> code = instructions(methods.getFirst());
        int at = code.size() - 2;
        return at > 2 && variable(code.get(at - 1), Opcodes.ALOAD, 0)
                && code.get(at) instanceof MethodInsnNode call && call.owner.equals(FRAPI + "render/AbstractBlockRenderContext")
                && call.name.equals("renderQuad") && call.desc.equals("(L" + FRAPI + "mesh/MutableQuadViewImpl;)V")
                && code.getLast().getOpcode() == Opcodes.RETURN;
    }

    static boolean packedEntity(ClassNode type) {
        return attribute(type, "BLOCK_ID", "UNSIGNED_INT", 1, false, true);
    }

    static boolean attribute(ClassNode type, String name, String format, int count, boolean normalized, boolean integer) {
        if (!ATTRIBUTES.equals(type.name)) return false;
        var initializer = type.methods.stream().filter(m -> m.name.equals("<clinit>")).findFirst();
        if (initializer.isEmpty()) return false;
        List<AbstractInsnNode> code = instructions(initializer.get());
        for (int i = 5; i < code.size(); i++) {
            if (code.get(i) instanceof FieldInsnNode field && field.getOpcode() == Opcodes.PUTSTATIC
                    && field.owner.equals(ATTRIBUTES) && field.name.equals(name)) {
                return code.get(i - 5) instanceof FieldInsnNode encoding && encoding.name.equals(format)
                        && encoding.owner.equals("net/caffeinemc/mods/sodium/client/gl/attribute/GlVertexAttributeFormat")
                        && code.get(i - 4).getOpcode() == Opcodes.ICONST_0 + count
                        && code.get(i - 3).getOpcode() == (normalized ? Opcodes.ICONST_1 : Opcodes.ICONST_0)
                        && code.get(i - 2).getOpcode() == (integer ? Opcodes.ICONST_1 : Opcodes.ICONST_0)
                        && code.get(i - 1) instanceof MethodInsnNode ctor && ctor.name.equals("<init>");
            }
        }
        return false;
    }

    private static boolean variable(AbstractInsnNode node, int opcode, int index) {
        return node instanceof VarInsnNode variable && variable.getOpcode() == opcode && variable.var == index;
    }

    private static List<AbstractInsnNode> instructions(MethodNode method) {
        List<AbstractInsnNode> result = new ArrayList<>();
        for (var instruction : method.instructions) if (instruction.getOpcode() >= 0) result.add(instruction);
        return result;
    }
}
