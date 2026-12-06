package com.example.barcodeverifier.domain

import java.time.LocalDate

data class Verdict(val status: Status, val key: String)

/**
 * Checks decoded values against the valid list for a batch (O(1) HashSet lookup).
 * If [bySerial] is true and a code is GS1 with GTIN+serial, matching uses "gtin|serial"
 * so AI order or separators in the raw string do not matter.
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
        for (r in validRaw) valid.add(makeKey(r, Gs1Parser.parse(r)))
    }

    val size: Int get() = valid.size

    private fun makeKey(raw: String, g: Gs1Data?): String =
        if (bySerial && g?.gtin != null && g.serial != null) "${g.gtin}|${g.serial}" else raw.trim()

    fun evaluate(raw: String): Verdict {
        cache[raw]?.let { return it }
        val g = Gs1Parser.parse(raw)
        val key = makeKey(raw, g)
        val status = when {
            key !in valid -> Status.INVALID
            g?.expiry != null && g.expiry.isBefore(today()) -> Status.EXPIRED
            else -> Status.VERIFIED
        }
        val v = Verdict(status, key)
        if (cache.size > 5000) cache.clear()   // bound memory if many spurious reads
        cache[raw] = v
        return v
    }
}
