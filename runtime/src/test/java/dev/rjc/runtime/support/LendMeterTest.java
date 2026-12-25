package dev.rjc.runtime.support;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

/** When a long array is lent to native code instead of copied (D-2026-12-24-02). */
class LendMeterTest {
    @Test
    void theFirstLongCallCopiesAndShortCallsAreLentAfterIt() {
        var meter = new LendMeter(100_000);
        assertFalse(meter.lends(10_000));
        meter.took(10_000, 1_000);
        assertTrue(meter.lends(10_000));
    }

    @Test
    void aCallExpectedPastTheBudgetIsNotLent() {
        var meter = new LendMeter(100_000);
        meter.took(100_000, 90_000);
        assertTrue(meter.lends(100_000));
        assertFalse(meter.lends(120_000));
    }

    @Test
    void noLoanGoesFarBeyondTheLongestMeasuredCall() {
        var meter = new LendMeter(100_000);
        meter.took(10_000, 10);
        assertTrue(meter.lends(20_000));
        assertFalse(meter.lends(20_001));
    }

    @Test
    void aSlowCallCountsAtOnceAndAFastOneByHalf() {
        var meter = new LendMeter(100_000);
        meter.took(100_000, 10_000);
        meter.took(100_000, 350_000);
        assertFalse(meter.lends(100_000));
        meter.took(100_000, 10_000);
        assertFalse(meter.lends(100_000));
        meter.took(100_000, 10_000);
        assertTrue(meter.lends(100_000));
    }

    @Test
    void aCallNoLongerThanTheCopyIsLentPastTheBudget() {
        var meter = new LendMeter(100_000);
        meter.copied(4_000_000, 1_500_000);
        meter.took(4_000_000, 1_000_000);
        assertTrue(meter.lends(4_000_000));
        meter.took(4_000_000, 2_000_000);
        assertFalse(meter.lends(4_000_000));
    }

    @Test
    void aSlowCopyExcusesNoLongCall() {
        LendMeter meter = new LendMeter(100_000);
        meter.copied(4_000_000, 9_000_000);
        meter.took(4_000_000, 8_000_000);
        assertFalse(meter.lends(4_000_000));
        meter = new LendMeter(100_000);
        meter.copied(1_000_000, 200_000);
        meter.copied(1_000_000, 1_000_000);
        meter.took(1_000_000, 700_000);
        assertFalse(meter.lends(1_000_000));
    }

    @Test
    void aBudgetOfZeroLendsNothing() {
        var meter = new LendMeter(0);
        meter.copied(10_000, 5_000);
        meter.took(10_000, 10);
        assertFalse(meter.lends(10_000));
    }
}
