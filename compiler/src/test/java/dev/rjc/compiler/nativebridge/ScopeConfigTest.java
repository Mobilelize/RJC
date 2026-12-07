package dev.rjc.compiler.nativebridge;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;

class ScopeConfigTest {
    @Test void theExampleFileStatesTheDefaults() throws Exception {
        var example = ScopeConfig.read(Path.of(System.getProperty("rjc.projectRoot"), "examples", "native-jar", "rjc.toml"));
        assertEquals(ScopeConfig.standard(), example);
        assertEquals("native", example.get("execution.default"));
        assertEquals("false", example.get("execution.fallback"));
    }

    @Test void anEmptyFileKeepsTheMandatoryPolicy() {
        assertEquals(ScopeConfig.standard(), ScopeConfig.parse("rjc.toml", "# nothing\n"));
        assertEquals("allow", ScopeConfig.parse("rjc.toml", "[memory]\nunnecessary_copies = \"allow\"\n")
                .get("memory.unnecessary_copies"));
    }

    @Test void settingsThatWeakenOrOverstateAGuaranteeAreRejected() {
        var cases = java.util.Map.of(
                "[execution]\nfallback = true", "execution.fallback must be false",
                "[execution]\ndefault = \"jvm\"", "execution.default must be native",
                "[execution]\nexplicit_jvm_boundaries = false", "execution.explicit_jvm_boundaries must be true",
                "[safety]\nownership = \"optional\"", "safety.ownership must be required",
                "[memory]\nimplicit_gc = \"allowed\"", "memory.implicit_gc must be forbidden",
                "[memory]\nunbounded_growth = \"error\"", "cannot be enforced yet",
                "[memory]\nunnecessary_copies = \"sometimes\"", "must be \"warning\" or \"allow\"",
                "[execution]\nretry = true", "unknown setting execution.retry",
                "[execution]\nfallback = false\nfallback = false", "duplicate setting",
                "fallback = false", "inside a section");
        for (var test : cases.entrySet()) {
            var failure = assertThrows(IllegalArgumentException.class, () -> ScopeConfig.parse("rjc.toml", test.getKey()));
            assertTrue(failure.getMessage().startsWith("rjc.toml:"), failure::getMessage);
            assertTrue(failure.getMessage().contains(test.getValue()), failure::getMessage);
        }
    }
}
