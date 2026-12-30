package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.HistoryCommentActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentMonitoringTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/** 监控一条评论，直到状态变化或到时间 */
public final class LiveMonitor extends LiveJob implements CommentMonitoringTask.EventHandler {
    /** 刚检查完时先显示一会检查结论，再显示倒计时 */
    private static final long VERDICT_MS = 8_000;

    private final HistoryComment comment;
    private final boolean wasPending;
    private final boolean afterCheck;
    private final MonitorProgress progress;
    private final CommentMonitoringTask task;

    /** @param afterCheck 是否刚检查完，接着用检查的通知 */
    public LiveMonitor(Context context, HistoryComment comment, int minutes, int notificationId,
                       boolean afterCheck, Host host) {
        super(context, comment.rpid, notificationId, host);
        this.comment = comment;
        this.wasPending = RecheckPolicy.isPending(comment);
        this.afterCheck = afterCheck;
        long now = System.currentTimeMillis();
        this.progress = new MonitorProgress(comment.omitCommentText(60), wasPending, minutes, now);
        this.task = new CommentMonitoringTask(context, comment, minutes, this);
        prepare(afterCheck ? progress.started() : progress.waiting(now));
    }

    @Override
    public void start() {
        Log.i("BiliAntifraud", "event=monitor_started rpid=" + rpid + " state=" + comment.lastState
                + " minutes=" + task.timeoutMinute);
        task.execute();
        if (afterCheck) {
            new Handler(Looper.getMainLooper()).postDelayed(this::showWaiting, VERDICT_MS);
        }
    }

    @Override
    public void cancel() {
        Log.i("BiliAntifraud", "event=monitor_canceled rpid=" + rpid);
        task.cancel();
        finishCanceled();
    }

    @Override
    protected String cancelLabel() {
        return "停止监控";
    }

    @Override
    protected PendingIntent openProgress() {
        Intent intent = new Intent(context, HistoryCommentActivity.class)
                .setAction(Intent.ACTION_VIEW)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                //历史记录定位评论（搜索）
                .putExtra("search", "[rpid]:" + rpid);
        return PendingIntent.getActivity(context, notificationId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private void showWaiting() {
        show(progress.waiting(System.currentTimeMillis()));
    }

    @Override
    public void onStartCheck() {
        showWaiting();
    }

    @Override
    public void onStateNotChange() {
        show(progress.checked(System.currentTimeMillis()));
    }

    @Override
    public void onStateChange(HistoryComment historyComment, int minute) {
        //要传新的状态，否则详情面板会以为之后又变化了
        finish(CheckReport.changed(historyComment, wasPending, minute), historyComment);
    }

    @Override
    public void onTimeout(HistoryComment historyComment, int minute) {
        finish(CheckReport.notChanged(historyComment, minute), historyComment);
    }

    @Override
    public void onAreaDead(HistoryComment comment) {
        finish(CheckReport.areaDead(comment), comment);
    }

    @Override
    public void onRootDead(HistoryComment comment) {
        finish(CheckReport.rootDead(comment), comment);
    }

    @Override
    public void onNoAccount(long uid) {
        finish(CheckReport.monitorStopped(CheckReport.accountNotFound(uid)), comment);
    }

    @Override
    public void onError(Throwable th) {
        Log.w("BiliAntifraud", "event=monitor_failed rpid=" + rpid, th);
        finish(CheckReport.monitorStopped(CheckReport.error(th)), comment);
    }

    @Override
    public void onComplete() {
        //取消时已经结束过了
        finishCanceled();
    }

    private void finish(CheckReport report, HistoryComment comment) {
        Log.i("BiliAntifraud", "event=monitor_finished rpid=" + rpid + " result=" + report.title);
        //用户可能已经离开很久了，好消息也不能过一会就消失
        finish(report, comment, "“" + comment.omitCommentText(60) + "”",
                report.tone == LiveUpdate.Tone.BAD ? Alert.STAY : Alert.BRIEF_AND_KEEP);
    }
}
