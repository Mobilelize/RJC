package dev.rjc.compiler.jvm;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.function.Function;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.tree.MethodNode;
import static org.objectweb.asm.Opcodes.ASM9;

final class StagedMethodRewriter {
    private StagedMethodRewriter() {}

    static List<String> apply(Path stagedClasses, Function<MethodNode, String> transform) throws IOException {
        var report = new ArrayList<String>();
        try (var files = Files.walk(stagedClasses)) {
            for (Path path : files.filter(p -> p.toString().endsWith(".class")).sorted().toList()) {
                rewrite(path, transform, report);
            }
        }
        return List.copyOf(report);
    }

    private record Signature(String name, String descriptor) {}

    private static void rewrite(Path path, Function<MethodNode, String> transform, List<String> report) throws IOException {
        var reader = new ClassReader(Files.readAllBytes(path));
        var methods = new LinkedHashMap<Signature, MethodNode>();
        reader.accept(new ClassVisitor(ASM9) {
            @Override
            public MethodVisitor visitMethod(int access, String name, String descriptor,
                                             String signature, String[] exceptions) {
                return new MethodNode(ASM9, access, name, descriptor, signature, exceptions) {
                    @Override
                    public void visitEnd() {
                        String finding = transform.apply(this);
                        if (finding != null) {
                            methods.put(new Signature(name, descriptor), this);
                            report.add(reader.getClassName().replace('/', '.') + "." + name + descriptor + finding);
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
}
