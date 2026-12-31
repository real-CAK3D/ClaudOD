package com.cak3d.claudod

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.os.*
import android.view.*
import java.io.File

/** Him on the desk while Claude works, with a drawing pad. */
class StandActivity : Activity() {
    private lateinit var view: StandView
    private val file get() = File(filesDir, "doodle.txt")
    private val handler = Handler(Looper.getMainLooper())
    private val awake = object : Runnable { override fun run() { stayAwake(); handler.postDelayed(this, 30_000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Prefs(this).isOn) LinkService.sync(this)
        view = StandView(this, try { Doodle.read(file.readText()) } catch (_: Exception) { Doodle() })
        view.onHim = { if (view.mood == Mood.ASK) LinkService.openClaude(this) }
        setContentView(view)
        window.insetsController?.apply { systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsets.Type.systemBars()) }
    }
    override fun onResume() { super.onResume(); current = this; isOpen = true; view.crowd.touch(System.currentTimeMillis()); handler.post(awake); view.invalidate() }
    override fun onPause() {
        if (current === this) { current = null; isOpen = false }
        handler.removeCallbacksAndMessages(null)
        try { file.writeText(view.doodle.write()) } catch (_: Exception) {}
        super.onPause()
    }

    fun look() { stayAwake(); view.invalidate() }
    fun show(scene: Scene, costume: String?) {
        if (scene == Scene.DONE || scene == Scene.FAIL) view.crowd.end(scene == Scene.DONE, System.currentTimeMillis())
        if (costume != null) view.wears(costume)
        look()
    }

    /** The screen stays on while there is something to see, and on a charger always. Asleep he is dim. */
    private fun stayAwake() {
        val power = registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0
        val sleeps = view.moodNow() == Mood.ASLEEP
        if (sleeps && power == 0) window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val light = if (sleeps) 0.02f else WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (window.attributes.screenBrightness != light) window.attributes = window.attributes.apply { screenBrightness = light }
    }

    companion object {
        var current: StandActivity? = null; private set
        /** The same for the thread that answers the computer. */
        @Volatile var isOpen = false; private set
    }
}
