package dev.rjc.runtime.bridge;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;

/**
 * Native code of one JAR calls native code of another without Java between them. When the binding class of the calling JAR is
 * loaded, it asks here for the addresses of the functions it was compiled against. The other JAR lists its functions in
 * {@code META-INF/rjc/api/<class>}, a line for each: the name, and at the end the fingerprint of everything both sides must agree on.
 */
public final class NativeImports {
    /** The generated class beside a native class that gives the addresses, by the number of the line. */
    public static final String SUFFIX = "__RjcApi";
    public static final String LIST = "META-INF/rjc/api/";

    private NativeImports() {}

    /** The class that holds the other library: while the caller refers to it, the library stays loaded. */
    public static Class<?> type(Class<?> binding, String name) {
        try {
            return Class.forName(name + SUFFIX, true, binding.getClassLoader());
        } catch (ClassNotFoundException missing) {
            throw new IllegalStateException(RuntimeVersion.jar(binding) + " calls native code of " + name + ", and no native JAR with that class is on the class path", missing);
        }
    }

    /** The same for a JAR that the program may lack: null when the class is not there. A call of one of its methods then fails as in Java. */
    public static Class<?> optional(Class<?> binding, String name) {
        try {
            Class.forName(name, false, binding.getClassLoader());
        } catch (ClassNotFoundException missing) {
            return null;
        }
        return type(binding, name);
    }

    /** The addresses of these methods of the class; any difference to what the caller was compiled against fails. */
    public static long[] addresses(Class<?> binding, Class<?> api, String name, String[] methods, String[] fingerprints) {
        long[] addresses = new long[methods.length];
        try (InputStream in = api.getResourceAsStream("/" + LIST + name)) {
            if (in == null) throw new IllegalStateException(RuntimeVersion.jar(api) + " has no list of the native methods of " + name);
            BufferedReader lines = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
            java.lang.reflect.Method address = api.getMethod("address", long.class);
            long index = 0;
            for (String line; (line = lines.readLine()) != null; index++) {
                String[] parts = line.split("\t");
                for (int wanted = 0; wanted < methods.length; wanted++) {
                    if (parts[0].equals(methods[wanted]) && parts[parts.length - 1].equals(fingerprints[wanted])) {
                        addresses[wanted] = (Long) address.invoke(null, index);
                    }
                }
            }
        } catch (IOException | ReflectiveOperationException failure) {
            throw new IllegalStateException("could not ask " + RuntimeVersion.jar(api) + " for the native methods of " + name, failure);
        }
        for (int wanted = 0; wanted < methods.length; wanted++) {
            if (addresses[wanted] == 0) {
                throw new IllegalStateException(RuntimeVersion.jar(binding) + " was built for another version of " + name + "." + methods[wanted] + " than the one in "
                        + RuntimeVersion.jar(api) + ". Rebuild it with that JAR");
            }
        }
        return addresses;
    }
}
