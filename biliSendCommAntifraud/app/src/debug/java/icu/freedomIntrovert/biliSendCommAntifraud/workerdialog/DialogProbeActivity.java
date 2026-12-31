package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.app.ActivityManager;
import android.content.ComponentName;
import android.content.Context;
import android.content.DialogInterface;
import android.content.res.Configuration;
import android.os.Bundle;
import android.view.View;
import android.widget.TextView;

import androidx.annotation.LayoutRes;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AppCompatDelegate;

import java.lang.reflect.Method;
import java.util.Date;

import icu.freedomIntrovert.biliSendCommAntifraud.CommentLocator;
import icu.freedomIntrovert.biliSendCommAntifraud.DialogCommCheckWorker;
import icu.freedomIntrovert.biliSendCommAntifraud.DialogUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.R;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/**
 * 用示例数据打开弹窗，查看样式。
 * <pre>adb shell su -c "am start -f 0x18000000 -n icu.freedomIntrovert.biliSendCommAntifraud/.workerdialog.DialogProbeActivity --es dialog appeal --ez night true"</pre>
 */
public class DialogProbeActivity extends AppCompatActivity {
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        closeOthers();
        //只影响当前进程，之后打开的页面也会跟着变
        AppCompatDelegate.setDefaultNightMode(getIntent().getBooleanExtra("night", false)
                ? AppCompatDelegate.MODE_NIGHT_YES : AppCompatDelegate.MODE_NIGHT_NO);
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        view.setText("示例数据");
        setContentView(view);
        String dialog = getIntent().getStringExtra("dialog");
        if (dialog != null) {
            view.post(() -> {
                if (DialogUtil.canShow(this)) {
                    open(dialog);
                }
            });
        }
    }

    /** 之前打开的预览页深浅色可能不同，都留着会互相切换，不停重建 */
    private void closeOthers() {
        for (ActivityManager.AppTask task : getSystemService(ActivityManager.class).getAppTasks()) {
            ComponentName base = task.getTaskInfo().baseActivity;
            if (task.getTaskInfo().taskId != getTaskId() && getComponentName().equals(base)) {
                task.finishAndRemoveTask();
            }
        }
    }

    /** 和其他页面一样限制字号 */
    @Override
    protected void attachBaseContext(Context newBase) {
        Configuration configuration = new Configuration(newBase.getResources().getConfiguration());
        configuration.fontScale = Math.min(configuration.fontScale, 0.86f);
        super.attachBaseContext(newBase.createConfigurationContext(configuration));
    }

    private void open(String dialog) {
        HistoryComment comment = new HistoryComment(new Comment(new CommentArea(1, "BV1xx411c7mD", 1), 1, 0, 0,
                "这是一条用来查看弹窗样式的示例评论", null, new Date(), 1));
        comment.lastCheckDate = new Date();
        comment.setFirstStateAndCurrentState(HistoryComment.STATE_SHADOW_BAN);
        switch (dialog) {
            case "message":
                DialogUtil.dialogMessage(this, "评论区检查结果", "评论区没有戒严。\n这是一段用来查看换行效果的说明文字，长度超过一行。");
                break;
            case "progress":
                DialogUtil.showProgress(this, "复查中……", true);
                break;
            case "ok":
                showResult("showCommentIsOkResult", comment);
                break;
            case "banned":
                showResult("showCommentBannedResult", comment);
                break;
            case "actions":
                CommentActionsDialog.show(this, comment);
                break;
            case "appeal_warning":
                AppealCommentDialog.show(this, comment, new AppealCommentDialog.ResultCallback(this) {});
                break;
            case "appeal":
                AppealCommentDialog.toAppeal(this, comment, new AppealCommentDialog.ResultCallback(this) {});
                break;
            case "scan":
                ScanSensitiveWordDialog.show(this, comment);
                break;
            case "locate":
                CommentLocator.lunch(this, 1, 1, 1, 0, "BV1xx411c7mD");
                break;
            case "forward":
                SetForwardDynamicDialog.show(this);
                break;
            case "edit_account":
                showLayout(R.layout.dialog_edit_account, "编辑账号▪示例用户", "更新", "网页登录");
                break;
            default:
                throw new IllegalArgumentException(dialog);
        }
    }

    private void showLayout(@LayoutRes int layout, String title, String positive, String neutral) {
        View view = DialogUtil.inflate(this, layout);
        DialogUtil.builder(this).setTitle(title).setView(view)
                .setPositiveButton(positive, null)
                .setNegativeButton("取消", null)
                .setNeutralButton(neutral, null)
                .show();
    }

    private void showResult(String method, HistoryComment comment) {
        try {
            Method show = DialogCommCheckWorker.class.getDeclaredMethod(method, HistoryComment.class, DialogInterface.OnDismissListener.class);
            show.setAccessible(true);
            show.invoke(new DialogCommCheckWorker((Context) this), comment, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }
}
