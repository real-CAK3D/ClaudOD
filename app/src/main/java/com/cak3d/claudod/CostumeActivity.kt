package com.cak3d.claudod

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.*
import android.widget.*
import org.json.JSONObject
import kotlin.math.*

/** What he wears for a chat or its project, on this phone. Every tap counts at once. */
class CostumeActivity : Activity() {
    private lateinit var guest: Guest
    private lateinit var closet: Closet
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private var isProject = false
    /** Null is whole costumes. */
    private var tab: Part? = null
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        closet = Closet(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(32)) }
        scroll = ScrollView(this).apply {
            setBackgroundColor(BACK); clipToPadding = false; addView(list)
            setOnApplyWindowInsetsListener { v, i -> i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }; i }
        }
        setContentView(scroll)
        window.insetsController?.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
        open(intent)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); setIntent(i); open(i) }
    private fun open(i: Intent) { guest = Guest.unpack(i.getStringExtra("guest")).firstOrNull() ?: return finish(); isProject = false; tab = null; fill() }

    private val now: JSONObject? get() = (closet.picked(guest, isProject) ?: if (isProject) guest.costume else closet.worn(guest))?.let { try { JSONObject(it) } catch (_: Exception) { null } }
    private fun wear(costume: JSONObject?) { closet.pick(guest, isProject, costume?.toString()); fill() }

    private fun fill() {
        val at = scroll.scrollY
        list.removeAllViews()
        val wears = now
        list.addView(Look(this, Costume.parse(wears?.toString()) ?: Costume.NONE), LinearLayout.LayoutParams(-1, dp(190)))
        words(guest.name ?: "This chat", 24f, PAPER)
        guest.project?.takeIf { guest.title != null }?.let { words(it, 15f, SOFT) }
        row(listOf("Open this chat" to false)) { LinkService.openClaude(this, guest.open) }

        if (guest.project != null) { words("Dress him for", 16f, CLAY); row(listOf("This chat" to !isProject, "All of ${guest.project}" to isProject)) { isProject = it == 1; fill() } }
        words("What he wears", 16f, CLAY)
        row(listOf("Sets" to (tab == null)) + Part.entries.map { it.label to (tab == it) }) { tab = Part.entries.getOrNull(it - 1); fill() }

        val all = closet.costumes(); val part = tab
        val parts = Part.entries.associateWith { wears }
        // Nothing, and then everything that has such a part.
        val tiles = mutableListOf<Triple<String, JSONObject, JSONObject>>()
        if (part == null) { tiles += Triple("Nothing", sewn(emptyMap()), sewn(emptyMap())); for ((name, o) in all) tiles += Triple(called(name, o), sewn(Part.entries.associateWith { o }), o) }
        else { tiles += Triple("None", sewn(parts - part), JSONObject()); for ((name, o) in all) if (o.has(part.key)) tiles += Triple(called(name, o), sewn(parts + (part to o)), sewn(mapOf(part to o))) }
        val across = max(3, resources.configuration.screenWidthDp / 130)
        for (some in tiles.chunked(across)) list.addView(LinearLayout(this).apply {
            for ((name, whole, shown) in some) addView(tile(name, shown, whole.toString() == wears?.toString()) { wear(whole) }, LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) })
            repeat(across - some.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f).apply { setMargins(dp(4), 0, dp(4), 0) }) }
        })
        if (all.isEmpty()) words("The costumes come from your computer as soon as Claude does something there. It needs the latest ClawdOD plugin.", 15f, GOLD)
        if (closet.picked(guest, isProject) != null) row(listOf("Go by the computer again" to false)) { wear(null) }
        words("This counts on this phone. Your computer keeps its own.", 13f, SOFT)
        scroll.post { scroll.scrollTo(0, at) }
    }
    private fun called(name: String, o: JSONObject) = o.optString("name").ifEmpty { name.substringAfterLast('/') }

    private fun words(s: String, size: Float, color: Int) = list.addView(TextView(this).apply { text = s; textSize = size; setTextColor(color); setPadding(0, dp(6), 0, dp(4)) })
    private fun card(isOn: Boolean) = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(CARD); if (isOn) setStroke(dp(2), GOLD) }
    private fun row(all: List<Pair<String, Boolean>>, press: (Int) -> Unit) = list.addView(LinearLayout(this).apply {
        for ((i, one) in all.withIndex()) addView(Button(context).apply {
            text = one.first; isAllCaps = false; textSize = 14f; setTextColor(PAPER); minHeight = dp(48); minWidth = 0; minimumWidth = 0; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(8), 0, dp(8), 0)
            background = card(one.second); isSelected = one.second; setOnClickListener { press(i) }
        }, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), dp(4), dp(3), dp(4)) })
    })
    private fun tile(name: String, o: JSONObject, isOn: Boolean, press: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = card(isOn); isSelected = isOn; contentDescription = name; isFocusable = true
        addView(Look(context, Costume.parse(o.toString()) ?: Costume.NONE), LinearLayout.LayoutParams(-1, dp(92)))
        addView(TextView(context).apply { text = name; textSize = 12f; setTextColor(PAPER); gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(4), 0, dp(4), dp(8)) }, LinearLayout.LayoutParams(-1, -2))
        setOnClickListener { press() }
    }

    /** Him, standing still. */
    internal class Look(c: Context, costume: Costume) : View(c) {
        private val him = Figure(costume)
        override fun onDraw(g: Canvas) {
            him.u = max(1f, floor(min(width / 38f, height / 34f)))
            him.left = round(width / 2f - 12 * him.u); him.top = round(height / 2f - 20 * him.u + 15 * him.u - 2 * him.u)
            g.clipRect(0, 0, width, height); him.draw(g)
        }
    }
    companion object {
        fun intent(c: Context, g: Guest): Intent = Intent(c, CostumeActivity::class.java).putExtra("guest", Guest.pack(listOf(g))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        private val BACK = Color.parseColor("#1F1E1D"); private val CARD = Color.parseColor("#3A3835"); private val PAPER = Color.parseColor("#F4F1EA")
        private val SOFT = Color.parseColor("#B5B0A6"); private val CLAY = Color.parseColor("#E58A6B"); private val GOLD = Color.parseColor("#F2BD4B")
    }
}
