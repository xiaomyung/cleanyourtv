package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** sleep_idle_row: OK on the row steps the TV's "Put device to sleep" time to the next choice. */
public class SleepIdleTest {
    private static final int MINUTE = 60_000;

    @Test
    public void walksTheChoicesThenNeverThenTheFirstAgain() {
        assertEquals(15 * MINUTE, QuickSettingsActivity.nextSleep(-1));
        assertEquals(30 * MINUTE, QuickSettingsActivity.nextSleep(15 * MINUTE));
        assertEquals(60 * MINUTE, QuickSettingsActivity.nextSleep(30 * MINUTE));
        assertEquals(120 * MINUTE, QuickSettingsActivity.nextSleep(60 * MINUTE));
        assertEquals(-1, QuickSettingsActivity.nextSleep(120 * MINUTE));
    }

    @Test
    public void zeroIsNeverToo() {
        assertEquals(15 * MINUTE, QuickSettingsActivity.nextSleep(0));
    }

    @Test
    public void aValueBetweenChoicesMovesToTheLargerOne() {
        assertEquals(30 * MINUTE, QuickSettingsActivity.nextSleep(20 * MINUTE));
        assertEquals(15 * MINUTE, QuickSettingsActivity.nextSleep(5 * MINUTE));
        assertEquals(-1, QuickSettingsActivity.nextSleep(240 * MINUTE));
    }
}
