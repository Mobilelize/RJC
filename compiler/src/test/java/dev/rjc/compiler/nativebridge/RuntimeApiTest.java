package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.rjc.runtime.bridge.RuntimeVersion;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/** The runtime keeps what JARs of older versions use ({@link RuntimeApi}). */
class RuntimeApiTest {
    @Test
    void theRuntimeServesWhatItsVersionPromises() throws Exception {
        var recorded = RuntimeApi.read(Path.of(System.getProperty("user.dir")).resolveSibling("definitions").resolve("runtime-api.txt"));
        assertEquals(List.of(), RuntimeApi.problems(recorded, RuntimeApi.members(), RuntimeVersion.ABI, RuntimeVersion.OLDEST));
    }

    @Test
    void aMemberThatGoesRaisesTheOldestVersion() {
        var first = RuntimeApi.updated(List.of(), Set.of("A", "A.go()V"), 1);
        assertEquals(List.of(), RuntimeApi.problems(first, Set.of("A", "A.go()V"), 1, 1));
        assertEquals(1, RuntimeApi.problems(first, Set.of("A", "A.go()V", "B"), 1, 1).size(), "a new member that is not recorded");
        assertEquals(1, RuntimeApi.problems(first, Set.of("A"), 2, 1).size(), "a member that is gone");
        var second = RuntimeApi.updated(first, Set.of("A", "B"), 2);
        assertEquals(List.of("1\tA", "1-2\tA.go()V", "2\tB"), second.stream().map(RuntimeApi.Line::toString).toList());
        assertEquals(1, RuntimeApi.problems(second, Set.of("A", "B"), 2, 1).size(), "OLDEST still promises version 1");
        assertEquals(List.of(), RuntimeApi.problems(second, Set.of("A", "B"), 2, 2));
        assertEquals(1, RuntimeApi.problems(second, Set.of("A", "B"), 1, 1).stream().filter(problem -> problem.contains(": B")).count(), "ABI was not raised");
        assertEquals(List.of("1\tA", "1-2\tA.go()V", "3\tA.go()V", "2\tB"),
                RuntimeApi.updated(second, Set.of("A", "B", "A.go()V"), 3).stream().map(RuntimeApi.Line::toString).toList());
        assertEquals(List.of("1\tA"), RuntimeApi.updated(RuntimeApi.updated(first.subList(0, 1), Set.of("A", "C"), 2), Set.of("A"), 2)
                .stream().map(RuntimeApi.Line::toString).toList(), "never in another version");
    }
}
