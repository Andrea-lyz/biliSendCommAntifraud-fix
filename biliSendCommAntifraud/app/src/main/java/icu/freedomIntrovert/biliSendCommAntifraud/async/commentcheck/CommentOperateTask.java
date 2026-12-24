package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import android.content.Context;
import android.util.Log;

import java.io.IOException;

import icu.freedomIntrovert.async.BackstageTaskByMVP;
import icu.freedomIntrovert.async.BackstageTaskByMVP.BaseEventHandler;
import icu.freedomIntrovert.biliSendCommAntifraud.Config;
import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.account.AccountManger;
import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.CommentReplyPage;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.GeneralResponse;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.CommentManipulator;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.RandomComments;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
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

    /**
     * 发测试评论之前先复查原评论并更新历史记录。原评论已经正常时，再发测试评论只会得出错误的结论
     *
     * @param account 历史记录里没有发布者UID时使用的账号
     */
    protected OriginalCommentState recheckOriginalComment(Comment comment, Account account) throws IOException, BiliBiliApiException {
        HistoryComment original = comment instanceof HistoryComment
                ? (HistoryComment) comment : statisticsDB.getHistoryComment(comment.rpid);
        //必须用发布者自己的账号，其他账号看不到被ShadowBan的评论，会误认为已被删除
        Account author = comment.uid == 0 ? account : accountManger.getAccount(comment.uid);
        HistoryComment rechecked = null;
        if (original != null && author != null) {
            try {
                rechecked = original.root == 0
                        ? commentManipulator.recheckRootCommentStateByFast(original, author)
                        : commentManipulator.recheckReplyCommentState(original, author);
            } catch (BiliBiliApiException | CommentManipulator.RootCommentDeadException e) {
                if (e instanceof BiliBiliApiException && BatchRunner.isRiskControl(e)) {
                    //只是请求被拦截，不能当作无法复查而继续发测试评论
                    throw (BiliBiliApiException) e;
                }
                Log.w("BiliAntifraud", "event=original_recheck_failed rpid=" + comment.rpid, e);
            }
        }
        if (rechecked != null) {
            updateHistoryComment(rechecked);
        }
        OriginalCommentState state = OriginalCommentState.of(rechecked);
        Log.i("BiliAntifraud", "event=original_rechecked task=" + getClass().getSimpleName()
                + " rpid=" + comment.rpid + " state=" + state);
        return state;
    }

    protected void updateCheckedArea(Comment comment, int checkedArea) {
        statisticsDB.updateCheckedArea(comment.rpid, checkedArea);
        if (comment instanceof HistoryComment) {
            ((HistoryComment) comment).checkedArea = checkedArea;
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
        statisticsDB.clearOutdatedCheckedArea(historyComment.rpid);
        historyComment.clearOutdatedCheckedArea();
    }

}
