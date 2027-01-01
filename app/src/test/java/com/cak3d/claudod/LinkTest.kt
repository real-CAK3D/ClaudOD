package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test

class LinkTest {
    @Test fun `a code works once`() {
        val p = Pairing { 0 }
        val code = p.open()
        assertTrue(p.matches(code))
        assertFalse(p.matches(code))
    }
    @Test fun `a code runs out`() {
        var now = 0L
        val p = Pairing { now }
        val code = p.open(); now = 120_001
        assertFalse(p.matches(code))
    }
    @Test fun `after five wrong tries the right one is no good either`() {
        val p = Pairing { 0 }
        val code = p.open()
        repeat(5) { assertFalse(p.matches("nope")) }
        assertFalse(p.matches(code))
    }
    @Test fun `no code is no code`() = assertFalse(Pairing { 0 }.matches(""))
    @Test fun `only tailnet addresses`() {
        fun at(a: Int, b: Int) = Link.isTailnet(byteArrayOf(a.toByte(), b.toByte(), 1, 1))
        assertTrue(at(100, 64)); assertTrue(at(100, 104)); assertTrue(at(100, 127))
        assertFalse(at(100, 63)); assertFalse(at(100, 128)); assertFalse(at(192, 168))
    }
    private fun ask(raw: String) = Link(Pairing { 0 }, { a -> Computer("c", null, "secret").takeIf { same("Bearer secret", a) } }, { "t" }) {}.answer(raw.byteInputStream()).first.take(3)
    @Test fun `without the token nobody gets in`() {
        assertEquals("401", ask("POST /say HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: 2\r\n\r\n{}"))
        assertEquals("401", ask("POST /say HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: 2\r\nAuthorization: Bearer wrong\r\n\r\n{}"))
    }
    @Test fun `nonsense is refused`() {
        assertEquals("400", ask(""))
        assertEquals("400", ask("GET / HTTP/1.1\r\n\r\n"))
        assertEquals("400", ask("POST /say HTTP/1.1\r\nContent-Type: text/plain\r\nContent-Length: 2\r\n\r\n{}"))
        assertEquals("400", ask("POST /say HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: 99999999\r\n\r\n"))
    }
}
