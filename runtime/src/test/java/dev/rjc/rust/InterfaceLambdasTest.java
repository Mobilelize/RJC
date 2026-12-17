package dev.rjc.rust;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.rust.core.iter.Iterator;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Java 8 cannot link a lambda that reads {@code this} in a method of an interface: the method must copy it to a local first. */
class InterfaceLambdasTest {
    @Test void noLambdaOfAnInterfaceReadsThis() throws Exception {
        Path classes = Paths.get(Iterator.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        List<Path> files;
        try (Stream<Path> all = Files.walk(classes.resolve("dev/rjc/rust"))) {
            files = all.filter(file -> file.toString().endsWith(".class")).collect(Collectors.toList());
        }
        var found = new ArrayList<String>();
        for (Path file : files) {
            String name = classes.relativize(file).toString().replace(file.getFileSystem().getSeparator(), ".");
            Class<?> type = Class.forName(name.substring(0, name.length() - ".class".length()), false, Iterator.class.getClassLoader());
            if (!type.isInterface()) continue;
            for (Method method : type.getDeclaredMethods()) {
                if (method.getName().startsWith("lambda$") && !Modifier.isStatic(method.getModifiers())) found.add(type.getName() + "." + method.getName());
            }
        }
        assertEquals(new ArrayList<String>(), found);
    }
}
