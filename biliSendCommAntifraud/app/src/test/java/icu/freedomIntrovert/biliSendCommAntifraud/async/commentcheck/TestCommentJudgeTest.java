package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import org.junit.Test;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.TestCommentJudge.Verdict;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.CommentReplyPage;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.GeneralResponse;

import static org.junit.Assert.*;

public class TestCommentJudgeTest {
    private static final int OFFLINE = Integer.MIN_VALUE;
    private long now;
    private int probes;

    /** Fake server: each row is {from second, account code, account state, anonymous code}. */
    private Verdict judge(TestCommentJudge.StopSignal stop, int[]... timeline) throws Exception {
        now = 0;
        probes = 0;
        return TestCommentJudge.judge(new TestCommentJudge.Probe() {
            private int[] row() throws IOException {
                int[] current = timeline[0];
                for (int[] row : timeline) if (now >= row[0] * 1000L) current = row;
                if (current[1] == OFFLINE) throw new IOException("offline");
                return current;
            }

            @Override public GeneralResponse<CommentReplyPage> asAuthor() throws IOException {
                probes++;
                return page(row()[1], row()[2]);
            }

            @Override public GeneralResponse<CommentReplyPage> asAnonymous() throws IOException {
                return page(row()[3], 0);
            }
        }, (waited, max) -> assertTrue(waited < max), stop, ms -> now += ms);
    }

    private static GeneralResponse<CommentReplyPage> page(int code, int state) {
        GeneralResponse<CommentReplyPage> response = new GeneralResponse<>();
        response.code = code;
        if (code == 0) {
            response.data = new CommentReplyPage();
            response.data.root = new BiliComment();
            response.data.root.state = state;
        }
        return response;
    }

    @Test public void pendingCommentThatGetsPublishedIsVisible() throws Exception {
        assertEquals(Verdict.VISIBLE, judge(() -> false, new int[]{0, 0, 11, 12006}, new int[]{170, 0, 0, 0}));
        assertEquals(170_000, now);
    }

    @Test public void pendingCommentThatTurnsShadowBannedIsBanned() throws Exception {
        assertEquals(Verdict.BANNED, judge(() -> false, new int[]{0, 0, 11, 12006}, new int[]{60, 0, 17, 12006}));
    }

    @Test public void decisiveStatesNeedNoWaiting() throws Exception {
        assertEquals(Verdict.VISIBLE, judge(() -> false, new int[]{0, 0, 0, 0}));
        assertEquals(Verdict.BANNED, judge(() -> false, new int[]{0, 0, 17, 12022}));
        assertEquals(Verdict.BANNED, judge(() -> false, new int[]{0, 12022, 0, 12022}));
        assertEquals(0, now);
    }

    /** The old code called this "banned", which marked normal comment areas as under martial law. */
    @Test public void commentPendingForeverIsUndeterminedNotBanned() throws Exception {
        assertEquals(Verdict.UNDETERMINED, judge(() -> false, new int[]{0, 0, 11, 12006}));
        assertEquals(TestCommentJudge.MAX_WAIT_MS, now);
        assertEquals(TestCommentJudge.MAX_WAIT_MS / TestCommentJudge.POLL_MS + 1, probes);
    }

    @Test public void normalStateButNotYetVisibleKeepsWaiting() throws Exception {
        assertEquals(Verdict.VISIBLE, judge(() -> false, new int[]{0, 0, 0, 12006}, new int[]{20, 0, 0, 0}));
        assertEquals(20_000, now);
    }

    @Test public void commentUnknownRightAfterSendingKeepsWaiting() throws Exception {
        assertEquals(Verdict.VISIBLE, judge(() -> false, new int[]{0, 12006, 0, 12006}, new int[]{10, 0, 0, 0}));
    }

    @Test public void shortOfflinePeriodIsTolerated() throws Exception {
        assertEquals(Verdict.VISIBLE, judge(() -> false, new int[]{0, 0, 11, 12006},
                new int[]{20, OFFLINE, 0, 0}, new int[]{50, 0, 0, 0}));
    }

    @Test public void offlineToTheEndReportsTheNetworkError() throws Exception {
        assertThrows(IOException.class, () -> judge(() -> false, new int[]{0, OFFLINE, 0, 0}));
    }

    @Test public void otherApiErrorsAreReported() {
        assertThrows(BiliBiliApiException.class, () -> judge(() -> false, new int[]{0, -352, 0, 0}));
        assertThrows(BiliBiliApiException.class, () -> judge(() -> false, new int[]{0, 0, 0, -412}));
    }

    @Test public void stopEndsTheWaitWithinASecond() throws Exception {
        assertEquals(Verdict.UNDETERMINED, judge(() -> now >= 13_000, new int[]{0, 0, 11, 12006}));
        assertEquals(13_000, now);
    }
}
