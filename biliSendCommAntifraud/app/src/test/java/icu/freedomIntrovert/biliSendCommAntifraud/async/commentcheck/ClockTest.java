package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.*;

public class ClockTest {
    private final FakeClock clock = new FakeClock();
    private final List<Long> progress = new ArrayList<>();

    @Test public void waitsExactlyAndReportsProgress() throws Exception {
        clock.now = 7_000;
        assertTrue(clock.waitFor(25, 10, progress::add, () -> false));
        assertEquals(7_025, clock.now);
        assertEquals(Arrays.asList(0L, 10L, 20L), progress);
    }

    /** 2026-12-31: frozen for a minute four seconds into a 5 s wait. The old loop still waited the last second. */
    @Test public void timeSpentFrozenCountsAsWaiting() throws Exception {
        clock.freeze(4_000, 60_000);
        assertTrue(clock.waitFor(5_000, Clock.SMOOTH_TICK_MS, progress::add, () -> false));
        assertEquals("finished as soon as it is thawed", 60_000, clock.now);
        assertEquals(400, clock.sleeps);
        assertTrue("progress never exceeds the total", Collections.max(progress) < 5_000);
    }

    @Test public void shortFreezeDoesNotCutTheWait() throws Exception {
        clock.freeze(1_000, 3_000);
        assertTrue(clock.waitFor(5_000, Clock.SMOOTH_TICK_MS, progress::add, () -> false));
        assertEquals(5_000, clock.now);
    }

    @Test public void stopsWithinATick() throws Exception {
        assertFalse(clock.waitFor(5_000, 10, progress::add, () -> clock.now >= 1_234));
        assertEquals(1_240, clock.now);
    }

    /** Otherwise the check would go on here and also in the background service. */
    @Test public void stoppedWhileFrozenIsNotFinished() throws Exception {
        clock.freeze(1_000, 60_000);
        assertFalse(clock.waitFor(5_000, 10, progress::add, () -> clock.now >= 60_000));
    }

    @Test public void nothingToWaitFor() throws Exception {
        assertTrue(clock.waitFor(0, 10, progress::add, () -> false));
        assertEquals(0, clock.sleeps);
        assertTrue(progress.isEmpty());
    }
}
