package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import android.os.SystemClock;

import java.util.function.BooleanSupplier;
import java.util.function.LongConsumer;

/**
 * 按实际时间等待，测试时可以替换。
 * <p>
 * 不能靠数循环次数来计时：系统冻结进程时循环会停住，解冻后还要把剩下的次数走完，5秒能等成几分钟。
 */
interface Clock {
    /** 让进度条平滑移动的更新间隔 */
    long SMOOTH_TICK_MS = 10;

    Clock REAL = new Clock() {
        @Override
        public long now() {
            return SystemClock.elapsedRealtime();
        }

        @Override
        public void sleep(long ms) throws InterruptedException {
            Thread.sleep(ms);
        }
    };

    long now();

    void sleep(long ms) throws InterruptedException;

    /**
     * @param onWaited 每隔tickMs调用一次，参数为已等待的毫秒数，小于ms
     * @param stopped  返回true时不再等待
     * @return false为等待期间被停止
     */
    default boolean waitFor(long ms, long tickMs, LongConsumer onWaited, BooleanSupplier stopped) throws InterruptedException {
        long startAt = now();
        while (!stopped.getAsBoolean()) {
            long waited = now() - startAt;
            if (waited >= ms) {
                return true;
            }
            onWaited.accept(waited);
            sleep(Math.min(tickMs, ms - waited));
        }
        return false;
    }
}
