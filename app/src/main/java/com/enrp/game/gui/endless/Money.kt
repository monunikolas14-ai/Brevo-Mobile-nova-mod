package com.enrp.game.gui.endless

import android.text.SpannableStringBuilder

/**
 * ENDLESS: Indian money format everywhere.
 *  - grouping 1,00,00,000 (lakh / crore), symbol ₹ in front: ₹12,50,000
 *  - localize(): server texts still use "$" (SA-MP only carries windows-1251, which has no ₹),
 *    so "5,000 $", "$5,000" and "5000$" become "₹5,000" when they are shown.
 */
object Money {
    const val SYMBOL = "₹"

    /** 1250000 -> "12,50,000" */
    @JvmStatic
    fun group(v: Long): String {
        val neg = v < 0
        val s = (if (neg) -v else v).toString()
        if (s.length <= 3) return if (neg) "-$s" else s
        val last3 = s.substring(s.length - 3)
        var rest = s.substring(0, s.length - 3)
        val parts = ArrayList<String>()
        while (rest.length > 2) { parts.add(0, rest.substring(rest.length - 2)); rest = rest.substring(0, rest.length - 2) }
        if (rest.isNotEmpty()) parts.add(0, rest)
        return (if (neg) "-" else "") + parts.joinToString(",") + "," + last3
    }

    @JvmStatic fun group(v: Int): String = group(v.toLong())

    /** 1250000 -> "₹12,50,000" */
    @JvmStatic fun inr(v: Long): String = if (v < 0) "-" + SYMBOL + group(-v) else SYMBOL + group(v)
    @JvmStatic fun inr(v: Int): String = inr(v.toLong())

    private val NUM = "\\d[\\d,. ]*\\d|\\d"
    private val AFTER = Regex("($NUM)\\s?\\$")          // "5,000 $" / "5000$"
    private val BEFORE = Regex("\\$\\s?($NUM)")         // "$5,000" / "$ 5000"

    /** "Price: 5,000 $" -> "Price: ₹5,000" (keeps colours / spans) */
    @JvmStatic
    fun localize(text: CharSequence?): CharSequence {
        if (text == null || text.indexOf('$') < 0) return text ?: ""
        val out = SpannableStringBuilder(text)
        fun apply(r: Regex) {
            for (m in r.findAll(out.toString()).toList().asReversed()) {
                val num = m.groupValues[1].trimEnd()
                out.replace(m.range.first, m.range.last + 1, SYMBOL + num)
            }
        }
        apply(AFTER)
        apply(BEFORE)
        var i = out.indexOf("$")
        while (i >= 0) { out.replace(i, i + 1, SYMBOL); i = out.indexOf("$", i + 1) }
        return out
    }

    @JvmStatic
    fun localizeString(text: String?): String = localize(text).toString()
}
