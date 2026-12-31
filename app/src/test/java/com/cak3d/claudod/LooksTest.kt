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
    private fun shot(name: String, w: Int, h: Int, doodle: Doodle = Doodle(), after: Long = 1000, set: (StandView) -> Unit = {}): Bitmap {
        var now = start
        val view = StandView(RuntimeEnvironment.getApplication(), doodle) { now }
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); view.layout(0, 0, w, h)
        view.crowd.touch(start); set(view)
        now = start + after
        val b = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888); view.draw(Canvas(b))
        File("build/shots").mkdirs(); FileOutputStream("build/shots/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
        return b
    }
    private fun StandView.say(state: String, costume: Int, left: Int? = null, most: Int? = left, at: Long = start) = crowd.hear("a", News(state, left, most), wardrobe.getOrNull(costume), at)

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
    @Test fun pad() {
        val doodle = Doodle()
        val b = shot("pad", 1080, 2520, doodle) { v ->
            fun touch(what: Int, x: Float, y: Float) = v.dispatchTouchEvent(MotionEvent.obtain(0, 0, what, x, y, 0))
            touch(MotionEvent.ACTION_DOWN, 300f, 1600f); touch(MotionEvent.ACTION_MOVE, 500f, 1900f); touch(MotionEvent.ACTION_MOVE, 800f, 1500f); touch(MotionEvent.ACTION_UP, 800f, 1500f)
        }
        assertEquals(1, doodle.lines.size); assertEquals(6, doodle.lines[0].points.size)
        assertEquals(Costume.COLORS['w'], b.getPixel(400, 1750))
    }
}
