package com.lormusic.app.data

import java.math.BigInteger
import java.text.CollationKey
import java.text.Collator
import java.util.Locale

/** Keeps letters it has seen, so one instance belongs to one thread. */
class AlphaNumericComparator(
    locale: Locale = Locale.getDefault()
) : Comparator<String?> {

    private val collator: Collator = Collator.getInstance(locale)

    override fun compare(s1: String?, s2: String?): Int {
        val str1 = s1?.trim().orEmpty()
        val str2 = s2?.trim().orEmpty()
        if (str1.isEmpty() && str2.isNotEmpty()) return -1
        if (str2.isEmpty() && str1.isNotEmpty()) return 1
        if (str1.isEmpty() && str2.isEmpty()) return 0

        var i1 = 0
        var i2 = 0
        while (i1 < str1.length && i2 < str2.length) {
            val c1 = str1[i1]
            val c2 = str2[i2]
            val digits1 = c1.isDigit()
            val digits2 = c2.isDigit()
            val result = if (digits1 && digits2) {
                val end1 = digitsEnd(str1, i1)
                val end2 = digitsEnd(str2, i2)
                compareDigits(str1.substring(i1, end1), str2.substring(i2, end2)).also { i1 = end1; i2 = end2 }
            } else {
                val end1 = if (digits1) digitsEnd(str1, i1) else i1 + 1
                val end2 = if (digits2) digitsEnd(str2, i2) else i2 + 1
                val order = when {
                    digits1 || digits2 -> collator.compare(str1.substring(i1, end1), str2.substring(i2, end2))
                    c1 == c2 -> 0
                    else -> key(c1).compareTo(key(c2))
                }
                i1 = end1; i2 = end2
                order
            }
            if (result != 0) return result
        }
        return Integer.signum(str1.length - str2.length)
    }

    /** The collator is slow, and a sort of a large library asks about the same letters hundreds of thousands of times. */
    private val keys = HashMap<Char, CollationKey>()
    private fun key(c: Char) = keys.getOrPut(c) { collator.getCollationKey(c.toString()) }

    private fun digitsEnd(s: String, start: Int): Int {
        var end = start
        while (end < s.length && s[end].isDigit()) end++
        return end
    }

    private fun compareDigits(s1: String, s2: String): Int {
        if (s1.length < 18 && s2.length < 18) {
            val a = s1.toLongOrNull()
            val b = s2.toLongOrNull()
            if (a != null && b != null) return a.compareTo(b)
        }
        return try {
            BigInteger(s1).compareTo(BigInteger(s2))
        } catch (_: Exception) {
            s1.compareTo(s2)
        }
    }
}
