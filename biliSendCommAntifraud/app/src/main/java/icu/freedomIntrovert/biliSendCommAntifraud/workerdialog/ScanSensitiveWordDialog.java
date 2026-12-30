package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;

import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.TaskReports;
import icu.freedomIntrovert.biliSendCommAntifraud.R;
import icu.freedomIntrovert.biliSendCommAntifraud.VoidDialogInterfaceOnClickListener;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.OriginalCommentState;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentOperateTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.SensitiveScannerTask;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.SensitiveScanResult;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveTask;
import icu.freedomIntrovert.biliSendCommAntifraud.live.TestCommentProgress;

public class ScanSensitiveWordDialog {

    public static void show(Context context, Comment comment) {
        show(context, comment, null);
    }

    public static void show(Context context, Comment comment, @Nullable CallBack callBack) {
        if (comment.comment.length() < 8) {
            Toast.makeText(context, "您要扫描的评论太短！至少8个字符", Toast.LENGTH_LONG).show();
            return;
        }
        AtomicInteger selected = new AtomicInteger(0);
        DialogUtil.builder(context)
                .setTitle("请选择进行敏感扫描的评论区")
                .setSingleChoiceItems(new String[]{"自己的评论区",
                                "使用小号转发动态生成新评论区（用完删除转发）",
                                "当前评论区（不推荐，除非1,2选项全文通过且评论区未戒严）"},
                        0, (dialog, which) -> selected.set(which))
                .setNegativeButton(R.string.cancel, new VoidDialogInterfaceOnClickListener())
                .setPositiveButton(R.string.ok, (dialog, which) -> {
                    switch (selected.get()) {
                        case 0:
                            AccountManger accountManger = AccountManger.getInstance(context);
                            Account account = accountManger.getAccount(comment.uid);
                            if (account == null) {
                                Toast.makeText(context, "未找到该评论所属的用户UID：" + comment.uid, Toast.LENGTH_LONG).show();
                                return;
                            } else if (account.accountCommentArea == null) {
                                Toast.makeText(context, String.format("用户 %s（%s） 评论区未设置！请设置后回到历史评论来扫描", account.uname, account.uid), Toast.LENGTH_LONG).show();
                                return;
                            }
                            toScan(context, comment, null, account.accountCommentArea, callBack);
                            break;
                        case 1:
                            showSelectForwardAccountDialog(context, comment, callBack);
                            break;
                        case 2:
                            toScan(context, comment, null, comment.commentArea, callBack);
                    }
                }).show();
    }

    private static void showSelectForwardAccountDialog(Context context, Comment comment, CallBack callBack) {
        AccountSelectionDialog.show(context, "选择转发动态的账号", comment.uid, account ->
                toScan(context, comment, account, null, callBack));
    }

    private static void toScan(Context context, Comment comment, Account forwardDynamicAccount, CommentArea commentArea, CallBack callBack) {
        run(context, comment, callBack, eventHandler ->
                new SensitiveScannerTask(context, comment, forwardDynamicAccount, commentArea, eventHandler));
    }

    static void run(Context context, Comment comment, CallBack callBack,
                    Function<SensitiveScannerTask.EventHandler, CommentOperateTask<?>> taskFactory) {
        ScanEventHandler eventHandler = new ScanEventHandler(context, comment, callBack);
        CommentOperateTask<?> task = taskFactory.apply(eventHandler);
        eventHandler.live = LiveTask.start(context, comment.rpid, eventHandler.progress.working("正在准备", "准备中"), () -> {
            eventHandler.buttonStop.setEnabled(false);
            task.requestStop();
        });
        eventHandler.buttonStop.setOnClickListener(v -> eventHandler.live.cancel());
        task.execute();
    }

    private static class ScanEventHandler implements SensitiveScannerTask.EventHandler {
        private final AlertDialog dialog;
        private final Comment comment;
        private final String commentText;
        private final TextView txv_comment_content;
        private final ProgressBar pb_scanning_ssw;
        private final ProgressBar pb_wait;
        private final TextView txv_scanning_status;
        private final TextView txv_scanning_progress;
        Button buttonClose;
        final Button buttonStop;
        private final ForegroundColorSpan greenSpan;
        private final ForegroundColorSpan redSpan;
        private final ForegroundColorSpan yellowSpan;
        private final ForegroundColorSpan blueSpan;
        private final CallBack callBack;
        private final Context context;
        private final TestCommentProgress progress;
        /** 离开页面后接着显示进度 */
        private LiveTask live;
        private int step = 0;
        private SensitiveScanResult result;

        public ScanEventHandler(Context context, Comment comment, CallBack callBack) {
            this.comment = comment;
            this.callBack = callBack;
            this.context = context;
            this.progress = new TestCommentProgress("扫描敏感词", comment.omitCommentText(60));
            View dialogView = DialogUtil.inflate(context, R.layout.dialog_scanning_sensitive_word);
            txv_comment_content = dialogView.findViewById(R.id.txv_scanning_result_of_sensitive_world);
            pb_scanning_ssw = dialogView.findViewById(R.id.prog_scanning_ssw);
            pb_wait = dialogView.findViewById(R.id.prog_wait);
            txv_scanning_status = dialogView.findViewById(R.id.txv_scanning_status);
            txv_scanning_progress = dialogView.findViewById(R.id.txv_scanning_progress);
            this.dialog = DialogUtil.builder(context)
                    .setTitle("正在扫描敏感词……")
                    .setView(dialogView)
                    .setCancelable(false)
                    .setPositiveButton("关闭", null)
                    .setNegativeButton("停止扫描", null)
                    .show();
            buttonStop = dialog.getButton(DialogInterface.BUTTON_NEGATIVE);
            buttonClose = dialog.getButton(DialogInterface.BUTTON_POSITIVE);
            buttonClose.setEnabled(false);
            commentText = this.comment.comment;
            txv_comment_content.setText(commentText);

            greenSpan = new ForegroundColorSpan(context.getResources().getColor(R.color.green));
            redSpan = new ForegroundColorSpan(context.getResources().getColor(R.color.red));
            yellowSpan = new ForegroundColorSpan(context.getResources().getColor(R.color.yellow));
            blueSpan = new ForegroundColorSpan(context.getResources().getColor(R.color.blue));
        }

        @Override
        public void onCommentAccountNotFound(long uid) {
            live.close();
            dialog.dismiss();
            Toast.makeText(context, "评论用户不存在，UID：" + uid, Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onNotSetForwardDynamic() {
            live.close();
            dialog.dismiss();
            Toast.makeText(context, "你未设置被转发动态，请到主页设置（返回历史评论来扫描）", Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onRecheckingOriginal() {
            txv_scanning_status.setText("正在复查原评论……");
            live.update(progress.working("正在复查原评论", "复查中"));
        }

        @Override
        public void onOriginalNotHidden(OriginalCommentState state) {
            live.finish(TaskReports.notHidden(state));
            dialog.setTitle("扫描终止");
            txv_scanning_status.setText(state.stopReason);
            pb_wait.setIndeterminate(false);
            buttonClose.setEnabled(true);
            buttonStop.setEnabled(false);
            if (callBack != null) {
                callBack.onScanComplete(comment);
            }
        }

        @Override
        public void onCheckingCommentFullText(long waitTime) {
            txv_scanning_status.setText(String.format("正在检查全文(等待%sms后检查评论)……", waitTime));
            live.update(progress.working("正在发送全文", "发送中"));
            SpannableStringBuilder stringBuilder = new SpannableStringBuilder(commentText);
            stringBuilder.setSpan(yellowSpan, 0, commentText.length(), SpannableStringBuilder.SPAN_INCLUSIVE_INCLUSIVE);
            txv_comment_content.setText(stringBuilder);
        }

        @SuppressLint("SetTextI18n")
        @Override
        public void onCommentFullTextIsNormal(CommentArea commentArea) {
            SpannableStringBuilder builder = new SpannableStringBuilder(commentText);
            builder.setSpan(greenSpan, 0, commentText.length(), Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            txv_comment_content.setText(builder);
            CheckReport report = TaskReports.fullTextNormal(commentArea.sourceId);
            live.finish(report);
            txv_scanning_status.setText(report.message);
            dialog.setTitle("扫描终止");
            pb_scanning_ssw.setMax(1);
            pb_scanning_ssw.setProgress(1);
            pb_wait.setIndeterminate(false);
            buttonClose.setEnabled(true);
            buttonStop.setEnabled(false);
        }

        @Override
        public void onNewSleepProgressMax(int max) {
            if (max >= 0) {
                pb_wait.setIndeterminate(false);
                pb_wait.setMax(max);
                live.update(progress.waiting("稍后检查测试评论", max, System.currentTimeMillis()));
            } else {
                pb_wait.setIndeterminate(true);
                live.update(progress.checking());
            }
        }

        @Override
        public void onNewSleepProgress(int progress) {
            pb_wait.setProgress(progress);
        }

        @Override
        public void onForwardDynamic() {
            txv_scanning_status.setText("正在使用小号转发动态以创建新的干净评论区……");
            live.update(progress.working("正在用小号转发动态", "准备中"));
        }

        @SuppressLint("SetTextI18n")
        @Override
        public void onForwardedDynamic(long dynRid) {
            txv_scanning_status.setText("动态转发成功，动态ID：" + dynRid + ",检查将在5秒后开始");
        }

        @Override
        public void onDeleteForwardedDynamic(String dynRid) {
            txv_scanning_status.setText("正在删除小号转发的动态……");
            live.update(progress.working("正在删除小号转发的动态", "收尾中"));
        }

        @Override
        public void onSendNextCommentAndWait(int normalPosition, int splitLeftPosition, int splitRightPosition, long waitTime) {
            SpannableStringBuilder builder = new SpannableStringBuilder(commentText);
            builder.setSpan(greenSpan, 0, normalPosition, Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            builder.setSpan(yellowSpan, normalPosition, splitLeftPosition, Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            builder.setSpan(blueSpan, splitLeftPosition, splitRightPosition, Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            txv_comment_content.setText(builder);
            txv_scanning_status.setText(String.format("发送评论&等待%sms……", waitTime));
            progress.setStep(++step, SensitiveScannerTask.estimateSteps(commentText.length()));
            live.update(progress.working("正在发送测试评论", "发送中"));
        }

        @Override
        public void onCheckingComment(int currProgress, int max) {
            pb_scanning_ssw.setMax(max);
            pb_scanning_ssw.setProgress(currProgress);
            txv_scanning_progress.setText(String.format("%s/%s", currProgress, max));
            txv_scanning_status.setText("检查评论……");
            live.update(progress.checking());
        }

        @Override
        public void onCheckResult(SensitiveScanResult result) {
            this.result = result;
            SpannableStringBuilder spannableStringBuilder = new SpannableStringBuilder(commentText);
            spannableStringBuilder.setSpan(greenSpan, 0, result.normalPosition, Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            spannableStringBuilder.setSpan(redSpan, result.normalPosition, result.unusualPosition, Spannable.SPAN_INCLUSIVE_INCLUSIVE);
            txv_comment_content.setText(spannableStringBuilder);
            txv_scanning_status.setText("检查完成，即将进行下一检查");
        }

        @SuppressLint("SetTextI18n")
        @Override
        public void onWaitPublish(int waitedSeconds, int maxSeconds) {
            txv_scanning_status.setText("测试评论还未公开，已等待" + waitedSeconds + "秒，最多" + maxSeconds
                    + "秒。B站现在通常要几分钟才公开新评论，每一步都要等");
            pb_wait.setIndeterminate(false);
            pb_wait.setMax(maxSeconds);
            pb_wait.setProgress(waitedSeconds);
            live.update(progress.waitingPublish(waitedSeconds, maxSeconds, System.currentTimeMillis()));
        }

        @Override
        public void onScanAborted(boolean byUser) {
            CheckReport report = TaskReports.scanUndetermined();
            if (byUser) {
                live.close();
            } else {
                live.finish(report);
            }
            dialog.setTitle("扫描中止");
            txv_scanning_status.setText(byUser ? "已停止扫描，结果未保存" : report.message);
            pb_wait.setIndeterminate(false);
            buttonClose.setEnabled(true);
            buttonStop.setEnabled(false);
        }

        @Override
        public void onScanComplete() {
            live.finish(TaskReports.scanned(commentText, result));
            dialog.setTitle("扫描已完成");
            buttonStop.setEnabled(false);
            txv_scanning_status.setText("扫描结束！（红色部分不是敏感词，只是粗略位置！）");
            buttonClose.setEnabled(true);
            buttonClose.setOnClickListener(v -> dialog.dismiss());
            pb_wait.setIndeterminate(false);
            if (callBack != null) {
                callBack.onScanComplete(comment);
            }
        }

        @Override
        public void onError(Throwable th) {
            live.finish(TaskReports.failed("敏感词扫描", CheckReport.error(th)));
            dialog.dismiss();
            if (DialogUtil.canShow(context)) {
                DialogUtil.dialogError(context, th);
            }
        }
    }

    public interface CallBack {
        void onScanComplete(Comment comment);
    }


}
