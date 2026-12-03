package com.mirecek.siriisland;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class FrameBudgetTest {
    private static final long MS = 1_000_000L;

    private static long warm(FrameBudget b) {
        long t = 0;
        for (int i = 0; i <= FrameBudget.WARMUP_FRAMES; i++) {
            t += 16 * MS;
            b.frame(t);
        }
        return t;
    }

    @Test
    public void slowFramesDuringWarmUpAreIgnored() {
        FrameBudget b = new FrameBudget();
        long t = 0;
        for (int i = 0; i < FrameBudget.WARMUP_FRAMES; i++) {
            t += 300 * MS;
            assertFalse(b.frame(t));
        }
        assertFalse(b.tripped());
    }

    @Test
    public void aFewSlowFramesAreNotEnough() {
        FrameBudget b = new FrameBudget();
        long t = warm(b);
        for (int round = 0; round < 3; round++) {
            for (int i = 0; i < FrameBudget.STRIKES - 1; i++) assertFalse(b.frame(t += 25 * MS));
            assertFalse(b.frame(t += 16 * MS)); // one good frame starts the count again
        }
        assertFalse(b.tripped());
    }

    @Test
    public void sustainedSlowFramesTripAndItStaysTrippedUntilReset() {
        FrameBudget b = new FrameBudget();
        long t = warm(b);
        for (int i = 0; i < FrameBudget.STRIKES - 1; i++) assertFalse(b.frame(t += 25 * MS));
        assertTrue(b.frame(t += 25 * MS));
        assertTrue(b.frame(t += 16 * MS));
        assertTrue(b.tripped());
        b.reset();
        assertFalse(b.tripped());
    }
}
