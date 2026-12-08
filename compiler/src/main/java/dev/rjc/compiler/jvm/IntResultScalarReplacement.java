package dev.rjc.compiler.jvm;

import dev.rjc.rust.core.result.Result;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.JumpInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.VarInsnNode;
import static org.objectweb.asm.Opcodes.*;

/** Eliminates a fresh Result.Ok and its boxed payload when only the scalar is observed. */
public final class IntResultScalarReplacement {
    private static final String RESULT = "dev/rjc/rust/core/result/Result";
    private static final String OK = RESULT + "$Ok";
    private static final String INTEGER = "java/lang/Integer";

    private IntResultScalarReplacement() {}

    public static boolean matchesRuntime(StandardJavaFileManager files) throws IOException {
        for (String name : new String[]{RESULT, OK}) {
            var selected = files.getJavaFileForInput(StandardLocation.CLASS_PATH, name.replace('/', '.'),
                    javax.tools.JavaFileObject.Kind.CLASS);
            if (selected == null) return false;
            try (var source = selected.openInputStream(); var expected = Result.class.getResourceAsStream("/" + name + ".class")) {
                if (expected == null || !Arrays.equals(source.readAllBytes(), expected.readAllBytes())) return false;
            }
        }
        return true;
    }

    public static java.util.List<String> apply(Path classes) throws IOException {
        if (Files.exists(classes.resolve(RESULT + ".class")) || Files.exists(classes.resolve(OK + ".class"))) {
            throw new IllegalArgumentException("local Result optimization cannot rewrite against source-defined RJC runtime classes");
        }
        return StagedMethodRewriter.apply(classes, IntResultScalarReplacement::rewrite);
    }

    private static String rewrite(MethodNode method) {
        if ((method.access & (ACC_STATIC | ACC_SYNCHRONIZED)) != ACC_STATIC || !method.desc.equals("(I)I")
                || !method.tryCatchBlocks.isEmpty() || method.attrs != null
                || method.visibleLocalVariableAnnotations != null || method.invisibleLocalVariableAnnotations != null) return null;
        var code = method.instructions.toArray();
        if (Arrays.stream(code).anyMatch(op -> op.visibleTypeAnnotations != null || op.invisibleTypeAnnotations != null)) return null;
        var ops = Arrays.stream(code).filter(op -> op.getOpcode() >= 0).toList();
        if (ops.size() < 8 || local(ops.get(0), ILOAD) != 0
                || !call(ops.get(1), INVOKESTATIC, INTEGER, "valueOf", "(I)Ljava/lang/Integer;")
                || !call(ops.get(2), INVOKESTATIC, RESULT, "ok", "(Ljava/lang/Object;)L" + RESULT + ";")) return null;

        int readStart;
        int returnIndex = ops.size() - 1;
        int temporary = -1;
        int pattern = -1;
        if (type(ops.get(3), CHECKCAST, OK)) {
            readStart = 4;
            if (Arrays.stream(code).anyMatch(FrameNode.class::isInstance)) return null;
        } else {
            // javac stores the known result and uses a second local for the type pattern.
            if (ops.size() < 16) return null;
            temporary = local(ops.get(3), ASTORE);
            pattern = local(ops.get(9), ASTORE);
            if (temporary <= 0 || pattern <= 0 || pattern == temporary
                    || local(ops.get(4), ALOAD) != temporary || !type(ops.get(5), INSTANCEOF, OK)
                    || !(ops.get(6) instanceof JumpInsnNode branch) || branch.getOpcode() != IFEQ
                    || local(ops.get(7), ALOAD) != temporary || !type(ops.get(8), CHECKCAST, OK)) return null;
            returnIndex -= 2;
            readStart = 10;
            while (readStart < returnIndex && integerTail(ops.get(readStart))) readStart++;
            if (readStart == returnIndex || local(ops.get(readStart), ALOAD) != pattern) return null;
            AbstractInsnNode target = branch.label;
            while (target != null && target.getOpcode() < 0) target = target.getNext();
            if (target != ops.get(returnIndex + 1) || !integerConstant(target)
                    || ops.get(returnIndex + 2).getOpcode() != IRETURN) return null;
        }
        int accessor = readStart + (pattern >= 0 ? 1 : 0);
        if (accessor + 3 > returnIndex
                || !call(ops.get(accessor), INVOKEVIRTUAL, OK, "value", "()Ljava/lang/Object;")
                || !type(ops.get(accessor + 1), CHECKCAST, INTEGER)
                || !call(ops.get(accessor + 2), INVOKEVIRTUAL, INTEGER, "intValue", "()I")
                || ops.get(returnIndex).getOpcode() != IRETURN) return null;
        for (var op : ops.subList(accessor + 3, returnIndex)) {
            if (!integerTail(op)) return null;
        }

        if (method.localVariables != null) {
            int ownerSlot = temporary;
            int patternSlot = pattern;
            method.localVariables.removeIf(local -> local.index == ownerSlot || local.index == patternSlot);
        }
        if (pattern < 0) {
            ops.subList(1, accessor + 3).forEach(method.instructions::remove);
        } else {
            // The integer tail cannot reassign the argument. Reload it at the
            // original payload use so earlier operands retain their stack order.
            ops.subList(0, 10).forEach(method.instructions::remove);
            method.instructions.set(ops.get(readStart), new VarInsnNode(ILOAD, 0));
            ops.subList(accessor, accessor + 3).forEach(method.instructions::remove);
        }
        ops.subList(returnIndex + 1, ops.size()).forEach(method.instructions::remove);
        boolean afterReturn = false;
        for (var op : code) {
            if (op == ops.get(returnIndex)) afterReturn = true;
            if (op instanceof FrameNode || afterReturn && op instanceof LineNumberNode) method.instructions.remove(op);
        }
        return ": scalarized Result.Ok int payload";
    }

    private static int local(AbstractInsnNode op, int opcode) {
        return op instanceof VarInsnNode variable && op.getOpcode() == opcode ? variable.var : -1;
    }

    private static boolean type(AbstractInsnNode op, int opcode, String name) {
        return op instanceof TypeInsnNode type && op.getOpcode() == opcode && type.desc.equals(name);
    }

    private static boolean call(AbstractInsnNode op, int opcode, String owner, String name, String descriptor) {
        return op instanceof MethodInsnNode call && op.getOpcode() == opcode
                && call.owner.equals(owner) && call.name.equals(name) && call.desc.equals(descriptor)
                && call.itf == owner.equals(RESULT);
    }

    private static boolean integerConstant(AbstractInsnNode op) {
        int opcode = op.getOpcode();
        return opcode >= ICONST_M1 && opcode <= ICONST_5
                || op instanceof IntInsnNode && (opcode == BIPUSH || opcode == SIPUSH)
                || op instanceof LdcInsnNode constant && constant.cst instanceof Integer;
    }

    private static boolean integerTail(AbstractInsnNode op) {
        return integerConstant(op) || local(op, ILOAD) == 0 || switch (op.getOpcode()) {
            case IADD, ISUB, IMUL, IDIV, IREM, IAND, IOR, IXOR, ISHL, ISHR, IUSHR,
                    INEG, I2B, I2C, I2S -> true;
            default -> false;
        };
    }
}
