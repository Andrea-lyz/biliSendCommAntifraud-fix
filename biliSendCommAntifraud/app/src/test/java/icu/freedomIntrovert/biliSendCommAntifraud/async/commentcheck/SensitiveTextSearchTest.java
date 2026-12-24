package icu.freedomIntrovert.biliSendCommAntifraud.async.commentcheck;

import org.junit.Test;

import icu.freedomIntrovert.biliSendCommAntifraud.comment.bean.SensitiveScanResult;

import static org.junit.Assert.*;

public class SensitiveTextSearchTest {
    private int steps;

    /** Runs a whole scan against a fake server that bans every comment containing the word. */
    private SensitiveScanResult scan(String text, String bannedWord) {
        steps = 0;
        SensitiveTextSearch search = new SensitiveTextSearch(text);
        while (search.hasNext()) {
            String sent = search.textToSend();
            assertFalse(sent.isEmpty());
            assertTrue(text.startsWith(sent) && sent.length() < text.length());
            assertEquals(sent.length(), search.middle());
            assertTrue(search.normalEnd() < search.middle() && search.middle() < search.unusualEnd());
            search.onChecked(!sent.contains(bannedWord));
            assertTrue("scan does not terminate", ++steps < 50);
        }
        return search.result();
    }

    @Test public void findsTheEndOfTheWordAtEveryPositionAndLength() {
        String word = "敏感词";
        for (int length = 8; length <= 200; length++) {
            for (int at = 0; at + word.length() <= length; at++) {
                String text = "字".repeat(at) + word + "字".repeat(length - at - word.length());
                SensitiveScanResult result = scan(text, word);
                int lastChar = at + word.length() - 1;
                String where = "length " + length + " word at " + at;
                assertTrue(where, result.normalPosition <= lastChar && lastChar < result.unusualPosition);
                int size = result.unusualPosition - result.normalPosition;
                assertTrue(where + " size " + size, size >= 4 && size < 8);
            }
        }
    }

    @Test public void needsOnlyAFewTestComments() {
        scan("字".repeat(253) + "敏感词", "敏感词");
        assertEquals(6, steps);
    }

    @Test public void highlightsTheSameRangesAsBefore() {
        SensitiveTextSearch search = new SensitiveTextSearch("0123456789abcdef");
        assertEquals("01234567", search.textToSend());
        search.onChecked(true);
        assertEquals("0123456789ab", search.textToSend());
        assertEquals(8, search.normalEnd());
        assertEquals(12, search.middle());
        assertEquals(16, search.unusualEnd());
        search.onChecked(false);
        assertFalse(search.hasNext());
        assertEquals(8, search.result().normalPosition);
        assertEquals(12, search.result().unusualPosition);
    }

    @Test public void textTooShortToSplitIsNotSent() {
        assertFalse(new SensitiveTextSearch("1234567").hasNext());
        assertTrue(new SensitiveTextSearch("12345678").hasNext());
    }
}
