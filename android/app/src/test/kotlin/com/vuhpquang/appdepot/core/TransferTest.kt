package com.vuhpquang.appdepot.core

import org.junit.Assert.assertEquals
import org.junit.Test

class TransferTest {
    private val size = 1000L

    @Test fun theWholeFileStartsOver() {
        assertEquals(Answer.FromStart, readAnswer(200, have = 0, range = null, length = size, expected = size))
        assertEquals(Answer.FromStart, readAnswer(200, have = 400, range = null, length = size, expected = size))
        assertEquals("no length given", Answer.FromStart, readAnswer(200, have = 0, range = null, length = -1, expected = size))
    }

    @Test fun theRestIsAppended() =
        assertEquals(Answer.Append, readAnswer(206, have = 400, range = "bytes 400-999/1000", length = 600, expected = size))

    @Test fun aRestThatStartsElsewhereIsNotUsed() {
        assertEquals(Answer.Restart, readAnswer(206, have = 400, range = "bytes 0-999/1000", length = 1000, expected = size))
        assertEquals(Answer.Restart, readAnswer(206, have = 400, range = null, length = 600, expected = size))
        assertEquals(Answer.Restart, readAnswer(416, have = 400, range = "bytes */300", length = 0, expected = size))
    }

    @Test fun anotherSizeThanTheCatalogsIsDamaged() {
        assertEquals(Answer.Damaged, readAnswer(200, have = 0, range = null, length = 999, expected = size))
        assertEquals(Answer.Damaged, readAnswer(206, have = 400, range = "bytes 400-1999/2000", length = 1600, expected = size))
    }

    @Test fun aServerInTroubleIsAskedAgainARefusalIsNot() {
        listOf(403, 408, 429, 500, 502, 503, 504).forEach { assertEquals("$it", Answer.TryAgain, readAnswer(it, 0, null, 0, size)) }
        listOf(400, 401, 404, 410, 416).forEach { assertEquals("$it", Answer.Refused, readAnswer(it, 0, null, 0, size)) }
    }
}
