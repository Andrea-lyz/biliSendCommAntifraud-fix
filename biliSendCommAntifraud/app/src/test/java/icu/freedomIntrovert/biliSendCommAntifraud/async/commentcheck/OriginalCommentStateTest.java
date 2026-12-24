package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import org.junit.Test;

import java.util.Date;

import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentManipulator;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

import static org.junit.Assert.*;

public class OriginalCommentStateTest {
    private static final long MINUTE = 60_000;
    private static final long WEEK = 7 * 24 * 60 * MINUTE;

    /**
     * Seen on 2026-12-24: recorded as ShadowBan 6 s after posting on Dec 17, public in reality,
     * and then marked "banned only in this area" because the record was trusted.
     */
    @Test public void wronglyRecordedShadowBanStopsTheCheckAndLosesItsMark() {
        HistoryComment comment = comment(HistoryComment.STATE_SHADOW_BAN, WEEK);
        comment.checkedArea = HistoryComment.CHECKED_ONLY_BANNED_IN_THIS_AREA;

        CommentManipulator.updateHistoryComment(new BiliComment(), HistoryComment.STATE_NORMAL, comment);
        comment.clearOutdatedCheckedArea();

        assertEquals(OriginalCommentState.VISIBLE, OriginalCommentState.of(comment));
        assertEquals(HistoryComment.CHECKED_NOT_MARTIAL_LAW, comment.checkedArea);
    }

    @Test public void reallyHiddenCommentsAreCheckedFurther() {
        assertEquals(OriginalCommentState.HIDDEN, OriginalCommentState.of(comment(HistoryComment.STATE_SHADOW_BAN, MINUTE)));
        assertEquals(OriginalCommentState.HIDDEN, OriginalCommentState.of(comment(HistoryComment.STATE_DELETED, WEEK)));
        assertEquals(OriginalCommentState.HIDDEN, OriginalCommentState.of(comment(HistoryComment.STATE_INVISIBLE, WEEK)));
        assertEquals(OriginalCommentState.HIDDEN, OriginalCommentState.of(comment(HistoryComment.STATE_UNDER_REVIEW, WEEK)));
    }

    @Test public void freshUnpublishedCommentsArePending() {
        assertEquals(OriginalCommentState.PENDING, OriginalCommentState.of(comment(HistoryComment.STATE_UNDER_REVIEW, MINUTE)));
        assertEquals(OriginalCommentState.PENDING, OriginalCommentState.of(comment(HistoryComment.STATE_SUSPECTED_NO_PROBLEM, MINUTE)));
    }

    @Test public void failedRecheckIsUnknown() {
        assertEquals(OriginalCommentState.UNKNOWN, OriginalCommentState.of(null));
    }

    @Test public void everyReasonToStopIsExplained() {
        for (OriginalCommentState state : OriginalCommentState.values()) {
            assertEquals(state.name(), state == OriginalCommentState.HIDDEN, state.stopReason.isEmpty());
        }
    }

    @Test public void onlyMarksAboutTheCommentAreCleared() {
        int[][] normal = {{0, 0}, {1, 1}, {2, 1}, {3, 1}, {4, 4}};
        for (int[] row : normal) {
            assertEquals("mark " + row[0], row[1], markAfterClearing(HistoryComment.STATE_NORMAL, row[0]));
            assertEquals("mark " + row[0], row[0], markAfterClearing(HistoryComment.STATE_SHADOW_BAN, row[0]));
        }
    }

    private static int markAfterClearing(String lastState, int checkedArea) {
        HistoryComment comment = comment(lastState, WEEK);
        comment.checkedArea = checkedArea;
        comment.clearOutdatedCheckedArea();
        return comment.checkedArea;
    }

    private static HistoryComment comment(String lastState, long ageMs) {
        HistoryComment comment = new HistoryComment(new Comment(null, 1, 0, 0, "test", null,
                new Date(System.currentTimeMillis() - ageMs), 1));
        comment.lastState = lastState;
        return comment;
    }
}
