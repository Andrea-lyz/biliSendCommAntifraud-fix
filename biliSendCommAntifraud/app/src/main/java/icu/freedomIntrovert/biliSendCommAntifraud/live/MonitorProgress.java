package icu.freedomIntrovert.biliSendCommAntifraud.live;

/** 监控一条评论时在实时通知上的样子：倒计时到监控结束，每次检查后更新次数和进度 */
public final class MonitorProgress {
    private final String comment;
    private final String title;
    private final long startedAt;
    private final long endsAt;
    private int checks = 0;

    /**
     * @param comment 已截短的评论正文
     * @param pending 是否在等评论公开
     */
    public MonitorProgress(String comment, boolean pending, int minutes, long now) {
        this.comment = "“" + comment + "”";
        this.title = pending ? "监控中，等待评论公开" : "正在监控评论";
        this.startedAt = now;
        this.endsAt = now + minutes * 60_000L;
    }

    /** 刚检查完，评论还没公开 */
    public LiveUpdate started() {
        return new LiveUpdate(LiveUpdate.Tone.PENDING, "评论还没公开，已开始监控", comment, "待公开",
                0, LiveUpdate.SINGLE_SEGMENT, 0, true);
    }

    public LiveUpdate waiting(long now) {
        boolean lastCheck = now >= endsAt;
        int progress = lastCheck ? LiveUpdate.MAX_PROGRESS
                : (int) (LiveUpdate.MAX_PROGRESS * Math.max(0, now - startedAt) / (endsAt - startedAt));
        return new LiveUpdate(LiveUpdate.Tone.RUNNING, title,
                checks == 0 ? comment : "已检查" + checks + "次 " + comment,
                //时间到了还要检查最后一次，倒计时不能继续走成负数
                lastCheck ? "检查中" : null, lastCheck ? 0 : endsAt,
                LiveUpdate.SINGLE_SEGMENT, progress, true);
    }

    /** 又检查了一次，状态没有变化 */
    public LiveUpdate checked(long now) {
        checks++;
        return waiting(now);
    }
}
