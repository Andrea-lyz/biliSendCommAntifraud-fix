package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.Config;
import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.GeneralResponse;
import icu.freedomIntrovert.biliSendCommAntifraud.okretro.ResponseNullException;

/**
 * 逐条执行批量任务，每条之间间隔一段时间。被B站风控拦截时暂停，然后从中断的那条继续，而不是整批中止。
 * 偶尔断网时也会重试，因为应用在后台时可能被系统短暂冻结，正在进行的请求会超时。
 */
final class BatchRunner {
    /** 同一条连续被拦截时，每次暂停的时长。用完仍被拦截则放弃。实测3分钟后仍被拦截，5分钟内解除 */
    static final long[] PAUSES_MS = {300_000, 300_000, 600_000};
    private static final long TICK_MS = 1_000;
    /** 同一条连续几次网络错误才放弃 */
    static final int MAX_NETWORK_FAILURES = 3;
    static final long NETWORK_RETRY_MS = 5_000;

    interface Item {
        /** 被风控拦截或断网后会对同一条再次调用 */
        void run(int index) throws Throwable;
    }

    interface Waiter {
        /** @return false为等待期间被取消 */
        boolean await(long ms) throws InterruptedException;
    }

    interface Listener {
        void onPause(int index, int remainingSeconds);

        void onResume(int index);
    }

    private BatchRunner() {}

    static void run(int count, long intervalMs, Item item, Waiter waiter, Clock clock, Listener listener) throws Throwable {
        int blockedTimes = 0;
        int networkFailures = 0;
        for (int index = 0; index < count; ) {
            try {
                item.run(index);
            } catch (Exception e) {
                if (!isRiskControl(e)) {
                    if (!(e instanceof IOException) || ++networkFailures == MAX_NETWORK_FAILURES) {
                        throw e;
                    }
                    if (!waiter.await(NETWORK_RETRY_MS)) {
                        return;
                    }
                    continue;
                }
                if (blockedTimes == PAUSES_MS.length) {
                    throw new IOException("多次暂停后仍被B站风控拦截，已停止。前" + index
                            + "条已检查并保存，请过较长时间后再试", e);
                }
                if (!pause(PAUSES_MS[blockedTimes++], index, waiter, clock, listener)) {
                    return;
                }
                //原来的间隔太短才会被拦截
                intervalMs = Math.max(intervalMs, Config.DEFAULT_BATCH_CHECK_INTERVAL);
                continue;
            }
            blockedTimes = 0;
            networkFailures = 0;
            index++;
            if (index < count && !waiter.await(intervalMs)) {
                return;
            }
        }
    }

    private static boolean pause(long ms, int index, Waiter waiter, Clock clock, Listener listener) throws InterruptedException {
        long endAt = clock.now() + ms;
        for (long left; (left = endAt - clock.now()) > 0; ) {
            //不足1秒按1秒显示
            listener.onPause(index, (int) ((left + 999) / 1000));
            if (!waiter.await(Math.min(TICK_MS, left))) {
                return false;
            }
        }
        listener.onResume(index);
        return true;
    }

    /** 请求被风控拦截，与评论本身的状态无关 */
    static boolean isRiskControl(Throwable e) {
        if (e instanceof BiliBiliApiException) {
            int code = ((BiliBiliApiException) e).code;
            return code == GeneralResponse.CODE_RISK_CONTROL || code == GeneralResponse.CODE_REQUEST_BLOCKED;
        }
        return e instanceof ResponseNullException && ((ResponseNullException) e).response.code() == 412;
    }
}
