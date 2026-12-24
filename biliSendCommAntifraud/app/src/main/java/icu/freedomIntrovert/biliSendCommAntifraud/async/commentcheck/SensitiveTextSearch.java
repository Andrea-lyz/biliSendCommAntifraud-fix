package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.SensitiveScanResult;

/**
 * 敏感词扫描的逐段查找：每一步发送{@link #textToSend()}（全文开头的一部分），再根据它是否被ban缩小范围，
 * 直到剩下的部分不足{@link #MIN_SPLIT_LENGTH}个字符。
 */
final class SensitiveTextSearch {
    private static final int MIN_SPLIT_LENGTH = 8;

    private final String text;
    /** text[0, normalEnd) 已确认正常，敏感内容的末尾在 text[normalEnd, unusualEnd) 里 */
    private int normalEnd = 0;
    private int unusualEnd;

    SensitiveTextSearch(String text) {
        this.text = text;
        this.unusualEnd = text.length();
    }

    boolean hasNext() {
        return unusualEnd - normalEnd >= MIN_SPLIT_LENGTH;
    }

    String textToSend() {
        return text.substring(0, middle());
    }

    int normalEnd() {
        return normalEnd;
    }

    int middle() {
        return normalEnd + (unusualEnd - normalEnd) / 2;
    }

    int unusualEnd() {
        return unusualEnd;
    }

    /** 记录{@link #textToSend()}的检查结果 */
    void onChecked(boolean visible) {
        if (visible) {
            normalEnd = middle();
        } else {
            unusualEnd = middle();
        }
    }

    SensitiveScanResult result() {
        return new SensitiveScanResult(normalEnd, unusualEnd);
    }
}
