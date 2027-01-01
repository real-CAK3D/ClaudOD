package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test

class StandTest {
    private fun Crowd.say(id: String, state: String, now: Long, left: Int? = null, most: Int? = left) = hear(id, News(state, left, most), null, now)
    private val hour = 3_600_000L

    @Test fun `he goes to who needs an answer, and then to who works`() {
        val c = Crowd()
        c.say("a", "work", hour); c.say("b", "work", hour + 1)
        assertEquals("b", c.focus(hour + 1)!!.id)
        // Steps of another one don't pull him away.
        c.say("a", "work", hour + 2); assertEquals("b", c.focus(hour + 2)!!.id)
        c.say("a", "ask", hour + 3); assertEquals("a", c.focus(hour + 3)!!.id); assertEquals(Mood.ASK, c.mood(hour + 3, false)); assertFalse(c.othersAsk(hour + 3))
        c.say("a", "done", hour + 4); assertEquals(Mood.DONE, c.mood(hour + 4, false))
        assertEquals("b", c.focus(hour + 5 + Crowd.SHOWS)!!.id)
    }
    @Test fun `he stays with the one that was picked`() {
        val c = Crowd(); c.say("a", "rest", hour); c.say("b", "work", hour)
        c.pick("a"); c.say("b", "ask", hour + 1)
        assertEquals("a", c.focus(hour + 1)!!.id); assertTrue(c.othersAsk(hour + 1)); assertEquals(Mood.IDLE, c.mood(hour + 1, true))
        assertEquals(listOf("a", "b"), c.all(hour + 1).map { it.id })
        c.pick("a"); assertNull(c.picked); assertEquals("b", c.focus(hour + 1)!!.id)
        c.pick("b"); c.say("b", "gone", hour + 2); assertNull(c.picked); assertEquals(listOf("a"), c.all(hour + 2).map { it.id })
    }
    @Test fun `of too many the last ones, and the picked one, in their places`() {
        val c = Crowd(); for (i in 0 until 20) c.say("c$i", "work", hour + i)
        c.pick("c0"); assertEquals(listOf("c0", "c18", "c19"), c.all(hour + 20, 3).map { it.id })
        c.say("c18", "work", hour + 30); assertEquals(listOf("c0", "c18", "c19"), c.all(hour + 30, 3).map { it.id })
    }
    @Test fun `he falls asleep and is woken`() {
        val c = Crowd(); c.say("a", "rest", hour)
        assertEquals(Mood.IDLE, c.mood(hour + 1000, false)); assertEquals(Mood.ASLEEP, c.mood(hour + Crowd.SLEEPY + 1, false))
        c.touch(hour * 2); assertEquals(Mood.IDLE, c.mood(hour * 2, false)); assertEquals(Mood.ASK, c.mood(hour * 2, true))
    }
    @Test fun `work that is never heard of again ends`() { val c = Crowd(); c.say("a", "work", hour); assertTrue(c.all(hour + Crowd.WORKS).isEmpty()) }
    @Test fun `a boss is hit, hits back, and falls`() {
        val c = Crowd(); fun now() = c.focus(hour)!!
        c.say("a", "work", hour, 3); assertNull(now().blow); assertEquals(Boss(3, 3), now().boss(hour))
        c.say("a", "work", hour + 1, 1, 3); assertEquals(2, now().blow!!.fixed)
        c.say("a", "work", hour + 2, 4); assertEquals(-3, now().blow!!.fixed)
        c.say("a", "work", hour + 3, 0, 4); assertEquals(0, now().boss(hour + 4)!!.left)
        assertNull(now().boss(hour + 3 + Crowd.FALLS))
    }
    @Test fun `nothing lies across the fold`() {
        val all = Rect4(0, 0, 2208, 1840)
        assertEquals(all to null, rooms(2208, 1840, false, false))
        assertEquals(Rect4(0, 0, 2208, 920) to null, rooms(2208, 1840, false, true)); assertEquals(Rect4(0, 920, 2208, 1840), rooms(2208, 1840, true, true).second)
        assertEquals(Rect4(920, 0, 1840, 2208), rooms(1840, 2208, true, true).second)
        // The outer screen has no fold.
        assertEquals(Rect4(0, 0, 1080, 2520), rooms(1080, 2520, false, true).first)
    }
    @Test fun `the boss is a whole picture`() { assertTrue(StandView.BUG.all { it.length == 12 }); assertEquals(18, StandView.BUG.size) }
    @Test fun `news from the computer`() {
        fun ask(body: String): Pair<String, Said?> {
            var heard: Said? = null
            val raw = "POST /say HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nAuthorization: Bearer s\r\n\r\n$body"
            return Link(Pairing { 0 }, { a -> Computer("c", null, "s").takeIf { same("Bearer s", a) } }, { "t" }, { true }) { heard = it }.answer(raw.byteInputStream()).second to heard
        }
        val (answer, said) = ask("""{"kind":"live","id":"ab","is":"work","left":2,"most":5}""")
        assertTrue(answer.contains("\"stand\":true")); assertEquals(News("work", 2, 5), said!!.news)
        assertNull(ask("""{"kind":"live","id":"ab","is":"party"}""").second)
        assertNull(ask("""{"kind":"live","id":"ab","is":"work","left":9,"most":5}""").second)
    }
}
