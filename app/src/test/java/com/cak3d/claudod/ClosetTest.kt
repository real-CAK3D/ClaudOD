package com.cak3d.claudod

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileOutputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h960dp-420dpi", application = android.app.Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClosetTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val red = """{"name":"Red","colors":{"s":"#111111"},"hat":{"picture":["ss"]},"clothes":{"picture":["sr"],"sleeves":"s"}}"""
    private val blue = """{"name":"Blue","colors":{"s":"#222222"},"hat":{"picture":["su"]}}"""
    private fun fill(c: Closet) = c.fill("one", JSONObject("""{"mark":"m1","costumes":{"my/red":$red,"my/blue":$blue,"my/bad":{"hat":{"picture":["a","bbb"]}}}}"""))

    @Test fun `each computer has its own key, and one can be forgotten`() {
        app.getSharedPreferences("claudod", Context.MODE_PRIVATE).edit().putString("token", "old").commit()
        val all = Computers(app)
        // The one that was paired before stays.
        assertEquals("first", all.by("Bearer old")!!.id); assertNull(all.by("Bearer ")); assertNull(all.by(""))
        val desk = all.add("Desk"); val lap = all.add("Lap"); assertEquals(3, all.all().size)
        assertEquals("Desk", all.by("Bearer ${desk.token}")!!.name)
        val again = all.add("Desk"); assertEquals(3, all.all().size); assertNull(all.by("Bearer ${desk.token}"))
        all.forget(lap.id); assertNull(all.by("Bearer ${lap.token}")); assertNotNull(all.by("Bearer ${again.token}"))
        all.named("first", "Tower"); assertEquals("Tower", Computers(app).by("Bearer old")!!.name)
    }
    @Test fun `costumes come from the computer, without what is none`() {
        val c = Closet(app); assertFalse(c.has("one", "m1")); assertTrue(fill(c)); assertTrue(c.has("one", "m1")); assertFalse(c.has("one", "m2")); assertFalse(c.has("two", "m1"))
        assertEquals(listOf("my/blue", "my/red"), c.costumes().keys.toList()); assertFalse(c.fill("one", JSONObject("{}")))
        c.forget("one"); assertTrue(c.costumes().isEmpty())
    }
    @Test fun `the chat comes before the project, and that before the computer`() {
        val c = Closet(app); val g = Guest("a", Scene.DONE, "pc", "P"); val other = g.copy(chat = "b")
        assertEquals("pc", c.worn(g)); c.pick(g, true, "project"); assertEquals("project", c.worn(g)); assertEquals("project", c.worn(other))
        c.pick(g, false, "chat"); assertEquals("chat", c.worn(g)); assertEquals("project", c.worn(other)); c.pick(g, false, null); assertEquals("project", c.worn(g))
        assertNull(c.worn(Guest("z", Scene.DONE)))
    }
    @Test fun `parts of two costumes keep their own colors`() {
        val one = Costume.parse(sewn(mapOf(Part.HAT to JSONObject(blue), Part.CLOTHES to JSONObject(red), Part.THING to null)).toString())!!
        assertEquals(0xFF222222.toInt(), one.color(one.hat!!.rows[0][0])); assertEquals(0xFF111111.toInt(), one.color(one.clothes!!.rows[0][0])); assertEquals(0xFF111111.toInt(), one.color(one.sleeves!!))
        assertNotNull(Costume.parse(sewn(emptyMap()).toString()))
    }
    private fun find(v: View, s: String): View? = if ((v is TextView && v.text.toString() == s) || v.contentDescription == s) v else (v as? ViewGroup)?.let { g -> (0 until g.childCount).firstNotNullOfOrNull { find(g.getChildAt(it), s) } }
    private fun shot(v: View, name: String) {
        v.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2520, View.MeasureSpec.EXACTLY)); v.layout(0, 0, 1080, 2520)
        val b = Bitmap.createBitmap(1080, 2520, Bitmap.Config.ARGB_8888); v.draw(Canvas(b)); File("build/shots").mkdirs(); FileOutputStream("build/shots/$name.png").use { b.compress(Bitmap.CompressFormat.PNG, 90, it) }
    }
    @Test fun `he is dressed on the phone`() {
        val c = Closet(app); val real = System.getenv("COSTUMES")?.let { File(it).listFiles()?.filter { f -> f.extension == "json" } }.orEmpty()
        if (real.isEmpty()) fill(c) else c.fill("one", JSONObject().put("mark", "m").put("costumes", JSONObject().also { o -> real.forEach { f -> o.put("my/${f.nameWithoutExtension}", JSONObject(f.readText())) } }))
        val g = Guest("a", Scene.DONE, null, "Corner Shop", "Fix the receipts"); val names = c.costumes().values.map { it.getString("name") }
        val a = Robolectric.buildActivity(CostumeActivity::class.java, CostumeActivity.intent(app, g)).setup().get(); val all = a.window.decorView
        find(all, names[0])!!.performClick(); val set = c.picked(g, false)!!; shot(all, "dress-set")
        find(all, "Hat")!!.performClick(); find(all, names[1])!!.performClick(); assertNotEquals(set, c.picked(g, false)); shot(all, "dress-hat")
        assertNotNull(Costume.parse(c.picked(g, false))!!.hat); find(all, "None")!!.performClick(); assertNull(Costume.parse(c.picked(g, false))!!.hat)
        find(all, "Go by the computer again")!!.performClick(); assertNull(c.picked(g, false))
        find(all, "All of Corner Shop")!!.performClick(); find(all, "Sets")!!.performClick(); find(all, names[1])!!.performClick(); assertNotNull(c.picked(g, true)); assertNull(c.picked(g, false))
    }
}
