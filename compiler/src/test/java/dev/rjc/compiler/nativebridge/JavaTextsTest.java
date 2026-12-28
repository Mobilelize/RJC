package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeFalse;

import java.lang.reflect.Modifier;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.StringJoiner;
import java.util.TreeSet;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** String, StringBuilder, StringJoiner and the static methods of the boxes in native code. */
class JavaTextsTest {
    @TempDir Path directory;

    /** Of each class every public method of this JDK has a native form or a reason. */
    @Test void everyMethodOfATextHasARowOrAReason() {
        var missing = new TreeSet<String>();
        for (var type : List.of(String.class, StringBuilder.class, StringBuffer.class, StringJoiner.class, Character.class, Integer.class, Long.class, Short.class,
                Byte.class, Boolean.class, Double.class, Float.class)) {
            String owner = JavaTexts.owner(type.getName());
            for (var method : type.getMethods()) {
                if (method.isSynthetic() || method.getDeclaringClass() == Object.class) continue;
                var parameters = Arrays.stream(method.getParameterTypes()).map(Class::getSimpleName).toList();
                if (!known(type, owner, method, parameters)) missing.add(type.getSimpleName() + "." + method.getName() + parameters);
            }
            for (var constructor : type.getConstructors()) {
                var parameters = Arrays.stream(constructor.getParameterTypes()).map(Class::getSimpleName).toList();
                if (!constructor.isAnnotationPresent(Deprecated.class) && JavaTexts.find(owner, owner, parameters) == null) missing.add("new " + type.getSimpleName() + parameters);
            }
        }
        assertEquals(new TreeSet<>(), missing);
    }

    private static final Set<String> OF_BOXES = Set.of("intValue", "longValue", "shortValue", "byteValue", "floatValue", "doubleValue", "charValue", "booleanValue",
            "toString", "compareTo", "hashCode", "equals", "isNaN", "isInfinite");

    private static boolean known(Class<?> type, String owner, java.lang.reflect.Method method, List<String> parameters) {
        if (JavaTexts.find(owner, method.getName(), parameters) != null) return true;
        if (type == String.class && RustIntrinsic.find(type.getName(), method.getName(), parameters.size()) != null) return true;
        // The methods of a box itself (RustKernelEmitter.boxUse); the program Texts calls each.
        if (!Modifier.isStatic(method.getModifiers())) return OF_BOXES.contains(method.getName());
        // TextJoins.converts: a number, a char or a boolean as a text.
        if (parameters.size() == 1 && Set.of("toString", "valueOf").contains(method.getName()) && method.getParameterTypes()[0].isPrimitive()) return true;
        var primitives = new ArrayList<Primitive>();
        for (var parameter : method.getParameterTypes()) {
            if (!parameter.isPrimitive()) return false;
            primitives.add(primitive(parameter));
        }
        return JavaLibrary.find(type.getName(), method.getName(), primitives) != null;
    }

    private static Primitive primitive(Class<?> type) {
        return Arrays.stream(Primitive.values()).filter(primitive -> primitive.javaType.equals(type.getName())).findFirst().orElseThrow();
    }

    /** Every method with short, long, empty and wide texts, and every code point of Unicode. */
    @Test void textsGiveTheResultsAndExceptionsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        SameProgram.compare(directory, "Texts", "shapes.TextsMain", 72);
    }

    @Test void textsInANativeObjectGiveTheResultsOfJava() throws Exception {
        assumeFalse(Boolean.getBoolean("rjc.skipNative"), "native execution skipped by -PrjcSkipNative=true");
        SameProgram.compare(directory, "Page", "shapes.PageMain", 0);
    }

    /** What native code cannot do as Java does is an error of the build, never another result. */
    @Test void whatHasNoNativeFormFailsTheBuildWithTheReason() throws Exception {
        var cases = new LinkedHashMap<String, String>();
        cases.put("return s.replaceAll(s, \"\");", "the pattern is a constant");
        cases.put("return String.format(s, 1);", "the format text is a constant");
        cases.put("return String.format(\"%d\", s);", "does not fit its values");
        cases.put("return s.replaceAll(\"(a)\\\\1\", \"\");", "native");
        cases.put("return s.replaceAll(\"a(?=b)\", \"\");", "native");
        cases.put("return s.replaceAll(\"(\", \"\");", "pattern");
        cases.put("return s.toUpperCase(java.util.Locale.GERMANY);", "Locale.ROOT");
        cases.put("return \"\" + s.getBytes(java.nio.charset.StandardCharsets.UTF_16).length;", "UTF-8");
        cases.put("StringBuilder b = new StringBuilder(s); b.append('x').append(b.length()); return b.toString();", "native");
        cases.put("StringBuilder a = new StringBuilder(s); StringBuilder b = a; b.append('x'); return a.toString();", "native");
        cases.put("return s.chars().sum() + \"\";", "stream");
        cases.put("return \"\" + s.lines().count();", "stream");
        for (var entry : cases.entrySet()) {
            Path source = Files.writeString(directory.resolve("Refused.java"), "public final class Refused { public static String run(String s) { " + entry.getKey() + " } }");
            var failure = assertThrows(IllegalArgumentException.class, () -> {
                var nested = NestedTypes.of(source, List.of(), List.of(), directory);
                var forms = JavaForms.of(nested.source(), nested.helpers(), nested.additional(), List.of(), List.of(), directory);
                RustKernelEmitter.translate(forms.source(), true, forms.helpers(), forms.additional());
            }, entry.getKey());
            assertTrue(failure.getMessage().contains(entry.getValue()), entry.getKey() + ": " + failure.getMessage());
        }
    }
}
