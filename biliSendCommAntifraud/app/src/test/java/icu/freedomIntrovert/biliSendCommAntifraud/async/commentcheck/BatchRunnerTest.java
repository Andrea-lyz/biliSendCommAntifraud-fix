package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import org.junit.Test;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.okretro.ResponseNullException;
import okhttp3.MediaType;
import okhttp3.ResponseBody;
import retrofit2.Response;

import static org.junit.Assert.*;

public class BatchRunnerTest {
    private final FakeClock clock = new FakeClock();
    private long cancelAt = Long.MAX_VALUE;
    /** "index@second" of every request */
    private final List<String> calls = new ArrayList<>();
    private final List<Integer> done = new ArrayList<>();
    private final List<String> events = new ArrayList<>();

    /** The server blocks requests for item {@code blockedIndex} until {@code blockedUntilMs}. */
    private void run(int count, long intervalMs, int blockedIndex, long blockedUntilMs, Exception error) throws Throwable {
        BatchRunner.run(count, intervalMs, index -> {
            calls.add(index + "@" + clock.now / 1000);
            if (index == blockedIndex && clock.now < blockedUntilMs) throw error;
            done.add(index);
        }, ms -> {
            if (clock.now + ms >= cancelAt) {
                clock.now = cancelAt;
                return false;
            }
            if (ms > 0) clock.sleep(ms);
            return true;
        }, clock, new BatchRunner.Listener() {
            @Override public void onPause(int index, int remainingSeconds) {
                if (remainingSeconds % 60 == 0) events.add("pause " + index + " " + remainingSeconds);
            }

            @Override public void onResume(int index) {
                events.add("resume " + index);
            }
        });
    }

    private static BiliBiliApiException api(int code) {
        return new BiliBiliApiException(code, String.valueOf(code), null);
    }

    @Test public void checksEveryCommentWithTheInterval() throws Throwable {
        run(4, 3_000, -1, 0, null);
        assertEquals(Arrays.asList("0@0", "1@3", "2@6", "3@9"), calls);
        assertTrue(events.isEmpty());
    }

    /** What happened on 2026-12-24: no interval, -352 on the 22nd comment, and the rest was lost. */
    @Test public void blockedCommentIsRetriedAndTheRestContinues() throws Throwable {
        run(30, 0, 21, 30_000, api(-352));
        List<Integer> all = new ArrayList<>();
        for (int i = 0; i < 30; i++) all.add(i);
        assertEquals("each comment exactly once, in order", all, done);
        assertEquals("21@0", calls.get(21));
        assertEquals("retried after five minutes", "21@300", calls.get(22));
        assertEquals("slower afterwards", "22@303", calls.get(23));
        assertEquals(Arrays.asList("pause 21 300", "pause 21 240", "pause 21 180", "pause 21 120",
                "pause 21 60", "resume 21"), events);
    }

    @Test public void timeSpentFrozenCountsTowardsThePause() throws Throwable {
        clock.freeze(100_000, 280_000);
        run(2, 3_000, 0, 200_000, api(-352));
        assertEquals("not five minutes plus the time frozen", Arrays.asList("0@0", "0@300", "1@303"), calls);
        clock.now = 0;
        calls.clear();
        clock.freeze(100_000, 900_000);
        run(1, 3_000, 0, 200_000, api(-352));
        assertEquals("retried as soon as it is thawed", Arrays.asList("0@0", "0@900"), calls);
    }

    @Test public void pausesGetLongerWhileStillBlocked() throws Throwable {
        run(3, 3_000, 1, 700_000, api(-352));
        assertEquals(Arrays.asList("0@0", "1@3", "1@303", "1@603", "1@1203", "2@1206"), calls);
        assertEquals(Arrays.asList(0, 1, 2), done);
    }

    @Test public void givesUpWhenNeverUnblocked() throws Throwable {
        BiliBiliApiException blocked = api(-352);
        IOException e = assertThrows(IOException.class, () -> run(9, 3_000, 5, Long.MAX_VALUE, blocked));
        assertTrue(e.getMessage(), e.getMessage().contains("前5条已检查并保存"));
        assertSame(blocked, e.getCause());
        assertEquals(Arrays.asList(0, 1, 2, 3, 4), done);
        assertEquals(5 + 1 + BatchRunner.PAUSES_MS.length, calls.size());
    }

    @Test public void cancellingDuringAPauseSendsNothingMore() throws Throwable {
        cancelAt = 20_000;
        run(5, 3_000, 2, Long.MAX_VALUE, api(-352));
        assertEquals(Arrays.asList("0@0", "1@3", "2@6"), calls);
        assertFalse(events.contains("resume 2"));
    }

    @Test public void cancellingBetweenCommentsStops() throws Throwable {
        cancelAt = 4_000;
        run(5, 3_000, -1, 0, null);
        assertEquals(Arrays.asList(0, 1), done);
    }

    /** The app may be frozen for a while in the background, and the request in flight times out. */
    @Test public void networkFailureIsRetried() throws Throwable {
        run(3, 3_000, 1, 10_000, new IOException("timeout"));
        assertEquals(Arrays.asList("0@0", "1@3", "1@8", "1@13", "2@16"), calls);
        assertEquals(Arrays.asList(0, 1, 2), done);
        assertTrue("not a risk control pause", events.isEmpty());
    }

    @Test public void lastingNetworkFailureIsReported() {
        IOException offline = new IOException("offline");
        assertSame(offline, assertThrows(IOException.class, () -> run(3, 3_000, 1, Long.MAX_VALUE, offline)));
        assertEquals(1 + BatchRunner.MAX_NETWORK_FAILURES, calls.size());
    }

    @Test public void otherErrorsAreReportedAtOnce() {
        BiliBiliApiException other = api(-404);
        assertSame(other, assertThrows(BiliBiliApiException.class, () -> run(3, 3_000, 1, Long.MAX_VALUE, other)));
        assertEquals(2, calls.size());
    }

    @Test public void recognisesBlockedRequests() {
        assertTrue(BatchRunner.isRiskControl(api(-352)));
        assertTrue(BatchRunner.isRiskControl(api(-412)));
        assertTrue(BatchRunner.isRiskControl(http(412)));
        assertFalse(BatchRunner.isRiskControl(http(500)));
        assertFalse(BatchRunner.isRiskControl(api(12006)));
        assertFalse(BatchRunner.isRiskControl(new IOException("offline")));
    }

    private static ResponseNullException http(int status) {
        return new ResponseNullException(Response.error(status, ResponseBody.create(MediaType.parse("text/plain"), "")));
    }
}
