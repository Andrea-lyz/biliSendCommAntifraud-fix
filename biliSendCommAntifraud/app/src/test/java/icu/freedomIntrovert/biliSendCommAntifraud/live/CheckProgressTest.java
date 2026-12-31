package icu.freedomIntrovert.biliSendCommAntifraud.live;

import org.junit.Test;

import static org.junit.Assert.*;

public class CheckProgressTest {
    private static final long NOW = 1_000_000;
    private final CheckProgress progress = new CheckProgress("评论");

    @Test public void segmentsFillTheWholeBar() {
        int total = 0;
        for (int length : CheckProgress.SEGMENTS) total += length;
        assertEquals(LiveUpdate.MAX_PROGRESS, total);
    }

    /** The system runs the countdown by itself, so its end must not move with every update. */
    @Test public void countdownEndStaysFixedWhileWaiting() {
        LiveUpdate start = progress.waiting(5_000, false, NOW);
        assertEquals(NOW + 5_000, start.countdownTo);
        assertEquals(0, start.progress);
        assertNull(start.shortText); //a short text would replace the countdown in the capsule
        assertTrue(start.cancelable);

        LiveUpdate half = progress.waited(2_500);
        assertEquals(NOW + 5_000, half.countdownTo);
        assertEquals(20, half.progress);
        assertEquals(40, progress.waited(5_000).progress);
        assertEquals(40, progress.waited(60_000).progress);
    }

    @Test public void progressNeverGoesBackwards() {
        LiveUpdate[] updates = {
                progress.preparing(),
                progress.waiting(5_000, true, NOW), progress.waited(5_000),
                progress.savingPictures(3, 0), progress.savingPictures(3, 2),
                progress.checking(),
                progress.waitingRecheck(1, 2, 5_000, NOW), progress.waited(4_000), progress.checking(),
                progress.waitingRecheck(2, 2, 10_000, NOW), progress.waited(10_000), progress.checking(),
                progress.judging(),
                LiveUpdate.finished(LiveUpdate.Tone.OK, "", "", "")
        };
        for (int i = 1; i < updates.length; i++) {
            assertTrue("step " + i, updates[i].progress >= updates[i - 1].progress);
        }
        assertEquals(LiveUpdate.MAX_PROGRESS, updates[updates.length - 1].progress);
    }

    @Test public void requestsInFlightCannotBeCanceled() {
        assertFalse(progress.checking().cancelable);
        assertFalse(progress.savingPictures(2, 1).cancelable);
        assertFalse(progress.judging().cancelable);
        assertTrue(progress.waitingRecheck(1, 2, 5_000, NOW).cancelable);
    }

    @Test public void zeroWaitIsHandled() {
        assertEquals(40, progress.waiting(0, false, NOW).progress);
    }

    @Test public void capsuleTextIsShort() {
        assertEquals("存图3/3", progress.savingPictures(3, 2).shortText);
        assertTrue(progress.checking().shortText.length() <= 4);
        assertTrue(progress.judging().shortText.length() <= 4);
    }
}
