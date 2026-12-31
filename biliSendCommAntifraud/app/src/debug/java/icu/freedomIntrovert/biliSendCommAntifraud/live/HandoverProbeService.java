package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import icu.freedomIntrovert.biliSendCommAntifraud.CommentMonitoringService;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;

/**
 * 测试检查完转为监控：不真的检查，等待几秒后直接当作得出了“待公开”的结论。由{@link LiveCheckProbeActivity}启动
 */
public class HandoverProbeService extends CommentMonitoringService {
    private boolean started = false;

    @Override
    public void onProgress(LiveJob job) {
        super.onProgress(job);
        if (job instanceof LiveCommentCheck && !started) {
            started = true;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                boolean continued = continueMonitoring(job,
                        StatisticsDBOpenHelper.getInstance(this).getHistoryComment(job.rpid));
                Log.i("BiliAntifraud", "event=handover_probe continued=" + continued + " id=" + job.notificationId);
                job.handOver();
                job.cancel();
            }, 4000);
        }
    }
}
