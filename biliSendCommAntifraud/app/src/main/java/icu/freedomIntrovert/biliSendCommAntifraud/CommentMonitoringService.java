package icu.freedomIntrovert.biliSendCommAntifraud;

import android.app.NotificationManager;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.IBinder;
import android.util.Log;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentCheckTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveCommentCheck;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveJob;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveMonitor;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveTask;

/**
 * 检查和监控评论的前台服务，每个任务一条通知。应用内的长任务也由它显示通知。
 * 检查和监控在同一个服务里，因为检查完还没公开的评论要转为监控，而应用在后台时不能再启动新的前台服务
 */
public class CommentMonitoringService extends Service implements LiveJob.Host {
    private static final String ACTION_CHECK = "check";
    private static final String ACTION_MONITOR = "monitor";
    private static final String ACTION_TASK = "task";
    private static final String ACTION_CANCEL = "cancel";

    /** 等服务启动后接管的应用内任务，键为通知ID，只在主线程使用 */
    private static final Map<Integer, LiveTask> startingTasks = new HashMap<>();

    private NotificationManager notificationManager;
    private NotificationService notificationService;
    /** 正在进行的任务，键为通知ID */
    private final Map<Integer, LiveJob> jobs = new LinkedHashMap<>();
    /** 前台服务当前挂着哪个任务的通知，0为不在前台 */
    private int foregroundId = 0;
    private int lastStartId;

    /**
     * 在后台检查一条待检查评论。需要在前台时调用
     *
     * @param waitMs 检查前等待多久，见 {@link CommentCheckTask}
     */
    public static void startCheck(Context context, long rpid, long waitMs, ArrayList<String> clientCookies) {
        ContextCompat.startForegroundService(context, new Intent(context, CommentMonitoringService.class)
                .setAction(ACTION_CHECK)
                .putExtra("rpid", rpid)
                .putExtra("wait_ms", waitMs)
                .putExtra("cookies", clientCookies));
    }

    /** 监控一条历史评论。需要在前台时调用 */
    public static void startMonitor(Context context, long rpid, int minutes) {
        ContextCompat.startForegroundService(context, new Intent(context, CommentMonitoringService.class)
                .setAction(ACTION_MONITOR)
                .putExtra("rpid", rpid)
                .putExtra("timeout", minutes));
    }

    /** 为应用内的任务显示通知。启动不了时任务照样在页面上进行，只是离开后看不到进度 */
    public static void startTask(Context context, LiveTask task) {
        startingTasks.put(task.notificationId, task);
        try {
            ContextCompat.startForegroundService(context, new Intent(context, CommentMonitoringService.class)
                    .setAction(ACTION_TASK)
                    .putExtra("notification_id", task.notificationId));
        } catch (IllegalStateException e) {
            startingTasks.remove(task.notificationId);
            Log.w("BiliAntifraud", "event=task_notification_rejected", e);
        }
    }

    public static Intent cancelIntent(Context context, int notificationId) {
        return new Intent(context, CommentMonitoringService.class)
                .setAction(ACTION_CANCEL)
                .putExtra("notification_id", notificationId);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        notificationService = NotificationService.getInstance(this);
        notificationManager = notificationService.notificationManager;
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        String action = intent == null ? null : intent.getAction();
        if (ACTION_CANCEL.equals(action)) {
            cancel(intent.getIntExtra("notification_id", 0));
        } else if (ACTION_CHECK.equals(action)) {
            check(intent.getLongExtra("rpid", 0), intent.getLongExtra("wait_ms", CommentCheckTask.WAIT_BY_CONFIG),
                    intent.getStringArrayListExtra("cookies"));
            ensureForegroundOnce();
        } else if (ACTION_MONITOR.equals(action)) {
            monitor(intent.getLongExtra("rpid", 0), Math.max(1, intent.getIntExtra("timeout", 30)));
            ensureForegroundOnce();
        } else if (ACTION_TASK.equals(action)) {
            LiveTask task = startingTasks.remove(intent.getIntExtra("notification_id", 0));
            if (task != null && task.attach(this)) {
                add(task);
            }
            ensureForegroundOnce();
        }
        updateForeground();
        //进程被杀后任务就没了，重启服务也没有用
        return START_NOT_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    private void check(long rpid, long waitMs, ArrayList<String> clientCookies) {
        for (LiveJob job : jobs.values()) {
            if (job instanceof LiveCommentCheck && job.rpid == rpid) {
                toast("正在检查该评论");
                return;
            }
        }
        Comment comment = StatisticsDBOpenHelper.getInstance(this).getPendingCheckCommentByRpid(rpid);
        if (comment == null) {
            toast("待检查评论不存在，可能已经检查过了");
            return;
        }
        add(new LiveCommentCheck(this, comment, waitMs, clientCookies, notificationService.createNewId(), this));
    }

    private void monitor(long rpid, int minutes) {
        if (isMonitoring(rpid)) {
            toast("该评论已在监控中");
            return;
        }
        HistoryComment comment = StatisticsDBOpenHelper.getInstance(this).getHistoryComment(rpid);
        if (comment == null) {
            toast("未找到评论rpid：" + rpid);
            return;
        }
        add(new LiveMonitor(this, comment, minutes, notificationService.createNewId(), false, this));
    }

    private void cancel(int notificationId) {
        LiveJob job = jobs.get(notificationId);
        if (job != null) {
            job.cancel();
        } else {
            //进程被杀后残留的通知
            notificationManager.cancel(notificationId);
        }
    }

    private void add(LiveJob job) {
        jobs.put(job.notificationId, job);
        updateForeground();
        if (foregroundId != job.notificationId) {
            notificationManager.notify(job.notificationId, job.getNotification());
        }
        job.start();
    }

    @Override
    public void onProgress(LiveJob job) {
        notificationManager.notify(job.notificationId, job.getNotification());
    }

    @Override
    public boolean isMonitoring(long rpid) {
        for (LiveJob job : jobs.values()) {
            if (job instanceof LiveMonitor && job.rpid == rpid) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean continueMonitoring(LiveJob job, HistoryComment comment) {
        if (!CommentUtil.canAutoMonitor(this, comment) || isMonitoring(comment.rpid)) {
            return false;
        }
        //用同一个通知ID，前台服务不用换通知，流体云也不会消失再出现
        LiveMonitor monitor = new LiveMonitor(this, comment, RecheckPolicy.monitorMinutes(comment.ageMs()),
                job.notificationId, true, this);
        jobs.put(job.notificationId, monitor);
        onProgress(monitor);
        monitor.start();
        return true;
    }

    @Override
    public void onFinished(LiveJob job) {
        jobs.remove(job.notificationId);
        updateForeground();
        //没有挂在前台服务上的通知要自己移除
        notificationManager.cancel(job.notificationId);
    }

    /** 通过startForegroundService启动后必须进入一次前台，否则会崩溃 */
    private void ensureForegroundOnce() {
        if (foregroundId == 0) {
            foregroundId = notificationService.createNewId();
            startForeground(foregroundId, new NotificationCompat.Builder(this, NotificationService.CHANNEL_BACKGROUND_TASK)
                    .setSmallIcon(R.drawable.ic_stat_comment_check)
                    .setContentTitle("没有要进行的任务")
                    .build());
        }
    }

    /**
     * 前台服务必须挂着一条通知。挂着的那个任务结束后换到其他任务上，都结束了就停止服务。
     * <p>
     * 换的时候要直接startForeground，不能先stopForeground：退出前台会清除启动许可，应用在后台时就再也进不去了
     */
    private void updateForeground() {
        if (jobs.containsKey(foregroundId)) {
            return;
        }
        if (!jobs.isEmpty()) {
            LiveJob job = jobs.values().iterator().next();
            foregroundId = job.notificationId;
            startForeground(foregroundId, job.getNotification());
            return;
        }
        if (foregroundId != 0) {
            //必须在这里移除通知，刚退出前台时应用自己取消会被系统忽略
            stopForeground(STOP_FOREGROUND_REMOVE);
            foregroundId = 0;
        }
        stopSelf(lastStartId);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show();
    }
}
