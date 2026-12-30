package icu.freedomIntrovert.biliSendCommAntifraud.live;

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

    private final Context context;

    public LiveUpdateNotifier(Context context) {
        this.context = context;
        NotificationService.getInstance(context);
    }

    /** 用户是否允许把通知显示为实时更新，ColorOS默认不允许。低于Android 16时没有这个功能 */
    public static boolean canPromote(Context context) {
        return Build.VERSION.SDK_INT >= 36 && NotificationManagerCompat.from(context).canPostPromotedNotifications();
    }

    /**
     * @param channel 进度用 {@link NotificationService#CHANNEL_LIVE_PROGRESS}，需要提醒的结果用
     *                {@link NotificationService#CHANNEL_BACKGROUND_TASK_RESULT}
     */
    public NotificationCompat.Builder builder(String channel, LiveUpdate update, @Nullable PendingIntent contentIntent) {
        int color = color(update.tone);
        Bundle extras = new Bundle();
        extras.putInt(EXTRA_OPLUS_SHORT_TEXT_COLOR, color);
        NotificationCompat.Builder builder = new NotificationCompat.Builder(context, channel)
                .setSmallIcon(R.drawable.ic_stat_comment_check)
                .setColor(color)
                .setContentTitle(update.title)
                .setContentText(update.text)
                .setShortCriticalText(update.shortText)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setContentIntent(contentIntent)
                .setOngoing(true)
                .setRequestPromotedOngoing(true)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
                .addExtras(extras);
        if (update.countdownTo > 0) {
            //ColorOS的卡片会用倒计时代替正文，所以正文要另外放一份
            builder.setWhen(update.countdownTo).setShowWhen(true)
                    .setUsesChronometer(true).setChronometerCountDown(true)
                    .setSubText(update.text);
        } else {
            builder.setShowWhen(false);
        }
        NotificationCompat.ProgressStyle style = new NotificationCompat.ProgressStyle()
                .setStyledByProgress(true)
                .setProgress(update.progress);
        for (int length : CheckProgress.SEGMENTS) {
            style.addProgressSegment(new NotificationCompat.ProgressStyle.Segment(length).setColor(color));
        }
        return builder.setStyle(style);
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
