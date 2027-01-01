package com.cak3d.claudod

import android.app.Activity
import android.content.Intent
import android.content.IntentFilter
import android.hardware.*
import android.os.*
import android.view.*

/** Him on the desk while Claude works, with a small one for every chat. */
class StandActivity : Activity(), SensorEventListener {
    private lateinit var view: StandView
    private val handler = Handler(Looper.getMainLooper())
    private val awake = object : Runnable { override fun run() { stayAwake(); handler.postDelayed(this, 30_000) } }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        if (Prefs(this).isOn) LinkService.sync(this)
        val prefs = Prefs(this)
        view = StandView(this)
        view.isAlone = prefs.isAlone
        view.onAlone = { prefs.isAlone = it }
        view.onHim = { if (it?.guest != null || view.mood == Mood.ASK) LinkService.openClaude(this, it?.guest?.open) }
        view.onHeld = { it.guest?.let { g -> startActivity(CostumeActivity.intent(this, g)) } }
        val closet = Closet(this)
        view.dress = { it.guest?.let(closet::worn) ?: it.costume }
        setContentView(view)
        window.insetsController?.apply { systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; hide(WindowInsets.Type.systemBars()) }
    }
    override fun onResume() { super.onResume(); current = this; isOpen = true; view.crowd.touch(System.currentTimeMillis()); handler.post(awake); view.invalidate()
        val sensors = getSystemService(SensorManager::class.java)
        sensors.getDefaultSensor(Sensor.TYPE_HINGE_ANGLE)?.let { sensors.registerListener(this, it, SensorManager.SENSOR_DELAY_NORMAL) }
    }
    /** Half open nothing should lie across the fold. */
    override fun onSensorChanged(e: SensorEvent) { view.isBent = e.values[0] in 30f..150f }
    override fun onAccuracyChanged(s: Sensor?, a: Int) {}
    override fun onPause() {
        if (current === this) { current = null; isOpen = false }
        handler.removeCallbacksAndMessages(null)
        getSystemService(SensorManager::class.java).unregisterListener(this)
        super.onPause()
    }

    fun look() { stayAwake(); view.invalidate() }
    fun show(scene: Scene, costume: String?) {
        // The chats tell him that themselves. This is for a visit while none is known.
        view.visit(scene, costume)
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
