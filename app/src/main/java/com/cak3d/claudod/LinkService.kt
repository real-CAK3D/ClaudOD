package com.cak3d.claudod

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.*
import android.media.AudioManager
import android.net.*
import android.os.*
import android.provider.Settings
import android.view.*

/** Hears from the computer, and sends Clawd out when it is time. Everything but the listening happens on the main thread. */
class LinkService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val pester = Pester()
    /** What goes on in all chats, and whether any of them needs an answer. */
    val crowd = Crowd()
    val isNeeded get() = pester.waiting
    private lateinit var prefs: Prefs
    private lateinit var wake: PowerManager.WakeLock
    private lateinit var link: Link
    private var overlay: View? = null
    private var lockTries = 0

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) = rebind()
        override fun onLost(n: Network) = rebind()
        override fun onLinkPropertiesChanged(n: Network, p: LinkProperties) = rebind()
    }
    private fun rebind() { handler.removeCallbacks(bind); handler.postDelayed(bind, 500) }
    private val bind = Runnable { link.open(Link.tailscale()); changed() }

    override fun onCreate() {
        super.onCreate()
        current = this
        prefs = Prefs(this)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "claudod:visit").apply { setReferenceCounted(false) }
        getSystemService(NotificationManager::class.java).apply {
            createNotificationChannel(NotificationChannel("link", "Listening", NotificationManager.IMPORTANCE_MIN))
            createNotificationChannel(NotificationChannel("need", "Claude needs you", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "link").setSmallIcon(R.drawable.ic_note).setContentTitle("Clawd is listening")
            .setContentText("He comes by when Claude needs you").setContentIntent(open).setOngoing(true).build(), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        link = Link(pairing, { prefs.token }, { prefs.token = it; handler.post(::changed) }, { StandActivity.isOpen }, { said ->
            if (said.kind != "live") wake.acquire(15_000)
            handler.post { hear(said) }
        })
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
            NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), network)
        rebind()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (!prefs.isOn) stopSelf() else if (i?.action == DUE) { wake.acquire(15_000); visit() }
        return START_STICKY
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java).unregisterNetworkCallback(network)
        handler.removeCallbacksAndMessages(null)
        alarm(null); hideOverlay(); link.close(); note(false)
        if (wake.isHeld) wake.release()
        current = null
        super.onDestroy()
    }
    override fun onBind(i: Intent?): IBinder? = null

    val address get() = link.address

    // ---- What he hears ----

    private fun hear(s: Said) {
        val now = System.currentTimeMillis()
        pester.isPest = prefs.isPest
        when (s.kind) {
            "need" -> { pester.need(s.id, s.costume, now); note(true); schedule() }
            "clear" -> if (pester.answered(s.id)) {
                note(false); schedule()
                // He is only seen to be glad if he was there anyway.
                StandActivity.current?.look()
                if (overlay != null) show(Scene.THANKS, s.costume) else PeekActivity.current?.thanks()
            }
            "live" -> { crowd.hear(s.id, s.news ?: return, s.costume, now); StandActivity.current?.look() }
            "done", "fail" -> if (prefs.showsDone && !isAsking) show(if (s.kind == "done") Scene.DONE else Scene.FAIL, s.costume)
        }
    }

    /** Whether he is there right now to say that Claude needs you. Other news doesn't push that away. */
    private val isAsking get() = pester.waiting && (overlay != null || PeekActivity.current != null)

    /** Also what the buttons in the app do. */
    fun show(scene: Scene, costume: String?) { lockTries = 0; whenClear { if (it) present(scene, costume) } }

    // ---- When he comes by ----

    private val dueNow = Runnable { visit() }
    private fun schedule() {
        handler.removeCallbacks(dueNow); alarm(null)
        val wait = (pester.due ?: return) - System.currentTimeMillis()
        // Soon: stay awake for it. Later: let the phone sleep and be woken.
        if (wait < 3 * 60_000) { wake.acquire(maxOf(0, wait) + 15_000); handler.postDelayed(dueNow, maxOf(0, wait)) } else alarm(pester.due)
    }
    private fun alarm(at: Long?) {
        val am = getSystemService(AlarmManager::class.java)
        val p = PendingIntent.getForegroundService(this, 1, Intent(this, LinkService::class.java).setAction(DUE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // A minute more or less doesn't matter here, so there is no need for the permission for exact alarms.
        if (at == null) am.cancel(p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
    }

    private fun visit() {
        val now = System.currentTimeMillis()
        pester.forgetOld(now)
        val ask = pester.latest ?: return note(false)
        if ((pester.due ?: return) > now + 500) return schedule()
        if (isBadMoment()) { pester.later(now, if (inCall()) 60_000 else 10 * 60_000); return schedule() }
        val calm = pester.tookTheHint
        pester.came(now); schedule()
        lockTries = 0
        whenClear { clear -> if (clear) present(Scene.NEED, ask.costume, calm) else buzz() }
    }

    private fun inCall() = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
    private fun isBadMoment() = inCall() || getSystemService(NotificationManager::class.java).currentInterruptionFilter.let {
        it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    /** Whether anything covers the screen, such as a pocket. There is no point in lighting that up. */
    private fun whenClear(then: (Boolean) -> Unit) {
        val sm = getSystemService(SensorManager::class.java)
        val near = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (near == null || getSystemService(PowerManager::class.java).isInteractive) return then(true)
        var isSettled = false
        lateinit var ear: SensorEventListener
        fun settle(clear: Boolean) { if (isSettled) return; isSettled = true; sm.unregisterListener(ear); then(clear) }
        ear = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) = settle(e.values[0] >= minOf(near.maximumRange, 5f))
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(ear, near, SensorManager.SENSOR_DELAY_FASTEST, handler)
        handler.postDelayed({ settle(true) }, 600)
    }

    // ---- Where he is seen ----

    private fun present(scene: Scene, costume: String?, calm: Boolean = false) {
        if (!Settings.canDrawOverlays(this)) return
        val km = getSystemService(KeyguardManager::class.java)
        val isLit = getSystemService(PowerManager::class.java).isInteractive
        // On the stand he is there already.
        StandActivity.current?.let { it.show(scene, costume); if (scene == Scene.NEED) buzz(); return }
        if (isLit && !km.isKeyguardLocked) return overApps(scene, costume, calm)
        // Lighting the screen before the lock has closed would leave the phone unlocked, so wait for it.
        if (!isLit && km.isDeviceSecure && !km.isDeviceLocked) {
            if (++lockTries < 30) handler.postDelayed({ if (scene != Scene.NEED || pester.waiting) present(scene, costume, calm) }, 500)
            return
        }
        startActivity(Intent(this, PeekActivity::class.java).putExtra("scene", scene.name).putExtra("costume", costume).putExtra("calm", calm)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    private fun overApps(scene: Scene, costume: String?, calm: Boolean) {
        hideOverlay()
        val d = resources.displayMetrics.density
        val view = ClawdView(this, scene, Costume.parse(costume) ?: Costume.NONE, words = false, isCalm = calm, most = prefs.corner.pixel)
        view.onKnock = ::buzz
        view.onOver = ::hideOverlay
        view.onTapped = { hideOverlay(); openClaude(this) }
        view.onElsewhere = ::hideOverlay
        view.onFlicked = { hideOverlay(); flicked() }
        val at = WindowManager.LayoutParams((WIDE * prefs.corner.pixel * d).toInt(), (HIGH * prefs.corner.pixel * d).toInt(), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT)
        at.gravity = Gravity.BOTTOM or Gravity.END
        at.x = (10 * d).toInt()
        try { getSystemService(WindowManager::class.java).addView(view, at); overlay = view } catch (_: Exception) { overlay = null }
    }
    private fun hideOverlay() { overlay?.let { try { getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {} }; overlay = null }

    fun flicked() { pester.flicked(System.currentTimeMillis()); schedule() }

    fun buzz() {
        if (!prefs.buzzes) return
        getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 45, 200, 45, 200, 45), -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
    }

    private fun note(isNeeded: Boolean) {
        val nm = getSystemService(NotificationManager::class.java)
        if (!isNeeded) return nm.cancel(2)
        val open = PendingIntent.getActivity(this, 2, claude(this) ?: Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        nm.notify(2, Notification.Builder(this, "need").setSmallIcon(R.drawable.ic_note).setContentTitle("Claude needs you")
            .setContentText("Something is waiting for your answer").setVisibility(Notification.VISIBILITY_PUBLIC).setContentIntent(open).setAutoCancel(true).build())
    }

    companion object {
        private const val DUE = "com.cak3d.claudod.DUE"
        val pairing = Pairing()
        var current: LinkService? = null; private set
        /** The app's own screen, while it is there. */
        var onChanged: (() -> Unit)? = null
        private fun changed() { onChanged?.invoke() }

        fun sync(c: Context) { val i = Intent(c, LinkService::class.java); if (Prefs(c).isOn) c.startForegroundService(i) else c.stopService(i) }
        fun claude(c: Context): Intent? = c.packageManager.getLaunchIntentForPackage("com.anthropic.claude")
        fun openClaude(c: Context) { c.startActivity((claude(c) ?: Intent(c, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (Prefs(c).isOn) LinkService.sync(c) }
}
