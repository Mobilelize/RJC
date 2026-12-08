package dev.rjc.compiler.nativebridge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.zip.ZipFile;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.LdcInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MultiANewArrayInsnNode;
import org.objectweb.asm.tree.TypeInsnNode;

/**
 * The library of one Java release, as javac knows it for {@code --release}: the file lib/ct.sym
 * of the JDK that runs the packager. It answers whether compiled classes use only classes, methods
 * and fields that the release has. javac gives that answer for sources it compiles for a release;
 * classes that were compiled for Java 17 and rewritten for an older JVM ({@link ClassDowngrade})
 * need it asked of the class files.
 *
 * <p>In ct.sym a class is the entry {@code <releases>/<module>/<class>.sig}, a class file without
 * code, where {@code <releases>} has one character per release it holds for: the release as a
 * digit of base 36 (8, 9, A for 10, B for 11, ...).
 */
final class JavaApi implements AutoCloseable {
    private final int release;
    private final ZipFile symbols;
    /** Class name to its entry for the release. */
    private final Map<String, String> entries = new HashMap<>();
    private final Map<String, ClassNode> loaded = new HashMap<>();

    private JavaApi(int release, ZipFile symbols) {
        this.release = release;
        this.symbols = symbols;
        char code = Character.toUpperCase(Character.forDigit(release, 36));
        for (var entry : java.util.Collections.list(symbols.entries())) {
            String name = entry.getName();
            int first = name.indexOf('/');
            int second = name.indexOf('/', first + 1);
            if (first < 0 || second < 0 || !name.endsWith(".sig") || name.lastIndexOf(code, first) < 0) continue;
            entries.put(name.substring(second + 1, name.length() - ".sig".length()), name);
        }
        if (!entries.containsKey("java/lang/Object")) {
            throw new IllegalStateException("this JDK's lib/ct.sym has no data for Java " + release);
        }
    }

    static JavaApi of(int release) throws IOException {
        Path file = Path.of(System.getProperty("java.home"), "lib", "ct.sym");
        if (!Files.isRegularFile(file)) throw new IllegalStateException("a JDK is required: " + file + " is missing");
        return new JavaApi(release, new ZipFile(file.toFile()));
    }

    @Override
    public void close() throws IOException {
        symbols.close();
    }

    /**
     * What the classes use of the Java library that the release lacks, one line per use and
     * place. Empty when they use nothing it lacks. Classes that are neither given nor of the Java
     * library are not judged.
     */
    List<String> missing(Map<String, byte[]> classes) {
        var program = new HashMap<String, ClassNode>();
        for (var bytes : classes.values()) {
            var node = new ClassNode();
            new ClassReader(bytes).accept(node, 0);
            program.put(node.name, node);
        }
        var missing = new TreeSet<String>();
        for (var node : program.values()) {
            String place = node.name;
            type(node.superName, place, program, missing);
            for (String implemented : node.interfaces) type(implemented, place, program, missing);
            for (var field : node.fields) descriptor(Type.getType(field.desc), place, program, missing);
            for (var method : node.methods) {
                String here = node.name + "." + method.name;
                descriptor(Type.getMethodType(method.desc), here, program, missing);
                for (String thrown : method.exceptions) type(thrown, here, program, missing);
                for (var block : method.tryCatchBlocks) type(block.type, here, program, missing);
                for (AbstractInsnNode instruction : method.instructions) {
                    if (instruction instanceof MethodInsnNode call) {
                        member(call.owner, call.name, call.desc, false, here, program, missing);
                    } else if (instruction instanceof FieldInsnNode access) {
                        member(access.owner, access.name, access.desc, true, here, program, missing);
                    } else if (instruction instanceof TypeInsnNode named) {
                        descriptor(Type.getObjectType(named.desc), here, program, missing);
                    } else if (instruction instanceof MultiANewArrayInsnNode array) {
                        descriptor(Type.getType(array.desc), here, program, missing);
                    } else if (instruction instanceof LdcInsnNode constant) {
                        constant(constant.cst, here, program, missing);
                    } else if (instruction instanceof InvokeDynamicInsnNode dynamic) {
                        constant(dynamic.bsm, here, program, missing);
                        for (Object argument : dynamic.bsmArgs) constant(argument, here, program, missing);
                    }
                }
            }
        }
        return List.copyOf(missing);
    }

    private void constant(Object value, String place, Map<String, ClassNode> program, TreeSet<String> missing) {
        if (value instanceof Type type) {
            descriptor(type, place, program, missing);
        } else if (value instanceof Handle handle) {
            member(handle.getOwner(), handle.getName(), handle.getDesc(), handle.getTag() <= Opcodes.H_PUTSTATIC, place, program, missing);
        }
    }

    private void descriptor(Type type, String place, Map<String, ClassNode> program, TreeSet<String> missing) {
        switch (type.getSort()) {
            case Type.ARRAY -> descriptor(type.getElementType(), place, program, missing);
            case Type.OBJECT -> type(type.getInternalName(), place, program, missing);
            case Type.METHOD -> {
                descriptor(type.getReturnType(), place, program, missing);
                for (Type argument : type.getArgumentTypes()) descriptor(argument, place, program, missing);
            }
            default -> { }
        }
    }

    private void type(String name, String place, Map<String, ClassNode> program, TreeSet<String> missing) {
        if (name == null || name.startsWith("[")) return;
        if (find(name, program) == null && ofJavaLibrary(name)) {
            missing.add("class " + name.replace('/', '.') + " is not in Java " + release + " (used by " + place.replace('/', '.') + ")");
        }
    }

    private void member(String owner, String name, String descriptor, boolean field, String place,
                        Map<String, ClassNode> program, TreeSet<String> missing) {
        if (owner.startsWith("[")) return;
        descriptor(field ? Type.getType(descriptor) : Type.getMethodType(descriptor), place, program, missing);
        if (find(owner, program) == null) {
            type(owner, place, program, missing);
            return;
        }
        if (declares(owner, name, descriptor, field, program) == Boolean.FALSE) {
            missing.add((field ? "field " : "method ") + owner.replace('/', '.') + "." + name + (field ? "" : descriptor)
                    + " is not in Java " + release + " (used by " + place.replace('/', '.') + ")");
        }
    }

    /** TRUE when the class or a supertype declares the member, FALSE when none does, null when a supertype is not known. */
    private Boolean declares(String owner, String name, String descriptor, boolean field, Map<String, ClassNode> program) {
        var node = find(owner, program);
        if (node == null) return ofJavaLibrary(owner) ? Boolean.FALSE : null;
        if (field) {
            if (node.fields.stream().anyMatch(declared -> declared.name.equals(name) && declared.desc.equals(descriptor))) return true;
        } else {
            for (var method : node.methods) {
                if (!method.name.equals(name)) continue;
                if (method.desc.equals(descriptor)) return true;
                // invoke and invokeExact of a method handle accept every descriptor.
                if ((owner.equals("java/lang/invoke/MethodHandle") || owner.equals("java/lang/invoke/VarHandle"))
                        && (method.access & (Opcodes.ACC_NATIVE | Opcodes.ACC_VARARGS)) == (Opcodes.ACC_NATIVE | Opcodes.ACC_VARARGS)) {
                    return true;
                }
            }
        }
        boolean unknown = false;
        var supertypes = new java.util.ArrayList<String>(node.interfaces);
        if (node.superName != null) supertypes.add(node.superName);
        // Every interface has the public methods of Object.
        if ((node.access & Opcodes.ACC_INTERFACE) != 0 && !supertypes.contains("java/lang/Object")) supertypes.add("java/lang/Object");
        for (String supertype : supertypes) {
            Boolean found = declares(supertype, name, descriptor, field, program);
            if (found == Boolean.TRUE) return true;
            // ct.sym leaves out classes that are not public, such as the superclass of StringBuilder.
            if (found == null || find(supertype, program) == null) unknown = true;
        }
        return unknown ? null : Boolean.FALSE;
    }

    private static boolean ofJavaLibrary(String name) {
        return name.startsWith("java/") || name.startsWith("javax/") || name.startsWith("jdk/") || name.startsWith("sun/");
    }

    private ClassNode find(String name, Map<String, ClassNode> program) {
        var own = program.get(name);
        if (own != null) return own;
        if (loaded.containsKey(name)) return loaded.get(name);
        ClassNode node = null;
        String entry = entries.get(name);
        if (entry != null) {
            node = new ClassNode();
            try (var input = symbols.getInputStream(symbols.getEntry(entry))) {
                new ClassReader(input.readAllBytes()).accept(node, ClassReader.SKIP_CODE);
            } catch (IOException failure) {
                throw new java.io.UncheckedIOException(failure);
            }
        }
        loaded.put(name, node);
        return node;
    }
}
