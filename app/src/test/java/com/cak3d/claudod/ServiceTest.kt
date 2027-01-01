package com.cak3d.claudod

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ServiceController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSettings

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class ServiceTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val nm get() = shadowOf(app.getSystemService(NotificationManager::class.java))
    private fun title(chat: String) = nm.getNotification(chat, LinkService.NEWS)?.extras?.getString("android.title")
    private fun Notification?.said() = this?.extras?.let { it.getString("android.title") to it.getString("android.text") }
    private val deck get() = nm.getNotification(1)
    private fun with(what: (LinkService, ServiceController<LinkService>) -> Unit) { Prefs(app).isOn = true; val c = Robolectric.buildService(LinkService::class.java).create(); try { what(c.get(), c) } finally { c.destroy() } }

    @Test fun `every chat has its own notification, until it is over`() {
        with { him, _ ->
            him.hear(Said("need", "1", null, null, "a", "Shop", "Fix it")); assertEquals("Fix it needs you", title("a")); assertEquals("Fix it needs you", nm.getNotification(2).said()!!.first); assertTrue(him.isNeeded); assertEquals("pop", nm.getNotification("a", LinkService.NEWS).channelId)
            him.hear(Said("done", "2", null, null, "b", "Shop")); assertEquals("Shop is done", title("b")); assertEquals("News from 2 chats", nm.getNotification(2).said()!!.first)
            him.hear(Said("clear", "1", null, null, "a", "Shop", "Fix it")); assertNull(title("a")); assertEquals("Shop is done", nm.getNotification(2).said()!!.first); assertFalse(him.isNeeded)
            // That it is done as well goes another way, and takes nothing back. Nor does a look at the lock screen.
            him.hear(Said("live", "b", null, News("done", null, null), "b")); him.seen(); assertEquals("Shop is done", title("b"))
            him.hear(Said("live", "b", null, News("work", null, null), "b")); assertNull(title("b")); assertNull(nm.getNotification(2))
            Prefs(app).showsWords = false; him.hear(Said("need", "3", null, null, "a", "Shop", "Secret")); assertEquals("Claude needs you", title("a")); assertFalse(deck.said().toString().contains("Secret"))
        }
        assertNull(title("a"))
    }
    @Test fun `a tap on it leads to that chat, and it doesn't come back`() = with { him, _ ->
        him.hear(Said("need", "1", null, null, "a", null, "One", "session_aaaaaaaa")); him.hear(Said("done", "2", null, null, "b", null, "Two", "session_bbbbbbbb"))
        val i = shadowOf(nm.getNotification("a", LinkService.NEWS).contentIntent).savedIntent; assertEquals("session_aaaaaaaa", Guest.unpack(i.getStringExtra("guest")).single().open)
        Robolectric.buildActivity(OpenActivity::class.java, i).create(); assertNull(title("a")); assertEquals("Two is done", title("b")); assertTrue(him.isNeeded)
        him.hear(Said("done", "3", null, null, "c")); assertNull(title("a"))
        // Something new of the same chat does.
        him.hear(Said("need", "4", null, null, "a", null, "One")); assertEquals("One needs you", title("a"))
    }
    @Test fun `swiped away it stays away`() = with { him, c ->
        him.hear(Said("done", "2", null, null, "b", null, "Two")); val i = shadowOf(nm.getNotification("b", LinkService.NEWS).deleteIntent).savedIntent; c.get().onStartCommand(i, 0, 1); him.hear(Said("done", "3", null, null, "c")); assertNull(title("b"))
    }
    @Test fun `the one on deck says what Claude is at`() = with { him, _ ->
        assertEquals("Clawd is on deck", deck.said()!!.first); assertEquals("deck", deck.channelId)
        him.hear(Said("live", "a", null, News("work", null, null), "a", "Shop", "Receipts")); val first = deck.said()!!; assertTrue(first.first!!.endsWith("…")); assertEquals("Receipts", first.second)
        ShadowLooper.idleMainLooper(13, java.util.concurrent.TimeUnit.SECONDS); assertNotEquals(first.first, deck.said()!!.first)
        him.hear(Said("need", "1", null, null, "a", "Shop", "Receipts")); assertEquals("Claude needs you" to "Receipts", deck.said())
        him.hear(Said("clear", "1", null, null, "a", "Shop", "Receipts")); him.hear(Said("live", "a", null, News("done", null, null), "a", "Shop", "Receipts")); assertEquals("Clawd is on deck", deck.said()!!.first)
    }
    @Test fun `quiet for an hour, and news lands in the list only`() = with { him, c ->
        val quiet = shadowOf(deck.actions.single().actionIntent).savedIntent; him.onStartCommand(quiet, 0, 1); assertEquals("Shh…", deck.said()!!.first); assertEquals("Wake Clawd", deck.actions.single().title)
        him.hear(Said("need", "1", null, null, "a", null, "One")); assertEquals("need", nm.getNotification("a", LinkService.NEWS).channelId)
        c.get().onStartCommand(quiet, 0, 2); assertEquals("Quiet for an hour", deck.actions.single().title)
    }
    @Test fun `who came by while it was locked is there once more when it is opened`() {
        ShadowSettings.setCanDrawOverlays(true); val km = shadowOf(app.getSystemService(KeyguardManager::class.java)); km.setKeyguardLocked(true)
        with { him, _ ->
            him.hear(Said("done", "1", null, null, "a", null, "One")); ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
            val sent = shadowOf(app).nextStartedActivity; assertEquals(PeekActivity::class.java.name, sent.component!!.className)
            km.setKeyguardLocked(false); app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT)); ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS)
            assertEquals("One is done", him.corner?.contentDescription); assertEquals("One is done", title("a"))
            // Once is enough.
            him.hideOverlay(); app.sendBroadcast(Intent(Intent.ACTION_USER_PRESENT)); ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS); assertNull(him.corner)
        }
    }
    @Test fun `who comes while another one is leaving the lock screen isn't lost`() {
        ShadowSettings.setCanDrawOverlays(true); shadowOf(app.getSystemService(KeyguardManager::class.java)).setKeyguardLocked(true)
        val leaving = Robolectric.buildActivity(PeekActivity::class.java, Intent().putExtra("guests", Guest.pack(listOf(Guest("z", Scene.DONE))))).setup().get(); leaving.finish()
        with { him, _ -> him.hear(Said("done", "1", null, null, "a", null, "One")); ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS); assertEquals(PeekActivity::class.java.name, shadowOf(app).nextStartedActivity?.component?.className) }
    }
    @Test fun `a question that is repeated changes nothing, and one that nobody took back ends with the turn`() = with { him, _ ->
        him.hear(Said("need", "1", null, null, "a", null, "One")); him.touched("a"); him.hear(Said("need", "1", null, null, "a", null, "One")); assertNull(title("a")); assertTrue(him.isNeeded)
        him.hear(Said("live", "a", null, News("done", null, null), "a", null, "One")); assertFalse(him.isNeeded)
    }
    @Test fun `what it says without names, and with many`() {
        assertEquals("2 chats are at work", Status.of(emptyList(), listOf(null, null), 0, false).text); assertEquals("a, b, c and 2 more", Status.of(listOf("a", "b", "c", "d", "e"), emptyList(), 0, false).text)
        assertTrue(Status.DOING.size > 90); assertEquals(Status.DOING.size, Status.DOING.toSet().size); assertNotNull(Status.of(emptyList(), listOf("a"), -5, false)); for (n in 1..99) assertTrue(Status.of(emptyList(), List(n) { null }, 0, false).chip!!.length <= 7)
    }
}
