package icu.freedomIntrovert.biliSendCommAntifraud;

import android.app.NotificationManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import java.util.Date;

import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveUpdate;
import icu.freedomIntrovert.biliSendCommAntifraud.workerdialog.CheckCommentAreaDialog;
import icu.freedomIntrovert.biliSendCommAntifraud.workerdialog.CommentActionsDialog;

/** 检查结论的详情面板，从屏幕底部弹出，盖在当前应用上。由检查结论的通知打开 */
public class CheckResultActivity extends AppCompatActivity {
    private static final long ANIMATION_MS = 220;

    private View panel;
    private boolean closing = false;

    /**
     * @param notificationId 打开面板后要收起的通知
     * @param comment        没有得出评论状态时为null
     */
    public static Intent newIntent(Context context, int notificationId, CheckReport report, @Nullable HistoryComment comment) {
        Intent intent = new Intent(context, CheckResultActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra("notification_id", notificationId)
                .putExtra("tone", report.tone.name())
                .putExtra("title", report.title)
                .putExtra("short_text", report.shortText)
                .putExtra("message", report.message)
                .putExtra("icon", report.icon)
                .putExtra("action", report.action.name());
        if (comment != null) {
            //没有开启历史评论记录时数据库里查不到，所以要带上评论信息
            intent.putExtra("oid", comment.commentArea.oid)
                    .putExtra("source_id", comment.commentArea.sourceId)
                    .putExtra("area_type", comment.commentArea.type)
                    .putExtra("rpid", comment.rpid)
                    .putExtra("parent", comment.parent)
                    .putExtra("root", comment.root)
                    .putExtra("uid", comment.uid)
                    .putExtra("comment", comment.comment)
                    .putExtra("pictures", comment.pictures)
                    .putExtra("date", comment.date.getTime())
                    .putExtra("last_check_date", comment.lastCheckDate.getTime())
                    .putExtra("state", comment.lastState);
        }
        return intent;
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(DialogUtil.inflate(this, R.layout.activity_check_result));
        panel = findViewById(R.id.panel);
        findViewById(R.id.scrim).setOnClickListener(v -> close());
        findViewById(R.id.btn_close).setOnClickListener(v -> close());
        bind();
        if (savedInstanceState == null) {
            panel.post(() -> {
                panel.setTranslationY(panel.getHeight());
                panel.animate().translationY(0).setDuration(ANIMATION_MS).setInterpolator(new DecelerateInterpolator());
            });
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        bind();
    }

    private void bind() {
        Intent intent = getIntent();
        getSystemService(NotificationManager.class).cancel(intent.getIntExtra("notification_id", 0));
        CheckReport report = new CheckReport(LiveUpdate.Tone.valueOf(intent.getStringExtra("tone")),
                intent.getStringExtra("title"), intent.getStringExtra("short_text"),
                intent.getStringExtra("message"), intent.getIntExtra("icon", 0),
                CheckReport.Action.valueOf(intent.getStringExtra("action")));
        HistoryComment comment = intent.hasExtra("rpid") ? readComment(intent) : null;
        if (comment != null) {
            //通知发出后可能已经监控到新状态
            HistoryComment latest = StatisticsDBOpenHelper.getInstance(this).getHistoryComment(comment.rpid);
            if (latest != null) {
                if (!latest.lastState.equals(comment.lastState)) {
                    report = CheckReport.of(latest, false);
                }
                comment = latest;
            }
        }
        ((ImageView) findViewById(R.id.img_state)).setImageResource(report.icon);
        ((TextView) findViewById(R.id.txv_title)).setText(report.title);
        ((TextView) findViewById(R.id.txv_message)).setText(report.message);
        bindActions(report, comment);
    }

    private void bindActions(CheckReport report, @Nullable HistoryComment comment) {
        Button primary = findViewById(R.id.btn_primary);
        primary.setVisibility(View.VISIBLE);
        switch (report.action) {
            case MONITOR:
                primary.setText("监控此评论");
                primary.setOnClickListener(v -> CommentUtil.toMonitoringComment(this, comment));
                break;
            case CHECK_AREA:
                primary.setText("戒严检查");
                primary.setOnClickListener(v -> new CheckCommentAreaDialog(this).show(comment));
                break;
            case PENDING_LIST:
                primary.setText(R.string.pending_check_comment_list);
                primary.setOnClickListener(v -> {
                    startActivity(new Intent(this, PendingCheckCommentsActivity.class));
                    finish();
                });
                break;
            case HISTORY:
                primary.setText("查看历史记录");
                primary.setOnClickListener(v -> {
                    startActivity(HistoryCommentActivity.newIntent(this, getIntent().getLongExtra("history_rpid", 0)));
                    finish();
                });
                break;
            default:
                primary.setVisibility(View.GONE);
        }
        View secondary = findViewById(R.id.btn_secondary);
        secondary.setVisibility(comment == null || report.tone == LiveUpdate.Tone.OK ? View.GONE : View.VISIBLE);
        secondary.setOnClickListener(v -> CommentActionsDialog.show(this, comment));
    }

    private static HistoryComment readComment(Intent intent) {
        CommentArea area = new CommentArea(intent.getLongExtra("oid", 0),
                intent.getStringExtra("source_id"), intent.getIntExtra("area_type", 0));
        HistoryComment comment = new HistoryComment(new Comment(area, intent.getLongExtra("rpid", 0),
                intent.getLongExtra("parent", 0), intent.getLongExtra("root", 0),
                intent.getStringExtra("comment"), intent.getStringExtra("pictures"),
                new Date(intent.getLongExtra("date", 0)), intent.getLongExtra("uid", 0)));
        comment.lastCheckDate = new Date(intent.getLongExtra("last_check_date", 0));
        comment.setFirstStateAndCurrentState(intent.getStringExtra("state"));
        return comment;
    }

    private void close() {
        if (closing) {
            return;
        }
        closing = true;
        panel.animate().translationY(panel.getHeight()).setDuration(ANIMATION_MS).withEndAction(this::finish);
    }

    @Override
    public void finish() {
        super.finish();
        overridePendingTransition(0, 0);
    }
}
