package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import icu.freedomIntrovert.biliSendCommAntifraud.MainActivity;

/**
 * 用示例数据发一条实时通知，查看它在当前系统上的样子：
 * <pre>adb shell su -c "am broadcast -n icu.freedomIntrovert.biliSendCommAntifraud/.live.LiveUpdateProbeReceiver --es stage wait"</pre>
 * stage: wait / checking / recheck / judging / monitor_start / monitor / batch / batch_paused / ok / bad / clear<br>
 * plain: 为true则按普通通知显示
 */
public class LiveUpdateProbeReceiver extends BroadcastReceiver {
    private static final int ID = Integer.MAX_VALUE;

    @Override
    public void onReceive(Context context, Intent intent) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String stage = intent.getStringExtra("stage");
        String text = "这是一条用来查看效果的示例评论";
        long now = System.currentTimeMillis();
        CheckProgress progress = new CheckProgress(text);
        LiveUpdate update;
        switch (stage == null ? "" : stage) {
            case "wait":
                progress.waiting(60_000, false, now);
                update = progress.waited(20_000);
                break;
            case "checking":
                update = progress.checking();
                break;
            case "recheck":
                update = progress.waitingRecheck(1, 2, 60_000, now);
                break;
            case "judging":
                update = progress.judging();
                break;
            case "monitor_start":
                update = new MonitorProgress(text, true, 30, now).started();
                break;
            case "monitor":
                update = new MonitorProgress(text, true, 30, now - 5 * 60_000).checked(now);
                break;
            case "batch":
                update = new BatchProgress(20).checking(2, text);
                break;
            case "batch_paused":
                update = new BatchProgress(20).paused(2, 300, now);
                break;
            case "ok":
                update = LiveUpdate.finished(LiveUpdate.Tone.OK, "评论正常显示", "“示例评论”", "正常");
                break;
            case "bad":
                update = LiveUpdate.finished(LiveUpdate.Tone.BAD, "评论仅自己可见", "“示例评论”", "仅自己见");
                break;
            default:
                manager.cancel(ID);
                return;
        }
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        LiveUpdateNotifier notifier = new LiveUpdateNotifier(context, !intent.getBooleanExtra("plain", false));
        Notification notification;
        if (update.tone == LiveUpdate.Tone.OK) {
            notification = notifier.briefResult(update, open);
        } else if (update.tone == LiveUpdate.Tone.BAD) {
            notification = notifier.stayingResult(update, open, LiveNotificationReceiver.dismissIntent(context, ID));
        } else {
            notification = notifier.progress(update, open).addAction(0, "取消", open).build();
        }
        manager.notify(ID, notification);
        Log.i("BiliAntifraud", "event=live_probe stage=" + stage
                + " can_promote=" + LiveUpdateNotifier.canPromote(context));
    }
}
