package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test

class PesterTest {
    /** Lets him come by whenever he is due, and says when that was, in seconds. */
    private fun visits(p: Pester, from: Long = 0): List<Long> {
        val all = mutableListOf<Long>()
        while (true) { val at = p.due ?: return all; all += (at - from) / 1000; p.came(at) }
    }

    @Test fun `a pest at first, then less and less, then not at all`() {
        val p = Pester().apply { need("a", null, 0) }
        val at = visits(p)
        assertEquals(listOf(0L, 25L, 70L, 160L, 760L, 2560L, 6160L), at)
        assertTrue(p.waiting)
        assertTrue(p.tookTheHint)
    }

    @Test fun `gentle comes by once and then keeps away`() {
        assertEquals(listOf(0L, 600L, 4200L), visits(Pester(false).apply { need("a", null, 0) }))
    }

    @Test fun `answering stops him`() {
        val p = Pester().apply { need("a", null, 0); came(0) }
        assertTrue(p.answered("a"))
        assertNull(p.due)
        assertFalse(p.waiting)
        assertFalse(p.answered("a"))
    }

    @Test fun `with two waiting, one answer is not enough`() {
        val p = Pester().apply { need("a", null, 0); need("b", null, 5) }
        assertFalse(p.answered("a"))
        assertNotNull(p.due)
        assertTrue(p.answered("b"))
    }

    @Test fun `the same question twice is one question`() {
        val p = Pester().apply { need("a", null, 0); came(0); need("a", null, 10) }
        assertEquals(25_000L, p.due)
    }

    @Test fun `flicked away he keeps away for ten minutes`() {
        val p = Pester().apply { need("a", null, 0); came(0); flicked(2_000) }
        assertEquals(602_000L, p.due)
        p.came(602_000)
        assertEquals(602_000L + 30 * 60_000, p.due)
    }

    @Test fun `flicked away for the last time he does not come back`() {
        val p = Pester().apply { need("a", null, 0) }
        visits(p)
        p.flicked(7_000_000)
        assertNull(p.due)
    }

    @Test fun `something new brings him by once while you are busy, not as a pest`() {
        val p = Pester().apply { need("a", null, 0); repeat(4) { came(0) } }
        p.need("b", null, 1_000)
        assertEquals(1_000L, p.due)
        p.came(1_000)
        assertTrue(p.due!! - 1_000 >= 10 * 60_000)
    }

    @Test fun `once all is answered the next question starts over`() {
        val p = Pester().apply { need("a", null, 0) }
        visits(p); p.answered("a"); p.need("b", null, 0)
        assertFalse(p.tookTheHint)
        assertEquals(7, visits(p).size)
    }

    @Test fun `a call puts him off and does not count`() {
        val p = Pester().apply { need("a", null, 0); later(0, 60_000) }
        assertEquals(60_000L, p.due)
        assertEquals(0, p.visits)
    }

    @Test fun `old questions are forgotten`() {
        val p = Pester().apply { need("a", null, 0); forgetOld(Pester.OLD) }
        assertTrue(p.waiting)
        p.forgetOld(Pester.OLD + 1)
        assertFalse(p.waiting)
        assertNull(p.due)
    }
}
