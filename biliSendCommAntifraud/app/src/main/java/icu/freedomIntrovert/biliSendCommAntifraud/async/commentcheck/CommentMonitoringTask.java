package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import android.content.Context;
import android.os.SystemClock;
import android.util.Log;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentManipulator;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/** 每分钟检查一次评论，直到状态变化或到时间 */
public class CommentMonitoringTask extends CommentOperateTask<CommentMonitoringTask.EventHandler> {
    private static final long INTERVAL_MS = 60_000;
    /** 连续几次断网才停止。后台应用可能被系统暂时冻结或断网，偶尔失败很正常 */
    private static final int MAX_NETWORK_FAILURES = 3;

    public final HistoryComment comment;
    public final int timeoutMinute;
    private volatile boolean isCanceled = false;

    public CommentMonitoringTask(Context context, HistoryComment comment, int timeoutMinute, EventHandler handle) {
        super(handle, context);
        this.comment = comment;
        this.timeoutMinute = timeoutMinute;
    }

    @Override
    protected void onStart(EventHandler handler) throws Throwable {
        String lastState = comment.lastState;
        //按实际时间计算，进程被冻结过也不会超过监控时长
        long startAt = SystemClock.elapsedRealtime();
        long endAt = startAt + timeoutMinute * INTERVAL_MS;
        int networkFailures = 0;
        do {
            if (!waitUntil(Math.min(SystemClock.elapsedRealtime() + INTERVAL_MS, endAt))) {
                return;
            }
            handler.onStartCheck();
            Account account = accountManger.getAccount(comment.uid);
            if (account == null) {
                handler.onNoAccount(comment.uid);
                return;
            }
            HistoryComment checkedComment;
            try {
                checkedComment = comment.root == 0
                        ? commentManipulator.recheckRootCommentStateByFast(comment, account)
                        : commentManipulator.recheckReplyCommentState(comment, account);
            } catch (CommentManipulator.RootCommentDeadException e) {
                handler.onRootDead(comment);
                return;
            } catch (IOException e) {
                networkFailures++;
                Log.w("BiliAntifraud", "event=monitor_network_error rpid=" + comment.rpid + " times=" + networkFailures, e);
                if (networkFailures >= MAX_NETWORK_FAILURES || SystemClock.elapsedRealtime() >= endAt) {
                    throw e;
                }
                continue;
            }
            networkFailures = 0;
            if (checkedComment == null) {
                handler.onAreaDead(comment);
                return;
            }
            updateHistoryComment(checkedComment);
            if (!checkedComment.lastState.equals(lastState)) {
                handler.onStateChange(checkedComment, minutesSince(startAt));
                return;
            }
            handler.onStateNotChange();
        } while (SystemClock.elapsedRealtime() < endAt);
        handler.onTimeout(comment, timeoutMinute);
    }

    /** @return false为被取消 */
    @SuppressWarnings("BusyWait")
    private boolean waitUntil(long time) throws InterruptedException {
        long remaining;
        while ((remaining = time - SystemClock.elapsedRealtime()) > 0) {
            Thread.sleep(Math.min(remaining, 1000));
            if (isCanceled) {
                return false;
            }
        }
        return !isCanceled;
    }

    private static int minutesSince(long startAt) {
        return Math.round((SystemClock.elapsedRealtime() - startAt) / (float) INTERVAL_MS);
    }

    public void cancel() {
        isCanceled = true;
    }

    public interface EventHandler extends BaseEventHandler {
        void onNoAccount(long uid);

        void onTimeout(HistoryComment historyComment, int minute);

        void onStartCheck();

        void onStateNotChange();

        void onStateChange(HistoryComment historyComment, int minute);

        void onAreaDead(HistoryComment comment);

        void onRootDead(HistoryComment comment);
    }
}
