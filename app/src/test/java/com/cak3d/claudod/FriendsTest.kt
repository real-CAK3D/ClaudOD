package com.cak3d.claudod

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.CopyOnWriteArrayList

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h960dp-420dpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FriendsTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val at = "http://127.0.0.1:1"
    private var time = 1_000_000L

    /** A relay that keeps to the same rules. */
    private inner class Relay {
        val allowed = HashMap<String, MutableSet<String>>(); val tickets = HashSet<String>(); val mail = ArrayList<Pair<String, String>>(); var isUp = true
        fun post(relay: String, path: String, key: String, body: String): Pair<Int, JSONObject> {
            if (!isUp) return 0 to JSONObject()
            val me = Lock.hash(key)
            if (path.startsWith("/to/")) { val to = path.drop(4); if (me !in allowed[to].orEmpty()) return 403 to JSONObject(); mail += to to body; return 200 to JSONObject().put("there", true) }
            val o = JSONObject(body)
            if (path == "/open") { if (allowed.isNotEmpty() && !tickets.remove(Lock.hash(o.optString("ticket")))) return 403 to JSONObject(); allowed[me] = HashSet(); return 200 to JSONObject() }
            val its = allowed[me] ?: return 403 to JSONObject()
            when (path) { "/allow" -> its += o.getString("key"); "/forbid" -> its -= o.getString("key"); "/ticket" -> tickets += o.getString("key") }
            return 200 to JSONObject()
        }
    }
    private val relay = Relay()
    private fun phone(name: String) = Friends(app, { time }, true, name, relay::post).also { it.name = name }
    /** Brings everything to where it belongs, and says what came of it. */
    private fun bring(vararg all: Friends): List<Heard?> { val said = ArrayList<Heard?>(); while (relay.mail.isNotEmpty()) { val (to, body) = relay.mail.removeAt(0); said += all.first { Lock.hash(it.key!!) == to }.hear(body) }; return said }
    private fun friends(): Pair<Friends, Friends> {
        val (ann, ben) = phone("Ann") to phone("Ben"); assertTrue(ann.settle(at))
        assertTrue(ben.accept(ben.read(ann.invite()!!)!!)); assertEquals("Ben", (bring(ann, ben).first() as Heard.Changed).asks!!.name)
        ann.admit(ann.all().single().id); bring(ann, ben); return ann to ben
    }
    private val mine = Guest("aaaaaaaaaaaa", Scene.NEED, """{"hat":{"picture":["rr"]}}""", "Shop", "Receipts", "session_01abcdefgh", "Desk")

    @Test fun `the keys are made as the standard says`() {
        // RFC 5869, the first example.
        fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        assertEquals("3cb25f25faacd57a90434f64d0362f2a2d2d0a90cf1a5a4c5db02d56ecc4c5bf34007208d5b887185865",
            Lock.derive(ByteArray(22) { 0x0b }, hex("f0f1f2f3f4f5f6f7f8f9"), 42, hex("000102030405060708090a0b0c")).joinToString("") { "%02x".format(it) })
        val key = Lock.b64(ByteArray(32) { 7 }); val shut = Lock.shut(key, "a", "hi"); assertEquals("hi", Lock.open(key, "a", shut)); assertNull(Lock.open(key, "b", shut)); assertNull(Lock.open(Lock.b64(ByteArray(32)), "a", shut))
        assertNotEquals(shut, Lock.shut(key, "a", "hi"))
    }
    @Test fun `both have to say yes, and then both see the same number`() {
        val (ann, ben) = phone("Ann") to phone("Ben"); assertNull(ann.invite()); assertTrue(ann.settle(at)); assertFalse(ben.settle(at))
        val link = ann.invite()!!; assertTrue(link.startsWith("$at/i#")); val i = ben.read(link)!!; assertEquals("Ann", i.name); assertFalse(ann.accept(i))
        assertTrue(ben.accept(i)); assertFalse(ben.accept(i)); assertEquals("", ben.all().single().code); bring(ann, ben)
        val (a, b) = ann.all().single() to ben.all().single(); assertEquals(Friend.State.ASKS, a.state); assertEquals(Friend.State.ASKED, b.state); assertEquals(a.code, b.code); assertTrue(Regex("\\d{6}").matches(a.code))
        // Not before Ann says yes.
        ben.show(b.id, "bbbbbbbbbbbb", true); ben.share("need", mine.copy(chat = "bbbbbbbbbbbb"), null); assertTrue(relay.mail.isEmpty())
        ann.admit(a.id); bring(ann, ben); assertEquals(listOf(Friend.State.ON, Friend.State.ON), listOf(ann.all().single().state, ben.all().single().state))
        // An invitation is for one.
        val cat = phone("Cat"); cat.accept(cat.read(link)!!); assertTrue(bring(ann, ben).all { it == null }); assertEquals(1, ann.all().size)
    }
    @Test fun `who is in between can't choose the number`() {
        // The digits hang on both numbers, and the invitation holds the inviter to theirs.
        val check = Lock.b64(ByteArray(32) { 3 }); val (x, y) = newToken() to newToken(); assertEquals(Lock.code(check, x, y), Lock.code(check, x, y)); assertEquals(3, setOf(Lock.code(check, x, y), Lock.code(check, y, x), Lock.code(check, x, x)).size)
        val (ann, ben) = phone("Ann") to phone("Ben"); ann.settle(at); val link = ann.invite()!!; assertFalse(String(Lock.unb64(link.substringAfter('#'))).contains(app.getSharedPreferences("Ann", 0).getString("invites", "")!!.substringAfter("\"number\":\"").take(64)))
        val o = JSONObject(String(Lock.unb64(link.substringAfter('#')))).put("c", Lock.seal(ben.read(link)!!.id, newToken()))
        assertTrue(ben.accept(ben.read("$at/i#" + Lock.b64(o.toString().toByteArray()))!!)); bring(ann, ben); ann.admit(ann.all().single().id); bring(ann, ben)
        assertEquals("", ben.all().single().code); assertEquals(Friend.State.ASKED, ben.all().single().state)
    }
    @Test fun `what is lost on the way is said again`() {
        val (ann, ben) = phone("Ann") to phone("Ben"); ann.settle(at); assertTrue(ben.accept(ben.read(ann.invite()!!)!!))
        relay.mail.clear(); ben.retry(); assertEquals(1, bring(ann, ben).count { (it as? Heard.Changed)?.asks != null }); val id = ann.all().single().id; assertEquals(ann.all().single().code, ben.all().single().code)
        ben.retry(); assertTrue(bring(ann, ben).none { (it as? Heard.Changed)?.asks != null })
        ann.admit(id); relay.mail.clear(); assertEquals(Friend.State.ASKED, ben.all().single().state); ben.retry(); bring(ann, ben); assertEquals(Friend.State.ON, ben.all().single().state); ben.retry(); assertTrue(relay.mail.isEmpty())
    }
    @Test fun `anything a friend says means yes`() {
        val (ann, ben) = phone("Ann") to phone("Ben"); ann.settle(at); ben.accept(ben.read(ann.invite()!!)!!); bring(ann, ben); ann.admit(ann.all().single().id); relay.mail.clear(); ann.greet(); bring(ann, ben); assertEquals(Friend.State.ON, ben.all().single().state)
    }
    @Test fun `a relay that hangs is left alone for a while, and then they hear how things are`() {
        val (ann, ben) = friends(); ann.show(ann.all().single().id, mine.chat, true); relay.isUp = false; ann.share("live", mine, News("work", null, null)); relay.isUp = true
        ann.share("live", mine, News("ask", null, null)); assertTrue(relay.mail.isEmpty()); time += 60_000; ann.greet()
        assertEquals("ask", bring(ann, ben).filterIsInstance<Heard.News>().single().let { Friends.guest(it)!!.news!!.state })
    }
    @Test fun `a removal that didn't reach the relay is done later, and a lost answer doesn't lock anyone out`() {
        val (ann, _) = friends(); relay.isUp = false; ann.remove(ann.all().single().id); assertEquals(1, relay.allowed[Lock.hash(ann.key!!)]!!.size); relay.isUp = true; ann.retry(); assertTrue(relay.allowed[Lock.hash(ann.key!!)]!!.isEmpty())
        val keys = ArrayList<String>(); val cat = Friends(app, { time }, true, "cat") { _, _, key, _ -> keys += key; (if (keys.size == 1) 0 else 200) to JSONObject() }; assertFalse(cat.settle(at)); assertTrue(cat.settle(at)); assertEquals(1, keys.toSet().size)
    }
    @Test fun `what is built to topple the app is turned away`() {
        for (bad in listOf("[".repeat(20_000), "{\"a\":" + "[".repeat(20_000), """{"a":[x",[x",[x",[1]]]]}""", "{'a':1}", "{\"a\":1}//x", "{a\\:1}")) { try { Json.of(bad); fail(bad.take(20)) } catch (_: org.json.JSONException) {} }
        assertEquals("[[[\"", Json.of("""{"a":"[[[\"","b":[{"c":-1.5E3,"d":true}]}""").getString("a")); val (_, ben) = friends(); assertNull(ben.hear("{\"f\":" + "[".repeat(20_000)))
    }
    @Test fun `an old invitation is no good, and neither is half of one`() {
        val (ann, ben) = phone("Ann") to phone("Ben"); ann.settle(at); val link = ann.invite()!!
        assertNull(ben.read(link.dropLast(9))); assertNull(ben.read("https://x.example")); assertNull(Friends(app, file = "x", post = relay::post).read(link))
        val i = ben.read(link)!!; time += 25 * 3600_000L; ben.accept(i); assertTrue(bring(ann, ben).all { it == null }); assertTrue(ann.all().isEmpty())
    }
    @Test fun `a friend sees only what was picked, and nothing that leads to it`() {
        val (ann, ben) = friends(); val id = ann.all().single().id
        ann.share("need", mine, null); assertTrue(relay.mail.isEmpty()); assertEquals("Receipts", ann.known().single().called)
        ann.show(id, mine.chat, true); ann.share("need", mine, null)
        // Who carries it can't read it.
        assertFalse(relay.mail.single().second.contains("Receipts"))
        val news = bring(ann, ben).single() as Heard.News; val s = Friends.guest(news)!!
        assertEquals("Receipts", s.title); assertEquals("Shop", s.project); assertEquals("need", s.kind); assertNotNull(s.costume)
        for (one in listOf(mine.chat, "session_", "Desk")) assertFalse(news.o.toString().contains(one)); assertNull(s.open)
        ann.share("live", mine, News("work", null, null)); ann.share("live", mine, News("work", null, null)); assertEquals(1, relay.mail.size); bring(ann, ben)
        ann.showNothing(); assertEquals("gone", Friends.guest(bring(ann, ben).single() as Heard.News)!!.news!!.state)
        ann.share("need", mine, null); assertTrue(relay.mail.isEmpty())
    }
    @Test fun `nothing counts twice, and nobody else can say it`() {
        val (ann, ben) = friends(); ann.show(ann.all().single().id, mine.chat, true); ann.share("need", mine, null)
        val body = relay.mail.removeAt(0).second; assertTrue(ben.hear(body) is Heard.News); assertNull(ben.hear(body))
        // Ben's own words don't come back to him as Ann's.
        ben.show(ben.all().single().id, "bbbbbbbbbbbb", true); ben.share("need", mine.copy(chat = "bbbbbbbbbbbb"), null); assertNull(ben.hear(relay.mail.removeAt(0).second))
        for (bad in listOf("", "{}", """{"f":"x"}""", """{"h":"x"}""", body.replace("\"c\":\"", "\"c\":\"A"))) assertNull(ben.hear(bad))
    }
    @Test fun `who was removed can't send any more`() {
        val (ann, ben) = friends(); ann.remove(ann.all().single().id); assertTrue(ann.all().isEmpty()); assertTrue(relay.allowed[Lock.hash(ann.key!!)]!!.isEmpty())
        bring(ann, ben); assertTrue(ben.all().isEmpty()); assertTrue(relay.allowed[Lock.hash(ben.key!!)]!!.isEmpty())
    }
    @Test fun `without the relay nothing is half done`() {
        val (ann, ben) = phone("Ann") to phone("Ben"); ann.settle(at); val i = ben.read(ann.invite()!!)!!
        relay.isUp = false; assertFalse(ben.accept(i)); assertTrue(ben.all().isEmpty()); assertNull(ann.invite()); relay.isUp = true; assertTrue(ben.accept(i))
    }
    @Test fun `nonsense from a friend is no Clawd`() {
        val f = Friend("f".repeat(32), "Ann", Friend.State.ON, "1", "", "", "", "", "", ""); fun of(s: String) = Friends.guest(Heard.News(f, JSONObject(s)))
        assertNull(of("""{"kind":"boo","chat":"aaaaaaaaaaaa"}""")); assertNull(of("""{"kind":"need","chat":"../x"}""")); assertNull(of("""{"kind":"live","chat":"aaaaaaaaaaaa","is":"x"}"""))
        assertNull(of("""{"kind":"need","chat":"aaaaaaaaaaaa","costume":"no costume"}""")!!.costume)
        val g = Guest("a", Scene.NEED, title = "Receipts", computer = "Ann", friend = "f"); assertEquals("Receipts needs Ann", g.says); assertEquals("Ann’s Claude needs Ann", g.copy(title = null).says); assertEquals(listOf(g), Guest.unpack(Guest.pack(listOf(g))))
    }

    /** The whole way, over the real relay, if one runs here. */
    @Test fun `two phones over a relay`() {
        val real = System.getenv("RELAY"); assumeTrue(real != null)
        val (toAnn, toBen) = CopyOnWriteArrayList<Heard>() to CopyOnWriteArrayList<Heard>()
        fun until(what: () -> Boolean) { for (i in 0..200) { if (what()) return; Thread.sleep(50) }; fail("it never happened") }
        val ann = Mail({ m -> Friends(app, mayBePlain = true, file = "ann", post = m::post) }, { toAnn += it }); val ben = Mail({ m -> Friends(app, mayBePlain = true, file = "ben", post = m::post) }, { toBen += it })
        try {
            assertEquals(true, ann.ask { it.name = "Ann"; it.settle(real!!) }); val link = ann.ask { it.invite() }!!; until { ann.isOnline }
            assertEquals(true, ben.ask { it.name = "Ben"; it.accept(it.read(link)!!) }); until { toAnn.isNotEmpty() }; val asks = (toAnn[0] as Heard.Changed).asks!!; assertEquals("Ben", asks.name)
            ann.ask { it.admit(asks.id) }; until { ben.book.all().single().state == Friend.State.ON }
            ann.ask { it.show(asks.id, mine.chat, true); it.share("need", mine, null) }; until { toBen.any { it is Heard.News } }; assertEquals("Receipts", Friends.guest(toBen.first { it is Heard.News } as Heard.News)!!.title)
            until { ben.isOnline }; ann.ask { it.greet() }; assertTrue(ann.book.isThere(ann.book.all().single()))
            // What comes while the line is down is there afterwards, and once.
            ben.renew(); ann.ask { it.share("done", mine, null) }; until { toBen.count { it is Heard.News } == 2 }; ben.renew(); Thread.sleep(700); assertEquals(2, toBen.count { it is Heard.News })
            ben.ask { it.remove(asks.id) }; until { ann.book.all().isEmpty() }
        } finally { ann.close(); ben.close() }
    }

    private fun find(v: View, s: String): View? = if (v is TextView && v.text.toString() == s) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), s) } }
    private fun shot(v: View, name: String) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2520, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1080, 2520)
        val b = Bitmap.createBitmap(1080, 2520, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File("build/shots").mkdirs(); FileOutputStream("build/shots/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    @Test fun `a link only asks`() {
        val safe = "https://relay.example"; val ann = phone("Ann"); ann.settle(safe); val link = ann.invite()!!
        val a = Robolectric.buildActivity(FriendsActivity::class.java, android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse("clawdod://friend#" + link.substringAfter('#')))).setup().get(); val all = a.window.decorView
        assertNotNull(find(all, "Ann invites you")); assertNotNull(find(all, "Accept")); shot(all, "friends-asked"); assertTrue(Friends(app, post = relay::post).all().isEmpty())
        find(all, "No, thanks")!!.performClick(); assertNull(find(all, "Ann invites you"))
    }
    @Test fun `the friends are to be seen`() {
        val safe = "https://relay.example"; val (ann, me) = phone("Sam") to phone("friends"); me.name = "Ann"; ann.settle(safe); me.accept(me.read(ann.invite()!!)!!); bring(ann, me); ann.admit(ann.all().single().id); bring(ann, me)
        me.share("done", mine, null); me.share("done", mine.copy(chat = "bbbbbbbbbbbb", title = "Opening hours"), null); me.show(me.all().single().id, mine.chat, true); bring(ann, me)
        val dan = phone("Dan"); dan.accept(dan.read(me.invite()!!)!!); bring(ann, me, dan)
        val all = Robolectric.buildActivity(FriendsActivity::class.java).setup().get().window.decorView
        assertNotNull(find(all, "It is the same: be friends")); assertNotNull(find(all, "Receipts · Shop")); assertNotNull(find(all, "Stop all sharing")); shot(all, "friends")
    }
}
