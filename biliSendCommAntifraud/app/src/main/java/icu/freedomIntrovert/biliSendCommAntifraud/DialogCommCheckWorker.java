package icu.freedomIntrovert.biliSendCommAntifraud;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.util.Log;
import android.widget.Toast;

import java.util.ArrayList;

import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;
import icu.freedomIntrovert.biliSendCommAntifraud.view.ProgressBarDialog;
import icu.freedomIntrovert.biliSendCommAntifraud.workerdialog.CheckCommentAreaDialog;
import icu.freedomIntrovert.biliSendCommAntifraud.workerdialog.CommentActionsDialog;

public class DialogCommCheckWorker {
    private final Context context;

    public DialogCommCheckWorker(Context context) {
        this.context = context;
    }

    public void checkComment(Comment comment, boolean needWait, ArrayList<String> clientCookies, CheckCommentCallBack callback) {

        Log.i("BiliAntifraud", "event=check_started rpid=" + comment.rpid
                + " oid=" + comment.commentArea.oid + " type=" + comment.commentArea.type);

        ProgressBarDialog dialog = new ProgressBarDialog.Builder(context)
                .setIndeterminate(true)
                .setTitle("检查评论")
                .setMessage("等待检查评论……")
                .setCancelable(false)
                .setPositiveButton("后台等待", null)
                .show();

        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);

        CommentCheckTask task = new CommentCheckTask(context, comment,
                needWait ? CommentCheckTask.WAIT_BY_CONFIG : 0, clientCookies, new CommentCheckTask.EventHandler() {
            String waitMessage = "等待一段时间后检查评论，剩余 %s ms";

            @Override
            public void onGettingClientAccount() {
                dialog.setMessage("正在获取客户端cookie对应的账号……");
            }

            @Override
            public void onClientCookieInvalid(String cookie) {
                dialog.dismiss();
                showFailure(CheckReport.clientCookieInvalid(), callback);
            }

            @Override
            public void onLocalAccountCookieFailed(Account account) {
                dialog.dismiss();
                showFailure(CheckReport.accountCookieExpired(account.uname, account.uid), callback);
            }

            @Override
            public void onClientCookieUidNoMatch(long commentUid, long cookieUid) {
                dialog.dismiss();
                showFailure(CheckReport.cookieUidMismatch(commentUid, cookieUid), callback);
            }

            @Override
            public void onNoAccountAndClientCookie(long uid) {
                dialog.dismiss();
                showFailure(CheckReport.accountNotFound(uid), callback);
            }

            @Override
            public void onStartWait(long totalMs) {
                waitMessage = "等待" + totalMs + "ms后检查评论\n当前剩余：%s ms";
                dialog.setIndeterminate(false);
                dialog.setMax((int) totalMs);
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
            }

            @Override
            public void onStartWaitHasPicture(long totalCommWaitMs, long totalPicWaitMs, long totalMs) {
                waitMessage = "评论包含图片，等待" + totalCommWaitMs + "+" + totalPicWaitMs + "=" + totalMs + "ms后检查评论\n当前剩余：%s ms";
                dialog.setIndeterminate(false);
                dialog.setMax((int) totalMs);
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
            }

            @Override
            public void onStartWaitRecheck(int times, int maxTimes, long totalMs) {
                waitMessage = "无账号下暂未找到该评论，可能还未同步或审核完，稍后复核（" + times + "/" + maxTimes + "）\n当前剩余：%s ms";
                dialog.setIndeterminate(false);
                dialog.setMax((int) totalMs);
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(true);
            }

            @Override
            public void onWaitProgress(long remainingMs, long currentMs) {
                dialog.setMessage(String.format(waitMessage, remainingMs));
                dialog.setProgress((int) currentMs);
            }

            @Override
            public void onSavingPictures(int total, int index, Comment.PictureInfo pictureInfo) {
                dialog.setMessage("正在保存图片，进度：" + index + "/" + total);
                dialog.setMax(total);
                dialog.setProgress(index);
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
            }

            @Override
            public void onStartCheck() {
                //禁用后台等待按钮
                dialog.getButton(DialogInterface.BUTTON_POSITIVE).setEnabled(false);
                dialog.setIndeterminate(true);
                dialog.setMessage("正在检查评论...");
            }

            @Override
            public void onCommentNotFound() {
                dialog.setMessage("无账号下未找到该评论，判断状态中...");
            }

            @Override
            public void onResult(HistoryComment historyComment) {
                dialog.dismiss();
                callback.onResult(historyComment);
                Log.i("BiliAntifraud", "event=check_finished rpid=" + historyComment.rpid
                        + " state=" + historyComment.lastState);
                if (isHostGone()) {
                    toastInstead(CheckReport.of(historyComment, false));
                } else if (HistoryComment.STATE_NORMAL.equals(historyComment.lastState)) {
                    showCommentIsOkResult(historyComment, callback);
                } else {
                    showCommentBannedResult(historyComment, callback);
                }
            }

            @Override
            public void onError(Throwable th) {
                dialog.dismiss();
                Log.w("BiliAntifraud", "event=check_failed mode=dialog rpid=" + comment.rpid, th);
                if (isHostGone()) {
                    toastInstead(CheckReport.error(th));
                } else {
                    DialogUtil.dialogError(context, th, callback);
                }
            }
        });

        task.execute();

        //后台等待，等待完自动检查，结论显示在通知上
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (NotificationService.checkOrRequestNotificationPermission(context)) {
                task.cancelCheck();
                //服务从待检查列表里取评论，已经在里面的不受影响
                StatisticsDBOpenHelper.getInstance(context).insertPendingCheckComment(comment);
                CommentMonitoringService.startCheck(context, comment.rpid, task.getRemainingWaitTime(), clientCookies);
                dialog.dismiss();
                callback.onDismiss(dialog);
            }
        });
    }

    private void showCommentIsOkResult(HistoryComment comment, DialogInterface.OnDismissListener listener) {
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("检查结果")
                .setMessage("你的评论：“" + comment.comment + "”正常显示！")
                .setCancelable(false)
                .setOnDismissListener(listener)
                .setNeutralButton("监控此评论", null)
                .setPositiveButton("关闭", null)
                .show();
        dialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v -> CommentUtil.toMonitoringComment(context, comment));
    }


    private void showCommentBannedResult(HistoryComment comment, DialogInterface.OnDismissListener listener) {
        CheckReport report = CheckReport.of(comment, CommentUtil.autoMonitorUntilSettled(context, comment));
        AlertDialog resultDialog = new AlertDialog.Builder(context)
                .setTitle("检查结果")
                .setIcon(report.icon)
                .setMessage(report.message)
                .setOnDismissListener(listener)
                .setPositiveButton("关闭", new VoidDialogInterfaceOnClickListener())
                .setNeutralButton("戒严检查", null)
                .setNegativeButton("更多评论选项", null)
                .show();
        //检查评论区
        resultDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> new CheckCommentAreaDialog(context).show(comment));
        //更多评论选项
        resultDialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(v -> CommentActionsDialog.show(context, comment));
    }

    /** 检查期间用户可能已经离开，这时再弹窗会崩溃，还会中断同一进程里的监控 */
    private boolean isHostGone() {
        return context instanceof Activity
                && (((Activity) context).isFinishing() || ((Activity) context).isDestroyed());
    }

    /** 结果已经保存到历史记录，或者评论还在待检查列表里 */
    private void toastInstead(CheckReport report) {
        Toast.makeText(context.getApplicationContext(), "发评检查结果：" + report.title, Toast.LENGTH_LONG).show();
    }

    private void showFailure(CheckReport report, DialogInterface.OnDismissListener listener) {
        if (isHostGone()) {
            toastInstead(report);
            return;
        }
        new AlertDialog.Builder(context)
                .setTitle(report.title)
                .setMessage(report.message)
                .setPositiveButton(android.R.string.ok, null)
                .setOnDismissListener(listener)
                .show();
    }

    public interface CheckCommentCallBack extends DialogInterface.OnDismissListener {
        default void onResult(HistoryComment historyComment) {
        }
    }


}
