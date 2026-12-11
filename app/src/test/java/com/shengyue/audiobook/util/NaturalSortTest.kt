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
        // 原断言用的是 assertTrue(compare == 0)，失败时不打印实际值；改用 assertEquals 便于定位。
        assertEquals(0, NaturalSort.compare("part01.mp3", "part1.mp3"))
        assertEquals(0, NaturalSort.compare("track007", "track7"))
    }

    @Test fun `multi-digit numeric runs compare by magnitude not by length of text`() {
        // 数字段长度不同时必须先比位数、再比字典序，否则 "10" 会被排到 "9" 前面。
        assertTrue(NaturalSort.compare("Vol 9", "Vol 10") < 0)
        assertTrue(NaturalSort.compare("Vol 100", "Vol 99") > 0)
        val sorted = listOf("Vol 10", "vol 2", "Vol 1", "Vol 100", "Vol 9").sortedWith(NaturalSort)
        assertEquals(listOf("Vol 1", "vol 2", "Vol 9", "Vol 10", "Vol 100"), sorted)
    }

    @Test fun `comparison is case insensitive`() {
        assertEquals(0, NaturalSort.compare("ABC", "abc"))
        assertEquals(0, NaturalSort.compare("Chapter One", "CHAPTER ONE"))
        // 大小写只影响相等性，不能把大小写差异当成排序差异
        assertEquals(0, NaturalSort.compare("aBc 12", "AbC 12"))
    }

    @Test fun `shorter string that is a prefix sorts first`() {
        assertTrue(NaturalSort.compare("Part 1", "Part 1 extra") < 0)
        assertTrue(NaturalSort.compare("", "a") < 0)
        assertEquals(0, NaturalSort.compare("", ""))
    }

    @Test fun `comparator contract holds for a realistic chapter list`() {
        val names = listOf(
            "第1卷", "第10卷", "第2卷", "第02卷", "Chapter 9", "chapter 10",
            "01 - 引子.mp3", "1 - 引子.mp3", "Z last", "a first", "",
        )
        // 反对称性：compare(a,b) 与 compare(b,a) 必须符号相反
        for (a in names) {
            for (b in names) {
                val ab = Integer.signum(NaturalSort.compare(a, b))
                val ba = Integer.signum(NaturalSort.compare(b, a))
                // 用 assertTrue + 显式比较，避免 assertEquals(Int,Int) 在 JUnit4 重载里
                // 被解析成 (String, Object, Object) 版本产生歧义。
                assertTrue("antisymmetry broken for '$a' vs '$b': $ab vs $ba", ab == -ba)
            }
        }
        // 传递性：a<=b 且 b<=c 必须推出 a<=c，否则 sortedWith 会抛
        // "Comparison method violates its general contract!"
        for (a in names) {
            for (b in names) {
                for (c in names) {
                    if (NaturalSort.compare(a, b) <= 0 && NaturalSort.compare(b, c) <= 0) {
                        assertTrue(
                            "transitivity broken for '$a' <= '$b' <= '$c'",
                            NaturalSort.compare(a, c) <= 0,
                        )
                    }
                }
            }
        }
        // 排序结果必须自洽：相邻元素不得逆序
        val sorted = names.sortedWith(NaturalSort)
        assertEquals(names.size, sorted.size)
        for (i in 0 until sorted.size - 1) {
            assertTrue(
                "sorted order violated at $i: '${sorted[i]}' > '${sorted[i + 1]}'",
                NaturalSort.compare(sorted[i], sorted[i + 1]) <= 0,
            )
        }
    }

    @Test fun `chinese volume numbers sort numerically`() {
        // 阅读器最常见的场景：「第2卷」必须排在「第10卷」之前
        val sorted = listOf("第10卷", "第2卷", "第1卷").sortedWith(NaturalSort)
        assertEquals(listOf("第1卷", "第2卷", "第10卷"), sorted)
    }
}
