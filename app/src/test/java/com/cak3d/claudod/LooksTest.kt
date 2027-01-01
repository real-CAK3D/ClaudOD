package com.cak3d.claudod

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

/** Draws the stand as it is on the phone, to app/build/shots. With COSTUMES as a folder, in the costumes that are in there. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w840dp-h700dp-420dpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LooksTest {
    private val start = 1_800_000_000_000L
    private val wardrobe = System.getenv("COSTUMES")?.let { File(it).listFiles()?.filter { f -> f.extension == "json" }?.sorted()?.map(File::readText) }.orEmpty()
    private fun shot(name: String, w: Int, h: Int, after: Long = 1000, set: (StandView) -> Unit = {}): Bitmap {
        var now = start
        val view = StandView(RuntimeEnvironment.getApplication()) { now }
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); view.layout(0, 0, w, h)
        view.crowd.touch(start); set(view)
        now = start + after
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); view.draw(Canvas(b))
        File("build/shots").mkdirs(); FileOutputStream("build/shots/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return b
    }
    private fun StandView.say(state: String, costume: Int, left: Int? = null, most: Int? = left, at: Long = start, id: String = "a") = crowd.hear(id, News(state, left, most), wardrobe.getOrNull(costume), at, names.getOrNull(id[0] - 'a')?.let { Guest(id, Scene.DONE, project = it.first, title = it.second) })

    @Test fun moods() {
        val clay = Costume.CLAY
        for ((i, state) in listOf("work", "ask", "done", "fail", "rest").withIndex()) {
            val b = shot("inner-$state", 2208, 1840, after = 1300) { it.say(state, i) }
            assertTrue("$state: he isn't there", (0 until 2208 step 20).any { x -> b.getPixel(x, 800) == clay } || wardrobe.isNotEmpty())
        }
        var asleep: StandView? = null
        shot("cover-asleep", 1080, 2520, after = Crowd.SLEEPY + 3000) { it.say("rest", 9); asleep = it }
        assertEquals(Mood.ASLEEP, asleep!!.mood)
        shot("cover-ask", 1080, 2520) { it.say("ask", 0) }
        shot("wide-work", 2520, 1080) { it.say("work", 3) }
    }
    @Test fun fight() {
        shot("boss-comes", 2208, 1840) { it.say("work", 2, 3) }
        shot("boss-hit", 2208, 1840, after = 350) { it.say("work", 1, 5, at = start - 5000); it.say("work", 1, 2, 5) }
        shot("boss-hits-back", 2208, 1840, after = 350) { it.say("work", 4, 2, at = start - 5000); it.say("work", 4, 4, 4) }
        shot("boss-falls", 2208, 1840, after = 700) { it.say("work", 2, 2, at = start - 5000); it.say("work", 2, 0, 2) }
        shot("boss-cover", 1080, 2520) { it.say("work", 3, 3, 4) }
    }
    private fun StandView.tap(x: Float, y: Float) { for (what in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) dispatchTouchEvent(MotionEvent.obtain(0, 0, what, x, y, 0)) }
    private fun StandView.five() { say("work", 2, id = "a"); say("ask", 1, id = "b"); say("work", 3, 3, id = "c"); say("done", 0, id = "d"); say("rest", 4, id = "e") }
    @Test fun shelf() {
        shot("shelf-inner", 2208, 1840) { it.five() }
        shot("shelf-cover", 1080, 2520) { it.five() }
        shot("shelf-wide", 2520, 1080) { it.five() }
        shot("shelf-two", 2208, 1840) { it.say("work", 2, id = "a"); it.say("work", 4, id = "b") }
        shot("shelf-many", 1080, 2520) { for (i in 0 until 12) it.say(if (i == 4) "ask" else "work", i % 5, id = "$i") }
        shot("shelf-picked", 2208, 1840) { v ->
            v.five()
            // The third of five in a row.
            v.tap(1104f, 1300f); assertEquals("c", v.crowd.picked)
        }
        shot("shelf-hidden", 1080, 2520) { v ->
            v.five(); v.crowd.pick("a"); var said: Boolean? = null; v.onAlone = { said = it }
            v.tap(1080 - 80f, 2520 - 80f); assertEquals(true, said); assertTrue(v.isAlone)
        }
        shot("bent-hidden", 2208, 1840) { it.five(); it.crowd.pick("c"); it.isAlone = true; it.isBent = true }
    }

    private val names = listOf("Corner Shop" to "Fix the missing receipts and refunds", "Corner Shop" to "Opening hours", "Weather" to "Snow on the hill", "Stars" to "Is there a way to have all of the planets turn at the speed they really do", "Sleigh" to "Lists & gifts", "Arcade" to "Laser sound", "App" to "Seven", "App" to "Eight", "App" to "Nine", "App" to "Ten", "App" to "Eleven")
    private fun guest(i: Int, scene: Scene) = Guest("$i", scene, wardrobe.getOrNull(i % 5), names[i].first, names[i].second)
    /** A visit as it is after so many milliseconds, on what would be behind it. */
    private fun visit(name: String, w: Int, h: Int, guests: List<Guest>, corner: Corner? = null, words: Boolean = true, at: Long = 4000, meanwhile: (ClawdView) -> Unit = {}): ClawdView {
        var now = 1000L
        val view = ClawdView(RuntimeEnvironment.getApplication(), guests, words, most = corner?.pixel) { now }
        fun size() { val (a, b) = if (corner == null) w to h else view.cornerSize(); view.measure(View.MeasureSpec.makeMeasureSpec(a, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(b, View.MeasureSpec.EXACTLY)); view.layout(0, 0, a, b) }
        size(); view.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))
        now += 1000; meanwhile(view); size(); view.draw(Canvas(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)))
        now += at - 1000
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); val g = Canvas(b)
        if (corner != null) { g.drawColor(0xFFDDE6EE.toInt()); g.translate((w - view.width).toFloat(), (h - view.height).toFloat()) } else g.drawColor(0xFF000000.toInt())
        view.draw(g); File("build/shots").mkdirs(); FileOutputStream("build/shots/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return view
    }
    @Test fun visits() {
        val three = listOf(guest(0, Scene.NEED), guest(1, Scene.DONE), guest(2, Scene.FAIL))
        visit("visit-one", 1080, 2520, three.take(1)); visit("visit-two", 1080, 2520, three.take(2)); visit("visit-three", 1080, 2520, three)
        visit("visit-plain", 1080, 2520, listOf(Guest("x", Scene.NEED))); visit("visit-nowords", 1080, 2520, three, words = false)
        visit("visit-eight", 1080, 2520, List(8) { guest(it, if (it == 7) Scene.NEED else Scene.DONE) })
        visit("visit-nine", 1080, 2520, List(9) { guest(it, Scene.entries[it % 3]) }); visit("visit-nine-inner", 2208, 1840, List(9) { guest(it, Scene.entries[it % 3]) }); visit("visit-eleven", 1080, 2520, List(11) { guest(it, Scene.DONE) })
        visit("corner-nine", 1080, 1700, List(9) { guest(it, Scene.entries[it % 3]) }, Corner.SMALL)
        visit("visit-inner", 2208, 1840, three); visit("visit-inner-one", 2208, 1840, listOf(guest(3, Scene.NEED))); visit("visit-wide", 2520, 1080, three)
        for (size in Corner.entries) visit("corner-${size.name.lowercase()}", 1080, 900, three, size)
        visit("corner-one", 1080, 900, listOf(guest(3, Scene.NEED)), Corner.SMALL)
        visit("corner-joined", 1080, 900, three.take(1), Corner.SMALL) { assertTrue(it.join(listOf(guest(0, Scene.NEED), guest(4, Scene.NEED)), false)) }
    }
    @Test fun `knocks are felt, unless it is only news`() {
        for (quiet in listOf(false, true)) {
            var now = 1000L; var felt = 0
            val v = ClawdView(RuntimeEnvironment.getApplication(), listOf(guest(0, Scene.NEED), guest(1, Scene.DONE)), true) { now }
            v.isQuiet = quiet; v.onKnock = { felt++ }; v.layout(0, 0, 1080, 2520)
            repeat(300) { v.draw(Canvas(Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888))); now += 33 }
            assertEquals(if (quiet) 0 else 2, felt); assertFalse(v.join(listOf(guest(2, Scene.NEED)), false))
        }
    }
    @Test fun `the one that is tapped or held is the one that is meant`() {
        val v = visit("visit-tapped", 1080, 2520, listOf(guest(0, Scene.NEED), guest(1, Scene.DONE))); var tapped: String? = null; var held: String? = null; var elsewhere = 0
        v.onTapped = { tapped = it.chat }; v.onHeld = { held = it.chat }; v.onElsewhere = { elsewhere++ }
        fun touch(x: Float, y: Float, long: Boolean) {
            val t = android.os.SystemClock.uptimeMillis(); v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
            if (long) org.robolectric.shadows.ShadowLooper.idleMainLooper(1500, java.util.concurrent.TimeUnit.MILLISECONDS)
            v.dispatchTouchEvent(MotionEvent.obtain(t, android.os.SystemClock.uptimeMillis(), MotionEvent.ACTION_UP, x, y, 0))
        }
        touch(540f, 1100f, false); assertEquals("0", tapped); touch(540f, 2350f, false); assertEquals("1", tapped); assertNull(held)
        tapped = null; touch(540f, 1100f, true); assertEquals("0", held); assertNull(tapped); assertEquals(0, elsewhere)
        touch(20f, 1100f, false); assertEquals(1, elsewhere)
    }
}
