package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.Button;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Function;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.R;
import icu.freedomIntrovert.biliSendCommAntifraud.TaskReports;
import icu.freedomIntrovert.biliSendCommAntifraud.VoidDialogInterfaceOnClickListener;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.AreaMartialLawCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.BannedOnlyInThisAreaCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentOperateTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.OriginalCommentState;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveTask;
import icu.freedomIntrovert.biliSendCommAntifraud.live.TestCommentProgress;
import icu.freedomIntrovert.biliSendCommAntifraud.view.ProgressBarDialog;

public class CheckCommentAreaDialog {
    Context context;
    AccountManger accountManger;
    /** 历史记录有变化时刷新界面 */
    private Runnable onHistoryChanged = () -> {};

    public CheckCommentAreaDialog(Context context) {
        this.context = context;
        accountManger = AccountManger.getInstance(context);
    }

    public void show(Comment comment, Runnable onHistoryChanged) {
        this.onHistoryChanged = onHistoryChanged;
        show(comment);
    }

    public void show(Comment comment){
        Account[] accounts = accountManger.getAccounts().toArray(new Account[0]);
        String[] accountDescriptions = new String[accounts.length];
        AtomicInteger selected = new AtomicInteger();
        for (int i = 0; i < accounts.length; i++) {
            if (accounts[i] == accountManger.getAccount(comment.uid)){
                selected.set(i);
                accountDescriptions[i] = accounts[i].toString() + " [当前]";
            } else {
                accountDescriptions[i] = accounts[i].toString();
            }
        }
        new AlertDialog.Builder(context)
                .setTitle("戒严检查：选择发送测试评论的账号")
                .setSingleChoiceItems(accountDescriptions, selected.get(),
                        (dialog, which) -> selected.set(which))
                .setPositiveButton(R.string.ok, (dialog, which) ->
                        checkML(comment,accounts[selected.get()]))
                .setNegativeButton(R.string.cancel, new VoidDialogInterfaceOnClickListener())
                .show();
    }

    private void checkML(Comment comment, Account account) {
        checkML(comment, account, handler -> new AreaMartialLawCheckTask(context, account, comment, handler));
    }

    void checkML(Comment comment, Account account,
                 Function<AreaMartialLawCheckTask.EventHandler, CommentOperateTask<?>> taskFactory) {
        TestCommentProgress progress = new TestCommentProgress("戒严检查", comment.omitCommentText(60));
        AtomicReference<LiveTask> live = new AtomicReference<>();
        ProgressBarDialog dialog = new ProgressBarDialog.Builder(context)
                .setTitle("戒严检查")
                .setMessage("等待检查")
                .setIndeterminate(true)
                .setCancelable(false)
                .setNegativeButton("停止等待", null)
                .show();
        CommentOperateTask<?> task = taskFactory.apply(new AreaMartialLawCheckTask.EventHandler() {
            @Override
            public void onTestCommentSent(String testComment, int maxProgress) {
                dialog.setMessage(String.format("已发送测试评论『%s』到当前评论区，等待%sms后检查",testComment,maxProgress));
                dialog.setMax(maxProgress);
                dialog.setIndeterminate(false);
                live.get().update(progress.waiting("稍后检查测试评论", maxProgress, System.currentTimeMillis()));
            }

            @Override
            public void onWaitProgress(int progress) {
                dialog.setProgress(progress);
            }

            @Override
            public void onStartCheck() {
                dialog.setMessage("检查评论中");
                live.get().update(progress.checking());
            }

            @Override
            public void onWaitPublish(int waitedSeconds, int maxSeconds) {
                dialog.setMessage(waitPublishMessage(waitedSeconds, maxSeconds));
                dialog.setIndeterminate(false);
                dialog.setMax(maxSeconds);
                dialog.setProgress(waitedSeconds);
                live.get().update(progress.waitingPublish(waitedSeconds, maxSeconds, System.currentTimeMillis()));
            }

            @Override
            public void onUndetermined(boolean stoppedByUser) {
                finishUndetermined(live.get(), stoppedByUser);
                dialog.dismiss();
                if (DialogUtil.canShow(context)) {
                    DialogUtil.dialogMessage(context, "评论区检查结果", undeterminedMessage(stoppedByUser));
                }
            }

            @Override
            public void onAreaOk() {
                //评论本身正常或还没公开时，没有必要检查是否仅在此评论区被ban
                boolean canContinue = RecheckPolicy.isKnownHidden(comment);
                CheckReport report = TaskReports.areaNotMartialLaw(canContinue);
                live.get().finish(report);
                dialog.dismiss();
                onHistoryChanged.run();
                if (!DialogUtil.canShow(context)) {
                    return;
                }
                if (!canContinue) {
                    DialogUtil.dialogMessage(context, "评论区检查结果", report.message);
                    return;
                }
                new AlertDialog.Builder(context)
                        .setTitle("评论区检查结果")
                        .setMessage("评论区没有戒严，是否继续检查该评论是否仅在此评论区被ban？")
                        .setPositiveButton("检查", (dialog1, which) -> {
                            checkBannedOnlyInThisArea(comment,account);
                        })
                        .setNegativeButton("不了",null)
                        .show();
            }

            @Override
            public void onMartialLaw() {
                CheckReport report = TaskReports.areaMartialLaw();
                live.get().finish(report);
                dialog.dismiss();
                onHistoryChanged.run();
                if (DialogUtil.canShow(context)) {
                    DialogUtil.dialogMessage(context, "评论区检查结果", report.message);
                }
            }

            @Override
            public void onError(Throwable th) {
                live.get().finish(TaskReports.failed("戒严检查", CheckReport.error(th)));
                dialog.dismiss();
                if (DialogUtil.canShow(context)) {
                    DialogUtil.dialogError(context, th);
                }
            }
        });
        live.set(startLive(comment, progress, dialog.getButton(DialogInterface.BUTTON_NEGATIVE), task));
        task.execute();
    }

    private static String undeterminedMessage(boolean stoppedByUser) {
        return stoppedByUser ? "已停止检查，没有得出结论，测试评论不会保留" : TaskReports.undetermined().message;
    }

    private static void finishUndetermined(LiveTask live, boolean stoppedByUser) {
        if (stoppedByUser) {
            live.close();
        } else {
            live.finish(TaskReports.undetermined());
        }
    }

    private static String waitPublishMessage(int waitedSeconds, int maxSeconds) {
        return String.format("测试评论还未公开，继续等待……\n已等待%s秒，最多%s秒。B站现在通常要几分钟才公开新评论", waitedSeconds, maxSeconds);
    }

    /** 离开页面后用通知接着显示进度。对话框和通知上的停止按钮效果相同 */
    private LiveTask startLive(Comment comment, TestCommentProgress progress, Button stopButton, CommentOperateTask<?> task) {
        LiveTask live = LiveTask.start(context, comment.rpid, progress.working("正在准备", "准备中"), () -> {
            stopButton.setEnabled(false);
            task.requestStop();
        });
        stopButton.setOnClickListener(v -> live.cancel());
        return live;
    }

    private void checkBannedOnlyInThisArea(Comment comment, Account account) {
        checkBannedOnlyInThisArea(comment, handler -> new BannedOnlyInThisAreaCheckTask(context, comment, account, handler));
    }

    void checkBannedOnlyInThisArea(Comment comment,
                                   Function<BannedOnlyInThisAreaCheckTask.EventHandler, CommentOperateTask<?>> taskFactory) {
        TestCommentProgress progress = new TestCommentProgress("检查是否仅在此处被ban", comment.omitCommentText(60));
        AtomicReference<LiveTask> live = new AtomicReference<>();
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("检测评论是否仅在该评论区被ban")
                .setMessage("等待检查中……")
                .setCancelable(false)
                .setNegativeButton("停止等待", null)
                .show();
        CommentOperateTask<?> task = taskFactory.apply(new BannedOnlyInThisAreaCheckTask.EventHandler() {
            @Override
            public void onAccountCommentAreaNotSet(Account account) {
                live.get().close();
                dialog.dismiss();
                DialogUtil.dialogMessage(context,"错误","你的账号 "+account+"未设置评论区，请到账号管理设置评论区后回到历史评论记录来检查");
            }

            @Override
            public void onRecheckingOriginal() {
                dialog.setMessage("正在复查原评论……");
                live.get().update(progress.working("正在复查原评论", "复查中"));
            }

            @Override
            public void onOriginalNotHidden(OriginalCommentState state) {
                showResult(TaskReports.notHidden(state));
            }

            @Override
            public void onCommentSentToYourArea(CommentArea commentArea, int waitTime) {
                dialog.setMessage("已将评论发送至你的评论区：" + commentArea.sourceId+"\n等待"+waitTime+"ms后检查评论……");
                live.get().update(progress.waiting("稍后检查测试评论", waitTime, System.currentTimeMillis()));
            }

            @Override
            public void onStartCheck() {
                dialog.setMessage("检查中……");
                live.get().update(progress.checking());
            }

            @Override
            public void onWaitPublish(int waitedSeconds, int maxSeconds) {
                dialog.setMessage(waitPublishMessage(waitedSeconds, maxSeconds));
                live.get().update(progress.waitingPublish(waitedSeconds, maxSeconds, System.currentTimeMillis()));
            }

            @Override
            public void onUndetermined(boolean stoppedByUser) {
                finishUndetermined(live.get(), stoppedByUser);
                showResult(undeterminedMessage(stoppedByUser));
            }

            @Override
            public void thenOnlyBannedInThisArea() {
                showResult(TaskReports.bannedOnlyInThisArea());
            }

            @Override
            public void thenBannedInYourArea() {
                showResult(TaskReports.bannedElsewhereToo());
            }

            @Override
            public void onError(Throwable th) {
                live.get().finish(TaskReports.failed("检查", CheckReport.error(th)));
                dialog.dismiss();
                if (DialogUtil.canShow(context)) {
                    DialogUtil.dialogError(context, th);
                }
            }

            private void showResult(CheckReport report) {
                live.get().finish(report);
                showResult(report.message);
            }

            private void showResult(String message) {
                dialog.dismiss();
                onHistoryChanged.run();
                if (!DialogUtil.canShow(context)) {
                    return;
                }
                new AlertDialog.Builder(context)
                        .setTitle("检查结果")
                        .setMessage(message)
                        .setPositiveButton(R.string.ok, null)
                        .show();
            }
        });
        live.set(startLive(comment, progress, dialog.getButton(DialogInterface.BUTTON_NEGATIVE), task));
        task.execute();
    }
}
