package icu.freedomIntrovert.biliSendCommAntifraud.live;

/** 靠发送测试评论来判断的任务的进度：戒严检查、是否仅在此评论区被ban、敏感词扫描 */
public final class TestCommentProgress {
    /** 每一步里各阶段开始时的进度，百分比 */
    private static final int WAITING = 20;
    private static final int CHECKING = 50;

    private final String name;
    private final String comment;
    private int step = 0;
    private int steps = 1;

    /** @param comment 已截短的评论正文 */
    public TestCommentProgress(String name, String comment) {
        this.name = name;
        this.comment = "“" + comment + "”";
    }

    /** 要发送多条测试评论时，当前是第几条，从1开始 */
    public void setStep(int step, int steps) {
        this.steps = Math.max(1, steps);
        this.step = Math.max(0, Math.min(step, this.steps) - 1);
    }

    /** @param shortText 不超过4个字 */
    public LiveUpdate working(String status, String shortText) {
        return update(status, shortText, 0, 0);
    }

    /** 测试评论已发送，等一会再检查 */
    public LiveUpdate waiting(String status, long waitMs, long now) {
        return update(status, null, now + waitMs, WAITING);
    }

    public LiveUpdate checking() {
        return update("正在检查测试评论", "检查中", 0, CHECKING);
    }

    /** 测试评论还没公开。实际时间会比计划的长，所以每次都要重新计算，不然倒计时会走成负数 */
    public LiveUpdate waitingPublish(int waitedSeconds, int maxSeconds, long now) {
        return update("等待测试评论公开，通常要几分钟", null, now + (maxSeconds - waitedSeconds) * 1000L,
                CHECKING + (100 - CHECKING) * waitedSeconds / maxSeconds);
    }

    private LiveUpdate update(String status, String shortText, long countdownTo, int percentOfStep) {
        String title = steps == 1 ? name : name + " " + (step + 1) + "/" + steps;
        return new LiveUpdate(LiveUpdate.Tone.RUNNING, title, status + " " + comment, shortText, countdownTo,
                LiveUpdate.SINGLE_SEGMENT, (step * 100 + percentOfStep) * LiveUpdate.MAX_PROGRESS / (steps * 100), true);
    }
}
