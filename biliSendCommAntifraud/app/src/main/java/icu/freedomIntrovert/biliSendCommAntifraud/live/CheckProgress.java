package icu.freedomIntrovert.biliSendCommAntifraud.live;

/**
 * 检测一条评论的各个阶段在实时通知上的样子。
 * <p>
 * 进度条分四段：等待、查找、复核、判定。大多数评论第一次就能找到，不会经过复核段。
 */
public final class CheckProgress {
    /** 各段长度，合计为 {@link LiveUpdate#MAX_PROGRESS} */
    static final int[] SEGMENTS = {40, 20, 25, 15};
    private static final int LOOKUP_START = SEGMENTS[0];
    private static final int RECHECK_START = LOOKUP_START + SEGMENTS[1];
    private static final int VERDICT_START = RECHECK_START + SEGMENTS[2];

    private final String comment;
    private String waitTitle;
    private long waitTotalMs;
    private long waitEndsAt;
    private int waitFrom, waitTo;
    /** 查找完成后进度停留的位置，复核后不能倒退 */
    private int reached = 0;

    /** @param comment 已截短的评论正文 */
    public CheckProgress(String comment) {
        this.comment = "“" + comment + "”";
    }

    public LiveUpdate preparing() {
        return running("准备检查评论", "准备中", 0);
    }

    public LiveUpdate waiting(long totalMs, boolean hasPictures, long now) {
        return startWait(hasPictures ? "评论包含图片，稍后检查" : "稍后检查评论", totalMs, now, 0, LOOKUP_START);
    }

    /** 无账号下没找到，等待第times次复核 */
    public LiveUpdate waitingRecheck(int times, int maxTimes, long totalMs, long now) {
        int from = RECHECK_START + SEGMENTS[2] * (times - 1) / maxTimes;
        int to = RECHECK_START + SEGMENTS[2] * times / maxTimes;
        return startWait("暂未公开，稍后复核（" + times + "/" + maxTimes + "）", totalMs, now, from, to);
    }

    /** 等待期间更新进度。倒计时由系统走，结束时刻不变 */
    public LiveUpdate waited(long elapsedMs) {
        long elapsed = Math.max(0, Math.min(waitTotalMs, elapsedMs));
        reached = waitTotalMs <= 0 ? waitTo : (int) (waitFrom + (waitTo - waitFrom) * elapsed / waitTotalMs);
        return new LiveUpdate(LiveUpdate.Tone.RUNNING, waitTitle, comment, null, waitEndsAt, SEGMENTS, reached, true);
    }

    public LiveUpdate savingPictures(int total, int index) {
        String count = (index + 1) + "/" + total;
        return running("正在保存评论图片 " + count, "存图" + count, LOOKUP_START);
    }

    public LiveUpdate checking() {
        return running("正在检查评论", "检查中", LOOKUP_START + SEGMENTS[1] / 2);
    }

    /** 无账号下没找到，正在用自己的账号判断原因 */
    public LiveUpdate judging() {
        return running("无账号下未找到，正在判断状态", "判定中", VERDICT_START);
    }

    private LiveUpdate startWait(String title, long totalMs, long now, int from, int to) {
        waitTitle = title;
        waitTotalMs = totalMs;
        waitEndsAt = now + totalMs;
        waitFrom = from;
        waitTo = to;
        return waited(0);
    }

    private LiveUpdate running(String title, String shortText, int progress) {
        reached = Math.max(reached, progress);
        return new LiveUpdate(LiveUpdate.Tone.RUNNING, title, comment, shortText, 0, SEGMENTS, reached, false);
    }
}
