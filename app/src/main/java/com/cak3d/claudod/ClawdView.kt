package com.cak3d.claudod

import android.content.Context
import android.graphics.*
import android.text.*
import android.view.*
import kotlin.math.*

enum class Scene(val seconds: Float, val words: String, val does: String) {
    NEED(8f, "Claude needs you", "needs you"), DONE(5.5f, "Claude is done", "is done"), FAIL(6.5f, "Something went wrong", "had a problem"), THANKS(2.6f, "", "")
}

/** How large he is in the corner: one of his pixels, in dp. In the Claude app it is the first of these. */
enum class Corner(val label: String, val pixel: Float) { SMALL("Small, as in the Claude app", 4f / 3), MEDIUM("Medium", 2f), LARGE("Large", 4f) }

/** How many of his pixels there have to be around him, for his jumps, his hat and the sparks. */
const val WIDE = 48
const val HIGH = 44

/** One of his pixels in those of the screen: as large as fits, or `most`, in dp. */
fun pixelFor(width: Int, height: Int, density: Float, most: Float?): Float {
    val fits = floor(min(width / 42f, height / 34f))
    return max(1f, if (most == null) fits else min(fits, round(most * density)))
}

/**
 * Clawd, who comes up from the lower edge of whatever this is, does his thing and goes down again. With several chats there is one
 * for each: on the lock screen each has a part of it, and in the corner, where `most` says how large he is, they sit one above the other.
 */
class ClawdView(c: Context, guests: List<Guest>, private val words: Boolean, private val isCalm: Boolean = false, private val loops: Boolean = false, private val most: Float? = null,
    private val clock: () -> Long = android.os.SystemClock::uptimeMillis) : View(c) {
    var onKnock: () -> Unit = {}
    var onOver: () -> Unit = {}
    /** The one that was tapped, or held. */
    var onTapped: (Guest) -> Unit = {}
    var onHeld: (Guest) -> Unit = {}
    var onElsewhere: () -> Unit = {}
    var onFlicked: () -> Unit = {}
    /** There are more of them than before. */
    var onGrown: () -> Unit = {}
    /** He waves, but nobody feels it. */
    var isQuiet = false

    private inner class One(val guest: Guest) {
        val scene get() = guest.scene
        val him = Figure(Costume.parse(guest.costume) ?: Costume.NONE)
        var began = 0L
        var knocked = 0
        /** Where he can be tapped, with his name. */
        val spot = RectF()
        var lines: List<StaticLayout> = emptyList()
        var linesFor = 0f to 0f
    }
    private val ones = guests.map { One(it) }.toMutableList()
    private val d = resources.displayMetrics.density
    private val room get() = if (most == null) MOST else (resources.displayMetrics.heightPixels * 0.8f / rowHigh).toInt().coerceIn(1, MOST)
    private val rowHigh get() = max(HIGH * (most ?: 1f) * d, if (hasNames) 48 * d else 0f)
    /** Who is to be seen. If there are too many, those who need an answer come first. */
    private val seen get() = if (ones.size <= room) ones else ones.sortedBy { it.scene != Scene.NEED }.take(room)
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var isOver = false
    private val knocks = if (isCalm) listOf(2.8f, 3.1f) else listOf(2.7f, 2.95f, 3.2f, 5.0f, 5.25f, 5.5f)

    private fun at(e: MotionEvent) = seen.firstOrNull { it.spot.contains(e.x, e.y) }
    private val hands = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean { at(e)?.let { onTapped(it.guest) } ?: onElsewhere(); return true }
        override fun onLongPress(e: MotionEvent) { at(e)?.let { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHeld(it.guest) } }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean { onFlicked(); return true }
    })
    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent) = hands.onTouchEvent(e)

    init { describe() }
    private fun describe() { contentDescription = ones.joinToString(", ") { if (words) it.guest.says else it.scene.words }.ifEmpty { "Clawd" } }

    /** Others come along while he is there. False if he is gone already. */
    fun join(guests: List<Guest>, quiet: Boolean): Boolean {
        if (isOver) return false
        isQuiet = isQuiet && quiet
        for (g in guests) {
            val at = ones.indexOfFirst { it.guest.chat == g.chat }
            if (at < 0) ones += One(g) else if (ones[at].scene != g.scene) ones[at] = One(g)
        }
        describe(); onGrown(); invalidate()
        return true
    }
    /** That chat was answered. Nothing happens if its Clawd isn't there. */
    fun thanks(chat: String) { val at = ones.indexOfFirst { it.guest.chat == chat && it.scene == Scene.NEED }; if (at >= 0 && !isOver) { ones[at] = One(ones[at].guest.copy(scene = Scene.THANKS)); invalidate() } }

    private fun ease(x: Float): Float { val k = x.coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
    private fun go(t: Float, from: Float, to: Float) = ease((t - from) / (to - from))
    /** There and back. */
    private fun hop(t: Float, from: Float, long: Float): Float { val k = (t - from) / long; return if (k <= 0 || k >= 1) 0f else 4 * k * (1 - k) }

    // ---- Where everyone is ----

    /** In the corner: how wide and high this has to be. */
    fun cornerSize(): Pair<Int, Int> { val p = (most ?: 1f) * d; return (WIDE * p + if (hasNames) TAG * d else 0f).toInt() to (rowHigh * seen.size).toInt() }
    private val hasNames get() = words && ones.any { it.guest.name != null }

    override fun onDraw(g: Canvas) {
        val now = clock()
        for (one in ones) if (one.began == 0L) one.began = now
        var end = ones.maxOf { it.began + (it.scene.seconds * 1000).toLong() }
        if (now >= end) {
            if (loops) { for (one in ones) { one.began = now; one.knocked = 0 }; end = ones.maxOf { now + (it.scene.seconds * 1000).toLong() } }
            else { if (!isOver) { isOver = true; post { onOver() } }; return }
        }
        val all = seen; val n = all.size; val more = ones.size - n
        if (most != null) {
            // The first is the lowest, so that nobody moves when another one joins.
            val high = height / n.toFloat(); val wide = WIDE * most * d
            for ((i, one) in all.withIndex()) {
                val cell = RectF(width - wide, height - (i + 1) * high, width.toFloat(), height - i * high)
                val t = play(g, one, cell, now, end, pixelFor(cell.width().toInt(), cell.height().toInt(), d, most))
                if (words && one.guest.name != null) tag(g, one, cell, t, if (i == n - 1) more else 0)
            }
        } else {
            val top = (rootWindowInsets?.getInsets(WindowInsets.Type.displayCutout())?.top ?: 0) + if (more > 0) 44 * d else 0f
            val cols = columns(n, width.toFloat(), height - top, 1f); val rows = ceil(n / cols.toFloat()).toInt()
            val w = width / cols.toFloat(); val h = (height - top) / rows
            for ((i, one) in all.withIndex()) {
                // The last row is in the middle, also if it isn't full.
                val inRow = if (i / cols == rows - 1) n - cols * (rows - 1) else cols
                val x = (width - inRow * w) / 2 + i % cols * w; val y = top + i / cols * h
                val cell = RectF(x, y, x + w, y + h)
                val size = min(min(w / 15, h / 16), 32 * d)
                val lines = if (words) lines(one, w * 0.92f, size) else emptyList()
                val tall = lines.sumOf { it.height }
                val u = max(1f, floor(min(w / 42, (h - tall - if (words) size else 0f) / 42)))
                // Clear of the "!" above his head, or else of his hat as he jumps.
                val above = cell.bottom - (if (one.scene == Scene.NEED) 42 else 37) * u - tall
                val t = play(g, one, cell, now, end, u)
                one.spot.top = min(one.spot.top, above)
                say(g, lines, cell.left + w * 0.04f, max(cell.top, above), fade(one, t))
                if (n > 1) { paint.color = 0xFF3A3835.toInt(); g.drawRect(cell.left + w * 0.08f, cell.bottom - 2 * d, cell.right - w * 0.08f, cell.bottom, paint) }
            }
            if (more > 0) { ink.textSize = 18 * d; ink.color = SOFT; val s = "+$more more"; g.drawText(s, (width - ink.measureText(s)) / 2, top - 14 * d, ink) }
        }
        postInvalidateDelayed(33)
    }

    // ---- What it says ----

    private val ink = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD) }
    private fun fade(one: One, t: Float) = (255 * (go(t, 0.6f, 1.2f) - go(t, one.scene.seconds - 0.9f, one.scene.seconds - 0.3f))).toInt().coerceIn(0, 255)
    private fun layout(s: String, size: Float, color: Int, wide: Float, most: Int, at: Layout.Alignment = Layout.Alignment.ALIGN_CENTER): StaticLayout {
        val p = TextPaint(ink).apply { textSize = size; this.color = color }
        return StaticLayout.Builder.obtain(s, 0, s.length, p, max(1, wide.toInt())).setAlignment(at).setMaxLines(most).setEllipsize(TextUtils.TruncateAt.END).setIncludePad(false).build()
    }
    private fun colorOf(s: Scene) = when (s) { Scene.NEED -> 0xFFFF8F6B.toInt(); Scene.DONE, Scene.THANKS -> 0xFF8FD0B1.toInt(); Scene.FAIL -> 0xFFF2BD4B.toInt() }
    /** The project, the name of the chat as the largest, and how it is. */
    private fun lines(one: One, wide: Float, size: Float): List<StaticLayout> {
        if (one.linesFor != wide to size) {
            val g = one.guest; one.linesFor = wide to size
            one.lines = if (g.name == null) listOfNotNull(one.scene.words.ifEmpty { null }?.let { layout(it, size, PAPER, wide, 2) }) else listOfNotNull(
                g.place?.takeIf { g.title != null }?.let { layout(it, size * 0.72f, SOFT, wide, 1) },
                layout(g.name!!, size * 1.1f, PAPER, wide, 2),
                layout(g.doesIn(one.scene).ifEmpty { "Thanks!" }, size * 0.9f, colorOf(one.scene), wide, 1))
        }
        return one.lines
    }
    private fun say(g: Canvas, lines: List<StaticLayout>, x: Float, y: Float, alpha: Int) {
        var at = y
        for (l in lines) { l.paint.alpha = alpha; g.save(); g.translate(x, at); l.draw(g); g.restore(); at += l.height }
    }
    /** His name in the corner, beside him, on something dark so that it can be read over any app. */
    private fun tag(g: Canvas, one: One, cell: RectF, t: Float, more: Int) {
        val wide = TAG * d - 20 * d; val it = one.guest
        val name = layout(it.name!!, 14 * d, PAPER, wide, 1)
        val how = layout(it.doesIn(one.scene).ifEmpty { "Thanks!" } + (if (it.title != null && it.place != null) " · ${it.place}" else "") + (if (more > 0) " · +$more more" else ""), 12 * d, colorOf(one.scene), wide, 1)
        val w = max(name.getLineWidth(0), how.getLineWidth(0)) + 20 * d; val h = name.height + how.height + 10 * d
        val a = fade(one, t); val box = RectF(cell.left - w, cell.centerY() - h / 2, cell.left, cell.centerY() + h / 2)
        paint.color = 0xFF1F1E1D.toInt(); paint.alpha = a * 235 / 255; g.drawRoundRect(box, 10 * d, 10 * d, paint)
        // Both end at his side, as the box does.
        for ((l, y) in listOf(name to box.top + 5 * d, how to box.top + 5 * d + name.height)) { l.paint.alpha = a; g.save(); g.translate(box.left + 10 * d - l.getLineLeft(0), y); l.draw(g); g.restore() }
        one.spot.union(box)
    }

    // ---- What he does ----

    /** Draws him in his part of this, and says how far he is. Who came for less long than another one waits for him, so that they go together. */
    private fun play(g: Canvas, one: One, cell: RectF, now: Long, end: Long, u: Float): Float {
        val scene = one.scene; val him = one.him
        val real = (now - one.began) / 1000f; val span = (end - one.began) / 1000f; val rests = scene.seconds - 0.9f
        val t = if (real < rests) real else if (real < span - 0.9f) rests else real - (span - scene.seconds)
        // How much of him is up, 0 to 1; how high he jumps; his arms, his eyes.
        var up = 0f; var jump = 0f; var armL = 0f; var armR = 0f; var ex = 0f; var ey = 0f; var walk = 0f
        var happy = false; val shut = real % 3.7f in 1.4f..1.52f
        when (scene) {
            Scene.NEED -> {
                up = 0.45f * go(t, 0f, 0.8f) + 0.55f * go(t, 1.9f, 2.4f) - go(t, 7.3f, 8f)
                ex = -3 * go(t, 0.9f, 1.05f) + 6 * go(t, 1.3f, 1.45f) - 3 * go(t, 1.8f, 1.9f)
                armR = 5 * (go(t, 2.4f, 2.6f) - go(t, 6.3f, 6.7f))
                for (k in knocks) armR -= 3 * hop(t, k - 0.1f, 0.2f)
                while (one.knocked < knocks.size && t >= knocks[one.knocked]) { if (one.knocked % 3 == 0 && !isQuiet) onKnock(); one.knocked++ }
            }
            Scene.DONE -> {
                up = go(t, 0f, 0.4f) - go(t, 4.9f, 5.5f)
                for (k in listOf(0.6f, 1.1f, 1.6f)) jump += 6 * hop(t, k, 0.42f)
                happy = t in 0.6f..4.2f
                armL = min(8f, jump * 1.4f); armR = max(armL, if (t in 2.4f..4f) 6 + 2 * sin(t * 14) else 0f)
            }
            Scene.FAIL -> {
                up = go(t, 0f, 0.6f) - go(t, 5.9f, 6.5f)
                walk = -10 * (1 - go(t, 0.4f, 1.8f))
                ey = 2 * go(t, 2f, 2.2f) - 2 * go(t, 3.4f, 3.6f)
                val shrug = 4 * (go(t, 3.7f, 3.9f) - go(t, 4.9f, 5.1f)); armL = shrug; armR = shrug
            }
            Scene.THANKS -> {
                up = go(t, 0f, 0.35f) - go(t, 2f, 2.6f); happy = t > 0.4f
                armR = if (t in 0.5f..1.9f) 6 + 2 * sin(t * 14) else 0f
            }
        }
        val left = round(cell.centerX() - 12 * u + walk * u)
        // Down he is out of sight, hat and all.
        val top = round(cell.bottom - 20 * u * up + (1 - up) * 10 * u - jump * u)
        him.u = u; him.left = left; him.top = top
        one.spot.set(left - 8 * u, top - 9 * u, left + 32 * u, cell.bottom)
        g.save(); g.clipRect(cell)
        val steps = scene == Scene.FAIL && t in 0.4f..1.8f
        him.draw(g, armL, armR, ex, ey, if (happy) Eyes.HAPPY else if (shut) Eyes.SHUT else Eyes.OPEN, { if (steps && ((t * 8).toInt() + it) % 2 == 0) 3f else 4f }, holds = scene != Scene.FAIL)
        if (scene == Scene.FAIL) him.laptop(g)
        if (scene == Scene.NEED) {
            for (k in knocks) if (t >= k && t < k + 0.22f) rings(g, him, (t - k) / 0.22f)
            if (t in 3.5f..7.2f) him.bubble(g, real)
        }
        if (scene == Scene.DONE) sparks(g, him, t)
        g.restore()
        return t
    }

    /** What a knock on glass looks like. */
    private fun rings(g: Canvas, him: Figure, k: Float) {
        val far = 2 + 3 * k; val color = Costume.COLORS['w']!!
        him.box(g, 28 + far, 3f, 2f, 1f, color); him.box(g, 27 + far * 0.7f, 3 - far, 1f, 2f, color); him.box(g, 27 + far * 0.7f, 5 + far, 1f, 2f, color)
    }

    private fun sparks(g: Canvas, him: Figure, t: Float) {
        if (t !in 0.6f..3f) return
        val colors = "obmce"
        for (i in 0 until 10) {
            val k = (t * 0.9f + i * 0.37f) % 1f; val a = i * 0.628f
            him.box(g, 12 + cos(a) * (15 + 6 * k), 4 - abs(sin(a)) * (10 + 9 * k), 1.5f * (1 - k) + 0.5f, 1.5f * (1 - k) + 0.5f, Costume.COLORS[colors[i % 5]]!!)
        }
    }

    companion object {
        /** How much room his name has in the corner, in dp. */
        const val TAG = 210f
        /** How many there can be at once. */
        const val MOST = 9
        private const val PAPER = 0xFFF4F1EA.toInt()
        private const val SOFT = 0xFFB5B0A6.toInt()
    }
}
