package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.CommentReplyPage;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.GeneralResponse;

/**
 * 等待并判断测试评论（戒严检查、敏感词扫描等发出的）是正常还是被ban。
 * <p>
 * 新评论先处于待公开状态，此时无账号看不到不代表被ban，要等到状态明确；等不到就是{@link Verdict#UNDETERMINED}，
 * 不能当作被ban处理。
 */
public final class TestCommentJudge {
    static final long MAX_WAIT_MS = 10 * 60_000;
    static final long POLL_MS = 10_000;
    private static final long TICK_MS = 1_000;

    public enum Verdict {VISIBLE, BANNED, UNDETERMINED}

    /** 对测试评论的查询 */
    interface Probe {
        /** 发布者自己的账号获取该评论的回复页 */
        GeneralResponse<CommentReplyPage> asAuthor() throws IOException;

        /** 无账号获取该评论的回复页 */
        GeneralResponse<CommentReplyPage> asAnonymous() throws IOException;
    }

    public interface Progress {
        void onWaitPublish(int waitedSeconds, int maxSeconds);
    }

    interface Sleeper {
        void sleep(long ms) throws InterruptedException;
    }

    interface StopSignal {
        boolean isStopped();
    }

    private TestCommentJudge() {}

    static Verdict judge(Probe probe, Progress progress, StopSignal stop, Sleeper sleeper)
            throws IOException, BiliBiliApiException, InterruptedException {
        for (long waited = 0; ; ) {
            if (stop.isStopped()) {
                return Verdict.UNDETERMINED;
            }
            IOException networkError = null;
            try {
                Verdict verdict = probeOnce(probe);
                if (verdict != Verdict.UNDETERMINED) {
                    return verdict;
                }
            } catch (IOException e) {
                //等待时间较长，偶尔断网不应导致整个检查失败
                networkError = e;
            }
            if (waited >= MAX_WAIT_MS) {
                if (networkError != null) {
                    throw networkError;
                }
                return Verdict.UNDETERMINED;
            }
            for (long next = waited + POLL_MS; waited < next; waited += TICK_MS) {
                progress.onWaitPublish((int) (waited / 1000), (int) (MAX_WAIT_MS / 1000));
                sleeper.sleep(TICK_MS);
                if (stop.isStopped()) {
                    return Verdict.UNDETERMINED;
                }
            }
        }
    }

    private static Verdict probeOnce(Probe probe) throws IOException, BiliBiliApiException {
        GeneralResponse<CommentReplyPage> author = probe.asAuthor();
        if (author.code == GeneralResponse.CODE_COMMENT_DELETED) {
            return Verdict.BANNED;
        }
        if (author.code == GeneralResponse.CODE_COMMENT_NOT_THIS) {
            //刚发送，还没同步
            return Verdict.UNDETERMINED;
        }
        if (!author.isSuccess()) {
            throw new BiliBiliApiException(author, "检查测试评论失败（有账号）");
        }
        int state = author.data == null || author.data.root == null
                ? BiliComment.STATE_NORMAL : author.data.root.state;
        if (state == BiliComment.STATE_SHADOW_BAN) {
            return Verdict.BANNED;
        }
        if (state == BiliComment.STATE_UNDER_REVIEW) {
            return Verdict.UNDETERMINED;
        }
        GeneralResponse<CommentReplyPage> anonymous = probe.asAnonymous();
        if (anonymous.isSuccess()) {
            return Verdict.VISIBLE;
        }
        if (GeneralResponse.isCommentUnavailable(anonymous.code)) {
            return Verdict.UNDETERMINED;
        }
        throw new BiliBiliApiException(anonymous, "检查测试评论失败（无账号）");
    }
}
