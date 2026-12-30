package icu.freedomIntrovert.biliSendCommAntifraud;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.os.IBinder;
import android.widget.Toast;

import androidx.core.app.NotificationCompat;
import androidx.core.content.ContextCompat;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;

import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.CommentMonitoringTask;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveCommentCheck;

/** 检查和监控评论的前台服务。检查完还没公开的评论会直接在这里转为监控，因为后台时不能再启动新的前台服务 */
public class CommentMonitoringService extends Service {
    public static final String ACTION_CHECK = "check";
    public static final String ACTION_CANCEL_CHECK = "cancel_check";
    private NotificationManager notificationManager;
    private NotificationService notificationService;
    private int foregroundServiceId;
    /** 前台服务当前挂着的通知，0为不在前台 */
    private int foregroundId = 0;
    private int lastStartId;
    /** 正在检查的评论，键为通知ID */
    private final Map<Integer, LiveCommentCheck> checks = new LinkedHashMap<>();
    public static List<CommentMonitoringTask> tasks = new LinkedList<>();

    @Override
    public void onCreate() {
        super.onCreate();
        notificationService = NotificationService.getInstance(this);
        notificationManager = notificationService.notificationManager;
        foregroundServiceId = notificationService.createNewId();
    }

    /** 在后台检查一条待检查评论，进度显示为实时通知。需要在前台时调用 */
    public static void startCheck(Context context, long rpid, boolean needWait, ArrayList<String> clientCookies) {
        Intent intent = new Intent(context, CommentMonitoringService.class).setAction(ACTION_CHECK);
        intent.putExtra("rpid", rpid);
        intent.putExtra("need_wait", needWait);
        intent.putExtra("cookies", clientCookies);
        ContextCompat.startForegroundService(context, intent);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        lastStartId = startId;
        String action = intent == null ? null : intent.getAction();
        if (ACTION_CHECK.equals(action)) {
            startCheck(intent);
            return START_NOT_STICKY;
        } else if (ACTION_CANCEL_CHECK.equals(action)) {
            int notificationId = intent.getIntExtra("notification_id", 0);
            LiveCommentCheck check = checks.get(notificationId);
            if (check != null) {
                check.cancel();
            } else {
                //进程被杀后残留的通知
                notificationManager.cancel(notificationId);
                updateForeground();
            }
            return START_NOT_STICKY;
        }
        return startMonitoring(intent);
    }

    private void startCheck(Intent intent) {
        long rpid = intent.getLongExtra("rpid", 0);
        for (LiveCommentCheck check : checks.values()) {
            if (check.getRpid() == rpid) {
                Toast.makeText(this, "正在检查该评论", Toast.LENGTH_SHORT).show();
                return;
            }
        }
        Comment comment = StatisticsDBOpenHelper.getInstance(this).getPendingCheckCommentByRpid(rpid);
        if (comment == null) {
            Toast.makeText(this, "待检查评论不存在，可能已经检查过了", Toast.LENGTH_SHORT).show();
            if (foregroundId == 0) {
                //通过startForegroundService启动后必须进入一次前台，否则会崩溃
                foregroundId = foregroundServiceId;
                startForeground(foregroundId, newForegroundNotification());
            }
            updateForeground();
            return;
        }
        LiveCommentCheck check = new LiveCommentCheck(this, comment, intent.getBooleanExtra("need_wait", true),
                intent.getStringArrayListExtra("cookies"), notificationService.createNewId(), new LiveCommentCheck.Host() {
            @Override
            public void onProgress(LiveCommentCheck check) {
                notificationManager.notify(check.notificationId, check.getNotification());
            }

            @Override
            public boolean monitorUntilSettled(HistoryComment comment) {
                if (!CommentUtil.canAutoMonitor(CommentMonitoringService.this, comment)) {
                    return false;
                }
                if (!isMonitoring(comment.rpid)) {
                    startMonitoring(comment, RecheckPolicy.monitorMinutes(comment.ageMs()));
                }
                return true;
            }

            @Override
            public int onFinished(LiveCommentCheck check, boolean canceled) {
                checks.remove(check.notificationId);
                boolean wasForeground = foregroundId == check.notificationId;
                //有结论时通知要留着，接下来会原地更新为结论
                updateForeground(canceled ? STOP_FOREGROUND_REMOVE : STOP_FOREGROUND_DETACH);
                if (canceled) {
                    notificationManager.cancel(check.notificationId);
                }
                //前台服务换了通知时，系统会异步取消原来那条，再用原来的ID发结论会被一起取消
                return wasForeground && foregroundId != 0 ? notificationService.createNewId() : check.notificationId;
            }
        });
        checks.put(check.notificationId, check);
        updateForeground();
        if (foregroundId != check.notificationId) {
            notificationManager.notify(check.notificationId, check.getNotification());
        }
        check.start();
    }

    private static boolean isMonitoring(long rpid) {
        for (CommentMonitoringTask task : tasks) {
            if (task.comment.rpid == rpid) {
                return true;
            }
        }
        return false;
    }

    private int startMonitoring(Intent intent) {
        if (intent != null && intent.getExtras() != null) {
            Bundle extras = intent.getExtras();
            if (!extras.containsKey("rpid")) {
                Toast.makeText(this, "需要rpid Extra", Toast.LENGTH_SHORT).show();
                return START_NOT_STICKY;
            }
            long rpid = extras.getLong("rpid");
            //避免重复启动
            if (isMonitoring(rpid)) {
                Toast.makeText(this, "该评论已在监控中", Toast.LENGTH_LONG).show();
                return START_STICKY;
            }
            StatisticsDBOpenHelper db = StatisticsDBOpenHelper.getInstance(this);
            HistoryComment historyComment = db.getHistoryComment(rpid);
            System.out.println(historyComment);
            if (historyComment != null) {
                startMonitoring(historyComment,extras.getInt("timeout",30)); // 开始监控
            } else {
                System.err.println("未找到评论rpid：" + rpid);
                Toast.makeText(this, "未找到评论rpid：" + rpid, Toast.LENGTH_SHORT).show();
            }
        } else {
            Toast.makeText(this, "评论监控服务启动参数错误", Toast.LENGTH_SHORT).show();
        }
        return START_STICKY;
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }

    // 后台线程来监控
    private void startMonitoring(HistoryComment comment,int timeoutMinute) {
        final int nId = notificationService.createNewId();
        postStateNotification(nId, "准备监控评论：" + comment.comment, comment.rpid,0, 0, true);
        CommentMonitoringTask task = new CommentMonitoringTask(this, comment,timeoutMinute, new CommentMonitoringTask.EventHandler() {
            CommentMonitoringTask task;
            @Override
            public void onInit(CommentMonitoringTask task) {
                this.task = task;
            }

            @Override
            public void onNoAccount(long uid) {
                postResult(nId,"错误","未找到账号："+uid,comment);
            }

            @Override
            public void onTimeout(HistoryComment historyComment, int minute) {
                postResult(nId,"检查已超时","已超过"+minute+"分钟，评论状态未发生变化，监控停止。评论："+historyComment.comment,comment);
            }

            @Override
            public void onWaiting(int max, int progressSecond, int minute) {
                postStateNotification(nId, String.format("已监控%s分钟，%s秒后更新状态，评论：%s", minute, max - progressSecond, comment.comment),
                        comment.rpid,max, progressSecond, false);
            }

            @Override
            public void onStartCheck() {
                postStateNotification(nId, "正在更新评论状态，评论：" + comment.comment,
                        comment.rpid,0, 0, true);
            }

            @Override
            public void onStateNotChange() {
                postStateNotification(nId, "状态未改变，评论：" + comment.comment,
                        comment.rpid,0, 0, true);
            }

            @Override
            public void onStateChange(HistoryComment historyComment, int minute) {
                postResult(nId, "评论状态改变",
                        String.format("状态变更为：%s，监控用时：%s分钟，评论：%s", HistoryComment.getStateDesc(historyComment.lastState),
                                minute,
                                historyComment.comment),comment);
            }

            @Override
            public void onAreaDead(HistoryComment comment) {
                postResult(nId, "评论区寄了",
                        String.format("评论所在评论：%s 已失效，评论：%s", comment.commentArea.sourceId,
                                comment.comment),comment);

            }

            @Override
            public void onRootDead(HistoryComment comment) {
                postResult(nId, "根评论寄了",
                        String.format("楼中楼根评论ID：%s 已被删除或屏蔽", comment.root),comment);
            }

            @Override
            public void onCanceled() {
                notificationManager.cancel(nId);
            }

            @Override
            public void onError(Throwable th) {
                th.printStackTrace();
                postResult(nId,"检查时发生异常",th.toString(),comment);
                tasks.remove(task);
                updateForeground();
            }

            @Override
            public void onComplete() {
                tasks.remove(task);
                updateForeground();
            }
        });
        tasks.add(task);
        updateForeground();
        task.execute();
    }

    private void  postResult(int id, String title, String message,HistoryComment comment) {
        notificationManager.cancel(id);//取消进度条的通知
        Intent intent = new Intent(this, HistoryCommentActivity.class);
        //历史记录定位评论（搜索）
        intent.putExtra("search","[rpid]:"+comment.rpid);
        intent.setAction(Intent.ACTION_VIEW);
        intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        PendingIntent pendingIntent = PendingIntent.getActivity(this,id,intent,PendingIntent.FLAG_MUTABLE);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, NotificationService.CHANNEL_BACKGROUND_TASK_RESULT)
                .setAutoCancel(true)
                .setContentTitle(title)
                .setContentText(message)
                .setContentIntent(pendingIntent)
                .setPriority(Notification.PRIORITY_MAX)
                .setSmallIcon(R.drawable.launcher);
        notificationManager.notify(id, builder.build());
    }

    public void postStateNotification(int id, String message,long rpid, int max, int progress, boolean indeterminate) {
        Intent cancelIntent = new Intent(this, CancelMonitorReceiver.class);
        cancelIntent.putExtra("rpid",rpid);
        PendingIntent cancelPendingIntent = PendingIntent.getBroadcast(
                this, 0, cancelIntent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        NotificationCompat.Builder builder = new NotificationCompat.Builder(this, NotificationService.CHANNEL_BACKGROUND_TASK)
                .setContentTitle("评论状态监控")
                .setContentText(message)
                .setPriority(NotificationCompat.PRIORITY_MIN)
                .setSilent(true)
                .setSound(null) //啥子手机上居然有声音呢😂
                .setOnlyAlertOnce(true)// 防止进度更新时一直弹通知
                .setSmallIcon(R.drawable.launcher)
                .addAction(0, "取消", cancelPendingIntent)
                .setProgress(max, progress, indeterminate)  // 设置通知进度条
                .setOngoing(true);  // 使通知不可移除
        notificationManager.notify(id, builder.build());
    }

    /**
     * 前台服务必须挂着一条通知：监控时用监控服务的通知，否则用正在检查的评论的实时通知。
     * 挂着的那条任务结束后换到其他任务上，都结束了就停止服务。
     * <p>
     * 换的时候要直接startForeground，不能先stopForeground：退出前台会清除启动许可，应用在后台时就再也进不去了
     */
    public void updateForeground() {
        updateForeground(STOP_FOREGROUND_REMOVE);
    }

    /**
     * @param stopFlag 没有任务了要退出前台时，怎么处理挂着的通知。
     *                 要移除就必须在这里移除，刚退出前台时应用自己取消会被系统忽略
     */
    private void updateForeground(int stopFlag) {
        boolean monitoring = !tasks.isEmpty();
        if (foregroundId == foregroundServiceId ? monitoring : checks.containsKey(foregroundId)) {
            return;
        }
        if (monitoring) {
            foregroundId = foregroundServiceId;
            startForeground(foregroundId, newForegroundNotification());
        } else if (!checks.isEmpty()) {
            LiveCommentCheck check = checks.values().iterator().next();
            foregroundId = check.notificationId;
            startForeground(foregroundId, check.getNotification());
        } else {
            if (foregroundId != 0) {
                stopForeground(stopFlag);
                foregroundId = 0;
            }
            stopSelf(lastStartId);
        }
    }

    private Notification newForegroundNotification() {
        return new NotificationCompat.Builder(this, NotificationService.CHANNEL_BACKGROUND_TASK)
                .setContentTitle("评论状态监控服务正在运行……")
                .setPriority(Notification.PRIORITY_LOW)
                .setSmallIcon(R.drawable.launcher)
                .setOngoing(true)
                .build();
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
    }
}
