package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.SystemClock;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.lifecycle.Lifecycle;
import androidx.lifecycle.LifecycleEventObserver;
import androidx.lifecycle.LifecycleOwner;

import java.util.Objects;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport;
import icu.freedomIntrovert.biliSendCommAntifraud.CheckResultActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.CommentMonitoringService;
import icu.freedomIntrovert.biliSendCommAntifraud.HistoryCommentActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/**
 * 应用内长任务的通知。界面仍然是页面上的对话框，离开页面后由通知接着显示进度和结论
 * （模块自己在前台时，系统会隐藏它的流体云）。所有方法都在主线程调用
 */
public final class LiveTask extends LiveJob {
    /** 只有进度条和倒计时变化时，隔多久更新一次 */
    private static final long REFRESH_MS = 5_000;

    @Nullable
    private final AppCompatActivity page;
    private final Runnable onStop;
    private boolean stopping = false;
    private LiveUpdate shown;
    private long shownAt;

    private LiveTask(Context page, long rpid, LiveUpdate first, Runnable onStop) {
        super(page.getApplicationContext(), rpid, NotificationService.getInstance(page).createNewId(), null);
        this.page = page instanceof AppCompatActivity ? (AppCompatActivity) page : null;
        this.onStop = onStop;
        this.shown = first;
        prepare(first);
    }

    /**
     * @param page   对话框所在的页面
     * @param rpid   任务针对的评论，批量任务为0
     * @param onStop 用户要停止任务时执行，之后任务仍要调用 {@link #finish} 或 {@link #close}
     */
    public static LiveTask start(Context page, long rpid, LiveUpdate first, Runnable onStop) {
        LiveTask task = new LiveTask(page, rpid, first, onStop);
        CommentMonitoringService.startTask(task.context, task);
        return task;
    }

    /** @return 任务是否还没结束，已经结束就不用再显示通知 */
    public boolean attach(Host host) {
        this.host = host;
        return !isFinished();
    }

    /** 任务由页面执行，服务只负责显示通知 */
    @Override
    public void start() {
    }

    public void update(LiveUpdate update) {
        if (stopping || (isSameStep(update, shown) && SystemClock.elapsedRealtime() - shownAt < REFRESH_MS)) {
            return;
        }
        shown = update;
        shownAt = SystemClock.elapsedRealtime();
        show(update);
    }

    private static boolean isSameStep(LiveUpdate a, LiveUpdate b) {
        return a.title.equals(b.title) && a.text.equals(b.text) && Objects.equals(a.shortText, b.shortText);
    }

    /** 任务可能要先删除测试评论才能结束 */
    @Override
    public void cancel() {
        if (stopping || isFinished()) {
            return;
        }
        update(new LiveUpdate(shown.tone, shown.title, "正在停止……", "停止中", 0, shown.segments, shown.progress, false));
        stopping = true;
        onStop.run();
    }

    @Override
    protected String cancelLabel() {
        return "停止";
    }

    /** 有了结论。用户还在页面上时看对话框就够了 */
    public void finish(CheckReport report) {
        if (isFinished()) {
            return;
        }
        boolean userIsHere = isPageAlive() && page.getLifecycle().getCurrentState().isAtLeast(Lifecycle.State.STARTED);
        Log.i("BiliAntifraud", "event=task_finished result=" + report.title + " user_is_here=" + userIsHere);
        if (userIsHere) {
            finishQuietly();
        } else {
            finish(report, null, report.message, report.tone == LiveUpdate.Tone.BAD ? Alert.STAY : Alert.BRIEF_AND_KEEP);
        }
    }

    /** 没有需要告诉用户的结论 */
    public void close() {
        finishQuietly();
    }

    private boolean isPageAlive() {
        return page != null && !page.isFinishing() && !page.isDestroyed();
    }

    /** 回到原来的页面，对话框还在上面 */
    private Intent returnToPage() {
        return new Intent(page.getIntent()).setClass(context, page.getClass())
                .setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
    }

    @Override
    protected PendingIntent openProgress() {
        return PendingIntent.getActivity(context, notificationId,
                isPageAlive() ? returnToPage() : HistoryCommentActivity.newIntent(context, rpid),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    protected Intent openResult(int notificationId, CheckReport report, @Nullable HistoryComment comment) {
        return isPageAlive() ? returnToPage()
                : CheckResultActivity.newIntent(context, notificationId, report, null).putExtra("history_rpid", rpid);
    }

    /** 用户自己回到页面时，也要收起结论 */
    @Override
    protected void onResultPosted(int... notificationIds) {
        if (!isPageAlive()) {
            return;
        }
        page.getLifecycle().addObserver(new LifecycleEventObserver() {
            @Override
            public void onStateChanged(@NonNull LifecycleOwner source, @NonNull Lifecycle.Event event) {
                if (event == Lifecycle.Event.ON_START) {
                    source.getLifecycle().removeObserver(this);
                    for (int id : notificationIds) {
                        context.getSystemService(NotificationManager.class).cancel(id);
                    }
                }
            }
        });
    }
}
