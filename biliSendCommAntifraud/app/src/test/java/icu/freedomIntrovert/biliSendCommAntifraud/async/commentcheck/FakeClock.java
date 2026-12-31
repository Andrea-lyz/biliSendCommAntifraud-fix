package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

/** Time only passes while sleeping, or while the process is frozen by the system. */
class FakeClock implements Clock {
    long now;
    int sleeps;
    private long freezeAt = Long.MAX_VALUE;
    private long thawAt;

    /** The first sleep that reaches {@code freezeAt} only returns at {@code thawAt}. */
    void freeze(long freezeAt, long thawAt) {
        this.freezeAt = freezeAt;
        this.thawAt = thawAt;
    }

    @Override public long now() {
        return now;
    }

    @Override public void sleep(long ms) {
        assert ms > 0;
        sleeps++;
        now += ms;
        if (now >= freezeAt) {
            now = Math.max(now, thawAt);
            freezeAt = Long.MAX_VALUE;
        }
    }
}
