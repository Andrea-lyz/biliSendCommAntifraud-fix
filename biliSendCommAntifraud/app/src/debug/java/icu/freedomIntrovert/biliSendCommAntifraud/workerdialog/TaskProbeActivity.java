package icu.freedomIntrovert.biliSendCommAntifraud.workerdialog;

import android.content.Context;
import android.os.Bundle;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.io.IOException;
import java.util.Date;

import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.AreaMartialLawCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.BannedOnlyInThisAreaCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentOperateTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.SensitiveScannerTask;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.SensitiveScanResult;

/**
 * 用真实的对话框测试应用内长任务的通知，任务是模拟的，不联网也不发评论。
 * <pre>adb shell su -c "am start -n icu.freedomIntrovert.biliSendCommAntifraud/.workerdialog.TaskProbeActivity --es task area --es result bad --ei seconds 10"</pre>
 * task: scan / area / only_here；result: ok / bad / undetermined / error；seconds: 等待测试评论公开的秒数
 */
public class TaskProbeActivity extends AppCompatActivity {
    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        TextView view = new TextView(this);
        view.setText("模拟任务，不联网");
        setContentView(view);
        if (savedInstanceState != null) {
            return;
        }
        HistoryComment comment = new HistoryComment(new Comment(new CommentArea(1, "BV1", 1), 1, 0, 0,
                "这是一条用来查看任务进度的示例评论", null, new Date(), 1));
        comment.setFirstStateAndCurrentState(HistoryComment.STATE_SHADOW_BAN);
        String task = getIntent().getStringExtra("task");
        if ("scan".equals(task)) {
            ScanSensitiveWordDialog.run(this, comment, null, handler -> new Scan(handler, this));
        } else if ("only_here".equals(task)) {
            new CheckCommentAreaDialog(this).checkBannedOnlyInThisArea(comment, handler -> new OnlyHere(handler, this));
        } else {
            new CheckCommentAreaDialog(this).checkML(comment, null, handler -> new Area(handler, this));
        }
    }

    private interface WaitPublish {
        void onWaitPublish(int waitedSeconds, int maxSeconds);
    }

    /** @return false为被停止 */
    private boolean waitPublish(StopCheck stop, WaitPublish handler) throws InterruptedException {
        int seconds = getIntent().getIntExtra("seconds", 10);
        for (int i = 0; i < seconds; i++) {
            handler.onWaitPublish(i, 600);
            Thread.sleep(1000);
            if (stop.isStopped()) {
                Thread.sleep(1500);//删除测试评论
                return false;
            }
        }
        return true;
    }

    private interface StopCheck {
        boolean isStopped();
    }

    private String result() throws IOException {
        String result = getIntent().getStringExtra("result");
        if ("error".equals(result)) {
            throw new IOException("模拟的网络错误");
        }
        return result == null ? "ok" : result;
    }

    private static final class Area extends CommentOperateTask<AreaMartialLawCheckTask.EventHandler> {
        private final TaskProbeActivity page;

        Area(AreaMartialLawCheckTask.EventHandler handler, Context context) {
            super(handler, context);
            this.page = (TaskProbeActivity) context;
        }

        @Override
        protected void onStart(AreaMartialLawCheckTask.EventHandler handler) throws Throwable {
            handler.onTestCommentSent("测试评论", 3000);
            for (int i = 0; i < 3000; i += 100) {
                Thread.sleep(100);
                handler.onWaitProgress(i);
            }
            handler.onStartCheck();
            Thread.sleep(500);
            if (!page.waitPublish(this::isStopRequested, handler::onWaitPublish)) {
                handler.onUndetermined(true);
                return;
            }
            switch (page.result()) {
                case "ok": handler.onAreaOk(); break;
                case "bad": handler.onMartialLaw(); break;
                default: handler.onUndetermined(false);
            }
        }
    }

    private static final class OnlyHere extends CommentOperateTask<BannedOnlyInThisAreaCheckTask.EventHandler> {
        private final TaskProbeActivity page;

        OnlyHere(BannedOnlyInThisAreaCheckTask.EventHandler handler, Context context) {
            super(handler, context);
            this.page = (TaskProbeActivity) context;
        }

        @Override
        protected void onStart(BannedOnlyInThisAreaCheckTask.EventHandler handler) throws Throwable {
            handler.onRecheckingOriginal();
            Thread.sleep(1500);
            handler.onCommentSentToYourArea(new CommentArea(1, "BV1", 1), 3000);
            Thread.sleep(3000);
            handler.onStartCheck();
            if (!page.waitPublish(this::isStopRequested, handler::onWaitPublish)) {
                handler.onUndetermined(true);
                return;
            }
            switch (page.result()) {
                case "ok": handler.thenOnlyBannedInThisArea(); break;
                case "bad": handler.thenBannedInYourArea(); break;
                default: handler.onUndetermined(false);
            }
        }
    }

    private static final class Scan extends CommentOperateTask<SensitiveScannerTask.EventHandler> {
        private final TaskProbeActivity page;

        Scan(SensitiveScannerTask.EventHandler handler, Context context) {
            super(handler, context);
            this.page = (TaskProbeActivity) context;
        }

        @Override
        protected void onStart(SensitiveScannerTask.EventHandler handler) throws Throwable {
            handler.onRecheckingOriginal();
            Thread.sleep(1500);
            for (int step = 1; step <= 2; step++) {
                int normal = step == 1 ? 0 : 8;
                handler.onSendNextCommentAndWait(normal, normal + 4, 16, 3000);
                Thread.sleep(300);
                handler.onNewSleepProgressMax(3000);
                for (int i = 0; i < 3000; i += 100) {
                    Thread.sleep(100);
                    handler.onNewSleepProgress(i);
                }
                handler.onNewSleepProgressMax(-1);
                handler.onCheckingComment(step, 2);
                if (!page.waitPublish(this::isStopRequested, handler::onWaitPublish)) {
                    handler.onScanAborted(true);
                    return;
                }
                handler.onCheckResult(new SensitiveScanResult(8, 16));
                Thread.sleep(500);
            }
            if ("ok".equals(page.result())) {
                handler.onScanComplete();
            } else {
                handler.onScanAborted(false);
            }
        }
    }
}
