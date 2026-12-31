package com.cak3d.claudod

import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class StandActivityTest {
    @Test fun `it opens, hears, and keeps the drawing`() {
        val file = File(RuntimeEnvironment.getApplication().filesDir, "doodle.txt").apply { writeText("b 0.5000 0.5000") }
        val stand = Robolectric.buildActivity(StandActivity::class.java).setup()
        assertTrue(StandActivity.isOpen)
        stand.get().show(Scene.DONE, """{"name":"x","hat":{"picture":["rr"]}}""")
        stand.pause()
        assertFalse(StandActivity.isOpen); assertNull(StandActivity.current)
        assertEquals("b 0.5000 0.5000", file.readText())
    }
    @Test fun `the service hears work and says that he is on the stand`() {
        Prefs(RuntimeEnvironment.getApplication()).apply { isOn = true; token = "t" }
        val service = Robolectric.buildService(LinkService::class.java).create()
        val stand = Robolectric.buildActivity(StandActivity::class.java).setup()
        val crowd = service.get().crowd
        crowd.hear("a", News("ask", null, null), null, System.currentTimeMillis())
        stand.get().look()
        assertEquals(Mood.ASK, crowd.mood(System.currentTimeMillis(), service.get().isNeeded))
        stand.pause(); service.destroy()
    }
}
