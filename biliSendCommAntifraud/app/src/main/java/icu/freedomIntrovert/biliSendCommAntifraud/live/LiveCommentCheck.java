package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;

import java.io.IOException;
import java.util.ArrayList;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.CheckResultActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.CommentMonitoringService;
import icu.freedomIntrovert.biliSendCommAntifraud.Config;
import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/** 在后台服务里检查一条评论，进度和结论都显示为实时通知（流体云），不打断正在用的应用 */
public final class LiveCommentCheck implements CommentCheckTask.EventHandler {
    /** 评论正常等不需要处理的结论，显示一会就自动消失 */
    private static final long BRIEF_RESULT_MS = 8_000;
    /** 倒计时由系统走，这里只更新进度条，太频繁会被系统丢弃 */
    private static final long PROGRESS_INTERVAL_MS = 1_000;

    public interface Host {
        void onProgress(LiveCommentCheck check);

        /**
         * 评论还没公开时尝试自动转为后台监控
         *
         * @return 是否已开始监控
         */
        boolean monitorUntilSettled(HistoryComment comment);

        /**
         * 检查结束，不会再更新进度
         *
         * @param canceled 是否被取消，是则没有结论，要移除进度通知
         * @return 结论应该用的通知ID
         */
        int onFinished(LiveCommentCheck check, boolean canceled);
    }

    public final int notificationId;
    private final Context context;
    private final Comment comment;
    private final Host host;
    private final LiveUpdateNotifier notifier;
    private final CheckProgress progress;
    private final ArrayList<String> clientCookies;
    private CommentCheckTask task;
    private boolean retried = false;
    private Notification notification;
    private long lastProgressAt;
    private boolean finished = false;

    public LiveCommentCheck(Context context, Comment comment, boolean needWait,
                            @Nullable ArrayList<String> clientCookies, int notificationId, Host host) {
        this.context = context;
        this.comment = comment;
        this.notificationId = notificationId;
        this.host = host;
        this.notifier = new LiveUpdateNotifier(context);
        this.progress = new CheckProgress(comment.omitCommentText(60));
        this.clientCookies = clientCookies;
        this.task = new CommentCheckTask(context, comment, needWait, clientCookies, this);
        this.notification = build(progress.preparing());
    }

    /** 用户开启了此功能，且系统允许显示为实时更新。否则通知只会静默地躺在通知栏，不如用弹窗 */
    public static boolean isAvailable(Context context) {
        return Config.getInstance(context).getLiveUpdateEnable()
                && NotificationService.checkNotificationPermission(context)
                && LiveUpdateNotifier.canPromote(context);
    }

    public long getRpid() {
        return comment.rpid;
    }

    /** 当前进度的通知 */
    public Notification getNotification() {
        return notification;
    }

    public void start() {
        Log.i("BiliAntifraud", "event=check_started mode=live rpid=" + comment.rpid
                + " oid=" + comment.commentArea.oid + " type=" + comment.commentArea.type);
        task.execute();
    }

    /** 只在等待期间有效，评论仍留在待检查列表 */
    public void cancel() {
        task.cancelCheck();
    }

    @Override
    public void onGettingClientAccount() {
        show(progress.preparing());
    }

    @Override
    public void onStartWait(long totalMs) {
        show(progress.waiting(totalMs, false, System.currentTimeMillis()));
    }

    @Override
    public void onStartWaitHasPicture(long totalCommWaitMs, long totalPicWaitMs, long totalMs) {
        show(progress.waiting(totalMs, true, System.currentTimeMillis()));
    }

    @Override
    public void onStartWaitRecheck(int times, int maxTimes, long totalMs) {
        show(progress.waitingRecheck(times, maxTimes, totalMs, System.currentTimeMillis()));
    }

    @Override
    public void onWaitProgress(long remainingMs, long currentMs) {
        if (SystemClock.elapsedRealtime() - lastProgressAt >= PROGRESS_INTERVAL_MS) {
            show(progress.waited(currentMs));
        }
    }

    @Override
    public void onSavingPictures(int total, int index, Comment.PictureInfo pictureInfo) {
        show(progress.savingPictures(total, index));
    }

    @Override
    public void onStartCheck() {
        show(progress.checking());
    }

    @Override
    public void onCommentNotFound() {
        show(progress.judging());
    }

    @Override
    public void onResult(HistoryComment historyComment) {
        Log.i("BiliAntifraud", "event=check_finished mode=live rpid=" + historyComment.rpid
                + " state=" + historyComment.lastState);
        boolean monitoring = host.monitorUntilSettled(historyComment);
        CheckReport report = CheckReport.of(historyComment, monitoring);
        finish(report, historyComment, monitoring || report.tone == LiveUpdate.Tone.OK);
    }

    @Override
    public void onClientCookieInvalid(String cookie) {
        fail(CheckReport.clientCookieInvalid());
    }

    @Override
    public void onLocalAccountCookieFailed(Account account) {
        fail(CheckReport.accountCookieExpired(account.uname, account.uid));
    }

    @Override
    public void onClientCookieUidNoMatch(long commentUid, long cookieUid) {
        fail(CheckReport.cookieUidMismatch(commentUid, cookieUid));
    }

    @Override
    public void onNoAccountAndClientCookie(long uid) {
        fail(CheckReport.accountNotFound(uid));
    }

    @Override
    public void onError(Throwable th) {
        //手机负载高时，ColorOS会暂时冻结后台应用，前台服务也不例外。正在进行的请求会在解冻后超时，所以重试一次
        if (th instanceof IOException && !retried && !finished) {
            retried = true;
            Log.w("BiliAntifraud", "event=check_retry mode=live rpid=" + comment.rpid + " error=" + th.getClass().getSimpleName());
            task = new CommentCheckTask(context, comment, false, clientCookies, this);
            task.execute();
            return;
        }
        fail(CheckReport.error(th));
    }

    /** 每次正常结束都会调用，没有得出结论就是在等待期间被取消了 */
    @Override
    public void onComplete() {
        if (!finished) {
            finished = true;
            Log.i("BiliAntifraud", "event=check_canceled mode=live rpid=" + comment.rpid);
            Toast.makeText(context, "已取消，可在待检查评论列表继续检查", Toast.LENGTH_SHORT).show();
            host.onFinished(this, true);
        }
    }

    private void fail(CheckReport report) {
        Log.w("BiliAntifraud", "event=check_failed mode=live rpid=" + comment.rpid + " reason=" + report.title);
        finish(report, null, false);
    }

    private void finish(CheckReport report, @Nullable HistoryComment result, boolean brief) {
        if (finished) {
            return;
        }
        finished = true;
        int resultId = host.onFinished(this, false);
        PendingIntent open = PendingIntent.getActivity(context, resultId,
                CheckResultActivity.newIntent(context, resultId, report, result),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        LiveUpdate update = LiveUpdate.finished(report.tone, report.title,
                result == null ? report.message : "“" + comment.omitCommentText(60) + "”", report.shortText);
        NotificationCompat.Builder builder = notifier.builder(brief ? NotificationService.CHANNEL_LIVE_PROGRESS
                        : NotificationService.CHANNEL_BACKGROUND_TASK_RESULT, update, open)
                .setAutoCancel(true)
                .addAction(0, "查看详情", open);
        if (brief) {
            builder.setTimeoutAfter(BRIEF_RESULT_MS);
        } else {
            builder.addAction(0, "知道了", LiveNotificationReceiver.dismissIntent(context, resultId));
        }
        context.getSystemService(NotificationManager.class).notify(resultId, builder.build());
    }

    private void show(LiveUpdate update) {
        if (finished) {
            return;
        }
        lastProgressAt = SystemClock.elapsedRealtime();
        notification = build(update);
        host.onProgress(this);
    }

    private Notification build(LiveUpdate update) {
        NotificationCompat.Builder builder = notifier.builder(NotificationService.CHANNEL_LIVE_PROGRESS, update, null);
        if (update.cancelable) {
            Intent cancel = new Intent(context, CommentMonitoringService.class)
                    .setAction(CommentMonitoringService.ACTION_CANCEL_CHECK)
                    .putExtra("notification_id", notificationId);
            builder.addAction(0, "取消检查", PendingIntent.getService(context, notificationId, cancel,
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE));
        }
        return builder.build();
    }
}
