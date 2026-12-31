package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.ActivityManager;
import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.CheckResultActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.CommentMonitoringService;
import icu.freedomIntrovert.biliSendCommAntifraud.Config;
import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/**
 * 在 {@link CommentMonitoringService} 里对一条评论进行的任务，进度显示在一条通知上，结束后换成结论的通知。
 * 能用实时通知（流体云）就用，否则是普通通知。都在主线程调用
 */
public abstract class LiveJob {
    public interface Host {
        void onProgress(LiveJob job);

        /** 是否正在监控该评论 */
        boolean isMonitoring(long rpid);

        /**
         * 评论还没公开时尝试转为监控，接着用这个任务的通知
         *
         * @return 是否已转为监控，是则这个任务不用再发结论
         */
        boolean continueMonitoring(LiveJob job, HistoryComment comment);

        /** 任务结束或被取消，要移除进度通知。有结论的话已经另外发出了 */
        void onFinished(LiveJob job);
    }

    /** 怎么用流体云显示结论。不能用流体云时都是普通通知 */
    protected enum Alert {
        /** 显示一会就消失，用于不需要处理的结论 */
        BRIEF,
        /**
         * 显示一会就消失，并在通知栏留一条普通通知。用于用户可能已经离开的情况。
         * 不能只发普通通知，因为ColorOS默认不允许应用弹出横幅，只会多一个图标
         */
        BRIEF_AND_KEEP,
        /** 一直显示到用户处理 */
        STAY
    }

    public final int notificationId;
    public final long rpid;
    protected final Context context;
    /** 应用内的任务在服务启动前为null */
    @Nullable
    protected Host host;
    private final boolean live;
    private final LiveUpdateNotifier notifier;
    private Notification notification;
    private boolean finished = false;

    protected LiveJob(Context context, long rpid, int notificationId, @Nullable Host host) {
        this.context = context;
        this.rpid = rpid;
        this.notificationId = notificationId;
        this.host = host;
        this.live = isAvailable(context);
        this.notifier = new LiveUpdateNotifier(context, live);
    }

    /** 用户开启了此功能，且系统允许显示为实时更新。否则进度只会静默地躺在通知栏 */
    public static boolean isAvailable(Context context) {
        return Config.getInstance(context).getLiveUpdateEnable()
                && NotificationService.checkNotificationPermission(context)
                && LiveUpdateNotifier.canPromote(context);
    }

    public abstract void start();

    /** 用户在通知上点了取消 */
    public abstract void cancel();

    /** 取消按钮的文字 */
    protected abstract String cancelLabel();

    /** 点击进度通知时打开的页面 */
    @Nullable
    protected PendingIntent openProgress() {
        return null;
    }

    /** 点击结论时打开的页面 */
    protected Intent openResult(int notificationId, CheckReport report, @Nullable HistoryComment comment) {
        return CheckResultActivity.newIntent(context, notificationId, report, comment);
    }

    /** 结论已经发出 */
    protected void onResultPosted(int... notificationIds) {
    }

    /** 当前进度的通知 */
    public final Notification getNotification() {
        return notification;
    }

    protected final boolean isFinished() {
        return finished;
    }

    /** 更新进度的内容，但先不显示 */
    protected final void prepare(LiveUpdate update) {
        NotificationCompat.Builder builder = notifier.progress(update, openProgress());
        if (update.cancelable) {
            //各任务的请求码不同，否则后创建的会覆盖先创建的，取消错对象
            builder.addAction(0, cancelLabel(), PendingIntent.getService(context, notificationId,
                    CommentMonitoringService.cancelIntent(context, notificationId),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        notification = builder.build();
    }

    protected final void show(LiveUpdate update) {
        if (!finished) {
            prepare(update);
            if (host != null) {
                host.onProgress(this);
            }
        }
    }

    /** 通知交给了别的任务，这个任务直接结束 */
    protected final void handOver() {
        finished = true;
    }

    /** 结束并移除进度通知，不发结论 */
    protected final void finishQuietly() {
        if (!finished) {
            finished = true;
            if (host != null) {
                host.onFinished(this);
            }
        }
    }

    /** 模块在前台时，系统会隐藏它的流体云，结论又可能一会就消失，所以要另外提示 */
    protected final void toastIfInForeground(String conclusion) {
        ActivityManager.RunningAppProcessInfo process = new ActivityManager.RunningAppProcessInfo();
        ActivityManager.getMyMemoryState(process);
        //只有前台服务时是IMPORTANCE_FOREGROUND_SERVICE
        if (process.importance == ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND) {
            Toast.makeText(context, conclusion, Toast.LENGTH_LONG).show();
        }
    }

    /** @param comment 没有得出评论状态时为null */
    protected final void finish(CheckReport report, @Nullable HistoryComment comment, String text, Alert alert) {
        if (finished) {
            return;
        }
        finished = true;
        NotificationManager manager = context.getSystemService(NotificationManager.class);
        LiveUpdate update = LiveUpdate.finished(report.tone, report.title, text, report.shortText);
        //不能用进度通知的ID：服务退出前台时，系统会把那条通知的旧内容重新发一遍，可能盖掉结论
        int resultId = NotificationService.getInstance(context).createNewId();
        //打开详情时要收起的通知，流体云上的那条会自己消失
        int keptId = live && alert == Alert.BRIEF_AND_KEEP
                ? NotificationService.getInstance(context).createNewId() : resultId;
        PendingIntent open = PendingIntent.getActivity(context, keptId, openResult(keptId, report, comment),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        if (live) {
            manager.notify(resultId, alert == Alert.STAY
                    ? notifier.stayingResult(update, open, LiveNotificationReceiver.dismissIntent(context, resultId))
                    : notifier.briefResult(update, open));
        }
        if (!live || keptId != resultId) {
            manager.notify(keptId, notifier.plainResult(update, open));
        }
        toastIfInForeground(report.brief());
        onResultPosted(resultId, keptId);
        if (host != null) {
            host.onFinished(this);
        }
    }
}
