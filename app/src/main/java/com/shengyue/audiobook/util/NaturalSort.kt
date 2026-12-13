package com.shengyue.audiobook.util

/**
 * Natural-order comparison so "Chapter 2" sorts before "Chapter 10".
 *
 * 历史问题一：原来用 `Char.isDigit()` 判断数字段。它把全角「１０」、阿拉伯-印度数字
 * 等非 ASCII 数字也算作数字，而这些字符的码位远大于拉丁字母；「数字段按长度比较」
 * 与「非数字段按码位比较」并存时，会出现 a<b、b<c 但 a>c 的传递性破坏，
 * `sortedWith` 随即抛 `IllegalArgumentException: Comparison method violates its
 * general contract`（书库 3000 本排序时是真实崩溃点）。
 * 现在先把所有 Unicode 数字归一成 ASCII 数字，比较器就成了一个良定义的字典序。
 *
 * 历史问题二：原实现对大小写不同的等值串返回 0，但 final 兜底用的是
 * `(a.length - i) - (b.length - j)`，两边都归一时长度相同才为 0，本身没问题；
 * 真正的隐患是数字段长度被当作「位数」比较时，`01` 与 `1` 的剩余长度不同，
 * 会退化成非对称结果。现在数字段先 trimStart('0') 再比，位数相同才比字典序。
 *
 * 另外支持「第十章 / 第三集」这类中文数字：仅当数字段紧跟在「第」之后，
 * 或紧邻「集/章/卷…」这类单位词时才转成阿拉伯数字，
 * 避免把「千万别」里的「千万」误当成 10,000,000。
 */
object NaturalSort : Comparator<String> {
    private const val CN_DIGITS = "零〇○一二三四五六七八九十百千万亿两"
    private val CN_UNITS = setOf('集', '章', '节', '回', '卷', '部', '篇', '话', '册', '季', '期', '幕', '课', '讲')

    override fun compare(a: String, b: String): Int = compareNormalized(normalize(a), normalize(b))

    private fun compareNormalized(a: String, b: String): Int {
        var i = 0
        var j = 0
        while (i < a.length && j < b.length) {
            val ca = a[i]
            val cb = b[j]
            if (isAsciiDigit(ca) && isAsciiDigit(cb)) {
                var si = i
                var sj = j
                while (si < a.length && isAsciiDigit(a[si])) si++
                while (sj < b.length && isAsciiDigit(b[sj])) sj++
                // 先去掉前导零：`01` 与 `1` 必须等价，否则同一集会被排两次
                val na = a.substring(i, si).trimStart('0').ifEmpty { "0" }
                val nb = b.substring(j, sj).trimStart('0').ifEmpty { "0" }
                // 位数不同先比位数（避免 "10" 排在 "9" 前面），位数相同再比字典序
                val cmp = if (na.length != nb.length) na.length - nb.length else na.compareTo(nb)
                if (cmp != 0) return cmp
                i = si
                j = sj
            } else {
                // 大小写只影响相等性，不能变成排序差异
                val cmp = ca.lowercaseChar().compareTo(cb.lowercaseChar())
                if (cmp != 0) return cmp
                i++
                j++
            }
        }
        // 前缀更短的排前面（"Part 1" < "Part 1 extra"）
        return (a.length - i) - (b.length - j)
    }

    private fun isAsciiDigit(ch: Char): Boolean = ch in '0'..'9'

    /** 把各种 Unicode 数字与「第X集」形式的中文数字统一成 ASCII 阿拉伯数字。 */
    private fun normalize(s: String): String {
        var needsNormalize = false
        for (ch in s) {
            if (ch in CN_DIGITS || (!isAsciiDigit(ch) && ch.digitToIntOrNull(10) != null)) {
                needsNormalize = true
                break
            }
        }
        if (!needsNormalize) return s

        val out = StringBuilder(s.length)
        var index = 0
        while (index < s.length) {
            val ch = s[index]
            if (ch in CN_DIGITS) {
                var end = index
                while (end < s.length && s[end] in CN_DIGITS) end++
                val run = s.substring(index, end)
                val prev = if (index > 0) s[index - 1] else null
                val next = if (end < s.length) s[end] else null
                // 只有「第X…」或「X集/章/卷…」才是数字，其余（如「千万」）保留原文
                val isNumberContext = prev == '第' || (next != null && next in CN_UNITS)
                val value = if (run.length <= 12 && isNumberContext) parseChineseNumber(run) else null
                if (value != null) out.append(value) else out.append(run)
                index = end
            } else {
                val digit = if (isAsciiDigit(ch)) null else ch.digitToIntOrNull(10)
                if (digit != null) out.append(('0'.code + digit).toChar()) else out.append(ch)
                index++
            }
        }
        return out.toString()
    }

    /**
     * 解析「一百零五 / 十二 / 两万」这类中文数字，无法解析时返回 null（保留原文按字符比较）。
     *
     * 所有运算走 multiplyExact / addExact：形如「九亿九亿九亿…」的连续单位词会让
     * `(total + section + number) * 1e8` 反复放大到超出 Long，旧实现静默回绕成负数，
     * 归一化后得到 "-9223372036854775808" 这类字符串参与比较——排序结果失去意义，
     * 且同一串在不同 JDK 上可能回绕出不同值。溢出时降级为「保留原文」，
     * 结果虽不理想但确定、可排序、不会因异常中断整次排序。
     */
    private fun parseChineseNumber(run: String): Long? =
        runCatching { accumulateChineseNumber(run) }.getOrNull()

    private fun accumulateChineseNumber(run: String): Long {
        var total = 0L
        var section = 0L
        var number = 0L
        for (ch in run) {
            when (ch) {
                '零', '〇', '○' -> number = 0
                '一' -> number = 1
                '二', '两' -> number = 2
                '三' -> number = 3
                '四' -> number = 4
                '五' -> number = 5
                '六' -> number = 6
                '七' -> number = 7
                '八' -> number = 8
                '九' -> number = 9
                '十' -> {
                    if (number == 0L) number = 1
                    section = Math.addExact(section, Math.multiplyExact(number, 10L))
                    number = 0
                }
                '百' -> {
                    if (number == 0L) number = 1
                    section = Math.addExact(section, Math.multiplyExact(number, 100L))
                    number = 0
                }
                '千' -> {
                    if (number == 0L) number = 1
                    section = Math.addExact(section, Math.multiplyExact(number, 1000L))
                    number = 0
                }
                '万' -> {
                    total = Math.addExact(total, Math.multiplyExact(Math.addExact(section, number), 10_000L))
                    section = 0
                    number = 0
                }
                '亿' -> {
                    total = Math.multiplyExact(Math.addExact(Math.addExact(total, section), number), 100_000_000L)
                    section = 0
                    number = 0
                }
                else -> throw IllegalArgumentException("$ch 不是中文数字")
            }
        }
        return Math.addExact(Math.addExact(total, section), number)
    }
}
