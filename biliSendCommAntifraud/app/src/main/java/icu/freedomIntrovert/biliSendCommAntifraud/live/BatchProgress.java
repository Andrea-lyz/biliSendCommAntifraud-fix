package icu.freedomIntrovert.biliSendCommAntifraud.live;

/** 批量复查的进度 */
public final class BatchProgress {
    private final int total;

    public BatchProgress(int total) {
        this.total = total;
    }

    public LiveUpdate preparing() {
        return update("批量复查", "正在检查账号", "准备中", 0, 0);
    }

    /** @param comment 已截短的评论正文 */
    public LiveUpdate checking(int index, String comment) {
        String count = (index + 1) + "/" + total;
        return update("批量复查 " + count, "“" + comment + "”", count, 0, index);
    }

    /** 被B站风控拦截，过一会从同一条继续 */
    public LiveUpdate paused(int index, int remainingSeconds, long now) {
        return new LiveUpdate(LiveUpdate.Tone.PENDING, "被B站风控拦截，暂停中", "稍后从第" + (index + 1) + "条继续，共" + total + "条",
                null, now + remainingSeconds * 1000L, LiveUpdate.SINGLE_SEGMENT, percent(index), true);
    }

    private LiveUpdate update(String title, String text, String shortText, long countdownTo, int index) {
        return new LiveUpdate(LiveUpdate.Tone.RUNNING, title, text, shortText, countdownTo,
                LiveUpdate.SINGLE_SEGMENT, percent(index), true);
    }

    private int percent(int index) {
        return LiveUpdate.MAX_PROGRESS * index / total;
    }
}
