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

    // ---- 比较器契约（本次补充）---------------------------------------------
    // 这里刻意用「对抗性样本」而不是真实书名：NaturalSort 历史上正是因为全角数字、
    // 前导零、中英混排这些边界组合破坏了传递性，才在书库排序时抛
    // "Comparison method violates its general contract"（docs/09 的 P0 #8）。
    // 样本里包含：空串、前导零、ASCII 与全角数字、中文数字（含会溢出的连续单位词）、
    // 数字与字母交错的串、标点、以及 BMP 之外的字符（代理对）。

    private val adversarialSamples = listOf(
        "", "0", "00", "000", "1", "01", "10", "9", "99", "100",
        "9z", "1z", "z", "Z", "a1b", "a01c", "A1B", " part 1", "part 1 ",
        "１２", "０９", "０", "第2卷", "第02卷", "第10卷", "第十二集", "第〇章",
        "一百零五章", "九亿九亿九亿九亿九亿九亿", "1😀", "😀", "😀1",
        "9:1", "9.1", "9-1", "chapter 10", "CHAPTER 9",
    )

    @Test fun `comparator contract holds on adversarial samples`() {
        for (a in adversarialSamples) {
            for (b in adversarialSamples) {
                val ab = Integer.signum(NaturalSort.compare(a, b))
                val ba = Integer.signum(NaturalSort.compare(b, a))
                assertTrue("antisymmetry broken for '$a' vs '$b': $ab vs $ba", ab == -ba)
            }
        }
        for (a in adversarialSamples) {
            for (b in adversarialSamples) {
                for (c in adversarialSamples) {
                    if (NaturalSort.compare(a, b) <= 0 && NaturalSort.compare(b, c) <= 0) {
                        assertTrue(
                            "transitivity broken for '$a' <= '$b' <= '$c'",
                            NaturalSort.compare(a, c) <= 0,
                        )
                    }
                }
            }
        }
        // 真的排一次：违反契约时 sortedWith 会抛 IllegalArgumentException，
        // 且相邻元素必须非逆序（等价类的相对顺序由稳定排序保留）。
        val sorted = adversarialSamples.sortedWith(NaturalSort)
        assertEquals(adversarialSamples.size, sorted.size)
        for (i in 0 until sorted.size - 1) {
            assertTrue(
                "sorted order violated at $i: '${sorted[i]}' > '${sorted[i + 1]}'",
                NaturalSort.compare(sorted[i], sorted[i + 1]) <= 0,
            )
        }
        // 排序不丢元素（等价类允许互相换位，按内容计数比较）
        assertEquals(
            adversarialSamples.groupingBy { it }.eachCount().keys,
            sorted.groupingBy { it }.eachCount().keys,
        )
    }

    @Test fun `giant chinese numerals neither throw nor destroy ordering`() {
        // 「九亿」重复 6 次 = 12 个字，归一化时会把 (total+section+number) 反复乘 1e8，
        // 旧实现静默回绕成负数，得到 "-9223372036854775808" 这类串参与比较。
        // 现在溢出降级为「保留原文按字符比较」：不抛异常、结果确定、仍可排序。
        val weird = "九亿九亿九亿九亿九亿九亿"
        assertEquals(0, NaturalSort.compare(weird, weird))
        val names = listOf(weird, weird + "章", "第一章", "第九章", "第10章", "第100章")
        val sorted = names.sortedWith(NaturalSort)
        assertEquals(names.size, sorted.size)
        for (i in 0 until sorted.size - 1) {
            assertTrue(NaturalSort.compare(sorted[i], sorted[i + 1]) <= 0)
        }
    }

    @Test fun `mixed width and ascii digits are treated identically`() {
        // 全角数字在归一化后与半角等价：书库里同名书同时存在「第１卷」「第1卷」时
        // 不能出现两个不同的排序位置。
        assertEquals(0, NaturalSort.compare("第１卷", "第1卷"))
        assertEquals(0, NaturalSort.compare("１２３", "123"))
        assertTrue(NaturalSort.compare("第９卷", "第１０卷") < 0)
    }
}
