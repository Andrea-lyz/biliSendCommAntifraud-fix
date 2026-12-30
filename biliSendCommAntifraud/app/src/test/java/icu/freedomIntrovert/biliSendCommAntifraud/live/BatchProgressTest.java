package icu.freedomIntrovert.biliSendCommAntifraud.live;

import org.junit.Test;

import static org.junit.Assert.*;

public class BatchProgressTest {
    private final BatchProgress progress = new BatchProgress(20);

    @Test public void capsuleShowsWhichCommentIsBeingChecked() {
        LiveUpdate update = progress.checking(2, "评论");
        assertEquals("批量复查 3/20", update.title);
        assertEquals("3/20", update.shortText);
        assertEquals("“评论”", update.text);
        assertEquals("two of twenty are done", 10, update.progress);
        assertTrue(update.cancelable);
    }

    @Test public void lastCommentIsNotDoneYet() {
        assertEquals(95, progress.checking(19, "评论").progress);
    }

    /** The capsule counts down by itself, a short text would hide the countdown. */
    @Test public void pauseCountsDownToWhenItContinues() {
        LiveUpdate update = progress.paused(4, 300, 1_000_000);
        assertEquals(LiveUpdate.Tone.PENDING, update.tone);
        assertNull(update.shortText);
        assertEquals(1_300_000, update.countdownTo);
        assertTrue(update.text, update.text.contains("第5条"));
        assertEquals(20, update.progress);
    }
}
