package com.cak3d.claudod

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.Settings
import android.view.*
import android.widget.*

/** What he may do, which computer he listens to, and how much of a pest he is. */
class MainActivity : Activity() {
    private lateinit var prefs: Prefs
    private lateinit var computers: Computers
    private lateinit var list: LinearLayout
    private var code: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        prefs = Prefs(this); computers = Computers(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(32)) }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(BACK); clipToPadding = false; addView(list)
            setOnApplyWindowInsetsListener { v, i -> i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }; i }
        })
        window.insetsController?.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
    }
    override fun onResume() { super.onResume(); LinkService.onChanged = { if (code != null && !pairs) code = null; fill() }; if (prefs.isOn) LinkService.sync(this); fill() }
    override fun onPause() { super.onPause(); LinkService.onChanged = null }
    override fun onDestroy() { handler.removeCallbacksAndMessages(null); super.onDestroy() }
    override fun onRequestPermissionsResult(r: Int, p: Array<out String>, g: IntArray) { super.onRequestPermissionsResult(r, p, g); fill() }

    /** Whether the code on the screen is still waiting for a computer. */
    private var before: List<Computer> = emptyList()
    private val pairs get() = computers.all() == before

    private fun fill() {
        list.removeAllViews()
        list.addView(ClawdView(this, listOf(Guest("me", Scene.NEED)), words = false, loops = true), LinearLayout.LayoutParams(-1, dp(170)))
        words("ClawdOD", 28f, PAPER); words("Clawd On Deck", 17f, CLAY); words("Clawd comes by when Claude needs you.", 15f, SOFT)

        val mayNotify = checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED || Build.VERSION.SDK_INT < 33
        val mayShow = Settings.canDrawOverlays(this)
        val mayWake = getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(packageName)
        button("Put him on the stand") { startActivity(Intent(this, StandActivity::class.java)) }
        words("Half open the phone and set it down. He keeps you company while Claude works, and fights a boss when tests fail. Every chat has a small one below him: tap one to follow it, hold it to dress it, and hide the rest with the eye. Tap the large one to open his chat.", 14f, SOFT)
        section("1. What he may do")
        step("Appear on top", "So he can come up on the lock screen and over other apps.", mayShow) { startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))) }
        step("Notifications", "A quiet one stays while Claude waits.", mayNotify) { if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1) }
        @SuppressLint("BatteryLife")
        step("Run in the background", "So he hears your computer while the phone sleeps.", mayWake) { startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:$packageName"))) }

        if (Build.VERSION.SDK_INT >= 36 && prefs.isOn && !getSystemService(android.app.NotificationManager::class.java).canPostPromotedNotifications())
            step("Beside the clock", "If you like: a small sign there while Claude works or waits.", false) { try { startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, packageName)) } catch (_: android.content.ActivityNotFoundException) { Toast.makeText(this, "This phone has no such setting", Toast.LENGTH_LONG).show() } }

        section("2. Listen")
        toggle("Clawd is on", prefs.isOn) { prefs.isOn = it; LinkService.sync(this); handler.postDelayed(::fill, 900) }
        val address = LinkService.current?.address
        if (prefs.isOn) words(if (address != null) "Listening at $address" else "Tailscale isn’t connected. Turn it on and he starts listening.", 14f, if (address != null) MINT else GOLD)

        section("3. Your computers")
        val paired = computers.all()
        if (paired.isEmpty()) words("Not paired yet.", 15f, SOFT)
        for (one in paired) { words("✓ ${one.called}", 16f, MINT); button("Forget ${one.called}") { computers.forget(one.id); Closet(this).forget(one.id); code = null; fill() } }
        code?.let {
            words(it.chunked(3).joinToString(" "), 40f, PAPER)
            words("Within two minutes, type this in Claude Code on your computer:\n/clawdod:pair ${address ?: "<address>"} $it", 14f, SOFT, true)
        }
        if (address != null) button(if (paired.isEmpty()) "Pair a computer" else "Pair another computer") {
            before = computers.all(); code = LinkService.pairing.open(); fill()
            handler.removeCallbacksAndMessages("code")
            handler.postDelayed({ code = null; LinkService.pairing.close(); fill() }, "code", 120_000)
        }

        section("4. Friends")
        words("See each other’s Clawds. They see nothing until you pick a chat for them.", 14f, SOFT)
        button("Friends") { startActivity(Intent(this, FriendsActivity::class.java)) }

        section("How he is")
        toggle("Be a pest", prefs.isPest, "Knocks four times in under three minutes. If you don’t answer you’re busy, so then he waits 10, 30 and 60 minutes. Off: he knocks once before he waits.") { prefs.isPest = it }
        toggle("Show when Claude is done", prefs.showsDone, "After work that took a minute or more.") { prefs.showsDone = it }
        toggle("Notifications pop up", prefs.pops, "One for each chat, and a tap opens that chat. Off: they are only in the list.") { prefs.pops = it }
        toggle("Vibrate", prefs.buzzes) { prefs.buzzes = it }
        toggle("Words on the lock screen", prefs.showsWords, "The names of the project and the chat, and whether it needs you or is done. Anyone who sees the phone can read them. Off: only his costume tells.") { prefs.showsWords = it }

        words("His size in the corner while you use the phone", 16f, PAPER)
        for (size in Corner.entries) button((if (prefs.corner == size) "✓ " else "") + size.label) { prefs.corner = size; fill(); LinkService.current?.show(listOf(Guest("try", Scene.DONE, title = "Your chat", project = "Project"))) }

        section("Try him")
        words("Press one. He comes in eight seconds: on the lock screen if you lock the phone, otherwise in the corner.", 14f, SOFT)
        for ((name, scene) in listOf("Claude needs you" to listOf(Scene.NEED), "Claude is done" to listOf(Scene.DONE), "Something failed" to listOf(Scene.FAIL), "Three chats at once" to listOf(Scene.NEED, Scene.DONE, Scene.FAIL))) button(name) {
            val service = LinkService.current
            if (service == null || !mayShow) Toast.makeText(this, "Turn him on and let him appear on top first", Toast.LENGTH_LONG).show()
            else Handler(Looper.getMainLooper()).postDelayed({ service.show(scene.mapIndexed { i, one -> Guest("try$i", one, title = "Chat ${i + 1}", project = "Project") }) }, 8000)
        }
        words("A fan project, not made or endorsed by Anthropic. Clawd is Anthropic’s mascot. His looks here come from busy-clawd by samyin999 (MIT).", 12f, SOFT)
    }

    private fun words(s: String, size: Float, color: Int, canSelect: Boolean = false) = list.addView(TextView(this).apply { text = s; textSize = size; setTextColor(color); setPadding(0, dp(4), 0, dp(4)); setTextIsSelectable(canSelect) })
    private fun section(s: String) = list.addView(TextView(this).apply { text = s; textSize = 18f; setTextColor(CLAY); setPadding(0, dp(26), 0, dp(4)); isAccessibilityHeading = true })
    private fun button(s: String, press: () -> Unit) = list.addView(Button(this).apply {
        text = s; isAllCaps = false; textSize = 15f; setTextColor(PAPER); minHeight = dp(48)
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(CARD) }
        setOnClickListener { press() }
    }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    private fun step(name: String, why: String, isDone: Boolean, press: () -> Unit) { words((if (isDone) "✓ " else "") + name, 16f, if (isDone) MINT else PAPER); words(why, 13f, SOFT); if (!isDone) button("Allow", press) }
    private fun toggle(name: String, isOn: Boolean, why: String? = null, change: (Boolean) -> Unit) {
        list.addView(Switch(this).apply { text = name; textSize = 16f; setTextColor(PAPER); isChecked = isOn; minHeight = dp(48); setOnCheckedChangeListener { _, on -> change(on) } }, LinearLayout.LayoutParams(-1, -2))
        if (why != null) words(why, 13f, SOFT)
    }

    companion object {
        private val BACK = Color.parseColor("#1F1E1D"); private val CARD = Color.parseColor("#3A3835"); private val PAPER = Color.parseColor("#F4F1EA")
        private val SOFT = Color.parseColor("#B5B0A6"); private val CLAY = Color.parseColor("#E58A6B"); private val MINT = Color.parseColor("#8FD0B1"); private val GOLD = Color.parseColor("#F2BD4B")
    }
}
