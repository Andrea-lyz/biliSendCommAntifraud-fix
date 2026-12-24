package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import android.content.Context;
import android.util.Log;

import java.io.IOException;

import icu.freedomIntrovert.async.BackstageTaskByMVP;
import icu.freedomIntrovert.async.BackstageTaskByMVP.BaseEventHandler;
import icu.freedomIntrovert.biliSendCommAntifraud.Config;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.CommentReplyPage;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.GeneralResponse;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentManipulator;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.RandomComments;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.db.StatisticsDBOpenHelper;

public  abstract class CommentOperateTask<T extends BaseEventHandler> extends BackstageTaskByMVP<T>{
    protected final CommentManipulator commentManipulator;
    protected final Config config;
    protected final AccountManger accountManger;
    protected final RandomComments randomComments;
    protected final StatisticsDBOpenHelper statisticsDB;
    private volatile boolean stopRequested = false;

    public CommentOperateTask(T handle, Context context) {
        super(handle);
        this.commentManipulator = CommentManipulator.getInstance();
        this.config = Config.getInstance(context);
        this.statisticsDB = StatisticsDBOpenHelper.getInstance(context);
        this.accountManger = AccountManger.getInstance(context);
        this.randomComments = RandomComments.getInstance(context);
    }

    /** 不再等待测试评论公开，尽快清理并结束 */
    public void requestStop() {
        stopRequested = true;
    }

    protected boolean isStopRequested() {
        return stopRequested;
    }

    /**
     * 等待并判断测试评论的结果。正常返回时测试评论由调用者删除，出错时在这里删除，避免残留
     */
    protected TestCommentJudge.Verdict judgeTestComment(CommentArea commentArea, long rpid, Account account,
                                                        TestCommentJudge.Progress progress) throws Throwable {
        try {
            TestCommentJudge.Verdict verdict = TestCommentJudge.judge(new TestCommentJudge.Probe() {
                @Override
                public GeneralResponse<CommentReplyPage> asAuthor() throws IOException {
                    return commentManipulator.getCommentReplyHasAccount(commentArea, rpid, 1, account);
                }

                @Override
                public GeneralResponse<CommentReplyPage> asAnonymous() throws IOException {
                    return commentManipulator.getCommentReplyNoAccount(commentArea, rpid, 1);
                }
            }, progress, this::isStopRequested, Thread::sleep);
            Log.i("BiliAntifraud", "event=test_comment_judged task=" + getClass().getSimpleName()
                    + " rpid=" + rpid + " verdict=" + verdict);
            return verdict;
        } catch (Throwable e) {
            try {
                commentManipulator.deleteComment(commentArea, rpid, account);
            } catch (Exception deleteError) {
                e.addSuppressed(deleteError);
            }
            throw e;
        }
    }

    protected void insertHistoryComment(HistoryComment historyComment){
        if (config.getRecordeHistoryIsEnable()){
            statisticsDB.insertHistoryComment(historyComment);
        }
    }

    protected void updateHistoryComment(HistoryComment historyComment){
        statisticsDB.updateHistoryCommentStates(historyComment.rpid,
                historyComment.lastState,historyComment.like,
                historyComment.replyCount,historyComment.lastCheckDate);
    }

}
