package com.example.barcodeverifier

import com.example.barcodeverifier.domain.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class PixelsPerModuleTest {
    @Test fun estimatesCode128ModulesAndPitch() {
        assertEquals(308, PixelsPerModule.estimatedModules("BATCH3-MED-000101-EXP2812", 1))
        assertEquals(3f, PixelsPerModule.estimate(924f, "BATCH3-MED-000101-EXP2812", 1)!!, 0.001f)
    }

    @Test fun handlesInvalidWidth() {
        assertNull(PixelsPerModule.estimate(0f, "ABC", 1))
    }
}

class Gs1ParserTest {
    @Test fun parsesParenthesised() {
        val g = Gs1Parser.parse("(01)08901234567890(10)LOT7(17)271231(21)SN001")!!
        assertEquals("08901234567890", g.gtin)
        assertEquals("LOT7", g.lot)
        assertEquals("SN001", g.serial)
        assertEquals(LocalDate.of(2027, 12, 31), g.expiry)
    }

    @Test fun parsesRawWithGroupSeparator() {
        val g = Gs1Parser.parse("010890123456789017271231" + "10LOT7\u001D21SN001")!!
        assertEquals("LOT7", g.lot)
        assertEquals("SN001", g.serial)
    }

    @Test fun stripsSymbologyIdentifier() {
        assertNotNull(Gs1Parser.parse("]d2" + "0108901234567890" + "21ABC"))
    }

    @Test fun plainCodesAreNotGs1() {
        assertNull(Gs1Parser.parse("8901234567890"))
        assertNull(Gs1Parser.parse("HELLO-WORLD"))
        assertNull(Gs1Parser.parse(""))
    }

    @Test fun dayZeroMeansEndOfMonth() {
        assertEquals(LocalDate.of(2028, 2, 29), Gs1Parser.parseDate("280200"))
        assertNull(Gs1Parser.parseDate("271301"))
    }
}

class VerifierTest {
    private val today = { LocalDate.of(2026, 12, 5) }

    @Test fun verifiedInvalidExpired() {
        val v = Verifier(
            listOf("(01)08901234567890(21)A1(17)271231", "(01)08901234567890(21)A2(17)240101", "PLAIN-1"),
            bySerial = true, today = today
        )
        assertEquals(Status.VERIFIED, v.evaluate("(01)08901234567890(21)A1(17)271231").status)
        assertEquals(Status.EXPIRED, v.evaluate("(01)08901234567890(21)A2(17)240101").status)
        assertEquals(Status.INVALID, v.evaluate("(01)08901234567890(21)ZZ(17)271231").status)
        assertEquals(Status.VERIFIED, v.evaluate("PLAIN-1").status)
        assertEquals(Status.INVALID, v.evaluate("PLAIN-2").status)
    }

    @Test fun serialMatchIgnoresRawFormat() {
        val v = Verifier(listOf("(01)08901234567890(21)A1"), bySerial = true, today = today)
        // same GTIN+serial, raw (non-parenthesised) form
        assertEquals(Status.VERIFIED, v.evaluate("0108901234567890" + "21A1").status)
    }

    @Test fun fullStringModeIsStrict() {
        val v = Verifier(listOf("(01)08901234567890(21)A1"), bySerial = false, today = today)
        assertEquals(Status.INVALID, v.evaluate("0108901234567890" + "21A1").status)
    }
}

class GeometryTest {
    private val square = floatArrayOf(0f, 0f, 100f, 0f, 100f, 100f, 0f, 100f)
    @Test fun squareIsNotSkewed() = assertEquals(1f, Geometry.skewRatio(square), 0.001f)
    @Test fun trapezoidIsSkewed() {
        val t = floatArrayOf(0f, 0f, 100f, 0f, 160f, 100f, -60f, 100f)
        assertTrue(Geometry.skewRatio(t) > Config.SKEW_RATIO)
    }
    @Test fun edgeDetection() {
        assertTrue(Geometry.touchesEdge(square, 90f, 500f, 5f))
        val centred = floatArrayOf(400f, 400f, 500f, 400f, 500f, 500f, 400f, 500f)
        assertFalse(Geometry.touchesEdge(centred, 1000f, 1000f, 5f))
    }
}

class CodeTrackerTest {
    private fun det(id: String, x: Float, s: Status = Status.VERIFIED) =
        StatusDetection(id, id, floatArrayOf(x, 0f, x + 10, 0f, x + 10, 10f, x, 10f), s)

    @Test fun holdsThenFadesThenRemoves() {
        val t = CodeTracker(holdMs = 250, fadeMs = 150, smoothing = 1f)
        assertEquals(1f, t.update(listOf(det("a", 0f)), 0)[0].alpha, 0.001f)
        assertEquals(1f, t.update(emptyList(), 200)[0].alpha, 0.001f)          // held
        val fading = t.update(emptyList(), 325)[0].alpha                          // 75ms into fade
        assertTrue(fading > 0f && fading < 1f)
        assertTrue(t.update(emptyList(), 500).isEmpty())                          // gone
    }

    @Test fun smoothsMovement() {
        val t = CodeTracker(smoothing = 0.5f)
        t.update(listOf(det("a", 0f)), 0)
        val x = t.update(listOf(det("a", 100f)), 33)[0].corners[0]
        assertEquals(50f, x, 0.001f)
    }

    @Test fun statusUpdates() {
        val t = CodeTracker()
        t.update(listOf(det("a", 0f, Status.VERIFIED)), 0)
        assertEquals(Status.DUPLICATE, t.update(listOf(det("a", 0f, Status.DUPLICATE)), 30)[0].status)
    }
}

class HintEngineTest {
    @Test fun debouncesThenShows() {
        val e = HintEngine(debounceMs = 700, minDisplayMs = 1500)
        val a = setOf(Hint.MOVE_CLOSER)
        assertNull(e.update(a, 0))
        assertNull(e.update(a, 500))
        assertEquals(Hint.MOVE_CLOSER, e.update(a, 750))
    }

    @Test fun clearsImmediatelyWhenResolved() {
        val e = HintEngine(700, 1500)
        e.update(setOf(Hint.MOVE_CLOSER), 0)
        assertEquals(Hint.MOVE_CLOSER, e.update(setOf(Hint.MOVE_CLOSER), 800))
        assertNull(e.update(emptySet(), 900))
    }

    @Test fun priorityWinsAndMinDisplayHolds() {
        val e = HintEngine(700, 1500)
        val both = setOf(Hint.MOVE_CLOSER, Hint.TOO_DARK)
        e.update(both, 0)
        assertEquals(Hint.TOO_DARK, e.update(both, 800))
        // still active; stays on screen
        assertEquals(Hint.TOO_DARK, e.update(both, 1200))
    }

    @Test fun rulesFlagSmallAndDark() {
        val small = floatArrayOf(500f, 500f, 520f, 500f, 520f, 520f, 500f, 520f)
        val r = HintRules.evaluate(
            HintInput(1080f, 1920f, listOf(small), FrameQuality(30f, 0f, 500f), 0f, 0, 0)
        )
        assertTrue(Hint.MOVE_CLOSER in r)
        assertTrue(Hint.TOO_DARK in r)
    }

    @Test fun rulesNothingFound() {
        val r = HintRules.evaluate(HintInput(1080f, 1920f, emptyList(), FrameQuality(120f, 0f, 500f), 0f, 0, 3000))
        assertTrue(Hint.POINT_AT_CODES in r)
        assertFalse(Hint.ROTATE in r)
    }
}
