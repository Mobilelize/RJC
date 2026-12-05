package dev.rjc.compiler.jvm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InsnNode;
import org.objectweb.asm.tree.IntInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.LineNumberNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;
import static org.objectweb.asm.Opcodes.*;

/** Scalarizes a fresh method-local array in a closed, single-block JVM method. */
public final class IntArrayScalarReplacement {
    private static final int MAX_ARRAY_LENGTH = 16;
    private static final int MAX_LOCALS = 65535;

    private IntArrayScalarReplacement() {}

    public static List<String> apply(Path stagedClasses) throws IOException {
        var report = new ArrayList<String>();
        try (var files = Files.walk(stagedClasses)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                rewrite(path, report);
            }
        }
        return List.copyOf(report);
    }

    private record Signature(String name, String descriptor) {}

    private static void rewrite(Path path, List<String> report) throws IOException {
        var reader = new ClassReader(Files.readAllBytes(path));
        var methods = new LinkedHashMap<Signature, MethodNode>();
        reader.accept(new ClassVisitor(ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                if ((access & ACC_STATIC) == 0 || (access & ACC_SYNCHRONIZED) != 0
                        || Type.getReturnType(descriptor).getSort() != Type.INT) return null;
                for (Type parameter : Type.getArgumentTypes(descriptor)) {
                    if (parameter.getSort() != Type.INT) return null;
                }
                return new MethodNode(ASM9, access, name, descriptor, signature, exceptions) {
                    @Override
                    public void visitEnd() {
                        Proof proof = prove(this);
                        if (proof != null) {
                            proof.rewrite(this);
                            methods.put(new Signature(name, descriptor), this);
                            report.add(reader.getClassName().replace('/', '.') + "." + name + descriptor
                                    + " line " + proof.line() + ": eliminated int[" + proof.length()
                                    + "] (fresh local, only in-bounds constant-index accesses)");
                        }
                    }
                };
            }
        }, 0);
        if (methods.isEmpty()) return;

        var writer = new ClassWriter(reader, 0);
        reader.accept(new ClassVisitor(ASM9, writer) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                var delegate = super.visitMethod(access, name, descriptor, signature, exceptions);
                var replacement = methods.get(new Signature(name, descriptor));
                if (replacement == null) return delegate;
                replacement.accept(delegate);
                return null;
            }
        }, 0);
        Files.write(path, writer.toByteArray());
    }

    private record Operand(AbstractInsnNode producer, Integer literal, boolean array) {
        private static final Operand INTEGER = new Operand(null, null, false);
    }

    private record Proof(int length, int line, int ownerSlot, int maxLocals,
                         List<AbstractInsnNode> remove, Map<AbstractInsnNode, AbstractInsnNode> replace) {
        void rewrite(MethodNode method) {
            remove.forEach(method.instructions::remove);
            replace.forEach(method.instructions::set);
            if (method.localVariables != null) {
                method.localVariables.removeIf(local -> local.index == ownerSlot);
            }
            method.maxLocals = maxLocals;
        }
    }

    private static Proof prove(MethodNode method) {
        if (!method.tryCatchBlocks.isEmpty() || method.attrs != null
                || method.visibleLocalVariableAnnotations != null || method.invisibleLocalVariableAnnotations != null) return null;
        var instructions = new ArrayList<AbstractInsnNode>();
        int firstLine = 0;
        for (var instruction : method.instructions) {
            if (instruction instanceof FrameNode || instruction.visibleTypeAnnotations != null
                    || instruction.invisibleTypeAnnotations != null) return null;
            if (instruction instanceof LineNumberNode line && instructions.isEmpty()) {
                firstLine = line.line;
            }
            if (instruction.getOpcode() >= 0) instructions.add(instruction);
        }
        if (instructions.size() < 5) return null;
        Integer length = literal(instructions.get(0));
        if (length == null || length <= 0 || length > MAX_ARRAY_LENGTH
                || !(instructions.get(1) instanceof IntInsnNode allocation)
                || allocation.getOpcode() != NEWARRAY || allocation.operand != T_INT
                || !(instructions.get(2) instanceof VarInsnNode owner) || owner.getOpcode() != ASTORE
                || owner.var < Type.getArgumentTypes(method.desc).length) return null;

        var stack = new ArrayDeque<Operand>();
        var remove = new ArrayList<>(instructions.subList(0, 3));
        var replace = new HashMap<AbstractInsnNode, AbstractInsnNode>();
        var cells = new HashMap<Integer, Integer>();
        int nextLocal = method.maxLocals;
        for (int i = 3; i < instructions.size(); i++) {
            var instruction = instructions.get(i);
            Integer constant = literal(instruction);
            if (constant != null) {
                stack.push(new Operand(instruction, constant, false));
                continue;
            }
            switch (instruction.getOpcode()) {
                case ALOAD -> {
                    if (((VarInsnNode) instruction).var != owner.var) return null;
                    stack.push(new Operand(instruction, null, true));
                }
                case ILOAD -> {
                    if (((VarInsnNode) instruction).var == owner.var) return null;
                    stack.push(Operand.INTEGER);
                }
                case ISTORE -> {
                    if (((VarInsnNode) instruction).var == owner.var || !popInteger(stack)) return null;
                }
                case IADD, ISUB, IMUL, IDIV, IREM, IAND, IOR, IXOR, ISHL, ISHR, IUSHR -> {
                    if (!popInteger(stack) || !popInteger(stack)) return null;
                    stack.push(Operand.INTEGER);
                }
                case INEG, I2B, I2C, I2S -> {
                    if (!popInteger(stack)) return null;
                    stack.push(Operand.INTEGER);
                }
                case IALOAD, IASTORE -> {
                    boolean store = instruction.getOpcode() == IASTORE;
                    if (store && !popInteger(stack)) return null;
                    var index = stack.poll();
                    var reference = stack.poll();
                    if (index == null || reference == null || !reference.array() || index.literal() == null
                            || index.literal() < 0 || index.literal() >= length) return null;
                    remove.add(reference.producer());
                    remove.add(index.producer());
                    Integer local = cells.get(index.literal());
                    if (store) {
                        if (local == null) {
                            if (nextLocal == MAX_LOCALS) return null;
                            local = nextLocal++;
                            cells.put(index.literal(), local);
                        }
                        replace.put(instruction, new VarInsnNode(ISTORE, local));
                    } else {
                        replace.put(instruction, local == null ? new InsnNode(ICONST_0) : new VarInsnNode(ILOAD, local));
                        stack.push(Operand.INTEGER);
                    }
                }
                case IRETURN -> {
                    if (i != instructions.size() - 1 || !popInteger(stack) || !stack.isEmpty()) return null;
                    return new Proof(length, firstLine, owner.var, nextLocal, remove, replace);
                }
                default -> { return null; }
            }
        }
        return null;
    }

    private static boolean popInteger(ArrayDeque<Operand> stack) {
        Operand operand = stack.poll();
        return operand != null && !operand.array();
    }

    private static Integer literal(AbstractInsnNode instruction) {
        int opcode = instruction.getOpcode();
        if (opcode >= ICONST_M1 && opcode <= ICONST_5) return opcode - ICONST_0;
        if (opcode == BIPUSH || opcode == SIPUSH) return ((IntInsnNode) instruction).operand;
        if (instruction instanceof LdcInsnNode ldc && ldc.cst instanceof Integer number) return number;
        return null;
    }
}
