package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.widget.Toast;

import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.async.DeleteCommentTask;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/** 检查出问题后可以对评论做的操作 */
public class CommentActionsDialog {
    public static void show(Context context, HistoryComment comment) {
        String[] items = {"扫描敏感词", "申诉", "删除发布的评论", "复制rpid、oid、type", "监控评论"};
        new AlertDialog.Builder(context).setTitle("更多选项").setItems(items, (dialog, which) -> {
            switch (which) {
                case 0: //扫描敏感词
                    ScanSensitiveWordDialog.show(context, comment);
                    break;
                case 1: //申诉
                    AppealCommentDialog.show(context, comment, new AppealCommentDialog.ResultCallback(context) {});
                    break;
                case 2:
                    new DeleteCommentTask(context, comment, new DeleteCommentTask.EventHandler() {
                        @Override
                        public void onAccountNotFound(long uid) {
                            toast(context, "删除失败，未找到用户UID：" + uid);
                        }

                        @Override
                        public void onSuccess() {
                            toast(context, "删除成功");
                        }

                        @Override
                        public void onComplete() {
                            dialog.dismiss();
                        }

                        @Override
                        public void onError(Throwable th) {
                            DialogUtil.dialogError(context, th);
                        }
                    }).execute();
                    break;
                case 3: //复制rpid等评论信息
                    ClipboardManager cm = (ClipboardManager) context.getSystemService(Context.CLIPBOARD_SERVICE);
                    cm.setPrimaryClip(ClipData.newPlainText("Label", "rpid:" + comment.rpid
                            + "\noid:" + comment.commentArea.oid + "\ntype:" + comment.commentArea.type));
                    toast(context, "已复制");
                    break;
                case 4:
                    CommentUtil.toMonitoringComment(context, comment);
            }
        }).show();
    }

    private static void toast(Context context, String message) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show();
    }
}
