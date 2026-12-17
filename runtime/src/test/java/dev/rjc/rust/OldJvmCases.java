package dev.rjc.rust;

import java.lang.annotation.Annotation;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * Runs the tests of the generated Rust library classes on a JVM older than the one of the build:
 * the methods marked {@code @Test} of the classes named on the command line, one after another, with their {@code @BeforeAll} and {@code @AfterAll}.
 * The class files are compiled for Java 17 and, for Java 8 and 11, rewritten as a native JAR's
 * are, so this is where the library's JVM bodies meet rustc's values on those JVMs.
 *
 * <p>Written without the JUnit launcher so that it needs nothing beyond the assertion classes.
 */
public final class OldJvmCases {
    private OldJvmCases() {}

    public static void main(String[] names) throws Exception {
        if (names.length == 0) throw new IllegalArgumentException("no test class named");
        int run = 0;
        int failed = 0;
        for (String name : names) {
            Class<?> type = Class.forName(name);
            around(type, BeforeAll.class);
            for (Method method : type.getDeclaredMethods()) {
                if (!method.isAnnotationPresent(Test.class)) continue;
                var constructor = type.getDeclaredConstructor();
                constructor.setAccessible(true);
                method.setAccessible(true);
                run++;
                try {
                    method.invoke(constructor.newInstance());
                } catch (InvocationTargetException thrown) {
                    failed++;
                    System.out.println("FAILED " + type.getSimpleName() + "." + method.getName());
                    thrown.getCause().printStackTrace(System.out);
                }
            }
            around(type, AfterAll.class);
        }
        System.out.println("Java " + System.getProperty("java.version") + ": " + run + " tests of the generated Rust library, "
                + failed + " failed");
        if (run == 0 || failed != 0) System.exit(1);
    }

    /** Calls the static methods of a test class that have this annotation. */
    private static void around(Class<?> type, Class<? extends Annotation> annotation) throws Exception {
        for (Method method : type.getDeclaredMethods()) {
            if (!method.isAnnotationPresent(annotation)) continue;
            method.setAccessible(true);
            method.invoke(null);
        }
    }
}
