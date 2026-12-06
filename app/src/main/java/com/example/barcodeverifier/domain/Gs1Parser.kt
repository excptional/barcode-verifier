package com.example.barcodeverifier.domain

import java.time.LocalDate
import java.time.YearMonth

data class Gs1Data(
    val gtin: String?,
    val lot: String?,
    val expiry: LocalDate?,
    val serial: String?,
    val fields: Map<String, String>
)

/**
 * Minimal GS1 element-string parser. Handles both the raw form (FNC1/GS = U+001D between
 * variable-length fields) and the human-readable "(01)...(17)..." form.
 * Returns null when the input is not recognisably GS1 (plain Code128/EAN/QR values).
 */
object Gs1Parser {
    private const val GS = '\u001D'

    private val FIXED = mapOf(
        "00" to 18, "01" to 14, "02" to 14,
        "11" to 6, "12" to 6, "13" to 6, "15" to 6, "16" to 6, "17" to 6,
        "20" to 2
    )
    private val VARIABLE = mapOf(
        "10" to 20, "21" to 20, "22" to 29, "30" to 8, "37" to 8,
        "240" to 30, "241" to 30, "242" to 6, "250" to 30, "251" to 30, "253" to 30,
        "254" to 20, "400" to 30, "420" to 20
    )
    private val PAREN = Regex("\\((\\d{2,4})\\)([^()]*)")
    private val SYMBOLOGY_ID = Regex("^\\][A-Za-z][0-9A-Za-z]")

    fun parse(input: String): Gs1Data? {
        var s = input.trim()
        if (s.isEmpty()) return null
        s = s.replace(SYMBOLOGY_ID, "")
        val fields = (if (s.startsWith("(")) parseParenthesised(s) else parseElementString(s))
            ?: return null
        if (fields["01"] == null && fields["00"] == null) return null
        return Gs1Data(
            gtin = fields["01"],
            lot = fields["10"],
            expiry = fields["17"]?.let { parseDate(it) },
            serial = fields["21"],
            fields = fields
        )
    }

    private fun parseParenthesised(s: String): Map<String, String>? {
        val out = LinkedHashMap<String, String>()
        var consumed = 0
        for (m in PAREN.findAll(s)) {
            out[m.groupValues[1]] = m.groupValues[2].replace(GS.toString(), "")
            consumed += m.value.length
        }
        return if (out.isEmpty() || consumed != s.length) null else out
    }

    private fun findAi(s: String, i: Int): String? {
        for (len in 2..4) {
            if (i + len > s.length) break
            val c = s.substring(i, i + len)
            if (FIXED.containsKey(c) || VARIABLE.containsKey(c)) return c
        }
        return null
    }

    private fun parseElementString(s: String): Map<String, String>? {
        val out = LinkedHashMap<String, String>()
        var i = 0
        while (i < s.length) {
            if (s[i] == GS) { i++; continue }
            val ai = findAi(s, i) ?: return null
            i += ai.length
            val fixed = FIXED[ai]
            if (fixed != null) {
                if (i + fixed > s.length) return null
                val v = s.substring(i, i + fixed)
                if (!v.all { it.isDigit() }) return null
                out[ai] = v
                i += fixed
            } else {
                val max = VARIABLE.getValue(ai)
                var end = i
                while (end < s.length && s[end] != GS && end - i < max) end++
                if (end == i) return null
                out[ai] = s.substring(i, end)
                i = end
            }
        }
        return out
    }

    /** GS1 date YYMMDD. DD = 00 means "last day of month". */
    fun parseDate(v: String): LocalDate? {
        if (v.length != 6 || !v.all { it.isDigit() }) return null
        val year = 2000 + v.substring(0, 2).toInt()
        val month = v.substring(2, 4).toInt()
        val day = v.substring(4, 6).toInt()
        if (month !in 1..12) return null
        val ym = YearMonth.of(year, month)
        val d = if (day == 0) ym.lengthOfMonth() else day
        if (d > ym.lengthOfMonth()) return null
        return LocalDate.of(year, month, d)
    }
}
