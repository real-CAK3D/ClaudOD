package com.cak3d.claudod

import android.content.Context
import android.graphics.*
import android.view.*
import kotlin.math.*

enum class Scene(val seconds: Float, val words: String) {
    NEED(8f, "Claude needs you"), DONE(5.5f, "Claude is done"), FAIL(6.5f, "Something went wrong"), THANKS(2.6f, "")
}

/** How large he is in the corner: one of his pixels, in dp. In the Claude app it is the first of these. */
enum class Corner(val label: String, val pixel: Float) { SMALL("Small, as in the Claude app", 4f / 3), MEDIUM("Medium", 2f), LARGE("Large", 4f) }

/** How many of his pixels there have to be around him, for his jumps, his hat and the sparks. */
const val WIDE = 48
const val HIGH = 40

/** One of his pixels in those of the screen: as large as fits, or `most`, in dp. */
fun pixelFor(width: Int, height: Int, density: Float, most: Float?): Float {
    val fits = floor(min(width / 42f, height / 34f))
    return max(1f, if (most == null) fits else min(fits, round(most * density)))
}

/** Clawd, who comes up from the lower edge of whatever this is, does his thing and goes down again. */
class ClawdView(c: Context, private val scene: Scene, private val costume: Costume, private val words: Boolean, private val isCalm: Boolean = false, private val loops: Boolean = false, private val most: Float? = null) : View(c) {
    var onKnock: () -> Unit = {}
    var onOver: () -> Unit = {}
    var onTapped: () -> Unit = {}
    var onElsewhere: () -> Unit = {}
    var onFlicked: () -> Unit = {}

    private val paint = Paint()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Costume.COLORS['w']!!; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private var began = 0L
    private var knocked = 0
    private var isOver = false
    /** How large one of his pixels is, and where his head begins. */
    private var u = 1f
    private var left = 0f
    private var top = 0f
    private val knocks = if (isCalm) listOf(2.8f, 3.1f) else listOf(2.7f, 2.95f, 3.2f, 5.0f, 5.25f, 5.5f)

    private val hands = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            if (e.x in left - 8 * u..left + 32 * u && e.y >= top - 9 * u) onTapped() else onElsewhere()
            return true
        }
        override fun onFling(a: MotionEvent?, b: MotionEvent, vx: Float, vy: Float): Boolean { onFlicked(); return true }
    })
    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent) = hands.onTouchEvent(e)

    init { contentDescription = scene.words.ifEmpty { "Clawd" } }

    private fun ease(x: Float): Float { val k = x.coerceIn(0f, 1f); return k * k * (3 - 2 * k) }
    private fun go(t: Float, from: Float, to: Float) = ease((t - from) / (to - from))
    /** There and back. */
    private fun hop(t: Float, from: Float, long: Float): Float { val k = (t - from) / long; return if (k <= 0 || k >= 1) 0f else 4 * k * (1 - k) }

    override fun onDraw(g: Canvas) {
        val now = android.os.SystemClock.uptimeMillis()
        if (began == 0L) began = now
        var t = (now - began) / 1000f
        if (t >= scene.seconds) {
            if (loops) { began = now; knocked = 0; t = 0f }
            else { if (!isOver) { isOver = true; post { onOver() } }; return }
        }
        u = pixelFor(width, height, resources.displayMetrics.density, most)
        // How much of him is up, 0 to 1; how high he jumps; his arms, his eyes.
        var up = 0f; var jump = 0f; var armL = 0f; var armR = 0f; var ex = 0f; var ey = 0f; var walk = 0f
        var happy = false; var shut = t % 3.7f in 1.4f..1.52f
        when (scene) {
            Scene.NEED -> {
                up = 0.45f * go(t, 0f, 0.8f) + 0.55f * go(t, 1.9f, 2.4f) - go(t, 7.3f, 8f)
                ex = -3 * go(t, 0.9f, 1.05f) + 6 * go(t, 1.3f, 1.45f) - 3 * go(t, 1.8f, 1.9f)
                armR = 5 * (go(t, 2.4f, 2.6f) - go(t, 6.3f, 6.7f))
                for (k in knocks) armR -= 3 * hop(t, k - 0.1f, 0.2f)
                while (knocked < knocks.size && t >= knocks[knocked]) { if (knocked % 3 == 0) onKnock(); knocked++ }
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
        val ground = height.toFloat()
        left = round((width - 24 * u) / 2 + walk * u)
        // Down he is out of sight, hat and all.
        top = round(ground - 20 * u * up + (1 - up) * 10 * u - jump * u)
        draw(g, t, armL, armR, ex, ey, happy, shut, jump)
        if (scene == Scene.NEED) {
            for ((i, k) in knocks.withIndex()) if (t >= k && t < k + 0.22f && i >= 0) rings(g, (t - k) / 0.22f)
            if (t in 3.5f..7.2f) bubble(g, t)
        }
        if (scene == Scene.DONE) sparks(g, t)
        if (words && scene.words.isNotEmpty()) {
            text.textSize = min(width / 15f, 7 * u)
            text.alpha = (255 * (go(t, 1f, 1.6f) - go(t, scene.seconds - 1, scene.seconds - 0.4f))).toInt().coerceIn(0, 255)
            g.drawText(scene.words, width / 2f, max(text.textSize * 1.6f, top - 24 * u), text)
        }
        postInvalidateDelayed(33)
    }

    private fun box(g: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        paint.color = color
        g.drawRect(left + x * u, top + y * u, left + (x + w) * u, top + (y + h) * u, paint)
    }
    private fun sprite(g: Canvas, s: Sprite, lift: Float = 0f, mirrored: Boolean = false) = s.rows.forEachIndexed { j, row ->
        row.forEachIndexed { i, letter ->
            val color = costume.color(letter)
            if (letter != '.' && color != null) box(g, if (mirrored) 23 - s.x - i else s.x + i, s.y + j - lift, 1f, 1f, color)
        }
    }

    private fun draw(g: Canvas, t: Float, armL: Float, armR: Float, ex: Float, ey: Float, happy: Boolean, shut: Boolean, jump: Float) {
        costume.wing?.let { sprite(g, it); sprite(g, it, mirrored = true) }
        val steps = scene == Scene.FAIL && t in 0.4f..1.8f
        for ((i, x) in listOf(2f, 6f, 16f, 20f).withIndex()) box(g, x, 16f, 2f, if (steps && ((t * 8).toInt() + i) % 2 == 0) 3f else 4f, Costume.CLAY)
        box(g, 0f, 0f, 24f, 16f, Costume.CLAY)
        costume.clothes?.let { sprite(g, it) }
        for (x in listOf(4f, 18f)) {
            val at = x + ex
            when {
                happy -> { box(g, at - 1, 5f, 1f, 2f, Costume.INK); box(g, at, 4f, 2f, 1f, Costume.INK); box(g, at + 2, 5f, 1f, 2f, Costume.INK) }
                shut -> box(g, at, 6f, 2f, 1f, Costume.INK)
                else -> box(g, at, 4f + ey, 2f, 4f, Costume.INK)
            }
        }
        costume.worn?.let { sprite(g, it) }
        costume.hat?.let { sprite(g, it) }
        val sleeve = costume.sleeves?.let(costume::color) ?: Costume.CLAY
        box(g, -2f, 8 - armL, 2f, 4f, sleeve); box(g, -4f, 8 - armL, 2f, 4f, Costume.CLAY)
        box(g, 24f, 8 - armR, 2f, 4f, sleeve); box(g, 26f, 8 - armR, 2f, 4f, Costume.CLAY)
        if (scene == Scene.FAIL) laptop(g) else costume.held?.let { sprite(g, it, armL) }
    }

    /** The one that gave out: a dark screen with a red cross. */
    private fun laptop(g: Canvas) {
        val c = Costume.COLORS
        box(g, 5f, 9f, 14f, 9f, c['l']!!); box(g, 6f, 10f, 12f, 7f, Costume.INK); box(g, 3f, 18f, 18f, 2f, c['y']!!)
        for (i in 0..4) { box(g, 9.5f + i, 11f + i, 1f, 1f, c['e']!!); box(g, 13.5f - i, 11f + i, 1f, 1f, c['e']!!) }
    }

    /** What a knock on glass looks like. */
    private fun rings(g: Canvas, k: Float) {
        val far = 2 + 3 * k; val color = Costume.COLORS['w']!!
        box(g, 28 + far, 3f, 2f, 1f, color); box(g, 27 + far * 0.7f, 3 - far, 1f, 2f, color); box(g, 27 + far * 0.7f, 5 + far, 1f, 2f, color)
    }

    private fun bubble(g: Canvas, t: Float) {
        val y = -20f - (if ((t * 2).toInt() % 2 == 0) 0f else 1f); val paper = Costume.COLORS['w']!!; val red = Costume.COLORS['r']!!
        // Over him, clear of any hat.
        box(g, 8f, y, 8f, 11f, paper); box(g, 7f, y + 1, 10f, 9f, paper); box(g, 11f, y + 11, 2f, 1f, paper)
        box(g, 11f, y + 2, 2f, 4f, red); box(g, 11f, y + 7, 2f, 2f, red)
    }

    private fun sparks(g: Canvas, t: Float) {
        if (t !in 0.6f..3f) return
        val colors = "obmce"
        for (i in 0 until 10) {
            val k = (t * 0.9f + i * 0.37f) % 1f; val a = i * 0.628f
            box(g, 12 + cos(a) * (15 + 6 * k), 4 - abs(sin(a)) * (10 + 9 * k), 1.5f * (1 - k) + 0.5f, 1.5f * (1 - k) + 0.5f, Costume.COLORS[colors[i % 5]]!!)
        }
    }
}
