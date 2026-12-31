package icu.freedomIntrovert.biliSendCommAntifraud.comment;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.DialogInterface;
import android.text.TextUtils;
import android.util.Log;
import android.view.View;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;

import icu.freedomIntrovert.biliSendCommAntifraud.CommentMonitoringService;
import icu.freedomIntrovert.biliSendCommAntifraud.Config;
import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;
import icu.freedomIntrovert.biliSendCommAntifraud.R;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;

public class CommentUtil {

    public static String sourceIdToUrl(CommentArea area) {
        String url = null;
        if (area.type == CommentArea.AREA_TYPE_VIDEO) {
            url = "https://www.bilibili.com/video/" + area.sourceId;
        } else if (area.type == CommentArea.AREA_TYPE_ARTICLE) {
            url = "https://www.bilibili.com/read/" + area.sourceId;
        } else if (area.type == CommentArea.AREA_TYPE_DYNAMIC11 || area.type == CommentArea.AREA_TYPE_DYNAMIC17) {
            url = "https://t.bilibili.com/" + area.sourceId;
        }
        return url;
    }

    public static String omitComment(String comment, int length) {
        if (comment.length() > length) {
            return comment.substring(0, length - 2) + "……";
        } else {
            return comment;
        }
    }

    public static void toMonitoringComment(Context context, HistoryComment historyComment){
        Config config = Config.getInstance(context);
        StatisticsDBOpenHelper db =StatisticsDBOpenHelper.getInstance(context);
        if (!NotificationService.checkOrRequestNotificationPermission(context)) {
            return;
        }
        if (!config.getRecordeHistory()){
            DialogUtil.builder(context)
                    .setTitle("需要开启历史评论记录")
                    .setMessage("点击确定开启历史评论记录，并开始监控评论")
                    .setNegativeButton(R.string.cancel,null)
                    .setPositiveButton(R.string.ok, (dialog, which) -> {
                        //由于之前没有启用历史评论，现在将传来的评论插入数据库
                        db.insertHistoryComment(historyComment);
                        startMonitoringComment(context,historyComment.rpid);
                    }).show();
            return;
        }
        startMonitoringComment(context, historyComment.rpid);
    }

    /** 评论暂未公开，并且满足自动转后台监控的条件 */
    public static boolean canAutoMonitor(Context context, HistoryComment historyComment) {
        return RecheckPolicy.isPending(historyComment)
                && NotificationService.checkNotificationPermission(context)
                && StatisticsDBOpenHelper.getInstance(context).getHistoryComment(historyComment.rpid) != null;
    }

    /**
     * 评论暂未公开时自动转后台监控，直到公开或满足判定ShadowBan的时长。不弹窗，条件不满足就不启动
     *
     * @return 是否已开始监控
     */
    public static boolean autoMonitorUntilSettled(Context context, HistoryComment historyComment) {
        if (!canAutoMonitor(context, historyComment)) {
            return false;
        }
        try {
            CommentMonitoringService.startMonitor(context, historyComment.rpid, RecheckPolicy.monitorMinutes(historyComment.ageMs()));
            return true;
        } catch (IllegalStateException e) {
            //检查期间切换到了其他应用，系统不允许在后台启动前台服务
            Log.w("BiliAntifraud", "event=auto_monitor_rejected rpid=" + historyComment.rpid, e);
            return false;
        }
    }

    @SuppressLint("SetTextI18n")
    private static void startMonitoringComment(Context context, long rpid){
        View dialogView = DialogUtil.inflate(context, R.layout.edit_text);
        EditText editText = dialogView.findViewById(R.id.edit_text);
        editText.setInputType(EditorInfo.TYPE_CLASS_NUMBER);
        DialogUtil.inputLayout(editText).setHint("分钟");
        editText.setText("30");
        AlertDialog dialog = DialogUtil.builder(context)
                .setTitle("监控超时限制")
                .setMessage("如遇卡住不动的情况，请设置“耗电管理”“允许应用后台行为”等相关选项")
                .setView(dialogView)
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(R.string.ok, null)
                .show();
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).setOnClickListener(v -> {
            String input = editText.getText().toString();
            if (TextUtils.isEmpty(input)){
                DialogUtil.showInputError(editText, "请输入时间！");
                return;
            }
            CommentMonitoringService.startMonitor(context, rpid, Integer.parseInt(input));
            Toast.makeText(context, "监控已开始，状态改变时通知您，下拉通知栏可查看进度", Toast.LENGTH_SHORT).show();
            dialog.dismiss();
        });

    }


}
