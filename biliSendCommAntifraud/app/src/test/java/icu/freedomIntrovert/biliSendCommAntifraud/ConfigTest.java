package icu.freedomIntrovert.biliSendCommAntifraud;

import org.junit.Test;

import static org.junit.Assert.*;

public class ConfigTest {
    /** Every bulk recheck used to save its interval, so the old default 0 is stored on real phones. */
    @Test public void savedOldDefaultIntervalIsReplaced() {
        assertEquals(3_000, Config.DEFAULT_BATCH_CHECK_INTERVAL);
        assertEquals(3_000, Config.batchIntervalFromLegacy(0));
        assertEquals(500, Config.batchIntervalFromLegacy(500));
        assertEquals(8_000, Config.batchIntervalFromLegacy(8_000));
    }
}
