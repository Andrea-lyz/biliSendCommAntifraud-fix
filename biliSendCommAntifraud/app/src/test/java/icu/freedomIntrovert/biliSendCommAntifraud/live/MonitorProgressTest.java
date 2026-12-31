package icu.freedomIntrovert.biliSendCommAntifraud.live;

import org.junit.Test;

import static org.junit.Assert.*;

public class MonitorProgressTest {
    private static final long NOW = 1_000_000;
    private static final long MINUTE = 60_000;
    private final MonitorProgress progress = new MonitorProgress("评论", true, 30, NOW);

    /** The verdict of the check that led here is shown first, instead of the countdown. */
    @Test public void startsWithTheVerdictOfTheCheck() {
        LiveUpdate started = progress.started();
        assertEquals(LiveUpdate.Tone.PENDING, started.tone);
        assertEquals("待公开", started.shortText);
        assertEquals(0, started.countdownTo);
        assertTrue(started.cancelable);
    }

    @Test public void countsDownToTheEndOfMonitoring() {
        LiveUpdate first = progress.waiting(NOW);
        LiveUpdate later = progress.waiting(NOW + 15 * MINUTE);
        assertNull(first.shortText); //a short text would replace the countdown in the capsule
        assertEquals(NOW + 30 * MINUTE, first.countdownTo);
        assertEquals(first.countdownTo, later.countdownTo);
        assertEquals(0, first.progress);
        assertEquals(50, later.progress);
        assertTrue(later.cancelable);
    }

    @Test public void showsHowManyTimesItHasChecked() {
        assertEquals("“评论”", progress.waiting(NOW).text);
        progress.checked(NOW + MINUTE);
        assertEquals("已检查2次 “评论”", progress.checked(NOW + 2 * MINUTE).text);
        assertEquals("已检查2次 “评论”", progress.waiting(NOW + 3 * MINUTE).text);
    }

    /** The last check starts when the time is up. A countdown would go on below zero. */
    @Test public void lastCheckHasNoCountdown() {
        LiveUpdate last = progress.waiting(NOW + 30 * MINUTE);
        assertEquals(0, last.countdownTo);
        assertEquals("检查中", last.shortText);
        assertEquals(LiveUpdate.MAX_PROGRESS, last.progress);
    }

    /** The clock may be adjusted while monitoring. */
    @Test public void clockSetBackDoesNotGiveNegativeProgress() {
        assertEquals(0, progress.waiting(NOW - 10 * MINUTE).progress);
    }

    @Test public void saysWhatItIsWaitingFor() {
        assertTrue(progress.waiting(NOW).title.contains("公开"));
        assertFalse(new MonitorProgress("评论", false, 30, NOW).waiting(NOW).title.contains("公开"));
    }
}
