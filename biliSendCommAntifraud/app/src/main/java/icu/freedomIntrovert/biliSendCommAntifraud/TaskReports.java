package icu.freedomIntrovert.biliSendCommAntifraud;

import java.util.ArrayList;
import java.util.List;

import icu.freedomIntrovert.biliSendCommAntifraud.CheckReport.Action;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.OriginalCommentState;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.SensitiveScanResult;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveUpdate.Tone;

/** 应用内长任务的结论：批量复查、敏感词扫描、戒严检查。对话框、通知和结果面板共用同一份文案 */
public final class TaskReports {
    private TaskReports() {}

    /** 统计批量复查的结果 */
    public static final class BatchResult {
        private int unchanged, recovered, abnormal, unavailable;

        public void checked(String oldState, String newState) {
            if (newState.equals(oldState)) {
                unchanged++;
            } else if (HistoryComment.STATE_NORMAL.equals(newState)) {
                recovered++;
            } else {
                abnormal++;
            }
        }

        /** 评论区或根评论已失效 */
        public void unavailable() {
            unavailable++;
        }

        public int count() {
            return unchanged + recovered + abnormal + unavailable;
        }

        public CheckReport report() {
            List<String> parts = new ArrayList<>();
            addPart(parts, abnormal, "条变为异常");
            addPart(parts, recovered, "条变为正常");
            addPart(parts, unchanged, "条没有变化");
            addPart(parts, unavailable, "条的评论区或根评论已失效");
            return new CheckReport(abnormal > 0 ? Tone.BAD : Tone.OK, "批量复查完成", abnormal > 0 ? "有异常" : "已完成",
                    "共复查" + count() + "条：" + String.join("，", parts),
                    abnormal > 0 ? R.drawable.i_black : R.drawable.normal_black, Action.HISTORY);
        }

        private static void addPart(List<String> parts, int count, String text) {
            if (count > 0) {
                parts.add(count + text);
            }
        }
    }

    /** 原评论不是被ban的状态，没有继续检查 */
    public static CheckReport notHidden(OriginalCommentState state) {
        boolean visible = state == OriginalCommentState.VISIBLE;
        return new CheckReport(visible ? Tone.OK : Tone.PENDING, visible ? "原评论正常" : "没有继续检查", visible ? "正常" : "已停止",
                state.stopReason, visible ? R.drawable.normal_black : R.drawable.i_black, Action.HISTORY);
    }

    public static CheckReport areaNotMartialLaw(boolean canContinue) {
        return new CheckReport(Tone.OK, "评论区没有戒严", "没戒严",
                "评论区没有戒严" + (canContinue ? "，还可以继续检查该评论是否仅在此评论区被ban" : ""),
                R.drawable.normal_black, Action.HISTORY);
    }

    public static CheckReport areaMartialLaw() {
        return new CheckReport(Tone.BAD, "评论区被戒严", "被戒严",
                "评论区被戒严（仅供参考，请考虑『账号-内容域』，建议使用多账号证明）", R.drawable.hide_black, Action.HISTORY);
    }

    public static CheckReport bannedOnlyInThisArea() {
        return new CheckReport(Tone.BAD, "仅在此评论区被ban", "仅此处",
                "该评论仅在此评论区被ban，因为发送在你的评论区能正常显示", R.drawable.hide_black, Action.HISTORY);
    }

    public static CheckReport bannedElsewhereToo() {
        return new CheckReport(Tone.BAD, "不仅在此评论区被ban", "不止此处",
                "该评论不仅在此评论区被ban，因为发送在你的评论区也不能正常显示", R.drawable.hide_black, Action.HISTORY);
    }

    /** 测试评论一直没有公开 */
    public static CheckReport undetermined() {
        return new CheckReport(Tone.PENDING, "暂时无法判断", "无结论",
                "测试评论一直没有公开，暂时无法判断（测试评论已删除）。"
                        + "可能只是审核较慢，也可能是这个评论区要审核后才显示评论，请稍后再试", R.drawable.i_black, Action.HISTORY);
    }

    public static CheckReport scanned(String comment, SensitiveScanResult result) {
        return new CheckReport(Tone.OK, "敏感词扫描完成", "已完成",
                "敏感内容大致在第" + (result.normalPosition + 1) + "～" + result.unusualPosition + "个字：“"
                        + CommentUtil.omitComment(comment.substring(result.normalPosition, result.unusualPosition), 100)
                        + "”。这只是粗略位置，不一定就是敏感词", R.drawable.normal_black, Action.HISTORY);
    }

    public static CheckReport fullTextNormal(String areaSourceId) {
        return new CheckReport(Tone.PENDING, "评论全文正常", "全文正常",
                "评论全文正常（在评论区:" + areaSourceId + "），请检查评论区是否戒严或者评论是否仅在那个评论区被ban？",
                R.drawable.i_black, Action.HISTORY);
    }

    public static CheckReport scanUndetermined() {
        return new CheckReport(Tone.PENDING, "扫描中止", "无结论",
                "测试评论一直没有公开，无法判断是否被ban，扫描中止，结果未保存。请稍后再试", R.drawable.i_black, Action.HISTORY);
    }

    /** @param task 任务名称 */
    public static CheckReport failed(String task, CheckReport cause) {
        return new CheckReport(cause.tone, task + "中断：" + cause.title, "已中断", cause.message, cause.icon, Action.HISTORY);
    }
}
