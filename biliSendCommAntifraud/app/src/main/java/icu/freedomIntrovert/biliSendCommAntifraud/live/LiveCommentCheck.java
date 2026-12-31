package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.ArrayList;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/** 检查一条评论，不打断正在用的应用。还没公开的会接着监控 */
public final class LiveCommentCheck extends LiveJob implements CommentCheckTask.EventHandler {
    /** 倒计时由系统走，这里只更新进度条，太频繁会被系统丢弃 */
    private static final long PROGRESS_INTERVAL_MS = 1_000;

    private final Comment comment;
    private final CheckProgress progress;
    private final ArrayList<String> clientCookies;
    private CommentCheckTask task;
    private boolean retried = false;
    private long lastProgressAt;

    /** @param waitMs 检查前等待多久，见 {@link CommentCheckTask} */
    public LiveCommentCheck(Context context, Comment comment, long waitMs,
                            @Nullable ArrayList<String> clientCookies, int notificationId, Host host) {
        super(context, comment.rpid, notificationId, host);
        this.comment = comment;
        this.progress = new CheckProgress(comment.omitCommentText(60));
        this.clientCookies = clientCookies;
        this.task = new CommentCheckTask(context, comment, waitMs, clientCookies, this);
        prepare(progress.preparing());
    }

    @Override
    public void start() {
        Log.i("BiliAntifraud", "event=check_started mode=live rpid=" + rpid
                + " oid=" + comment.commentArea.oid + " type=" + comment.commentArea.type);
        task.execute();
    }

    /** 只在等待期间有效，评论仍留在待检查列表 */
    @Override
    public void cancel() {
        task.cancelCheck();
    }

    @Override
    protected String cancelLabel() {
        return "取消检查";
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
            lastProgressAt = SystemClock.elapsedRealtime();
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
        Log.i("BiliAntifraud", "event=check_finished mode=live rpid=" + rpid + " state=" + historyComment.lastState);
        if (host.continueMonitoring(this, historyComment)) {
            handOver();
            toastIfInForeground("评论还没公开，已开始监控");
            return;
        }
        boolean monitoring = RecheckPolicy.isPending(historyComment) && host.isMonitoring(rpid);
        CheckReport report = CheckReport.of(historyComment, monitoring);
        finish(report, historyComment, "“" + comment.omitCommentText(60) + "”",
                monitoring || report.tone == LiveUpdate.Tone.OK ? Alert.BRIEF : Alert.STAY);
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
        if (th instanceof IOException && !retried && !isFinished()) {
            retried = true;
            Log.w("BiliAntifraud", "event=check_retry mode=live rpid=" + rpid + " error=" + th.getClass().getSimpleName());
            task = new CommentCheckTask(context, comment, 0, clientCookies, this);
            task.execute();
            return;
        }
        fail(CheckReport.error(th));
    }

    /** 每次正常结束都会调用，没有得出结论就是在等待期间被取消了 */
    @Override
    public void onComplete() {
        if (!isFinished()) {
            Log.i("BiliAntifraud", "event=check_canceled mode=live rpid=" + rpid);
            Toast.makeText(context, "已取消，可在待检查评论列表继续检查", Toast.LENGTH_SHORT).show();
            finishQuietly();
        }
    }

    private void fail(CheckReport report) {
        Log.w("BiliAntifraud", "event=check_failed mode=live rpid=" + rpid + " reason=" + report.title);
        finish(report, null, report.message, Alert.STAY);
    }
}
