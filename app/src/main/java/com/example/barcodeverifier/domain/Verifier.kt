package com.example.barcodeverifier.domain

import java.time.LocalDate

data class Verdict(val status: Status, val key: String)

/**
 * Checks decoded values against the valid list for a batch (O(1) HashSet lookup).
 * Strips ISO/IEC 15424 symbology identifiers (e.g. ]E0, ]C1, ]d2) returned by ML Kit.
 * If [bySerial] is true and a code is GS1 with GTIN+serial, matching uses "gtin|serial".
 * Not thread-safe: call from a single thread (ScanController guards it with a lock).
 */
class Verifier(
    validRaw: Collection<String>,
    private val bySerial: Boolean,
    private val today: () -> LocalDate = { LocalDate.now() }
) {
    private val valid = HashSet<String>(maxOf(16, validRaw.size * 2))
    private val cache = HashMap<String, Verdict>()

    init {
        for (r in validRaw) {
            val norm = normalize(r)
            valid.add(makeKey(norm, Gs1Parser.parse(norm)))
        }
    }

    val size: Int get() = valid.size

    private val symbologyIdRegex = Regex("^\\][a-zA-Z][0-9a-zA-Z]")

    private fun normalize(raw: String): String {
        val clean = raw.trim()
        return if (clean.length > 2 && clean[0] == ']') {
            clean.replace(symbologyIdRegex, "").trim()
        } else {
            clean
        }
    }

    private fun makeKey(raw: String, g: Gs1Data?): String =
        if (bySerial && g?.gtin != null && g.serial != null) "${g.gtin}|${g.serial}" else raw

    fun evaluate(raw: String): Verdict {
        val norm = normalize(raw)
        cache[norm]?.let { return it }
        val g = Gs1Parser.parse(norm)
        val key = makeKey(norm, g)
        val status = when {
            key !in valid -> Status.INVALID
            g?.expiry != null && g.expiry.isBefore(today()) -> Status.EXPIRED
            else -> Status.VERIFIED
        }
        val v = Verdict(status, key)
        if (cache.size > 5000) cache.clear()   // bound memory if many spurious reads
        cache[norm] = v
        return v
    }
}
