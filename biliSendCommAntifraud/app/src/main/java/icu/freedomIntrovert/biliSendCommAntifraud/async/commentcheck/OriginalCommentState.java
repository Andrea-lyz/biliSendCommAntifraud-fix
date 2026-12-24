package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import androidx.annotation.Nullable;

import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;

/** 发测试评论之前复查原评论的结果，因为历史记录里的状态可能已经过时 */
public enum OriginalCommentState {
    /** 确实不能正常显示，可以继续检查 */
    HIDDEN(""),
    VISIBLE("原评论现在能正常显示，没有被ban，不需要再检查"),
    PENDING("原评论还没有公开，暂时不能确定是否被ban，请过几分钟再来检查"),
    UNKNOWN("无法确认原评论现在是否被ban（评论区已关闭、根评论失效或没有评论所属账号），没有继续检查");

    /** 不继续检查的原因 */
    public final String stopReason;

    OriginalCommentState(String stopReason) {
        this.stopReason = stopReason;
    }

    /** @param rechecked 复查后的评论，为null说明无法复查 */
    static OriginalCommentState of(@Nullable HistoryComment rechecked) {
        if (rechecked == null) {
            return UNKNOWN;
        }
        if (HistoryComment.STATE_NORMAL.equals(rechecked.lastState)) {
            return VISIBLE;
        }
        return RecheckPolicy.isPending(rechecked) ? PENDING : HIDDEN;
    }
}
