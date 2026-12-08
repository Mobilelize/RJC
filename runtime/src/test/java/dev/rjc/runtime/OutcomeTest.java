package dev.rjc.runtime;

import dev.rjc.rust.core.option.Option;
import dev.rjc.rust.core.result.Result;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class OutcomeTest {
    @Test void primitiveSuccessAndErrorsAdaptToTheGenericBoundary() {
        for (int value : new int[]{Integer.MIN_VALUE, -129, 0, 128, Integer.MAX_VALUE}) {
            IntResult<String> result = IntResult.ok(value);
            assertEquals(value, assertInstanceOf(IntResult.Ok.class, result).value());
            assertEquals(Result.ok(value), result.boxed());
        }
        IntResult<String> failure = IntResult.err("bad");
        assertEquals(Result.err("bad"), failure.boxed());
        assertThrows(NullPointerException.class, () -> IntResult.err(null));
    }

    @Test void resultMapsOnlyTheSelectedVariant() {
        Result<Integer, String> ok = Result.ok(7);
        Result<Integer, String> err = Result.err("bad");
        assertEquals(Result.ok(14), ok.map(value -> value * 2));
        assertEquals(Result.err("bad"), err.map(value -> fail("mapped an error")));
        assertEquals(Result.err(3), err.mapErr(String::length));
        assertEquals(Result.ok(7), ok.mapErr(error -> fail("mapped a success as an error")));
        assertThrows(NullPointerException.class, () -> Result.err(null));
    }

    @Test void optionDistinguishesExplicitAbsenceFromANullPayload() {
        assertEquals(Option.none(), Option.fromNullable(null));
        assertEquals(Option.some(7), Option.fromNullable(7));
        assertEquals(Option.some(14), Option.some(7).map(value -> value * 2));
        assertEquals(Option.none(), Option.none().map(value -> fail("mapped absence")));
        assertThrows(NullPointerException.class, () -> Option.some(null));
        assertThrows(NullPointerException.class, () -> Option.some(7).map(value -> null));
    }
}
