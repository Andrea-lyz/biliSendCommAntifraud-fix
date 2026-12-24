package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import org.junit.Test;

import java.util.Date;

import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

import static org.junit.Assert.*;

public class RecheckPolicyTest {
    @Test public void freshCommentIsRecheckedBrieflyAndThenLeftPending() {
        long age = 6_000; // default 5s wait plus request time
        int rechecks = 0;
        for (long delay; (delay = RecheckPolicy.nextDelayMs(rechecks, age)) >= 0; rechecks++) {
            assertTrue(delay > 0);
            age += delay;
        }
        assertEquals(RecheckPolicy.maxRechecks(), rechecks);
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(null, age, false));
    }

    @Test public void oldCommentGetsImmediateVerdict() {
        assertEquals(-1, RecheckPolicy.nextDelayMs(0, RecheckPolicy.SETTLE_MS));
        assertEquals(-1, RecheckPolicy.nextDelayMs(0, 86_400_000L));
    }

    /** Measured 2026-12-24: hidden at 60s, public by about 5 minutes. */
    @Test public void commentHiddenForMinutesIsNotShadowBan() {
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(null, 60_000, false));
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(null, 5 * 60_000, false));
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(null, -30_000, false));
        assertEquals(HistoryComment.STATE_SHADOW_BAN, RecheckPolicy.hiddenState(null, RecheckPolicy.SETTLE_MS, false));
    }

    @Test public void commentThatWasPublicBeforeIsShadowBanAtAnyAge() {
        assertEquals(HistoryComment.STATE_SHADOW_BAN, RecheckPolicy.hiddenState(null, 60_000, true));
    }

    /** Account-side state measured 2026-12-24: 11 while waiting to be published, 0 once public. */
    @Test public void accountSideStateDecidesBeforeAge() {
        assertEquals(HistoryComment.STATE_SHADOW_BAN, RecheckPolicy.hiddenState(state(17), 6_000, false));
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(state(11), 22_000, false));
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(state(11), 86_400_000L, false));
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, RecheckPolicy.hiddenState(state(0), 60_000, false));
        assertEquals(HistoryComment.STATE_SHADOW_BAN, RecheckPolicy.hiddenState(state(5), 86_400_000L, false));
    }

    /** Decides whether "banned only in this area?" is worth asking after an area check. */
    @Test public void onlyCommentsKnownToBeHiddenAreTreatedAsHidden() {
        assertFalse(RecheckPolicy.isKnownHidden(comment(HistoryComment.STATE_NORMAL, 60_000)));
        assertFalse(RecheckPolicy.isKnownHidden(comment(HistoryComment.STATE_UNDER_REVIEW, 60_000)));
        assertTrue(RecheckPolicy.isKnownHidden(comment(HistoryComment.STATE_UNDER_REVIEW, 86_400_000L)));
        assertTrue(RecheckPolicy.isKnownHidden(comment(HistoryComment.STATE_SHADOW_BAN, 60_000)));
        assertTrue(RecheckPolicy.isKnownHidden(comment(HistoryComment.STATE_DELETED, 60_000)));

        assertTrue(RecheckPolicy.isPending(comment(HistoryComment.STATE_UNDER_REVIEW, 60_000)));
        assertFalse(RecheckPolicy.isPending(comment(HistoryComment.STATE_SHADOW_BAN, 60_000)));
    }

    private static HistoryComment comment(String lastState, long ageMs) {
        HistoryComment comment = new HistoryComment(new Comment(null, 1, 0, 0, "test", null,
                new Date(System.currentTimeMillis() - ageMs), 1));
        comment.lastState = lastState;
        return comment;
    }

    private static BiliComment state(int state) {
        BiliComment comment = new BiliComment();
        comment.state = state;
        return comment;
    }

    /** The monitor checks after every full minute; its last check has to be able to give a verdict. */
    @Test public void lastMonitorCheckIsAlwaysSettled() {
        for (long age : new long[]{0, 21_000, 59_999, 60_000, 29 * 60_000L, RecheckPolicy.SETTLE_MS - 1}) {
            int minutes = RecheckPolicy.monitorMinutes(age);
            assertTrue("age " + age, RecheckPolicy.isSettled(age + minutes * 60_000L));
            assertTrue("age " + age, minutes <= RecheckPolicy.SETTLE_MINUTES + 2);
        }
        assertEquals(RecheckPolicy.SETTLE_MINUTES + 2, RecheckPolicy.monitorMinutes(-3_600_000));
    }

    @Test public void slowDeviceClockStillTerminates() {
        assertTrue(RecheckPolicy.nextDelayMs(0, -30_000) > 0);
        assertEquals(-1, RecheckPolicy.nextDelayMs(RecheckPolicy.maxRechecks(), -30_000));
    }
}
