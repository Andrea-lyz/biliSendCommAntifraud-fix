package icu.freedomIntrovert.biliSendCommAntifraud.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

import java.util.List;

import icu.freedomIntrovert.biliSendCommAntifraud.ByXposedLaunchedActivity;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;

/**
 * 用不存在的评论（rpid为1、2……）走一遍自动检查的真实入口，测试前台服务和通知。
 * <pre>adb shell su -c "am start -n icu.freedomIntrovert.biliSendCommAntifraud/.live.LiveCheckProbeActivity --ei count 2"</pre>
 * count: 同时检查几条，0为只清理留下的待检查记录<br>
 * pictures: 为true则当作带图评论，等待时间更长<br>
 * no_account: 为true则用没有登录的账号，会直接得到“检查失败”；否则用本地账号，要在等待结束前取消，不然会真的去查询这条评论
 */
public class LiveCheckProbeActivity extends Activity {
    private static final int MAX_COUNT = 5;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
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
        }
        if (count > 0) {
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
