package icu.freedomIntrovert.biliSendCommAntifraud;

import org.junit.Test;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.OriginalCommentState;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.SensitiveScanResult;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveUpdate;

import static org.junit.Assert.*;

public class TaskReportsTest {
    private final TaskReports.BatchResult batch = new TaskReports.BatchResult();

    @Test public void batchWithoutChanges() {
        batch.checked(HistoryComment.STATE_NORMAL, HistoryComment.STATE_NORMAL);
        batch.checked(HistoryComment.STATE_SHADOW_BAN, HistoryComment.STATE_SHADOW_BAN);
        CheckReport report = batch.report();
        assertEquals(LiveUpdate.Tone.OK, report.tone);
        assertEquals("共复查2条：2条没有变化", report.message);
    }

    /** What needs attention comes first, because the card only shows the beginning. */
    @Test public void batchPutsNewlyBannedCommentsFirst() {
        batch.checked(HistoryComment.STATE_NORMAL, HistoryComment.STATE_NORMAL);
        batch.checked(HistoryComment.STATE_UNDER_REVIEW, HistoryComment.STATE_NORMAL);
        batch.checked(HistoryComment.STATE_NORMAL, HistoryComment.STATE_DELETED);
        batch.unavailable();
        CheckReport report = batch.report();
        assertEquals(LiveUpdate.Tone.BAD, report.tone);
        assertEquals("共复查4条：1条变为异常，1条变为正常，1条没有变化，1条的评论区或根评论已失效", report.message);
        assertEquals(4, batch.count());
    }

    @Test public void originalCommentThatIsVisibleIsGoodNews() {
        assertEquals(LiveUpdate.Tone.OK, TaskReports.notHidden(OriginalCommentState.VISIBLE).tone);
        assertEquals(LiveUpdate.Tone.PENDING, TaskReports.notHidden(OriginalCommentState.PENDING).tone);
        assertEquals(LiveUpdate.Tone.PENDING, TaskReports.notHidden(OriginalCommentState.UNKNOWN).tone);
    }

    @Test public void scanReportQuotesTheSuspiciousPart() {
        CheckReport report = TaskReports.scanned("前面正常这里敏感后面正常", new SensitiveScanResult(4, 8));
        assertTrue(report.message, report.message.contains("第5～8个字：“这里敏感”"));
    }

    @Test public void failureNamesTheTask() {
        CheckReport report = TaskReports.failed("批量复查", CheckReport.error(new IOException()));
        assertEquals("批量复查中断：网络错误", report.title);
        assertEquals(LiveUpdate.Tone.BAD, report.tone);
    }

    @Test public void reportsFitTheCapsuleAndLeadToTheHistory() {
        batch.checked(HistoryComment.STATE_NORMAL, HistoryComment.STATE_DELETED);
        CheckReport[] reports = {batch.report(), new TaskReports.BatchResult().report(),
                TaskReports.notHidden(OriginalCommentState.VISIBLE), TaskReports.notHidden(OriginalCommentState.UNKNOWN),
                TaskReports.areaNotMartialLaw(true), TaskReports.areaMartialLaw(), TaskReports.bannedOnlyInThisArea(),
                TaskReports.bannedElsewhereToo(), TaskReports.undetermined(), TaskReports.fullTextNormal("BV1"),
                TaskReports.scanned("一二三四五六七八", new SensitiveScanResult(0, 4)), TaskReports.scanUndetermined(),
                TaskReports.failed("戒严检查", CheckReport.accountNotFound(1))};
        for (CheckReport report : reports) {
            assertTrue(report.title, report.shortText.length() <= 4);
            assertFalse(report.title, report.message.isEmpty());
            assertEquals(report.title, CheckReport.Action.HISTORY, report.action);
        }
    }
}
