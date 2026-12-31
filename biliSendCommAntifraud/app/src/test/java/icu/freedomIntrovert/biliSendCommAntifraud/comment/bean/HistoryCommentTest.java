package icu.freedomIntrovert.biliSendCommAntifraud.comment.bean;

import org.junit.Test;

import java.util.Date;

import static org.junit.Assert.*;

public class HistoryCommentTest {
    /** 2026-12-31: frozen for 7 minutes while checking, and the history showed the time before that. */
    @Test public void checkTimeIsWhenTheStateWasConcluded() {
        Date sent = new Date(System.currentTimeMillis() - 8 * 60_000);
        Comment comment = new Comment(new CommentArea(1, "BV", 1), 100, 0, 0, "test", null, sent, 7);

        long before = System.currentTimeMillis();
        HistoryComment history = HistoryComment.concluded(comment, HistoryComment.STATE_NORMAL);
        long after = System.currentTimeMillis();

        long checkedAt = history.lastCheckDate.getTime();
        assertTrue(before <= checkedAt && checkedAt <= after);
        assertEquals("the time it was sent is kept", sent, history.date);
        assertEquals(HistoryComment.STATE_NORMAL, history.firstState);
        assertEquals(HistoryComment.STATE_NORMAL, history.lastState);
        assertEquals(100, history.rpid);
        assertEquals(7, history.uid);
    }

    /** These were saved without a check time, which crashed instead of being saved. */
    @Test public void sensitiveCommentCanBeSaved() {
        Comment comment = new Comment(new CommentArea(1, "null", 1), -100, 0, 0, "test", null, new Date(), 0);
        HistoryComment history = HistoryComment.concluded(comment, HistoryComment.STATE_SENSITIVE);
        assertNotNull(history.lastCheckDate);
        assertEquals(HistoryComment.STATE_SENSITIVE, history.firstState);
        assertEquals(HistoryComment.STATE_SENSITIVE, history.lastState);
        assertEquals(-100, history.rpid);
    }
}
