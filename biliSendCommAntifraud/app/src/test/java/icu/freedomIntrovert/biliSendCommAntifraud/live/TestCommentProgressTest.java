package icu.freedomIntrovert.biliSendCommAntifraud.live;

import org.junit.Test;

import static org.junit.Assert.*;

public class TestCommentProgressTest {
    private static final long NOW = 1_000_000;

    @Test public void singleStepHasNoCount() {
        TestCommentProgress progress = new TestCommentProgress("戒严检查", "评论");
        assertEquals("戒严检查", progress.checking().title);
        assertTrue(progress.checking().text.contains("“评论”"));
    }

    @Test public void progressNeverGoesBackWithinAStep() {
        TestCommentProgress progress = new TestCommentProgress("戒严检查", "评论");
        int[] values = {progress.working("准备", "准备中").progress, progress.waiting("等待", 5_000, NOW).progress,
                progress.checking().progress, progress.waitingPublish(0, 600, NOW).progress,
                progress.waitingPublish(300, 600, NOW).progress, progress.waitingPublish(599, 600, NOW).progress};
        for (int i = 1; i < values.length; i++) {
            assertTrue(i + ": " + values[i - 1] + " -> " + values[i], values[i] >= values[i - 1]);
        }
        assertTrue("not finished before the verdict", values[values.length - 1] < LiveUpdate.MAX_PROGRESS);
    }

    @Test public void progressNeverGoesBackBetweenSteps() {
        TestCommentProgress progress = new TestCommentProgress("扫描敏感词", "评论");
        progress.setStep(1, 4);
        int endOfFirst = progress.waitingPublish(600, 600, NOW).progress;
        assertEquals("扫描敏感词 1/4", progress.checking().title);
        progress.setStep(2, 4);
        assertEquals("扫描敏感词 2/4", progress.checking().title);
        assertTrue(progress.working("发送", "发送中").progress >= endOfFirst);
    }

    /** The number of steps is an estimate. */
    @Test public void moreStepsThanEstimatedStayAtTheLastOne() {
        TestCommentProgress progress = new TestCommentProgress("扫描敏感词", "评论");
        progress.setStep(5, 4);
        assertEquals("扫描敏感词 4/4", progress.checking().title);
        progress.setStep(1, 0);
        assertEquals("扫描敏感词", progress.checking().title);
    }

    /** Checking takes longer than planned, so the countdown must follow the seconds that were really waited. */
    @Test public void countdownFollowsTheWaitedTime() {
        TestCommentProgress progress = new TestCommentProgress("戒严检查", "评论");
        assertEquals(NOW + 600_000, progress.waitingPublish(0, 600, NOW).countdownTo);
        assertEquals("20 s passed, but only 10 s count", NOW + 20_000 + 590_000,
                progress.waitingPublish(10, 600, NOW + 20_000).countdownTo);
        assertNull(progress.waitingPublish(10, 600, NOW).shortText);
    }
}
