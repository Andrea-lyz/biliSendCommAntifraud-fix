package icu.freedomIntrovert.biliSendCommAntifraud.biliApis;


import com.alibaba.fastjson.annotation.JSONField;

import java.util.List;

public class BiliComment {
    /** {@link #state} 的取值，仅自己账号获取时有意义，由实际日志归纳 */
    public static final int STATE_NORMAL = 0;//也见过为0但仅自己可见的，不能单凭它判断为正常
    /** 待公开，审核完后变为其他状态 */
    public static final int STATE_UNDER_REVIEW = 11;
    /** 仅自己可见 */
    public static final int STATE_SHADOW_BAN = 17;

    public long rpid;
    public long oid;
    public int type;
    public long mid;
    public long root;
    public long parent;
    public Content content;
    public Member member;
    public int rcount;
    public List<BiliComment> replies;
    public int like;
    public boolean invisible;
    public long ctime;
    public int state;
    public long attr;
    public int action;


    public static class Member{
        public long mid;
        public String uname;
        public String avatar;
        public LevelInFo level_info;
    }

    public static class LevelInFo {
        @JSONField(name = "current_level")
        public int currentLevel;

    }

    public static class Content {
        public String message;
        public List<Picture> pictures;
        public int max_line;
    }

    public static class Picture {
        public String img_src;
        public Double img_width;
        public Double img_height;
        public Double img_size;
    }


}
