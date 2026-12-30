package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** 收起一条结论通知。实时更新必须是常驻通知，用户不一定能划掉 */
public class LiveNotificationReceiver extends BroadcastReceiver {
    static PendingIntent dismissIntent(Context context, int notificationId) {
        Intent intent = new Intent(context, LiveNotificationReceiver.class).putExtra("notification_id", notificationId);
        return PendingIntent.getBroadcast(context, notificationId, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        context.getSystemService(NotificationManager.class).cancel(intent.getIntExtra("notification_id", 0));
    }
}
