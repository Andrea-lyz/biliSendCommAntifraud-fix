package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import android.app.Activity;
import android.content.Context;
import android.os.SystemClock;
import android.widget.Toast;

import androidx.annotation.Nullable;

import java.io.IOException;
import java.util.Arrays;
import java.util.HashSet;

import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentManipulator;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.xposed.XB;

public class ReviewCommentStatusTask extends CommentOperateTask<ReviewCommentStatusTask.EventHandler> {
    HistoryComment[] historyComments;
    EventHandler handler;
    Account specifyAccount;
    long interval;
    /** 批量复查。只查一条时遇到风控直接报错，不暂停等待 */
    private final boolean batch;
    private boolean check = true;
    private int lastStartedIndex = -1;
    public final Context context;

    public ReviewCommentStatusTask(Context context, HistoryComment[] historyComments, @Nullable Account account, EventHandler handle) {
        this(context, historyComments, account, 0, false, handle);
    }

    public ReviewCommentStatusTask(Context context, HistoryComment[] historyComments, @Nullable Account account, long interval, EventHandler handle) {
        this(context, historyComments, account, interval, true, handle);
    }

    private ReviewCommentStatusTask(Context context, HistoryComment[] historyComments, @Nullable Account account, long interval, boolean batch, EventHandler handle) {
        super(handle, context);
        this.batch = batch;
        this.historyComments = historyComments;
        this.specifyAccount = account;
        this.interval = interval;
        this.context = context;
    }

    @Override
    protected void onStart(EventHandler handler) throws Throwable {
        this.handler = handler;
        //检查所有评论的UID是否有对应的账号对象、cookie是否失效
        if (!checkAccounts()) {
            return;
        }
        if (historyComments.length < 1) {
            return;
        }

        if (!batch) {
            for (int i = 0; i < historyComments.length; i++) {
                checkOne(historyComments[i], i);
            }
            return;
        }
        BatchRunner.run(historyComments.length, interval, index -> checkOne(historyComments[index], index),
                this::waitUnlessCancelled, Clock.REAL, new BatchRunner.Listener() {
                    @Override
                    public void onPause(int index, int remainingSeconds) {
                        handler.onRiskControlPause(index, remainingSeconds);
                    }

                    @Override
                    public void onResume(int index) {
                        handler.onRiskControlResume(index);
                    }
                });
    }

    /** @return false为等待期间被取消 */
    private synchronized boolean waitUnlessCancelled(long ms) throws InterruptedException {
        long end = SystemClock.elapsedRealtime() + ms;
        while (check) {
            long left = end - SystemClock.elapsedRealtime();
            if (left <= 0) {
                return true;
            }
            wait(left);
        }
        return false;
    }

    private boolean checkAccounts() throws IOException {
        if (specifyAccount != null) {
            boolean notFailed = AccountManger.checkCookieNotFailed(specifyAccount);
            if (!notFailed) {
                handler.onCookieFailed(specifyAccount);
            }
            return notFailed;
        }
        HashSet<Account> accounts = new HashSet<>();
        for (HistoryComment historyComment : historyComments) {
            Account account = accountManger.getAccount(historyComment.uid);
            if (account == null) {
                handler.onNoAccount(historyComment.uid);
                return false;
            }
            accounts.add(account);
        }
        for (Account account : accounts) {
            if (!AccountManger.checkCookieNotFailed(account)) {
                handler.onCookieFailed(account);
                return false;
            }
        }
        return true;
    }

    public void checkOne(HistoryComment historyComment, int index) throws IOException, BiliBiliApiException {
        //如果指定账号
        Account account = specifyAccount;
        if (account == null) {
            account = accountManger.getAccount(historyComment.uid);
        }
        //被风控拦截或断网后重试的还是同一条
        if (index != lastStartedIndex) {
            lastStartedIndex = index;
            handler.onStartCheck(historyComment, index);
        }
        if (historyComment.root != 0) {
            try {
                HistoryComment checkedComment = commentManipulator.recheckReplyCommentState(historyComment, account);
                if (checkedComment == null) {
                    handler.onAreaDead(historyComment, index);
                } else {
                    result(checkedComment, index);
                }
            } catch (CommentManipulator.RootCommentDeadException e) {
                handler.onRootCommentFailed(historyComment, index);
            }
            return;
        }
        //根评论的检查
        HistoryComment checkedComment = commentManipulator.recheckRootCommentStateByFast(historyComment, account);
        if (checkedComment == null) {
            handler.onAreaDead(historyComment, index);
        } else {
            result(checkedComment, index);
        }
    }

    private void result(HistoryComment historyComment, int index) {
        updateHistoryComment(historyComment);
        handler.onCheckResult(historyComment, index);
    }

    public synchronized void breakRun() {
        check = false;
        notifyAll();
    }

    public synchronized HistoryComment[] getResults() {
        if (!isComplete()) {
            throw new IllegalStateException("Need to be called when the execution is completed");
        }
        return historyComments;
    }

    public interface EventHandler extends BaseEventHandler {
        void onCookieFailed(Account account);

        void onNoAccount(long uid);

        //评论区失效，暂不改变评论状态
        default void onStartCheck(HistoryComment checkingComment, int index) {
        }

        ;

        /** 批量复查时被风控拦截，每秒通知一次剩余时间 */
        default void onRiskControlPause(int index, int remainingSeconds) {
        }

        default void onRiskControlResume(int index) {
        }

        void onAreaDead(HistoryComment historyComment, int index);

        //根评论被删除或shadowBan，
        void onRootCommentFailed(HistoryComment historyComment, int index);

        void onCheckResult(HistoryComment historyComment, int index);
    }
}
