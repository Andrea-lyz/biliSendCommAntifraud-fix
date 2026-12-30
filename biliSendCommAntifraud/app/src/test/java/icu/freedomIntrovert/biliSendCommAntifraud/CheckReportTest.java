package icu.freedomIntrovert.biliSendCommAntifraud;

import org.junit.Test;

import java.io.IOException;
import java.util.Date;

import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveUpdate;

import static org.junit.Assert.*;

public class CheckReportTest {
    private static final long SETTLED = RecheckPolicy.SETTLE_MINUTES * 60_000L;

    @Test public void onlyNormalCommentIsReportedAsOk() {
        assertEquals(LiveUpdate.Tone.OK, report(HistoryComment.STATE_NORMAL, 0).tone);
        for (String state : new String[]{HistoryComment.STATE_SHADOW_BAN, HistoryComment.STATE_DELETED,
                HistoryComment.STATE_INVISIBLE}) {
            assertEquals(state, LiveUpdate.Tone.BAD, report(state, 0).tone);
        }
    }

    /** A comment that is not public yet must never look like a ban. */
    @Test public void freshHiddenCommentIsPendingUntilSettled() {
        CheckReport fresh = report(HistoryComment.STATE_UNDER_REVIEW, 60_000);
        assertEquals(LiveUpdate.Tone.PENDING, fresh.tone);
        assertEquals("待公开", fresh.shortText);
        CheckReport settled = report(HistoryComment.STATE_UNDER_REVIEW, SETTLED);
        assertEquals(LiveUpdate.Tone.PENDING, settled.tone);
        assertEquals("审核中", settled.shortText);
    }

    @Test public void pendingReportSaysWhetherItIsBeingMonitored() {
        HistoryComment comment = comment(HistoryComment.STATE_UNDER_REVIEW, 60_000, 0);
        assertTrue(CheckReport.of(comment, true).message.contains("已自动转为后台监控"));
        assertTrue(CheckReport.of(comment, false).message.contains("未能自动监控"));
    }

    @Test public void repliesGetTheirOwnExplanation() {
        assertFalse(CheckReport.of(comment(HistoryComment.STATE_SHADOW_BAN, 0, 0), false).message.contains("楼中楼"));
        assertTrue(CheckReport.of(comment(HistoryComment.STATE_SHADOW_BAN, 0, 7), false).message.contains("楼中楼"));
        assertTrue(CheckReport.of(comment(HistoryComment.STATE_DELETED, 0, 7), false).message.contains("楼中楼"));
    }

    @Test public void failuresAreClassifiedAndFitTheCapsule() {
        assertEquals("网络错误", CheckReport.error(new IOException("timeout")).title);
        assertEquals("发生错误", CheckReport.error(new IllegalStateException()).title);
        CheckReport[] all = {report(HistoryComment.STATE_NORMAL, 0), report(HistoryComment.STATE_SHADOW_BAN, 0),
                report(HistoryComment.STATE_DELETED, 0), report(HistoryComment.STATE_INVISIBLE, 0),
                report(HistoryComment.STATE_UNDER_REVIEW, 0), report(HistoryComment.STATE_UNDER_REVIEW, SETTLED),
                CheckReport.accountNotFound(1), CheckReport.clientCookieInvalid()};
        for (CheckReport report : all) {
            assertTrue(report.shortText, report.shortText.length() <= 4);
        }
    }

    private static CheckReport report(String state, long ageMs) {
        return CheckReport.of(comment(state, ageMs, 0), false);
    }

    private static HistoryComment comment(String state, long ageMs, long root) {
        HistoryComment comment = new HistoryComment(new Comment(new CommentArea(1, "BV1", 1), 2, 0, root,
                "测试评论", null, new Date(System.currentTimeMillis() - ageMs), 3));
        comment.setFirstStateAndCurrentState(state);
        return comment;
    }
}
