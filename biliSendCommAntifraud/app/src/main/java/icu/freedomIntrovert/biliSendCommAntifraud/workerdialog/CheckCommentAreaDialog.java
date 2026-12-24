package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.widget.Button;

import java.util.concurrent.atomic.AtomicInteger;

import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.R;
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

    private void checkML(Comment comment, Account account){
        ProgressBarDialog dialog = new ProgressBarDialog.Builder(context)
                .setTitle("戒严检查")
                .setMessage("等待检查")
                .setIndeterminate(true)
                .setCancelable(false)
                .setNegativeButton("停止等待", null)
                .show();
        AreaMartialLawCheckTask task = new AreaMartialLawCheckTask(context, account, comment, new AreaMartialLawCheckTask.EventHandler() {
            @Override
            public void onTestCommentSent(String testComment, int maxProgress) {
                dialog.setMessage(String.format("已发送测试评论『%s』到当前评论区，等待%sms后检查",testComment,maxProgress));
                dialog.setMax(maxProgress);
                dialog.setIndeterminate(false);
            }

            @Override
            public void onWaitProgress(int progress) {
                dialog.setProgress(progress);
            }

            @Override
            public void onStartCheck() {
                dialog.setMessage("检查评论中");
            }

            @Override
            public void onWaitPublish(int waitedSeconds, int maxSeconds) {
                dialog.setMessage(waitPublishMessage(waitedSeconds, maxSeconds));
                dialog.setIndeterminate(false);
                dialog.setMax(maxSeconds);
                dialog.setProgress(waitedSeconds);
            }

            @Override
            public void onUndetermined(boolean stoppedByUser) {
                dialog.dismiss();
                DialogUtil.dialogMessage(context, "评论区检查结果", undeterminedMessage(stoppedByUser));
            }

            @Override
            public void onAreaOk() {
                dialog.dismiss();
                onHistoryChanged.run();
                if (!RecheckPolicy.isKnownHidden(comment)) {
                    //评论本身正常或还没公开，没有必要检查是否仅在此评论区被ban
                    DialogUtil.dialogMessage(context, "评论区检查结果", "评论区没有戒严");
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
                dialog.dismiss();
                onHistoryChanged.run();
                DialogUtil.dialogMessage(context,"评论区检查结果","评论区被戒严（仅供参考，请考虑『账号-内容域』，建议使用多账号证明）");
            }

            @Override
            public void onError(Throwable th) {
                dialog.dismiss();
                DialogUtil.dialogError(context,th);
            }
        });
        onClickStop(dialog.getButton(DialogInterface.BUTTON_NEGATIVE), task);
        task.execute();
    }

    private static String undeterminedMessage(boolean stoppedByUser) {
        return stoppedByUser ? "已停止检查，没有得出结论，测试评论不会保留"
                : "测试评论一直没有公开，暂时无法判断（测试评论已删除）。" +
                "可能只是审核较慢，也可能是这个评论区要审核后才显示评论，请稍后再试";
    }

    private static String waitPublishMessage(int waitedSeconds, int maxSeconds) {
        return String.format("测试评论还未公开，继续等待……\n已等待%s秒，最多%s秒。B站现在通常要几分钟才公开新评论", waitedSeconds, maxSeconds);
    }

    private static void onClickStop(Button button, CommentOperateTask<?> task) {
        button.setOnClickListener(v -> {
            button.setEnabled(false);
            task.requestStop();
        });
    }

    private void checkBannedOnlyInThisArea(Comment comment, Account account){
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setTitle("检测评论是否仅在该评论区被ban")
                .setMessage("等待检查中……")
                .setCancelable(false)
                .setNegativeButton("停止等待", null)
                .show();
        BannedOnlyInThisAreaCheckTask task = new BannedOnlyInThisAreaCheckTask(context, comment, account, new BannedOnlyInThisAreaCheckTask.EventHandler() {
            @Override
            public void onAccountCommentAreaNotSet(Account account) {
                dialog.dismiss();
                DialogUtil.dialogMessage(context,"错误","你的账号 "+account+"未设置评论区，请到账号管理设置评论区后回到历史评论记录来检查");
            }

            @Override
            public void onRecheckingOriginal() {
                dialog.setMessage("正在复查原评论……");
            }

            @Override
            public void onOriginalNotHidden(OriginalCommentState state) {
                showResult(state.stopReason);
            }

            @Override
            public void onCommentSentToYourArea(CommentArea commentArea, int waitTime) {
                dialog.setMessage("已将评论发送至你的评论区：" + commentArea.sourceId+"\n等待"+waitTime+"ms后检查评论……");
            }

            @Override
            public void onStartCheck() {
                dialog.setMessage("检查中……");
            }

            @Override
            public void onWaitPublish(int waitedSeconds, int maxSeconds) {
                dialog.setMessage(waitPublishMessage(waitedSeconds, maxSeconds));
            }

            @Override
            public void onUndetermined(boolean stoppedByUser) {
                showResult(undeterminedMessage(stoppedByUser));
            }

            @Override
            public void thenOnlyBannedInThisArea() {
                showResult("该评论仅在此评论区被ban，因为发送在你的评论区能正常显示");
            }

            @Override
            public void thenBannedInYourArea() {
                showResult("该评论不仅在此评论区被ban，因为发送在你的评论区也不能正常显示");
            }

            @Override
            public void onError(Throwable th) {
                dialog.dismiss();
                DialogUtil.dialogError(context,th);
            }

            private void showResult(String message) {
                dialog.dismiss();
                onHistoryChanged.run();
                new AlertDialog.Builder(context)
                        .setTitle("检查结果")
                        .setMessage(message)
                        .setPositiveButton(R.string.ok, null)
                        .show();
            }
        });
        onClickStop(dialog.getButton(DialogInterface.BUTTON_NEGATIVE), task);
        task.execute();
    }
}
