package dev.rjc.runtime.support;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;

import dev.rjc.rust.core.fmt.Alignment;
import dev.rjc.rust.core.fmt.DebugAsHex;
import dev.rjc.rust.core.fmt.Formatter;
import dev.rjc.rust.core.fmt.FormattingOptions;
import dev.rjc.rust.core.fmt.Sign;
import dev.rjc.rust.core.option.Option;
import java.util.List;
import java.util.function.Consumer;
import org.junit.jupiter.api.Test;

/** A copy of formatting options has every option of the first, and changes alone. */
class FormattingOptionsTest {
    @Test
    void aCopyHasEveryOptionAndChangesAlone() {
        List<Consumer<FormattingOptions>> changes = List.of(o -> o.signAwareZeroPad(true), o -> o.alternate(true), o -> o.fill('*'), o -> o.width(Option.some(7)),
                o -> o.precision(Option.some(0)), o -> o.sign(Option.some(Sign.Plus)), o -> o.align(Option.some(Alignment.Center)),
                o -> o.debugAsHex(Option.some(DebugAsHex.Upper)));
        var all = new FormattingOptions();
        for (var change : changes) {
            var one = new FormattingOptions();
            change.accept(one);
            assertEquals(one, one.clone());
            assertNotEquals(new FormattingOptions(), one.clone());
            var before = all.clone();
            change.accept(all);
            assertNotEquals(before, all);
            assertEquals(all, all.clone());
        }
        var formatter = new Formatter(null, all);
        assertEquals(all, formatter.options());
        assertEquals(Option.some(7L), formatter.width());
        assertEquals(Option.some(0L), formatter.precision());
        assertEquals(Option.none(), new Formatter(null, new FormattingOptions()).width());
        assertEquals(Option.none(), new Formatter(null, new FormattingOptions()).precision());
    }
}
