package icu.freedomIntrovert.biliSendCommAntifraud.comment;

import org.junit.Test;

import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.List;

import icu.freedomIntrovert.biliSendCommAntifraud.account.Account;
import icu.freedomIntrovert.biliSendCommAntifraud.async.BiliBiliApiException;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliApiService;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.BiliComment;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.CommentReplyPage;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.GeneralResponse;
import icu.freedomIntrovert.biliSendCommAntifraud.biliApis.MainApiCommentPage;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.Comment;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.CommentArea;
import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.HistoryComment;
import icu.freedomIntrovert.biliSendCommAntifraud.okretro.BiliCall;
import okhttp3.OkHttpClient;
import retrofit2.Call;
import retrofit2.Response;

import static org.junit.Assert.*;

/** Rechecks against a fake server, including which requests are sent: those without a cookie are limited. */
public class CommentRecheckTest {
    private static final long RPID = 100, ROOT = 50;
    private static final int OK = 0;
    private static final String ACCOUNT = "reply:account", NO_COOKIE = "reply:nocookie",
            LIST = "main:buvid3", LIST_ACCOUNT = "main:account";

    private final List<String> requests = new ArrayList<>();
    private int accountCode = OK, noCookieCode = OK, listCode = OK;
    private boolean inList = true, inAccountList = true;
    private final BiliComment comment = new BiliComment();
    /** How long the server takes to respond. */
    private long latencyMs = 0;
    private long lastResponseAt;

    private HistoryComment recheck(long root) throws Throwable {
        requests.clear();
        comment.rpid = RPID;
        CommentManipulator manipulator = new CommentManipulator(new OkHttpClient(), (BiliApiService) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class[]{BiliApiService.class}, (proxy, method, args) -> {
                    Thread.sleep(latencyMs);
                    lastResponseAt = System.currentTimeMillis();
                    if (method.getName().equals("getCommentReply")) {
                        boolean account = args[0] instanceof String;
                        requests.add(account ? ACCOUNT : NO_COOKIE);
                        CommentReplyPage page = new CommentReplyPage();
                        page.root = comment;
                        return call(account ? accountCode : noCookieCode, page);
                    }
                    assertEquals("getCommentMainPage", method.getName());
                    boolean account = ((String) args[0]).contains("bili_jct");
                    requests.add(account ? LIST_ACCOUNT : LIST);
                    MainApiCommentPage page = new MainApiCommentPage();
                    if (account ? inAccountList : inList) {
                        BiliComment top = comment;
                        if (root != 0) {
                            top = new BiliComment();
                            top.rpid = root;
                            top.replies = Collections.singletonList(comment);
                        }
                        page.replies = Collections.singletonList(top);
                    }
                    return call(account ? OK : listCode, page);
                }));
        Account account = new Account();
        account.cookie = "buvid3=B; bili_jct=0123456789abcdef0123456789abcdef";
        HistoryComment history = new HistoryComment(new Comment(new CommentArea(1, "BV", 1), RPID, root, root,
                "test", null, new Date(System.currentTimeMillis() - 86_400_000L), 1));
        history.firstState = history.lastState = HistoryComment.STATE_SHADOW_BAN;
        return root == 0 ? manipulator.recheckRootCommentStateByFast(history, account)
                : manipulator.recheckReplyCommentState(history, account);
    }

    @SuppressWarnings("unchecked")
    private static <T> BiliCall<GeneralResponse<T>, T> call(int code, T data) {
        GeneralResponse<T> body = new GeneralResponse<>();
        body.code = code;
        if (code == OK) body.data = data;
        return new BiliCall<>((Call<GeneralResponse<T>>) Proxy.newProxyInstance(CommentRecheckTest.class.getClassLoader(),
                new Class[]{Call.class}, (proxy, method, args) -> Response.success(body)));
    }

    @Test public void publicRootCommentNeedsNoRequestWithoutCookie() throws Throwable {
        assertEquals(HistoryComment.STATE_NORMAL, recheck(0).lastState);
        assertEquals(Arrays.asList(ACCOUNT, LIST), requests);

        comment.invisible = true;
        assertEquals(HistoryComment.STATE_INVISIBLE, recheck(0).lastState);
    }

    @Test public void rootCommentMissingFromTheListIsClassified() throws Throwable {
        inList = false;
        noCookieCode = 12006;
        comment.state = 17;
        assertEquals(HistoryComment.STATE_SHADOW_BAN, recheck(0).lastState);
        assertEquals(Arrays.asList(ACCOUNT, LIST, NO_COOKIE), requests);
        comment.state = 11;
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, recheck(0).lastState);
        //321724953681 on 2026-12-24: state 0 for its author, but nobody else can see it
        comment.state = 0;
        assertEquals(HistoryComment.STATE_SHADOW_BAN, recheck(0).lastState);
        noCookieCode = OK;
        assertEquals(HistoryComment.STATE_UNDER_REVIEW, recheck(0).lastState);
    }

    @Test public void deletedRootCommentAndClosedArea() throws Throwable {
        accountCode = 12022;
        assertEquals(HistoryComment.STATE_DELETED, recheck(0).lastState);
        accountCode = 12002;
        assertNull(recheck(0));
        assertEquals(Collections.singletonList(ACCOUNT), requests);
    }

    @Test public void publicReplyNeedsNoRequestWithoutCookie() throws Throwable {
        assertEquals(HistoryComment.STATE_NORMAL, recheck(ROOT).lastState);
        assertEquals(Collections.singletonList(LIST), requests);
    }

    @Test public void replyMissingFromTheListIsClassified() throws Throwable {
        inList = false;
        assertEquals(HistoryComment.STATE_SHADOW_BAN, recheck(ROOT).lastState);
        assertEquals(Arrays.asList(LIST, NO_COOKIE, LIST_ACCOUNT), requests);
        inAccountList = false;
        assertEquals(HistoryComment.STATE_DELETED, recheck(ROOT).lastState);
    }

    @Test public void replyUnderDeadRootOrClosedAreaIsNotJudged() throws Throwable {
        inList = false;
        noCookieCode = 12006;
        assertThrows(CommentManipulator.RootCommentDeadException.class, () -> recheck(ROOT));
        listCode = noCookieCode = 12002;
        assertNull(recheck(ROOT));
    }

    @Test public void checkTimeIsAfterTheLastResponse() throws Throwable {
        latencyMs = 20;
        inList = false;
        noCookieCode = 12006;
        for (long root : new long[]{0, ROOT}) {
            if (root != 0) noCookieCode = OK;
            HistoryComment history = recheck(root);
            assertEquals(3, requests.size());
            assertTrue(history.lastCheckDate.getTime() >= lastResponseAt);
        }
    }

    @Test public void blockedRequestsAreNeverTurnedIntoAState() {
        listCode = -352;
        assertEquals(-352, assertThrows(BiliBiliApiException.class, () -> recheck(0)).code);
        assertEquals(-352, assertThrows(BiliBiliApiException.class, () -> recheck(ROOT)).code);
        listCode = OK;
        inList = false;
        noCookieCode = -352;
        assertEquals(-352, assertThrows(BiliBiliApiException.class, () -> recheck(0)).code);
        assertEquals(-352, assertThrows(BiliBiliApiException.class, () -> recheck(ROOT)).code);
    }
}
