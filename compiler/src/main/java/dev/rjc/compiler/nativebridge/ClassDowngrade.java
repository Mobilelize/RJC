package dev.rjc.compiler.nativebridge;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Label;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.FrameNode;
import org.objectweb.asm.tree.InnerClassNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * Rewrites class files compiled for Java 17 so that a Java 8 or Java 11 JVM loads them. javac has
 * no such target for sources that use records, sealed types or type patterns, so the classes of a
 * native JAR for those JVMs are compiled for Java 17 and then changed here. Only what the class
 * file format of the older JVM lacks is changed; the code of every method stays as javac wrote it.
 *
 * <ul>
 * <li>A record (Java 16) becomes a final class whose superclass is Object. Its toString, equals
 * and hashCode, which javac leaves to a bootstrap method of Java 16, become methods written here
 * with the results that bootstrap method documents.
 * <li>A sealed type (Java 17) loses its list of permitted subtypes. javac has already checked it.
 * <li>For Java 8: nest groups (Java 11) are removed. A private member that another class of the
 * group uses becomes package-private; such a method also becomes final, so that it still cannot
 * be overridden. A call of a private method of the same class uses invokespecial, as before
 * Java 11.
 * </ul>
 *
 * Not changed, and refused for Java 8: string concatenation through a bootstrap method (Java 9).
 * The packager compiles with {@code -XDstringConcat=inline}, which makes javac write it inline.
 * Whether the classes use only the library of the older Java version is checked separately
 * ({@link JavaApi}).
 */
final class ClassDowngrade {
    /** The releases whose class files javac cannot write for these sources. */
    static final List<Integer> RELEASES = List.of(8, 11);

    private static final String RECORD = "java/lang/Record", COMPONENTS = "Ldev/rjc/runtime/support/fmt/Components;";
    private static final String OBJECT_METHODS = "java/lang/runtime/ObjectMethods";
    private static final String STRING_CONCAT = "java/lang/invoke/StringConcatFactory";

    private ClassDowngrade() {}

    /**
     * Copies the class files of directories and JARs into one directory, rewritten for the release
     * and checked against its library. Class files for a Java version above 17 are left out: the
     * runtime's classes over the foreign-function API are of that kind. Release 17 copies only.
     */
    public static void main(String[] args) throws java.io.IOException {
        if (args.length < 3) {
            System.err.println("Usage: ClassDowngrade 8|11|17 output-directory classes-directory-or-jar...");
            System.exit(2);
        }
        int release = Integer.parseInt(args[0]);
        java.nio.file.Path output = java.nio.file.Path.of(args[1]);
        var classes = new LinkedHashMap<String, byte[]>();
        for (int index = 2; index < args.length; index++) {
            java.nio.file.Path input = java.nio.file.Path.of(args[index]);
            var found = new LinkedHashMap<String, byte[]>();
            if (java.nio.file.Files.isDirectory(input)) {
                try (var walk = java.nio.file.Files.walk(input)) {
                    for (var file : walk.filter(path -> path.toString().endsWith(".class")).sorted().toList()) {
                        found.put(input.relativize(file).toString().replace('\\', '/'), java.nio.file.Files.readAllBytes(file));
                    }
                }
            } else {
                try (var jar = new java.util.jar.JarFile(input.toFile())) {
                    for (var entry : jar.stream().filter(file -> file.getName().endsWith(".class")).toList()) {
                        try (var stream = jar.getInputStream(entry)) { found.put(entry.getName(), stream.readAllBytes()); }
                    }
                }
            }
            for (var entry : found.entrySet()) {
                byte[] bytes = entry.getValue();
                int major = ((bytes[6] & 0xff) << 8) | (bytes[7] & 0xff);
                if (major > Opcodes.V17 || entry.getKey().startsWith("META-INF/")) continue;
                classes.put(entry.getKey().substring(0, entry.getKey().length() - ".class".length()), bytes);
            }
        }
        Map<String, byte[]> lowered = classes;
        if (release != 17) {
            lowered = apply(classes, release);
            try (var api = JavaApi.of(release)) {
                var missing = api.missing(lowered);
                if (!missing.isEmpty()) {
                    System.err.println("the classes use what Java " + release + " does not have:\n  " + String.join("\n  ", missing));
                    System.exit(1);
                }
            }
        }
        for (var entry : lowered.entrySet()) {
            var file = output.resolve(entry.getKey() + ".class");
            java.nio.file.Files.createDirectories(file.getParent());
            java.nio.file.Files.write(file, entry.getValue());
        }
        System.out.println("Java " + release + ": " + lowered.size() + " class files in " + output);
    }

    /** The classes by internal name, rewritten for the release. Every class of the program is given at once. */
    static Map<String, byte[]> apply(Map<String, byte[]> classes, int release) {
        if (!RELEASES.contains(release)) throw new IllegalArgumentException("no class-file downgrade to Java " + release);
        var nodes = new LinkedHashMap<String, ClassNode>();
        for (var entry : classes.entrySet()) {
            var node = new ClassNode();
            new ClassReader(entry.getValue()).accept(node, 0);
            if (!node.name.equals(entry.getKey())) {
                throw new IllegalArgumentException("class file " + entry.getKey() + " declares " + node.name);
            }
            nodes.put(node.name, node);
        }
        // Members that a class other than their own uses. Before Java 11 that requires more than private access.
        var shared = new HashSet<String>();
        if (release < 11) {
            for (var node : nodes.values()) {
                for (var method : node.methods) {
                    for (AbstractInsnNode instruction : method.instructions) {
                        if (instruction instanceof MethodInsnNode call && !call.owner.equals(node.name)) {
                            shared.add(member(call.owner, call.name, call.desc));
                        } else if (instruction instanceof FieldInsnNode access && !access.owner.equals(node.name)) {
                            shared.add(member(access.owner, access.name, access.desc));
                        } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                            for (Object argument : dynamic.bsmArgs) {
                                if (argument instanceof Handle handle && !handle.getOwner().equals(node.name)) {
                                    shared.add(member(handle.getOwner(), handle.getName(), handle.getDesc()));
                                }
                            }
                        }
                    }
                }
            }
        }
        var result = new LinkedHashMap<String, byte[]>();
        for (var node : nodes.values()) {
            rewrite(node, release, shared);
            var writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            node.accept(writer);
            result.put(node.name, writer.toByteArray());
        }
        return result;
    }

    private static String member(String owner, String name, String descriptor) {
        return owner + "." + name + descriptor;
    }

    /**
     * javac names java.lang.Record where two records meet ({@code c ? circle : square}): in the frames of the verifier, a
     * cast, a call of toString, a lambda's types. A rewritten record is an Object, and so is what two of them share.
     */
    private static void withoutRecord(ClassNode node) {
        for (FieldNode field : node.fields) field.desc = plain(field.desc);
        for (var method : node.methods) {
            method.desc = plain(method.desc);
            if (method.localVariables != null) method.localVariables.forEach(local -> local.desc = plain(local.desc));
            for (AbstractInsnNode instruction : method.instructions) {
                if (instruction instanceof FrameNode frame) {
                    if (frame.local != null) frame.local = plain(frame.local);
                    if (frame.stack != null) frame.stack = plain(frame.stack);
                } else if (instruction instanceof TypeInsnNode type) {
                    type.desc = plain(type.desc);
                } else if (instruction instanceof FieldInsnNode access) {
                    access.desc = plain(access.desc);
                } else if (instruction instanceof MethodInsnNode call) {
                    call.owner = plain(call.owner);
                    call.desc = plain(call.desc);
                } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                    dynamic.desc = plain(dynamic.desc);
                    for (int index = 0; index < dynamic.bsmArgs.length; index++) {
                        Object argument = dynamic.bsmArgs[index];
                        if (argument instanceof Type type) {
                            dynamic.bsmArgs[index] = Type.getType(plain(type.getDescriptor()));
                        } else if (argument instanceof Handle handle) {
                            dynamic.bsmArgs[index] = new Handle(handle.getTag(), plain(handle.getOwner()), handle.getName(), plain(handle.getDesc()), handle.isInterface());
                        }
                    }
                }
            }
        }
    }

    private static List<Object> plain(List<Object> types) {
        var plain = new ArrayList<Object>();
        for (Object type : types) plain.add(type instanceof String name ? plain(name) : type);
        return plain;
    }

    /** An internal name or a descriptor with Object for Record. */
    private static String plain(String name) {
        return name.equals(RECORD) ? "java/lang/Object" : name.replace("L" + RECORD + ";", "Ljava/lang/Object;");
    }

    private static void rewrite(ClassNode node, int release, Set<String> shared) {
        int version = release == 8 ? Opcodes.V1_8 : Opcodes.V11;
        if ((node.version & 0xffff) > version) node.version = version;
        node.permittedSubclasses = null;
        boolean record = RECORD.equals(node.superName);
        if (record) {
            node.superName = "java/lang/Object";
            // The names, for Debug of the record as Rust derives it (runtime/support/fmt/Shown).
            var names = new org.objectweb.asm.tree.AnnotationNode(COMPONENTS);
            var values = new java.util.ArrayList<Object>();
            if (node.recordComponents != null) node.recordComponents.forEach(component -> values.add(component.name));
            names.values = new java.util.ArrayList<>(java.util.List.of("value", values));
            if (node.visibleAnnotations == null) node.visibleAnnotations = new java.util.ArrayList<>();
            node.visibleAnnotations.add(names);
            node.recordComponents = null;
            node.access &= ~Opcodes.ACC_RECORD;
            if (node.signature != null) node.signature = node.signature.replace("L" + RECORD + ";", "Ljava/lang/Object;");
        }
        boolean isInterface = (node.access & Opcodes.ACC_INTERFACE) != 0;
        var privateMethods = new HashSet<String>();
        for (var method : node.methods) {
            if ((method.access & (Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC)) == Opcodes.ACC_PRIVATE && !method.name.equals("<init>")) {
                privateMethods.add(method.name + method.desc);
            }
        }
        var written = new ArrayList<MethodNode>();
        for (var method : node.methods) {
            for (AbstractInsnNode instruction : method.instructions.toArray()) {
                if (instruction instanceof MethodInsnNode call) {
                    if (record && call.getOpcode() == Opcodes.INVOKESPECIAL && call.owner.equals(RECORD) && call.name.equals("<init>")) {
                        call.owner = "java/lang/Object";
                    }
                    if (release < 11 && call.owner.equals(node.name) && privateMethods.contains(call.name + call.desc)
                            && (call.getOpcode() == Opcodes.INVOKEVIRTUAL || call.getOpcode() == Opcodes.INVOKEINTERFACE)) {
                        call.setOpcode(Opcodes.INVOKESPECIAL);
                    }
                } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                    String bootstrap = dynamic.bsm.getOwner();
                    if (bootstrap.equals(OBJECT_METHODS)) {
                        String name = "$rjc$" + dynamic.name;
                        if (written.stream().noneMatch(existing -> existing.name.equals(name))) {
                            written.add(objectMethod(node, name, dynamic));
                        }
                        method.instructions.set(dynamic, new MethodInsnNode(Opcodes.INVOKESTATIC, node.name, name, dynamic.desc, isInterface));
                    } else if (release < 9 && bootstrap.equals(STRING_CONCAT)) {
                        throw new IllegalArgumentException(node.name + "." + method.name + " concatenates strings through a bootstrap "
                                + "method of Java 9; compile it with -XDstringConcat=inline for Java 8");
                    } else if (!bootstrap.equals("java/lang/invoke/LambdaMetafactory") && !bootstrap.equals(STRING_CONCAT)) {
                        throw new IllegalArgumentException(node.name + "." + method.name + " uses the bootstrap method " + bootstrap + "."
                                + dynamic.bsm.getName() + ", which has no form for Java " + release);
                    }
                }
            }
        }
        node.methods.addAll(written);
        withoutRecord(node);
        if (release >= 11) return;
        node.nestHostClass = null;
        node.nestMembers = null;
        for (FieldNode field : node.fields) {
            if ((field.access & Opcodes.ACC_PRIVATE) != 0 && shared.contains(member(node.name, field.name, field.desc))) {
                field.access &= ~Opcodes.ACC_PRIVATE;
            }
        }
        for (var method : node.methods) {
            if ((method.access & Opcodes.ACC_PRIVATE) == 0 || !shared.contains(member(node.name, method.name, method.desc))) continue;
            if (isInterface) {
                throw new IllegalArgumentException(node.name + "." + method.name + " is a private interface method that another class "
                        + "uses; that has no form for Java 8");
            }
            method.access &= ~Opcodes.ACC_PRIVATE;
            // It could not be overridden while it was private.
            if ((method.access & Opcodes.ACC_STATIC) == 0 && !method.name.equals("<init>")) method.access |= Opcodes.ACC_FINAL;
        }
    }

    /**
     * The method that stands for one call site of java.lang.runtime.ObjectMethods. Its arguments
     * are those of the call site: the record, and for equals the other object. The bootstrap
     * arguments name the record class, the component names and a getter of each field.
     */
    private static MethodNode objectMethod(ClassNode node, String name, InvokeDynamicInsnNode site) {
        var names = ((String) site.bsmArgs[1]).isEmpty() ? new String[0] : ((String) site.bsmArgs[1]).split(";");
        var fields = new ArrayList<Handle>();
        for (int index = 2; index < site.bsmArgs.length; index++) fields.add((Handle) site.bsmArgs[index]);
        if (fields.size() != names.length || fields.stream().anyMatch(field -> field.getTag() != Opcodes.H_GETFIELD)) {
            throw new IllegalArgumentException(node.name + ": unexpected record description from javac");
        }
        var method = new MethodNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_STATIC | Opcodes.ACC_SYNTHETIC, name, site.desc, null, null);
        switch (site.name) {
            case "toString" -> {
                method.visitTypeInsn(Opcodes.NEW, "java/lang/StringBuilder");
                method.visitInsn(Opcodes.DUP);
                method.visitMethodInsn(Opcodes.INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false);
                for (int index = 0; index < names.length; index++) {
                    append(method, (index == 0 ? simpleName(node) + "[" : ", ") + names[index] + "=", "Ljava/lang/String;");
                    method.visitVarInsn(Opcodes.ALOAD, 0);
                    method.visitFieldInsn(Opcodes.GETFIELD, node.name, fields.get(index).getName(), fields.get(index).getDesc());
                    String type = fields.get(index).getDesc();
                    append(method, null, switch (type.charAt(0)) {
                        case 'B', 'S' -> "I";
                        case 'L', '[' -> "Ljava/lang/Object;";
                        default -> type;
                    });
                }
                append(method, names.length == 0 ? simpleName(node) + "[]" : "]", "Ljava/lang/String;");
                method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false);
                method.visitInsn(Opcodes.ARETURN);
            }
            case "hashCode" -> {
                // 31 * result + hash of the component, from 0, in the order of the components.
                method.visitInsn(Opcodes.ICONST_0);
                for (var field : fields) {
                    method.visitIntInsn(Opcodes.BIPUSH, 31);
                    method.visitInsn(Opcodes.IMUL);
                    method.visitVarInsn(Opcodes.ALOAD, 0);
                    method.visitFieldInsn(Opcodes.GETFIELD, node.name, field.getName(), field.getDesc());
                    String type = field.getDesc();
                    switch (type.charAt(0)) {
                        case 'Z' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Boolean", "hashCode", "(Z)I", false);
                        case 'B' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Byte", "hashCode", "(B)I", false);
                        case 'S' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Short", "hashCode", "(S)I", false);
                        case 'C' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Character", "hashCode", "(C)I", false);
                        case 'I' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Integer", "hashCode", "(I)I", false);
                        case 'J' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Long", "hashCode", "(J)I", false);
                        case 'F' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Float", "hashCode", "(F)I", false);
                        case 'D' -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Double", "hashCode", "(D)I", false);
                        default -> method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Objects", "hashCode", "(Ljava/lang/Object;)I", false);
                    }
                    method.visitInsn(Opcodes.IADD);
                }
                method.visitInsn(Opcodes.IRETURN);
            }
            case "equals" -> {
                // The only branch target has the locals of the method's start and an empty stack.
                var different = new Label();
                method.visitVarInsn(Opcodes.ALOAD, 1);
                method.visitTypeInsn(Opcodes.INSTANCEOF, node.name);
                method.visitJumpInsn(Opcodes.IFEQ, different);
                for (var field : fields) {
                    method.visitVarInsn(Opcodes.ALOAD, 0);
                    method.visitFieldInsn(Opcodes.GETFIELD, node.name, field.getName(), field.getDesc());
                    method.visitVarInsn(Opcodes.ALOAD, 1);
                    method.visitTypeInsn(Opcodes.CHECKCAST, node.name);
                    method.visitFieldInsn(Opcodes.GETFIELD, node.name, field.getName(), field.getDesc());
                    switch (field.getDesc().charAt(0)) {
                        case 'Z', 'B', 'S', 'C', 'I' -> method.visitJumpInsn(Opcodes.IF_ICMPNE, different);
                        case 'J' -> {
                            method.visitInsn(Opcodes.LCMP);
                            method.visitJumpInsn(Opcodes.IFNE, different);
                        }
                        // As the record contract says: compared like Float.compare and Double.compare.
                        case 'F' -> {
                            method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Float", "compare", "(FF)I", false);
                            method.visitJumpInsn(Opcodes.IFNE, different);
                        }
                        case 'D' -> {
                            method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/lang/Double", "compare", "(DD)I", false);
                            method.visitJumpInsn(Opcodes.IFNE, different);
                        }
                        default -> {
                            method.visitMethodInsn(Opcodes.INVOKESTATIC, "java/util/Objects", "equals",
                                    "(Ljava/lang/Object;Ljava/lang/Object;)Z", false);
                            method.visitJumpInsn(Opcodes.IFEQ, different);
                        }
                    }
                }
                method.visitInsn(Opcodes.ICONST_1);
                method.visitInsn(Opcodes.IRETURN);
                method.visitLabel(different);
                method.visitFrame(Opcodes.F_SAME, 0, null, 0, null);
                method.visitInsn(Opcodes.ICONST_0);
                method.visitInsn(Opcodes.IRETURN);
            }
            default -> throw new IllegalArgumentException(node.name + ": unexpected record method " + site.name);
        }
        if (!Type.getArgumentTypes(site.desc)[0].getInternalName().equals(node.name)) {
            throw new IllegalArgumentException(node.name + ": a record method of another class");
        }
        return method;
    }

    /** Appends a constant text, or the value on the stack of the given type, to the StringBuilder below it. */
    private static void append(MethodNode method, String text, String type) {
        if (text != null) method.visitLdcInsn(text);
        method.visitMethodInsn(Opcodes.INVOKEVIRTUAL, "java/lang/StringBuilder", "append", "(" + type + ")Ljava/lang/StringBuilder;", false);
    }

    /** The name Class.getSimpleName gives: the inner name of a member class, else the name after the package. */
    private static String simpleName(ClassNode node) {
        for (InnerClassNode inner : node.innerClasses) {
            if (inner.name.equals(node.name) && inner.innerName != null) return inner.innerName;
        }
        return node.name.substring(node.name.lastIndexOf('/') + 1);
    }
}
