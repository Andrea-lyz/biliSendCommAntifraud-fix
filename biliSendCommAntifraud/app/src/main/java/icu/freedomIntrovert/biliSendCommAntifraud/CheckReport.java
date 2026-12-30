package icu.freedomIntrovert.biliSendCommAntifraud;

import androidx.annotation.DrawableRes;

import java.io.IOException;

import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck.RecheckPolicy;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentUtil;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.live.LiveUpdate;

/** 一次检查的结论。弹窗、实时通知和结果面板共用同一份文案 */
public final class CheckReport {
    public final LiveUpdate.Tone tone;
    public final String title;
    /** 胶囊上的文字 */
    public final String shortText;
    public final String message;
    @DrawableRes
    public final int icon;

    CheckReport(LiveUpdate.Tone tone, String title, String shortText, String message, @DrawableRes int icon) {
        this.tone = tone;
        this.title = title;
        this.shortText = shortText;
        this.message = message;
        this.icon = icon;
    }

    /** @param monitoring 评论还没公开时，是否已自动转为后台监控 */
    public static CheckReport of(HistoryComment comment, boolean monitoring) {
        String text = "评论“" + CommentUtil.omitComment(comment.comment, 100) + "”";
        switch (comment.lastState) {
            case HistoryComment.STATE_NORMAL:
                return new CheckReport(LiveUpdate.Tone.OK, "评论正常显示", "正常",
                        "你的评论：“" + comment.comment + "”正常显示！", R.drawable.normal_black);
            case HistoryComment.STATE_SHADOW_BAN:
                return new CheckReport(LiveUpdate.Tone.BAD, "评论仅自己可见", "仅自己见", comment.root == 0
                        ? "您的" + text + "在无账号环境下未找到，自己账号下获取该评论的回复列表成功，判定为被ShadowBan（仅自己可见），请检查评论内容或者检查评论区是否被戒严"
                        : "您的楼中楼" + text + "在无账号环境下未找到，自己账号下成功找到，判定为被ShadowBan（仅自己可见），请检查评论内容或者检查评论区是否被戒严。" +
                        "\n温馨提示：楼中楼ShadowBan的情况建议将其监控10分钟，时间到后的结果即为最终", R.drawable.hide_black);
            case HistoryComment.STATE_UNDER_REVIEW:
                //刚发布还没公开，此时下不了结论
                if (RecheckPolicy.isPending(comment)) {
                    return new CheckReport(LiveUpdate.Tone.PENDING, "评论还没公开", "待公开",
                            "您的" + text + "已发布，但在无账号环境下暂时还看不到。新评论可能要几分钟后才对外公开，现在还不能判定为ShadowBan。\n" +
                                    (monitoring
                                            ? "已自动转为后台监控，公开或被ShadowBan时都会通知您，最长监控到发布满" + RecheckPolicy.SETTLE_MINUTES + "分钟"
                                            : "未能自动监控（需要通知权限并开启历史评论记录），请过几分钟到历史记录复查"), R.drawable.i_black);
                }
                return new CheckReport(LiveUpdate.Tone.PENDING, "评论疑似审核中", "审核中",
                        "您的" + text + "在无账号环境下无法找到，自己账号下获取该评论的回复列表成功，疑似审核中。建议你直接去申诉，因为它很可能回复“无可申诉评论”，请后续约十分钟来历史记录复查！\n" +
                                "您也可以在更多评论选项中选择『监控评论』对此评论进行监控，若评论状态变化将通知您", R.drawable.i_black);
            case HistoryComment.STATE_DELETED:
                return new CheckReport(LiveUpdate.Tone.BAD, "评论已被删除", "被删除", comment.root == 0
                        ? "您的" + text + "在自己账号下获取该评论的回复列表和对该评论发送回复时均收到提示：“已经被删除了”，判定改评论被系统速删，请检查评论内容或者检查评论区是否被戒严"
                        : "您的楼中楼" + text + "在无账号和自己账号下都没找到，判定该评论被系统速删，请检查评论内容或者检查评论区是否被戒严", R.drawable.deleted_black);
            case HistoryComment.STATE_INVISIBLE:
                return new CheckReport(LiveUpdate.Tone.BAD, "评论被隐身", "被隐身",
                        "您的" + text + "在无账号环境下成功找到，但是被标记invisible，也就是隐身（在前端被隐藏）！这是非常罕见的情况……通常在评论发送很久时间后才会出现。" +
                                "可以的话把评论信息发给开发者，以分析触发条件（也许你被UP主拉黑了）", R.drawable.ghost_black);
            default:
                String desc = HistoryComment.getStateDesc(comment.lastState);
                return new CheckReport(LiveUpdate.Tone.PENDING, desc, "有变化", "您的" + text + "当前状态：" + desc, R.drawable.i_black);
        }
    }

    public static CheckReport clientCookieInvalid() {
        return failed("客户端cookie无效", "若客户端cookie始终不能用，请自行设置账号与cookie。设置完可回到待检查评论列表来检查");
    }

    public static CheckReport accountCookieExpired(String uname, long uid) {
        return failed("本地账号cookie失效", String.format("账号：%s(%s) 的cookie已失效，请从新获取并刷新", uname, uid));
    }

    public static CheckReport cookieUidMismatch(long commentUid, long cookieUid) {
        return failed("账号不一致", String.format("客户端cookie对应的账号与评论发布者账号不一致！\n客户端cookie UID：%s\n评论发布者UID：%s", cookieUid, commentUid));
    }

    public static CheckReport accountNotFound(long uid) {
        return failed("未找到账号", String.format("评论发布者UID：%s 没有对应的账号，请添加与b站客户端一致的账号或者启用『自动获取b站客户端cookie』功能", uid));
    }

    public static CheckReport error(Throwable th) {
        if (th instanceof BiliBiliApiException) {
            return failed("API错误", th.getMessage());
        }
        return failed(th instanceof IOException ? "网络错误" : "发生错误", th.toString());
    }

    private static CheckReport failed(String title, String message) {
        return new CheckReport(LiveUpdate.Tone.BAD, title, "检查失败", message, R.drawable.ic_baseline_sms_failed_24);
    }
}
