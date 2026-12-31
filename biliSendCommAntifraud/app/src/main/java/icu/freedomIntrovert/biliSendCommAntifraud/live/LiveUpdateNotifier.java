package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

import androidx.annotation.ColorInt;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;

import icu.freedomIntrovert.biliSendCommAntifraud.NotificationService;
import icu.freedomIntrovert.biliSendCommAntifraud.R;

/**
 * 把 {@link LiveUpdate} 变成 Android 16 的实时更新通知，ColorOS 会把它显示成流体云，其他系统显示成各自的实时通知。
 * <p>
 * 系统只提升满足这些条件的通知：常驻、有标题、没有自定义布局、不着色、渠道重要性高于MIN。
 * 此外用户要允许，见 {@link #canPromote}。
 */
public final class LiveUpdateNotifier {
    /** ColorOS私有字段：胶囊文字的颜色，其他系统会忽略 */
    private static final String EXTRA_OPLUS_SHORT_TEXT_COLOR = "oplus.shortCriticalTextColor";

    /** 不需要处理的结论显示多久 */
    private static final long BRIEF_RESULT_MS = 8_000;

    private final Context context;
    private final boolean live;

    /** @param live 是否显示为实时更新，否则是普通通知 */
    public LiveUpdateNotifier(Context context, boolean live) {
        this.context = context;
        this.live = live;
        NotificationService.getInstance(context);
    }

    /** 用户是否允许把通知显示为实时更新，ColorOS默认不允许。低于Android 16时没有这个功能 */
    public static boolean canPromote(Context context) {
        return Build.VERSION.SDK_INT >= 36 && NotificationManagerCompat.from(context).canPostPromotedNotifications();
    }

    /** 进行中的任务，不可移除 */
    public NotificationCompat.Builder progress(LiveUpdate update, @Nullable PendingIntent open) {
        NotificationCompat.Builder builder = base(live ? NotificationService.CHANNEL_LIVE_PROGRESS
                : NotificationService.CHANNEL_BACKGROUND_TASK, update, open)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOnlyAlertOnce(true)
                .setOngoing(true)
                .setRequestPromotedOngoing(live)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE);
        if (update.countdownTo > 0) {
            //ColorOS的卡片会用倒计时代替正文，所以正文要另外放一份
            builder.setWhen(update.countdownTo).setShowWhen(true)
                    .setUsesChronometer(true).setChronometerCountDown(true)
                    .setSubText(live ? update.text : null);
        }
        if (Build.VERSION.SDK_INT < 36) {
            return builder.setProgress(LiveUpdate.MAX_PROGRESS, update.progress, false);
        }
        return builder.setStyle(progressStyle(update));
    }

    /** 普通通知形式的结论 */
    public Notification plainResult(LiveUpdate update, PendingIntent open) {
        return base(NotificationService.CHANNEL_BACKGROUND_TASK_RESULT, update, open)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(update.text))
                .setAutoCancel(true)
                .addAction(0, "查看详情", open)
                .build();
    }

    /** 实时更新形式的结论，显示一会就消失 */
    public Notification briefResult(LiveUpdate update, PendingIntent open) {
        return liveResult(NotificationService.CHANNEL_LIVE_PROGRESS, update, open)
                .setTimeoutAfter(BRIEF_RESULT_MS)
                .build();
    }

    /** 实时更新形式的结论，一直显示到用户处理 */
    public Notification stayingResult(LiveUpdate update, PendingIntent open, PendingIntent dismiss) {
        return liveResult(NotificationService.CHANNEL_BACKGROUND_TASK_RESULT, update, open)
                .setPriority(NotificationCompat.PRIORITY_MAX)
                .addAction(0, "知道了", dismiss)
                .build();
    }

    private NotificationCompat.Builder liveResult(String channel, LiveUpdate update, PendingIntent open) {
        return base(channel, update, open)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setStyle(progressStyle(update))
                .setAutoCancel(true)
                .setOngoing(true)
                .setRequestPromotedOngoing(true)
                .addAction(0, "查看详情", open);
    }

    private NotificationCompat.Builder base(String channel, LiveUpdate update, @Nullable PendingIntent open) {
        int color = color(update.tone);
        Bundle extras = new Bundle();
        extras.putInt(EXTRA_OPLUS_SHORT_TEXT_COLOR, color);
        return new NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_comment_check)
                .setColor(color)
                .setContentTitle(update.title)
                .setContentText(update.text)
                .setShortCriticalText(update.shortText)
                .setShowWhen(false)
                .setContentIntent(open)
                .addExtras(extras);
    }

    private NotificationCompat.ProgressStyle progressStyle(LiveUpdate update) {
        int color = color(update.tone);
        NotificationCompat.ProgressStyle style = new NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(update.progress);
        for (int length : update.segments) {
            style.addProgressSegment(new NotificationCompat.ProgressStyle.Segment(length).setColor(color));
        }
        return style;
    }

    @ColorInt
    private int color(LiveUpdate.Tone tone) {
        switch (tone) {
            case OK:
                return ContextCompat.getColor(context, R.color.green);
            case PENDING:
                return ContextCompat.getColor(context, R.color.orange);
            case BAD:
                return ContextCompat.getColor(context, R.color.red);
            default:
                return ContextCompat.getColor(context, R.color.pink);
        }
    }
}
