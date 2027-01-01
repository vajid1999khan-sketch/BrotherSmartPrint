package com.brothersmartprint.app

import com.brothersmartprint.app.engine.PageRangeParser
import com.brothersmartprint.app.engine.PageRangeResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PageRangeParserTest {

    @Test
    fun blankInputReturnsAllPages() {
        val result = PageRangeParser.parse("", 5)
        assertEquals(PageRangeResult.Valid(listOf(0, 1, 2, 3, 4)), result)
    }

    @Test
    fun parsesMixedRangesAndSinglePagesSortedDeduplicated() {
        val result = PageRangeParser.parse("5, 1-3, 2", 6)
        assertEquals(PageRangeResult.Valid(listOf(0, 1, 2, 4)), result)
    }

    @Test
    fun rejectsOutOfBoundsAndInvertedRanges() {
        assertTrue(PageRangeParser.parse("1-8", 5) is PageRangeResult.Invalid)
        assertTrue(PageRangeParser.parse("4-2", 5) is PageRangeResult.Invalid)
        assertTrue(PageRangeParser.parse("abc", 5) is PageRangeResult.Invalid)
    }
}
