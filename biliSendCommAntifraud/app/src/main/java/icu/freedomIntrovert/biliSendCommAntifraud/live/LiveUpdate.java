package icu.freedomIntrovert.biliSendCommAntifraud.live;

/** 一条实时通知（流体云）要显示的内容。不依赖Android，便于测试 */
public final class LiveUpdate {
    /** 进度条总长 */
    public static final int MAX_PROGRESS = 100;
    /** 进度条不分段 */
    static final int[] SINGLE_SEGMENT = {MAX_PROGRESS};

    public enum Tone {
        /** 进行中 */
        RUNNING,
        /** 评论正常 */
        OK,
        /** 还下不了结论 */
        PENDING,
        /** 评论异常或检测失败 */
        BAD
    }

    public final Tone tone;
    /** 展开卡片的标题 */
    public final String title;
    /** 展开卡片的正文 */
    public final String text;
    /** 胶囊上的文字，尽量不超过4个字。为null时胶囊显示倒计时 */
    public final String shortText;
    /** 倒计时结束的时刻（毫秒时间戳），0为没有倒计时 */
    public final long countdownTo;
    /** 进度条各段的长度，合计为 {@link #MAX_PROGRESS} */
    public final int[] segments;
    public final int progress;
    /** 是否可以取消 */
    public final boolean cancelable;

    LiveUpdate(Tone tone, String title, String text, String shortText, long countdownTo,
               int[] segments, int progress, boolean cancelable) {
        this.tone = tone;
        this.title = title;
        this.text = text;
        this.shortText = shortText;
        this.countdownTo = countdownTo;
        this.segments = segments;
        this.progress = Math.max(0, Math.min(MAX_PROGRESS, progress));
        this.cancelable = cancelable;
    }

    /** 已有结论，进度条走满 */
    public static LiveUpdate finished(Tone tone, String title, String text, String shortText) {
        return new LiveUpdate(tone, title, text, shortText, 0, SINGLE_SEGMENT, MAX_PROGRESS, false);
    }
}
