package com.shengyue.audiobook.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NaturalSortTest {
    @Test fun `chapter 2 comes before chapter 10`() {
        val names = listOf("Chapter 10.mp3", "Chapter 2.mp3", "Chapter 1.mp3")
        val sorted = names.sortedWith(NaturalSort)
        assertEquals(listOf("Chapter 1.mp3", "Chapter 2.mp3", "Chapter 10.mp3"), sorted)
    }

    @Test fun `leading zeroes are ignored numerically`() {
        assertTrue(NaturalSort.compare("part01.mp3", "part1.mp3") == 0)
    }
}
