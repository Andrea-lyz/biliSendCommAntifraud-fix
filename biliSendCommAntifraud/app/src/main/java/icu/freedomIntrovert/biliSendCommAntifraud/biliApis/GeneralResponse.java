package icu.freedomIntrovert.biliSendCommAntifraud.biliApis;

public class GeneralResponse<T> extends BaseResponse {
    public static final int CODE_SUCCESS = 0;
    public static final int CODE_COMMENT_DELETED = 12022;
    public static final int CODE_COMMENT_CONTAIN_SENSITIVE = 12016;
    public static final int CODE_COMMENT_NOT_THIS = 12006;
    public static final int CODE_COMMENT_AREA_CLOSED = 12002;
    /** 风控校验失败，请求太频繁时出现 */
    public static final int CODE_RISK_CONTROL = -352;
    /** 请求被拦截，也可能直接是HTTP 412 */
    public static final int CODE_REQUEST_BLOCKED = -412;
    public T data;

    /** Reply APIs use both codes when an anonymous caller cannot see a comment. */
    public static boolean isCommentUnavailable(int code) {
        return code == CODE_COMMENT_DELETED || code == CODE_COMMENT_NOT_THIS;
    }
}
