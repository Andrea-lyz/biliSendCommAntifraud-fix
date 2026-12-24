package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/**
 * 决定"无账号下找不到评论"时该下什么结论。
 * <p>
 * 新评论对无账号访客不是立即可见的，实测可超过1分钟、约5分钟才公开。公开之前无账号接口返回
 * 12006"没有该评论"，与真正的ShadowBan完全一样，但自己账号获取到的 {@link BiliComment#state} 不同。
 * 状态码不明确时再靠时间区分：发布未满 {@link #SETTLE_MS} 只算"疑似审核中"，满了仍不可见才判定ShadowBan。
 */
public final class RecheckPolicy {
    public static final int SETTLE_MINUTES = 30;
    static final long SETTLE_MS = SETTLE_MINUTES * 60_000L;
    /** 前台弹窗内的复核间隔，之后转为后台监控 */
    private static final long[] DELAYS_MS = {5_000, 10_000};

    /** 刚发布还没公开，此时下不了结论 */
    public static boolean isPending(HistoryComment comment) {
        //申诉提示无可申诉的评论，疑似审核中时会保持"疑似正常"
        return (HistoryComment.STATE_UNDER_REVIEW.equals(comment.lastState)
                || HistoryComment.STATE_SUSPECTED_NO_PROBLEM.equals(comment.lastState))
                && !isSettled(comment.ageMs());
    }

    /** 该评论是否已经确定不能正常显示。没有检查记录的评论按不能显示处理 */
    public static boolean isKnownHidden(Comment comment) {
        if (!(comment instanceof HistoryComment)) {
            return true;
        }
        HistoryComment historyComment = (HistoryComment) comment;
        return !HistoryComment.STATE_NORMAL.equals(historyComment.lastState) && !isPending(historyComment);
    }

    private RecheckPolicy() {}

    public static int maxRechecks() {
        return DELAYS_MS.length;
    }

    /**
     * @param rechecksDone 已复核次数
     * @param commentAgeMs 评论已发布的时长。本机时钟比服务器慢时可能为负
     * @return 下次复核前要等待的毫秒数，-1为不再复核
     */
    public static long nextDelayMs(int rechecksDone, long commentAgeMs) {
        if (rechecksDone < 0 || rechecksDone >= DELAYS_MS.length || isSettled(commentAgeMs)) {
            return -1;
        }
        return DELAYS_MS[rechecksDone];
    }

    /** @return 评论发布是否已足够久，可以下否定结论 */
    public static boolean isSettled(long commentAgeMs) {
        return commentAgeMs >= SETTLE_MS;
    }

    /**
     * 自己账号能看到、无账号看不到的评论应处的状态
     *
     * @param accountView 自己账号获取到的该评论，可为null
     * @param everPublic  之前是否检查到过正常显示，是则说明已经公开过，现在看不到就是被ban
     */
    public static String hiddenState(BiliComment accountView, long commentAgeMs, boolean everPublic) {
        int state = accountView == null ? BiliComment.STATE_NORMAL : accountView.state;
        if (state == BiliComment.STATE_SHADOW_BAN) {
            return HistoryComment.STATE_SHADOW_BAN;
        }
        if (state == BiliComment.STATE_UNDER_REVIEW) {
            return HistoryComment.STATE_UNDER_REVIEW;
        }
        return everPublic || isSettled(commentAgeMs)
                ? HistoryComment.STATE_SHADOW_BAN : HistoryComment.STATE_UNDER_REVIEW;
    }

    /** @return 后台监控多少分钟后，最后一次检查必定在 {@link #SETTLE_MS} 之后 */
    public static int monitorMinutes(long commentAgeMs) {
        long remaining = SETTLE_MS - Math.max(0, commentAgeMs);
        return (int) (Math.max(0, remaining) / 60_000) + 2;
    }
}
