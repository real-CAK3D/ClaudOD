package com.cak3d.claudod

import android.content.Context
import android.graphics.*
import android.view.GestureDetector
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import kotlin.math.*

/**
 * Where he is, and where the small ones are if there is a shelf for them: one above the other, or side by side if it is low and wide.
 * A screen that folds is about square. Bent, each half is for itself, also when there is nothing on the other.
 */
fun rooms(w: Int, h: Int, hasShelf: Boolean, isBent: Boolean): Pair<Rect4, Rect4?> {
    val folds = isBent && max(w, h) < 1.5f * min(w, h)
    if (!hasShelf && !folds) return Rect4(0, 0, w, h) to null
    val (him, rest) = if (w > h * 1.5f || (folds && h > w)) Rect4(0, 0, w / 2, h) to Rect4(w / 2, 0, w, h) else Rect4(0, 0, w, h / 2) to Rect4(0, h / 2, w, h)
    return him to rest.takeIf { hasShelf }
}
data class Rect4(val left: Int, val top: Int, val right: Int, val bottom: Int) { val wide get() = right - left; val high get() = bottom - top }

/** In how many columns so many of them are largest, if each is so much wider than high. */
fun columns(n: Int, wide: Float, high: Float, shape: Float): Int = (1..maxOf(1, n)).maxBy { min(wide / it / shape, high / ceil(n / it.toFloat())) }

class StandView(c: Context, private val clock: () -> Long = System::currentTimeMillis) : View(c) {
    private val spare = Crowd()
    val crowd get() = LinkService.current?.crowd ?: spare
    var mood = Mood.IDLE; private set
    /** He was tapped, with the chat he is there for, and a chat was held. */
    var onHim: (Chat?) -> Unit = {}
    var onHeld: (Chat) -> Unit = {}
    /** What he wears for a chat. */
    var dress: (Chat) -> String? = { it.costume }
    var onAlone: (Boolean) -> Unit = {}
    /** Whether the small ones are hidden, and whether the phone is half open. */
    var isAlone = false; set(v) { field = v; invalidate() }
    var isBent = false; set(v) { if (field != v) { field = v; invalidate() } }

    private val d = resources.displayMetrics.density
    private val him = Figure(Costume.NONE)
    private val foe = Figure(Costume.NONE)
    private val small = Figure(Costume.NONE)
    /** What was read already, as they are drawn many times a second. */
    private val closet = HashMap<String, Costume>()
    private fun wearing(json: String?): Costume = if (json == null) Costume.NONE else { if (closet.size > 60) closet.clear(); closet.getOrPut(json) { Costume.parse(json) ?: Costume.NONE } }
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Costume.COLORS['w']!!; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    /** Until when he is glad that he was petted. */
    private var petted = 0L
    private var safe = Rect()
    /** A visit that belongs to no chat, such as from the buttons in the app. */
    private var visitor: Scene? = null
    private var visitorCostume: String? = null
    private var came = 0L

    init { setBackgroundColor(Color.BLACK); contentDescription = "Clawd on the stand, with a small one for every chat" }

    fun visit(scene: Scene, costume: String?) { visitor = scene; visitorCostume = costume; came = clock() }
    fun moodNow(): Mood {
        val now = clock()
        if (crowd.all(now).isEmpty() && now - came < Crowd.SHOWS) when (visitor) { Scene.DONE -> return Mood.DONE; Scene.FAIL -> return Mood.FAIL; else -> {} }
        return crowd.mood(now, LinkService.current?.isNeeded == true)
    }

    override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { i.getInsets(WindowInsets.Type.displayCutout()).let { c -> safe = Rect(c.left, c.top, c.right, c.bottom) }; invalidate(); return i }

    // ---- The shelf with the small ones ----

    /** With only one chat there is nobody else to show. */
    private fun hasShelf(all: List<Chat>) = !isAlone && all.size > 1
    private fun eye() = (52 * d).let { s -> RectF(width - s - 6 * d, height - s - max(safe.bottom.toFloat(), 6 * d), width - 6 * d, height - max(safe.bottom.toFloat(), 6 * d)) }
    private fun seats(n: Int, shelf: Rect4): List<RectF> {
        val high = shelf.high - 64 * d - safe.bottom; val cols = columns(n, shelf.wide.toFloat(), high, 1f); val rows = ceil(n / cols.toFloat()).toInt()
        val w = shelf.wide / cols.toFloat(); val h = high / rows
        return List(n) { i ->
            // The last row is in the middle, also if it isn't full.
            val inRow = if (i / cols == rows - 1) n - cols * (rows - 1) else cols
            val x = shelf.left + (shelf.wide - inRow * w) / 2 + i % cols * w
            RectF(x, shelf.top + i / cols * h, x + w, shelf.top + (i / cols + 1) * h)
        }
    }

    private val hands = GestureDetector(c, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean { crowd.touch(clock()); return true }
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            val all = crowd.all(clock())
            if (all.size > 1 && eye().contains(e.x, e.y)) { isAlone = !isAlone; onAlone(isAlone) } else small(e, all)?.let { crowd.pick(it.id) } ?: if (isHim(e, all)) onHim(crowd.focus(clock())) else Unit
            changed(); return true
        }
        override fun onLongPress(e: MotionEvent) { val all = crowd.all(clock()); (small(e, all) ?: if (isHim(e, all)) crowd.focus(clock()) else null)?.let { performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHeld(it) } }
        /** Stroked. */
        override fun onScroll(a: MotionEvent?, b: MotionEvent, dx: Float, dy: Float): Boolean { if (isHim(b, crowd.all(clock()))) { petted = clock(); changed() }; return true }
    })
    private fun changed() { (context as? StandActivity)?.look(); invalidate() }
    private fun small(e: MotionEvent, all: List<Chat>): Chat? = rooms(width, height, hasShelf(all), isBent).second?.let { shelf -> seats(all.size, shelf).indexOfFirst { it.contains(e.x, e.y) }.let(all::getOrNull) }
    private fun isHim(e: MotionEvent, all: List<Chat>) = rooms(width, height, hasShelf(all), isBent).first.let { e.x < it.right && e.y < it.bottom }
    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent) = hands.onTouchEvent(e)

    /** As much of it as fits. */
    private fun short(s: String, wide: Float): String { val n = text.breakText(s, true, wide, null); return if (n >= s.length) s else s.take(max(0, n - 1)).trimEnd() + "…" }

    private fun drawShelf(g: Canvas, now: Long, t: Float, all: List<Chat>, shelf: Rect4, focus: Chat?) {
        paint.color = 0xFF141312.toInt(); g.drawRect(shelf.left.toFloat(), shelf.top.toFloat(), shelf.right.toFloat(), shelf.bottom.toFloat(), paint)
        for ((i, r) in seats(all.size, shelf).withIndex()) {
            val c = all[i]; val mood = c.mood(now); val boss = c.boss(now)
            val inner = RectF(r.left + 6 * d, r.top + 6 * d, r.right - 6 * d, r.bottom - 6 * d)
            if (c.id == focus?.id) {
                // A frame around the one he is there for: a bright one if it was picked.
                paint.color = 0xFF23211F.toInt(); g.drawRoundRect(inner, 14 * d, 14 * d, paint)
                ink.color = if (crowd.picked == c.id) Costume.COLORS['o']!! else 0xFF4A4743.toInt(); ink.strokeWidth = 2 * d; g.drawRoundRect(inner, 14 * d, 14 * d, ink)
            }
            text.textSize = min(14 * d, inner.width() / 8)
            // Hat, a bubble in its place or not, and his legs.
            val u = max(1f, floor(min(inner.width() / 40f, (inner.height() - text.textSize * 3.5f) / 33f)))
            // In the middle of his seat, if that is higher than he needs.
            val floor = inner.bottom - max(0f, inner.height() - 33 * u - text.textSize * 3.5f) / 2
            small.costume = wearing(dress(c)); small.u = u
            val beat = t + i * 0.37f
            val jump = if (mood == Mood.ASK) 2 * hop((beat % 1.2f) / 0.35f) else if (mood == Mood.DONE) 2 * hop(beat * 2 % 1f) else 0f
            small.left = round(inner.centerX() - 12 * u); small.top = round(floor - text.textSize * (if (c.name == null) 1.9f else 3.2f) - (20 + jump) * u)
            val types = mood == Mood.WORK
            small.draw(g, if (types) -1 + hop(beat * 3 % 1f) else 0f, if (types) -1 + hop((beat * 3 + 0.5f) % 1f) else if (mood == Mood.ASK) 6 + 2 * sin(beat * 12) else 0f, 0f, if (types) 2f else 0f,
                when (mood) { Mood.ASLEEP -> Eyes.SHUT; Mood.DONE -> Eyes.HAPPY; Mood.FAIL -> Eyes.HURT; else -> if (beat % 3.7f in 1.4f..1.52f) Eyes.SHUT else Eyes.OPEN })
            if (mood == Mood.ASK) mark(g, inner.right - 16 * d, inner.top + 16 * d, 11 * d)
            c.name?.let { text.alpha = 255; g.drawText(short(it, inner.width() - 12 * d), inner.centerX(), floor - text.textSize * 1.9f, text) }
            text.alpha = if (mood == Mood.ASK) 255 else 170
            g.drawText(when {
                mood == Mood.ASK -> "Needs you"; boss != null && boss.left > 0 -> if (boss.left == 1) "1 test to go" else "${boss.left} tests to go"
                mood == Mood.WORK -> "Working"; c.state == "done" -> "Done"; c.state == "fail" -> "Went wrong"; else -> "Resting"
            }, inner.centerX(), floor - text.textSize * 0.6f, text)
        }
        text.textSize = min(13 * d, shelf.wide / 30f); text.alpha = 120
        g.drawText(if (crowd.picked == null) "Tap one to follow it, hold it to dress it" else "Tap it again to let him choose", shelf.left + shelf.wide / 2f, shelf.bottom - max(safe.bottom.toFloat(), 6 * d) - 22 * d, text)
    }
    /** A red spot with a "!". */
    private fun mark(g: Canvas, x: Float, y: Float, r: Float) {
        paint.color = Costume.COLORS['r']!!; g.drawCircle(x, y, r, paint)
        paint.color = Costume.COLORS['w']!!; g.drawRect(x - r * 0.13f, y - r * 0.55f, x + r * 0.13f, y + r * 0.15f, paint); g.drawRect(x - r * 0.13f, y + r * 0.33f, x + r * 0.13f, y + r * 0.59f, paint)
    }
    /** An eye: open if the rest is to be seen, struck through if it is hidden. */
    private fun drawEye(g: Canvas, othersAsk: Boolean) {
        val r = eye(); val x = r.centerX(); val y = r.centerY(); val w = 13 * d
        ink.color = if (isAlone) 0xFF7A766F.toInt() else Costume.COLORS['p']!!; ink.strokeWidth = 2.2f * d
        val lid = Path().apply { moveTo(x - w, y); quadTo(x, y - w * 1.15f, x + w, y); quadTo(x, y + w * 1.15f, x - w, y) }
        g.drawPath(lid, ink); g.drawCircle(x, y, 3.6f * d, ink)
        if (isAlone) g.drawLine(x - w * 0.8f, y + w * 0.8f, x + w * 0.8f, y - w * 0.8f, ink)
        if (isAlone && othersAsk) mark(g, r.right - 10 * d, r.top + 10 * d, 9 * d)
    }

    // ---- Him ----

    private fun hop(k: Float) = if (k <= 0 || k >= 1) 0f else 4 * k * (1 - k)

    override fun onDraw(g: Canvas) {
        val now = clock(); val t = (now % 3_600_000) / 1000f
        val all = crowd.all(now); val focus = crowd.focus(now)
        him.costume = wearing(if (focus != null) dress(focus) else visitorCostume)
        mood = moodNow()
        val (a, shelf) = rooms(width, height, hasShelf(all), isBent)
        g.save(); g.clipRect(a.left, a.top, a.right, a.bottom)
        val wide = a.wide.toFloat(); val top = a.top + safe.top.toFloat(); val high = a.bottom - top
        // Always a little elsewhere, so that nothing burns in.
        val drift = 3 * d * sin(t / 47f)
        // A question is more important than any fight.
        val boss = if (mood == Mood.ASK) null else focus?.boss(now)
        if (boss != null) fight(g, now, t, a.left.toFloat(), top, wide, high, boss, focus!!, drift) else alone(g, now, t, a, top, wide, high, drift)
        val says = when {
            boss != null && boss.left == 0 -> "All tests pass!"
            mood == Mood.ASK -> "Claude needs you"
            boss != null -> if (boss.left == 1) "1 test to go" else "${boss.left} tests to go"
            mood == Mood.WORK -> "Working"
            mood == Mood.DONE -> "Done"
            mood == Mood.FAIL -> "Something went wrong"
            else -> ""
        }
        text.textSize = min(20 * d, wide / 18); text.alpha = if (mood == Mood.ASK) 255 else 170
        g.drawText(says, a.left + wide / 2 + drift, top + 32 * d, text)
        focus?.name?.let { text.textSize *= 0.8f; text.alpha = 200; g.drawText(short(it, wide * 0.9f), a.left + wide / 2 + drift, top + 32 * d + text.textSize * 1.5f, text) }
        g.restore()
        if (shelf != null) drawShelf(g, now, t, all, shelf, focus)
        if (all.size > 1) drawEye(g, crowd.othersAsk(now))
        postInvalidateDelayed(if (mood == Mood.ASLEEP && shelf == null) 250 else 33)
    }

    /** As large as he fits: down to his chest, or all of him where there is room. */
    private fun alone(g: Canvas, now: Long, t: Float, a: Rect4, top: Float, wide: Float, high: Float, drift: Float) {
        val above = if (mood == Mood.ASK) 21f else 11f
        val u = max(1f, floor(min(wide / 40f, (high - 60 * d) / (above + 12))))
        him.u = u
        val since = (now - petted) / 1000f
        val isGlad = since < 1.6f || mood == Mood.DONE
        var jump = if (isGlad) 1.6f * hop(t * 2 % 1f) else 0f
        if (mood == Mood.ASK) jump = 1.5f * hop((t % 1.6f) / 0.35f)
        val breath = if (mood == Mood.ASLEEP) 0.4f * sin(t * 1.3f) else 0f
        val isWhole = high > 48 * u
        val base = if (isWhole) top + high / 2 + 14 * u - 20 * u else a.bottom - 12 * u
        him.left = round(a.left + wide / 2 - 12 * u + drift); him.top = round(base - (jump + breath) * u)
        var ex = 0f; var ey = 0f
        if (mood == Mood.WORK) { ey = 2f; ex = 2 * sin(t * 1.7f) }
        else if (mood == Mood.IDLE) { val look = (t / 2.6f).toInt() % 7; ex = floatArrayOf(0f, 0f, -3f, 0f, 3f, 0f, 0f)[look] }
        val eyes = when { mood == Mood.ASLEEP -> Eyes.SHUT; isGlad -> Eyes.HAPPY; mood == Mood.FAIL -> Eyes.HURT; t % 3.7f in 1.4f..1.52f -> Eyes.SHUT; else -> Eyes.OPEN }
        val types = mood == Mood.WORK
        val armL = if (types) -1 + hop(t * 3 % 1f) else if (isGlad) 5f else 0f
        val armR = if (types) -1 + hop((t * 3 + 0.5f) % 1f) else if (mood == Mood.ASK) 6 + 2 * sin(t * 12) else if (isGlad) 5f else 0f
        him.draw(g, armL, armR, ex, ey, eyes)
        if (mood == Mood.ASK) him.bubble(g, t)
        if (mood == Mood.WORK) dots(g, t)
        if (mood == Mood.ASLEEP) for (i in 0..2) { val k = (t / 4 + i / 3f) % 1f; text.textSize = (3 + 3 * k) * u; text.alpha = (150 * (1 - k)).toInt(); g.drawText("z", him.left + (27 + 4 * k) * u, him.top + (2 - 10 * k) * u, text) }
        if (mood == Mood.DONE) sparks(g, him, 12f, 2f, t)
    }
    /** He thinks. */
    private fun dots(g: Canvas, t: Float) { for (i in 0..2) him.box(g, 25.5f + i * 2.4f, 1f - 1.5f * hop((t * 1.2f - i * 0.18f) % 1f), 1.6f, 1.6f, Costume.COLORS['p']!!) }
    private fun sparks(g: Canvas, at: Figure, x: Float, y: Float, t: Float) {
        for (i in 0 until 14) { val k = (t * 0.8f + i * 0.37f) % 1f; val a = i * 0.449f; at.box(g, x + cos(a) * (12 + 9 * k), y - sin(a) * (9 + 9 * k), 1.8f * (1 - k) + 0.4f, 1.8f * (1 - k) + 0.4f, Costume.COLORS["obmce"[i % 5]]!!) }
    }

    // ---- The fight ----

    private fun fight(g: Canvas, now: Long, t: Float, x: Float, top: Float, wide: Float, high: Float, boss: Boss, chat: Chat, drift: Float) {
        val u = max(1f, floor(min(wide / 76f, (high - 64 * d) / 34f)))
        val ground = min(top + high - 8 * d, top + high / 2 + 16 * u)
        val blow = chat.blow
        val since = if (blow == null) 99f else (now - blow.at) / 1000f
        val fixed = blow?.fixed ?: 0
        val isHit = since < 1.4f && fixed > 0; val isHurt = since < 1.4f && fixed < 0
        val step = (now - chat.step) / 1000f
        val isOver = boss.left == 0
        // A step of Claude's is a swing, and a test that passes now is one that lands.
        val lunge = if (isHit) 12 * hop(since / 0.7f) else if (isHurt) -7 * hop(since / 0.9f) else 4 * hop(step / 0.45f)
        him.u = u; him.left = round(x + wide / 2 - 32 * u + drift + lunge * u)
        val jump = if (isOver) 5 * hop(t * 1.8f % 1f) else if (isHit) 4 * hop(since / 0.7f) else 0f
        him.top = round(ground - (20 + jump) * u)
        val armR = if (isOver) 7f else if (isHit) 7 * hop(since / 0.7f) else if (isHurt) 0f else 2 + sin(t * 4) + 4 * hop(step / 0.45f)
        him.draw(g, if (isOver) 7f else 1 + sin(t * 4 + 2), armR, if (isOver) 0f else 2f, 0f,
            when { isOver -> Eyes.HAPPY; isHurt -> Eyes.HURT; t % 3.7f in 1.4f..1.52f -> Eyes.SHUT; else -> Eyes.OPEN }, swings = true)

        foe.u = u
        val fall = if (isOver) (since / 1.6f).coerceIn(0f, 1f) else 0f
        val shake = if (isHit && since < 0.8f) sin(since * 60) else 0f
        foe.left = round(x + wide / 2 + (9 + shake - if (isHurt) 12 * hop(since / 0.7f) else 0f) * u + drift); foe.top = round(ground - (18 + 0.7f * sin(t * 2.2f)) * u + fall * 24 * u)
        if (fall < 1) { g.save(); g.clipRect(x, top, x + wide, ground); bug(g, isWhite = isHit && since in 0.25f..0.45f, t); g.restore() }
        if (isOver) sparks(g, him, 40f, 4f, t)
        text.textSize = 5 * u
        if ((isHit || isHurt) && since < 1.3f) { text.alpha = 255; g.drawText(if (fixed > 0) "-$fixed" else "+${-fixed}", foe.left + 12 * u, foe.top - (9 + 4 * since) * u, text) }
        // How many tests still fail, of the most there were.
        if (!isOver) {
            val part = boss.left.toFloat() / boss.most; val y = -7f
            foe.box(g, 0f, y, 24f, 3f, Costume.COLORS['d']!!); foe.box(g, 0.5f, y + 0.5f, 23 * part, 2f, Costume.COLORS[if (part > 0.5f) 'e' else if (part > 0.25f) 'a' else 'Y']!!)
        }
    }
    private fun bug(g: Canvas, isWhite: Boolean, t: Float) = BUG.forEachIndexed { j, half ->
        val row = half + half.reversed()
        val waddle = if (j >= BUG.size - 2) (if ((t * 4).toInt() % 2 == 0) 0.5f else -0.5f) else 0f
        row.forEachIndexed { i, letter -> if (letter != '.') foe.box(g, i + waddle, j.toFloat(), 1f, 1f, if (isWhite) Color.WHITE else if (letter == '#') Costume.INK else Costume.COLORS[letter]!!) }
    }

    companion object {
        /** The left half of the boss, a large beetle. The right half is its mirror. 24 wide, 18 high. */
        val BUG = listOf(
            "..vv........",
            "...vv.......",
            "....vv......",
            "....vvvvvvvv",
            "...vvvvvvvvv",
            "..vvYYvvvvvv",
            "..vvYYYYvvvv",
            "..vv##YYvvvv",
            "..vv##YYvvvv",
            "vvvvvvvvvvvv",
            "v.VVVVVVVVVV",
            "..VV##w#w##w",
            "vvVV#w#w#w##",
            "v.VVVVVVVVVV",
            "..VVVvVVVvVV",
            "vvVVVVVVVVVV",
            "v..VV...VV..",
            "...VV...VV..",
        )
    }
}
