package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test

class StandTest {
    private fun Crowd.say(id: String, state: String, now: Long, left: Int? = null, most: Int? = left) = hear(id, News(state, left, most), null, now)
    private val hour = 3_600_000L

    @Test fun `a question goes before work and good news`() {
        val c = Crowd()
        c.say("a", "work", hour); assertEquals(Mood.WORK, c.mood(hour, false))
        c.say("b", "done", hour); assertEquals(Mood.DONE, c.mood(hour, false))
        c.say("c", "ask", hour); assertEquals(Mood.ASK, c.mood(hour, false))
        c.say("c", "work", hour + 8000); assertEquals(Mood.WORK, c.mood(hour + 8000, false)); assertEquals(2, c.working(hour + 8000))
        assertEquals(Mood.ASK, c.mood(hour + 8000, true))
    }
    @Test fun `he falls asleep and is woken`() {
        val c = Crowd(); c.say("a", "rest", hour)
        assertEquals(Mood.IDLE, c.mood(hour + 1000, false)); assertEquals(Mood.ASLEEP, c.mood(hour + Crowd.SLEEPY + 1, false))
        c.touch(hour * 2); assertEquals(Mood.IDLE, c.mood(hour * 2, false))
    }
    @Test fun `work that is never heard of again ends`() { val c = Crowd(); c.say("a", "work", hour); assertEquals(0, c.working(hour + Crowd.WORKS)) }
    @Test fun `a boss is hit, hits back, and falls`() {
        val c = Crowd()
        c.say("a", "work", hour, 3); assertNull(c.blow); assertEquals(Boss(3, 3), c.boss(hour))
        c.say("a", "work", hour + 1, 1, 3); assertEquals(2, c.blow!!.fixed)
        c.say("a", "work", hour + 2, 4); assertEquals(-3, c.blow!!.fixed)
        c.say("a", "work", hour + 3, 0, 4); assertEquals(0, c.boss(hour + 4)!!.left)
        assertNull(c.boss(hour + 3 + Crowd.FALLS))
    }
    @Test fun `a drawing comes back as it was`() {
        val d = Doodle(); d.begin('w', 0.5f, 0.25f); d.go(1.5f, 0.75f); d.begin('b', 0f, 0f)
        val back = Doodle.read(d.write())
        assertEquals(listOf(0.5f, 0.25f, 1.5f, 0.75f), back.lines[0].points); assertEquals('b', back.lines[1].color)
        back.wipe(); assertTrue(back.lines.isEmpty()); back.undo(); assertEquals(2, back.lines.size); back.undo(); assertEquals(1, back.lines.size)
        assertTrue(Doodle.read("").lines.isEmpty()); assertTrue(Doodle.read("w 1 x\nw 1\nlong 1 2").lines.isEmpty())
    }
    @Test fun `the fold is between him and the pad`() {
        assertArrayEquals(intArrayOf(0, 920, 2208, 1840), halves(2208, 1840).second); assertArrayEquals(intArrayOf(1260, 0, 2520, 1080), halves(2520, 1080).second)
    }
    @Test fun `the boss is a whole picture`() { assertTrue(StandView.BUG.all { it.length == 12 }); assertEquals(18, StandView.BUG.size) }
    @Test fun `news from the computer`() {
        fun ask(body: String): Pair<String, Said?> {
            var heard: Said? = null
            val raw = "POST /say HTTP/1.1\r\nContent-Type: application/json\r\nContent-Length: ${body.length}\r\nAuthorization: Bearer s\r\n\r\n$body"
            return Link(Pairing { 0 }, { "s" }, {}, { true }) { heard = it }.answer(raw.byteInputStream()).second to heard
        }
        val (answer, said) = ask("""{"kind":"live","id":"ab","is":"work","left":2,"most":5}""")
        assertTrue(answer.contains("\"stand\":true")); assertEquals(News("work", 2, 5), said!!.news)
        assertNull(ask("""{"kind":"live","id":"ab","is":"party"}""").second)
        assertNull(ask("""{"kind":"live","id":"ab","is":"work","left":9,"most":5}""").second)
    }
}
