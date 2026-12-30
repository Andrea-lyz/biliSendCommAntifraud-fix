package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.Service;
import android.content.Intent;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;
import android.os.SystemClock;
import android.util.Log;

import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;

/**
 * 测试系统会不会在后台冻结挂着实时通知的前台服务。每秒记一次日志，间隔变大就是被冻结过，不联网。
 * <pre>adb shell su -c "am start -n icu.freedomIntrovert.biliSendCommAntifraud/.live.FreezeProbeService\$Launcher --ei seconds 20"</pre>
 * wakelock: 持有唤醒锁；notify: 每秒更新通知；alarm: 每隔这么多毫秒设一个精确闹钟
 */
public class FreezeProbeService extends Service {
    private static final int ID = Integer.MAX_VALUE - 1;

    public static class Launcher extends Activity {
        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            startForegroundService(new Intent(this, FreezeProbeService.class).putExtras(getIntent()));
            finish();
        }
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        int seconds = intent.getIntExtra("seconds", 20);
        boolean notify = intent.getBooleanExtra("notify", false);
        CheckProgress progress = new CheckProgress("测试后台冻结");
        LiveUpdateNotifier notifier = new LiveUpdateNotifier(this);
        startForeground(ID, build(notifier, progress.waiting(seconds * 1000L, false, System.currentTimeMillis())));
        PowerManager.WakeLock wakeLock = getSystemService(PowerManager.class)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "BiliAntifraud:freeze_probe");
        if (intent.getBooleanExtra("wakelock", false)) {
            wakeLock.acquire(seconds * 1000L);
        }
        int alarmMs = intent.getIntExtra("alarm", 0);
        if (alarmMs > 0) {
            keepAwake(alarmMs, SystemClock.elapsedRealtime() + seconds * 1000L);
        }
        new Thread(() -> {
            long start = SystemClock.elapsedRealtime();
            long last = start;
            long maxGap = 0;
            while (last - start < seconds * 1000L) {
                SystemClock.sleep(1000);
                long now = SystemClock.elapsedRealtime();
                maxGap = Math.max(maxGap, now - last);
                if (now - last > 1500) {
                    Log.w("BiliAntifraud", "event=freeze_probe frozen_ms=" + (now - last - 1000) + " at_ms=" + (last - start));
                }
                last = now;
                if (notify) {
                    getSystemService(android.app.NotificationManager.class).notify(ID, build(notifier, progress.waited(now - start)));
                }
            }
            Log.i("BiliAntifraud", "event=freeze_probe done elapsed_ms=" + (last - start) + " max_gap_ms=" + maxGap);
            stopSelf();
        }).start();
        return START_NOT_STICKY;
    }

    private void keepAwake(int intervalMs, long until) {
        long now = SystemClock.elapsedRealtime();
        if (now < until) {
            getSystemService(AlarmManager.class).setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, now + intervalMs,
                    "freeze_probe", () -> keepAwake(intervalMs, until), new Handler(Looper.getMainLooper()));
        }
    }

    private Notification build(LiveUpdateNotifier notifier, LiveUpdate update) {
        return notifier.builder(NotificationService.CHANNEL_LIVE_PROGRESS, update, null).build();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
