package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class GuestTest {
    private fun ask(chat: String) = Guest(chat, Scene.NEED, title = chat)
    private fun done(chat: String) = Guest(chat, Scene.DONE, title = chat)

    @Test fun `who asks comes first, and each chat once`() {
        val p = Party(); p.finish(done("a"), 0); p.finish(done("b"), 1)
        assertEquals(listOf("c", "b", "a"), p.guests(listOf(ask("c"), ask("c")), 2).map { it.chat })
        assertEquals(Scene.NEED, p.guests(listOf(ask("a")), 2)[0].scene); assertEquals(2, p.guests(listOf(ask("a")), 2).size)
    }
    @Test fun `who is done is forgotten when it goes on, was seen, or after a while`() {
        val p = Party(); p.finish(done("a"), 0); p.finish(done("b"), 0); p.forget("a")
        assertEquals(listOf("b"), p.guests(emptyList(), 1).map { it.chat })
        assertTrue(p.guests(emptyList(), Party.KEEPS + 1).isEmpty())
        p.finish(done("c"), 0); p.seen(); assertTrue(p.guests(emptyList(), 1).isEmpty())
    }
    @Test fun `packed and unpacked they are the same`() {
        val all = listOf(Guest("a", Scene.FAIL, "{}", "Pro \"ject\"", "Chat\u00e9", "session_1", "Desk"), Guest("b", Scene.NEED))
        assertEquals(all, Guest.unpack(Guest.pack(all))); assertTrue(Guest.unpack("nonsense").isEmpty()); assertTrue(Guest.unpack(null).isEmpty())
    }
    @Test fun `what it says`() {
        assertEquals("Chat needs you", Guest("a", Scene.NEED, project = "P", title = "Chat").says); assertEquals("P is done", Guest("a", Scene.DONE, project = "P").says); assertEquals("Claude is done", Guest("a", Scene.DONE).says)
    }
    @Test fun `names from outside are tidied`() {
        assertEquals("a b", Guest.tidy(" a\n\u202e b\u0000")); assertEquals(80, Guest.tidy("x".repeat(500))!!.length); assertNull(Guest.tidy("\n")); assertNull(Guest.tidy(null))
    }
    @Test fun `names come through the link, and a computer without them still gets through`() {
        val heard = mutableListOf<Said>()
        fun post(body: String) = Link(Pairing { 0 }, { a -> Computer("c", null, "secret").takeIf { same("Bearer secret", a) } }, { "t" }) { heard += it }.answer("POST /say HTTP/1.1\r\nContent-Type: application/json\r\nAuthorization: Bearer secret\r\nContent-Length: ${body.toByteArray().size}\r\n\r\n$body".byteInputStream()).first.take(3)
        assertEquals("200", post("""{"kind":"need","id":"ab","chat":"cd","project":"Shop","title":"Fix it","open":"session_01abcdefgh","pc":"Desk"}""")); assertEquals("200", post("""{"kind":"need","id":"ab","title":5,"open":"https://elsewhere"}"""))
        assertEquals(listOf("cd", "Shop", "Fix it"), heard[0].let { listOf(it.chat, it.project, it.title) }); assertEquals("ab", heard[1].chat); assertNull(heard[1].title)
        assertEquals("session_01abcdefgh", heard[0].open); assertEquals("Desk", heard[0].from!!.name); assertNull(heard[1].open)
    }
    @Test fun `the lock screen shows all of them, and others join`() {
        val i = android.content.Intent().putExtra("guests", Guest.pack(listOf(ask("a"), done("b"))))
        val peek = Robolectric.buildActivity(PeekActivity::class.java, i).setup().get()
        assertEquals("a needs you, b is done", peek.view!!.contentDescription)
        assertTrue(peek.view!!.join(listOf(ask("a"), ask("c")), true)); assertEquals("a needs you, b is done, c needs you", peek.view!!.contentDescription)
        peek.finish()
    }
    @Test fun `the notification says who waits and who is done, until it is over`() {
        val app = RuntimeEnvironment.getApplication(); Prefs(app).apply { isOn = true }
        val service = Robolectric.buildService(LinkService::class.java).create(); val him = service.get()
        fun title() = org.robolectric.Shadows.shadowOf(app.getSystemService(android.app.NotificationManager::class.java)).getNotification(2)?.extras?.getString("android.title")
        him.hear(Said("need", "1", null, null, "a", "Shop", "Fix it")); assertEquals("Fix it needs you", title()); assertTrue(him.isNeeded)
        him.hear(Said("done", "2", null, null, "b", "Shop")); assertEquals("News from 2 chats", title())
        him.hear(Said("clear", "1", null, null, "a", "Shop", "Fix it")); assertEquals("Shop is done", title()); assertFalse(him.isNeeded)
        // That it is done as well goes another way, and takes nothing back.
        him.hear(Said("live", "b", null, News("done", null, null), "b")); assertEquals("Shop is done", title())
        him.hear(Said("live", "b", null, News("work", null, null), "b")); assertNull(title())
        Prefs(app).showsWords = false; him.hear(Said("need", "3", null, null, "a", "Shop", "Secret")); assertEquals("Claude needs you", title())
        service.destroy(); assertNull(title())
    }
}
