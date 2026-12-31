package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import java.util.Date;
import java.util.List;

import icu.freedomIntrovert.biliSendCommAntifraud.ByXposedLaunchedActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.CommentMonitoringService;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;

/**
 * 用不存在的评论（rpid为1、2……）走一遍自动检查的真实入口，测试前台服务和通知。
 * <pre>adb shell su -c "am start -n icu.freedomIntrovert.biliSendCommAntifraud/.live.LiveCheckProbeActivity --ei count 2"</pre>
 * count: 同时检查几条，0为只清理留下的待检查记录<br>
 * monitor: 为true则改为监控，要在1分钟内停止，不然会真的去查询这条评论<br>
 * handover: 为true则测试检查完转为监控，见{@link HandoverProbeService}<br>
 * rpid: 监控一条已有的历史评论，会真的查询，minutes为时长<br>
 * pictures: 为true则当作带图评论，等待时间更长<br>
 * no_account: 为true则用没有登录的账号，会直接得到“检查失败”；否则用本地账号，要在等待结束前取消，不然会真的去查询这条评论
 */
public class LiveCheckProbeActivity extends Activity {
    private static final int MAX_COUNT = 5;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        long existing = getIntent().getLongExtra("rpid", 0);
        if (existing != 0) {
            CommentMonitoringService.startMonitor(this, existing, getIntent().getIntExtra("minutes", 1));
            finish();
            return;
        }
        int count = Math.min(getIntent().getIntExtra("count", 1), MAX_COUNT);
        long uid = 1;
        if (!getIntent().getBooleanExtra("no_account", false)) {
            List<Account> accounts = AccountManger.getInstance(this).getAccounts();
            if (!accounts.isEmpty()) {
                uid = accounts.get(0).uid;
            }
        }
        String pictures = getIntent().getBooleanExtra("pictures", false) ? "[{\"img_src\":\"\"}]" : null;
        //已有的记录不会被覆盖，不清理的话会用上一次的内容
        for (int rpid = 1; rpid <= MAX_COUNT; rpid++) {
            StatisticsDBOpenHelper.getInstance(this).deletePendingCheckComment(rpid);
            StatisticsDBOpenHelper.getInstance(this).deleteHistoryComment(rpid);
        }
        if (getIntent().getBooleanExtra("handover", false)) {
            Comment comment = new Comment(new CommentArea(1, "BV1", 1), 1, 0, 0, "测试转为监控的示例评论", null, new Date(), uid);
            HistoryComment history = new HistoryComment(comment);
            history.lastCheckDate = new Date();
            history.setFirstStateAndCurrentState(HistoryComment.STATE_UNDER_REVIEW);
            //保存历史记录时会删除待检查的，所以要先保存
            StatisticsDBOpenHelper.getInstance(this).insertHistoryComment(history);
            StatisticsDBOpenHelper.getInstance(this).insertPendingCheckComment(comment);
            startForegroundService(new Intent(this, HandoverProbeService.class).setAction("check")
                    .putExtra("rpid", 1L).putExtra("wait_ms", 20_000L));
        } else if (count > 0 && getIntent().getBooleanExtra("monitor", false)) {
            for (int rpid = 1; rpid <= count; rpid++) {
                HistoryComment comment = new HistoryComment(new Comment(new CommentArea(1, "BV1", 1), rpid, 0, 0,
                        "测试监控的示例评论" + rpid, null, new Date(), uid));
                comment.lastCheckDate = new Date();
                comment.setFirstStateAndCurrentState(HistoryComment.STATE_UNDER_REVIEW);
                StatisticsDBOpenHelper.getInstance(this).insertHistoryComment(comment);
                CommentMonitoringService.startMonitor(this, rpid, 30);
            }
        } else if (count > 0) {
            Intent[] intents = new Intent[count];
            for (int i = 0; i < count; i++) {
                intents[i] = new Intent(this, ByXposedLaunchedActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_MULTIPLE_TASK)
                        .putExtra("action", ByXposedLaunchedActivity.ACTION_CHECK_COMMENT)
                        .putExtra("oid", 1L).putExtra("type", 1).putExtra("source_id", "BV1")
                        .putExtra("rpid", i + 1L).putExtra("root", 0L).putExtra("parent", 0L)
                        .putExtra("comment_text", "测试流体云的示例评论" + (i + 1))
                        .putExtra("pictures", pictures)
                        .putExtra("ctime", System.currentTimeMillis() / 1000).putExtra("uid", uid);
            }
            for (Intent intent : intents) {
                startActivity(intent);
            }
        }
        finish();
    }
}
