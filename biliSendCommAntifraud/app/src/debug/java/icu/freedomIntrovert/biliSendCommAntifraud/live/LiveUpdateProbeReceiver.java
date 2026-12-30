package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.util.Log;

import androidx.core.app.NotificationCompat;

import icu.freedomIntrovert.biliSendCommAntifraud.MainActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;

/**
 * 用示例数据发一条实时通知，查看它在当前系统上的样子：
 * <pre>adb shell su -c "am broadcast -n icu.freedomIntrovert.biliSendCommAntifraud/.live.LiveUpdateProbeReceiver --es stage wait"</pre>
 * stage: wait / checking / recheck / judging / ok / pending / bad / clear
 */
public class LiveUpdateProbeReceiver extends BroadcastReceiver {
    private static final int ID = Integer.MAX_VALUE;

    @Override
    public void onReceive(Context context, Intent intent) {
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        String stage = intent.getStringExtra("stage");
        CheckProgress progress = new CheckProgress("这是一条用来查看效果的示例评论");
        String channel = NotificationService.CHANNEL_LIVE_PROGRESS;
        LiveUpdate update;
        switch (stage == null ? "" : stage) {
            case "wait":
                progress.waiting(60_000, false, System.currentTimeMillis());
                update = progress.waited(20_000);
                break;
            case "checking":
                update = progress.checking();
                break;
            case "recheck":
                update = progress.waitingRecheck(1, 2, 60_000, System.currentTimeMillis());
                break;
            case "judging":
                update = progress.judging();
                break;
            case "ok":
                update = LiveUpdate.finished(LiveUpdate.Tone.OK, "评论正常显示", "“示例评论”", "正常");
                break;
            case "pending":
                update = LiveUpdate.finished(LiveUpdate.Tone.PENDING, "评论还没公开", "“示例评论”", "待公开");
                break;
            case "bad":
                update = LiveUpdate.finished(LiveUpdate.Tone.BAD, "评论仅自己可见", "“示例评论”", "被屏蔽");
                channel = NotificationService.CHANNEL_BACKGROUND_TASK_RESULT;
                break;
            default:
                manager.cancel(ID);
                return;
        }
        PendingIntent open = PendingIntent.getActivity(context, 0,
                new Intent(context, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        NotificationCompat.Builder builder = new LiveUpdateNotifier(context).builder(channel, update, open)
                .addAction(0, update.cancelable ? "取消检查" : "知道了", open);
        Notification notification = builder.build();
        manager.notify(ID, notification);
        Log.i("BiliAntifraud", "event=live_probe stage=" + stage
                + " can_promote=" + LiveUpdateNotifier.canPromote(context));
    }
}
