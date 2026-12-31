package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.view.View;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.R;
import icu.freedomIntrovert.biliSendCommAntifraud.VoidDialogInterfaceOnClickListener;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RandomCommentGenerateTask;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.RandomComments;
import icu.freedomIntrovert.biliSendCommAntifraud.view.Dropdown;
import icu.freedomIntrovert.biliSendCommAntifraud.view.ProgressBarDialog;

public class SetRandomCommentsDialog {
    public static void show(Context context){
        RandomComments randomComments = RandomComments.getInstance(context);
        View edtView = DialogUtil.inflate(context, R.layout.edit_text);
        EditText editText = edtView.findViewById(R.id.edit_text);
        DialogUtil.inputLayout(editText).setHint("测试评论");
        DialogUtil.inputLayout(editText).setHelperText("用换行符分割，一行一个，越多越好");
        editText.setText(randomComments.getSourceRandomComments());
        AlertDialog setRandomDialog = DialogUtil.builder(context)
                .setTitle("随机测试评论池")
                .setMessage("测试评论区是否戒严等功能所使用")
                .setView(edtView).setPositiveButton("设置", null)
                .setNeutralButton("随机生成", null)
                .setNegativeButton("取消", new VoidDialogInterfaceOnClickListener())
                .show();
        setRandomDialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v1 -> {
            if (editText.getText().toString().split("\n").length >= 3) {
                randomComments.updateRandomComments(editText.getText().toString());
                setRandomDialog.dismiss();
            } else {
                DialogUtil.showInputError(editText, "最少输入4条测试评论！");
            }
        });

        setRandomDialog.getButton(DialogInterface.BUTTON_NEUTRAL).setOnClickListener(v12 -> {
            View dialogView = DialogUtil.inflate(context, R.layout.dialog_generate_random_comment);
            EditText editCommentAreaLocation = dialogView.findViewById(R.id.edit_comment_area_location);
            EditText editMinLength = dialogView.findViewById(R.id.edit_length_min);
            EditText editMaxLength = dialogView.findViewById(R.id.edit_length_max);
            EditText editQuantity = dialogView.findViewById(R.id.edit_generate_quantity);

            List<Account> accounts = AccountManger.getInstance(context).getAccounts();
            Dropdown accountDropdown = new Dropdown(dialogView, R.id.account_spinner,
                    accounts.stream().map(Account::toString).collect(Collectors.toList()));
            AlertDialog dialog= DialogUtil.builder(context)
                    .setTitle("随机生成评论")
                    .setView(dialogView)
                    .setPositiveButton("开始生成", null)
                    .setNegativeButton("取消", new VoidDialogInterfaceOnClickListener())
                    .show();
            dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
                String commentAreaLocation = editCommentAreaLocation.getText().toString();
                String minLength =  editMinLength.getText().toString();
                String maxLength = editMaxLength.getText().toString();
                String quantityStr = editQuantity.getText().toString();
                if (TextUtils.isEmpty(commentAreaLocation)){
                    DialogUtil.showInputError(editCommentAreaLocation, "请填写评论区地址");
                    return;
                }
                if (TextUtils.isEmpty(minLength)){
                    DialogUtil.showInputError(editMinLength, "请填写最小长度");
                    return;
                }
                if (TextUtils.isEmpty(maxLength)){
                    DialogUtil.showInputError(editMaxLength, "请填写最大长度");
                    return;
                }

                if (TextUtils.isEmpty(quantityStr)){
                    DialogUtil.showInputError(editQuantity, "请填写生成数量");
                    return;
                }
                int min = Integer.parseInt(minLength);
                int max = Integer.parseInt(maxLength);
                int quantity = Integer.parseInt(quantityStr);
                if (min < 5){
                    DialogUtil.showInputError(editMinLength, "最小长度不能小于5");
                    return;
                }
                if (max > 20){
                    DialogUtil.showInputError(editMaxLength, "最大长度不能大于20");
                    return;
                }
                if (max < min){
                    Toast.makeText(context, "最大长度不能小于最小长度", Toast.LENGTH_SHORT).show();
                    return;
                }
                if (quantity < 1){
                    DialogUtil.showInputError(editQuantity, "生成数量不能小于1");
                    return;
                }
                if (quantity > 30){
                    DialogUtil.showInputError(editQuantity, "最多生成30个");
                    return;
                }
                dialog.dismiss();
                RCGHandler handler = new RCGHandler(editText);
                RandomCommentGenerateTask task = new RandomCommentGenerateTask(context, accounts.isEmpty() ? null : accounts.get(accountDropdown.getPosition()),
                        commentAreaLocation,min, max, quantity, handler);
                handler.dialog.getButton(DialogInterface.BUTTON_NEGATIVE).setOnClickListener(stop -> {
                    stop.setEnabled(false);
                    task.requestStop();
                });
                task.execute();
            });

        });
    }

    private static class RCGHandler implements RandomCommentGenerateTask.EventHandler{

        EditText editText;
        ProgressBarDialog dialog;
        Context context;

        public RCGHandler(EditText editText) {
            this.editText = editText;
            this.context = editText.getContext();
            dialog = new ProgressBarDialog.Builder(context)
                    .setTitle("随机评论生成")
                    .setMessage("准备生成评论……")
                    .setCancelable(false)
                    .setNegativeButton("停止", null)
                    .setMax(5000)
                    .setIndeterminate(true)
                    .show();
        }

        @Override
        public void onCommentAreaNoMatch() {
            dialog.dismiss();
            Toast.makeText(editText.getContext(), "你输入的评论区地址未匹配到评论区", Toast.LENGTH_SHORT).show();
        }

        @Override
        public void onGeneratedAndSentComment(String comment, int quantity, int index) {
            dialog.setMessage(String.format("已生成评论并发送:[%s]\n等待5秒后检查是否被Ban\n进度: %s/%s", comment, index, quantity));
            dialog.setMax(5000);
            dialog.setIndeterminate(false);
        }

        @Override
        public void onWaitProgress(int time) {
            dialog.setProgress(time);
        }

        @Override
        public void onCheckingComment() {
            dialog.setMessage("正在检查评论是否被Ban");
            dialog.setIndeterminate(true);
        }

        @Override
        public void onWaitPublish(int waitedSeconds, int maxSeconds) {
            dialog.setMessage(String.format("评论还未公开，继续等待……\n已等待%s秒，最多%s秒", waitedSeconds, maxSeconds));
            dialog.setIndeterminate(false);
            dialog.setMax(maxSeconds);
            dialog.setProgress(waitedSeconds);
        }

        @Override
        public void onCommentBanned(BiliComment reply) {
            dialog.setMessage("评论被Ban了，撤回进度，从新生成");
        }

        @Override
        public void onCommentOk(BiliComment reply) {
            dialog.setMessage("评论正常");
        }

        @Override
        public void onResult(ArrayList<String> result) {
            dialog.dismiss();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < result.size() - 1; i++) {
                sb.append(result.get(i)).append("\n");
            }
            sb.append(result.get(result.size() - 1));
            editText.setText(sb);
        }

        @Override
        public void onError(Throwable th) {
            dialog.dismiss();
            DialogUtil.dialogError(context, th);
        }
    }
}
