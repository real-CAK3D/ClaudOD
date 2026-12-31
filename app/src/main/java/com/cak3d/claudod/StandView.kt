package com.cak3d.claudod

import android.content.Context
import android.graphics.*
import android.view.MotionEvent
import android.view.View
import android.view.WindowInsets
import kotlin.math.*

/** Where he is and where the pad is: one above the other, so that a fold in the middle parts them, or side by side if it is low and wide. */
fun halves(w: Int, h: Int): Pair<IntArray, IntArray> =
    if (w > h * 1.5f) intArrayOf(0, 0, w / 2, h) to intArrayOf(w / 2, 0, w, h) else intArrayOf(0, 0, w, h / 2) to intArrayOf(0, h / 2, w, h)

class StandView(c: Context, val doodle: Doodle, private val clock: () -> Long = System::currentTimeMillis) : View(c) {
    private val spare = Crowd()
    val crowd get() = LinkService.current?.crowd ?: spare
    var mood = Mood.IDLE; private set
    var onHim: () -> Unit = {}

    private val d = resources.displayMetrics.density
    private val him = Figure(Costume.NONE)
    private val foe = Figure(Costume.NONE)
    private var worn: String? = null
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Costume.COLORS['w']!!; textAlign = Paint.Align.CENTER; typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) }
    private val path = Path()
    private var color = 'w'
    /** Where the finger is, for him to look at, and until when he is glad that he was petted. */
    private var finger: PointF? = null
    private var petted = 0L
    private var isDrawing = false
    private var safe = Rect()

    init { setBackgroundColor(Color.BLACK); contentDescription = "Clawd on the stand, with a drawing pad below him" }

    fun wears(json: String?) { if (json != null && json != worn) { worn = json; him.costume = Costume.parse(json) ?: Costume.NONE } }
    fun moodNow() = crowd.mood(clock(), LinkService.current?.isNeeded == true)

    override fun onApplyWindowInsets(i: WindowInsets): WindowInsets { i.getInsets(WindowInsets.Type.displayCutout()).let { c -> safe = Rect(c.left, c.top, c.right, c.bottom) }; invalidate(); return i }

    // ---- Drawing on the pad ----

    private val tools get() = PENS.length + 2
    private val toolSize get() = min(52 * d, pad().width() / (tools + 1f))
    private fun pad(): RectF { val (_, p) = halves(width, height); return RectF(p[0].toFloat(), p[1].toFloat(), p[2].toFloat(), p[3].toFloat()) }
    private fun tool(i: Int): RectF { val p = pad(); val s = toolSize; val x = p.centerX() + (i - tools / 2f) * s; val y = p.bottom - max(safe.bottom.toFloat(), 14 * d) - s; return RectF(x, y, x + s, y + s) }

    @Suppress("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val p = pad(); val side = min(p.width(), p.height())
        val now = clock()
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                crowd.touch(now); (context as? StandActivity)?.look()
                val at = (0 until tools).firstOrNull { tool(it).contains(e.x, e.y) }
                when {
                    at != null -> { if (at < PENS.length) color = PENS[at] else if (at == PENS.length) doodle.undo() else doodle.wipe() }
                    p.contains(e.x, e.y) -> { isDrawing = true; finger = PointF(e.x, e.y); doodle.begin(color, (e.x - p.left) / side, (e.y - p.top) / side) }
                    else -> { petted = now; onHim() }
                }
            }
            MotionEvent.ACTION_MOVE -> if (isDrawing) {
                // The pen stops at the edge of the pad.
                fun put(x: Float, y: Float) = doodle.go((x.coerceIn(p.left, p.right) - p.left) / side, (y.coerceIn(p.top, p.bottom) - p.top) / side)
                for (i in 0 until e.historySize) put(e.getHistoricalX(i), e.getHistoricalY(i))
                put(e.x, e.y); finger = PointF(e.x, e.y)
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> { isDrawing = false; finger = null }
        }
        invalidate()
        return true
    }

    private fun drawPad(g: Canvas) {
        val p = pad(); val side = min(p.width(), p.height())
        paint.color = 0xFF141312.toInt(); g.drawRect(p, paint)
        g.save(); g.clipRect(p); g.translate(p.left, p.top)
        ink.strokeWidth = 6 * d
        for (line in doodle.lines) {
            ink.color = Costume.COLORS[line.color] ?: continue
            path.rewind(); path.moveTo(line.points[0] * side, line.points[1] * side)
            // A dot is a line to where it is already.
            if (line.points.size == 2) path.lineTo(line.points[0] * side + 0.1f, line.points[1] * side)
            for (i in 2 until line.points.size step 2) path.lineTo(line.points[i] * side, line.points[i + 1] * side)
            g.drawPath(path, ink)
        }
        g.restore()
        if (doodle.lines.isEmpty() && !isDrawing) { text.textSize = 16 * d; text.alpha = 110; g.drawText("Draw here", p.centerX(), p.centerY(), text) }
        for (i in 0 until tools) {
            val r = tool(i); val cx = r.centerX(); val cy = r.centerY()
            if (i < PENS.length) {
                paint.color = Costume.COLORS[PENS[i]]!!; g.drawCircle(cx, cy, toolSize * 0.27f, paint)
                if (PENS[i] == color) { ink.color = Costume.COLORS['w']!!; ink.strokeWidth = 2 * d; g.drawCircle(cx, cy, toolSize * 0.38f, ink) }
            } else {
                ink.color = Costume.COLORS['p']!!; ink.strokeWidth = 2.5f * d; val s = toolSize * 0.2f
                if (i == PENS.length) { // An arrow back.
                    g.drawArc(cx - s, cy - s, cx + s, cy + s, 180f, 230f, false, ink); g.drawLine(cx - s, cy, cx - s * 1.7f, cy - s * 0.7f, ink); g.drawLine(cx - s, cy, cx - s * 0.2f, cy - s * 0.7f, ink)
                } else { // A bin.
                    g.drawLine(cx - s * 1.2f, cy - s, cx + s * 1.2f, cy - s, ink); g.drawRect(cx - s * 0.85f, cy - s, cx + s * 0.85f, cy + s * 1.2f, ink); g.drawLine(cx - s * 0.4f, cy - s * 1.5f, cx + s * 0.4f, cy - s * 1.5f, ink)
                }
            }
        }
    }

    // ---- Him ----

    private fun hop(k: Float) = if (k <= 0 || k >= 1) 0f else 4 * k * (1 - k)

    override fun onDraw(g: Canvas) {
        val now = clock(); val t = (now % 3_600_000) / 1000f
        wears(crowd.costume)
        mood = crowd.mood(now, LinkService.current?.isNeeded == true)
        val (a, _) = halves(width, height)
        g.save(); g.clipRect(a[0], a[1], a[2], a[3])
        val wide = (a[2] - a[0]).toFloat(); val top = a[1] + safe.top.toFloat(); val high = a[3] - top
        // Always a little elsewhere, so that nothing burns in.
        val drift = 3 * d * sin(t / 47f)
        // A question is more important than any fight.
        val boss = if (mood == Mood.ASK) null else crowd.boss(now)
        if (boss != null) fight(g, now, t, a[0].toFloat(), top, wide, high, boss, drift) else alone(g, now, t, a, top, wide, high, drift)
        val says = when {
            boss != null && boss.left == 0 -> "All tests pass!"
            mood == Mood.ASK -> "Claude needs you"
            boss != null -> if (boss.left == 1) "1 test to go" else "${boss.left} tests to go"
            mood == Mood.WORK -> crowd.working(now).let { n -> if (n > 1) "Working in $n chats" else "Working" }
            mood == Mood.DONE -> "Done"
            mood == Mood.FAIL -> "Something went wrong"
            else -> ""
        }
        text.textSize = min(20 * d, wide / 18); text.alpha = if (mood == Mood.ASK) 255 else 170
        g.drawText(says, a[0] + wide / 2 + drift, top + 32 * d, text)
        g.restore()
        drawPad(g)
        postInvalidateDelayed(if (mood == Mood.ASLEEP) 250 else 33)
    }

    /** His face as large as it fits, down to his chest. */
    private fun alone(g: Canvas, now: Long, t: Float, a: IntArray, top: Float, wide: Float, high: Float, drift: Float) {
        val above = if (mood == Mood.ASK) 21f else 11f
        val u = max(1f, floor(min(wide / 40f, (high - 40 * d) / (above + 12))))
        him.u = u
        val since = (now - petted) / 1000f
        val isGlad = since < 1.6f || mood == Mood.DONE
        var jump = if (isGlad) 1.6f * hop(t * 2 % 1f) else 0f
        if (mood == Mood.ASK) jump = 1.5f * hop((t % 1.6f) / 0.35f)
        val breath = if (mood == Mood.ASLEEP) 0.4f * sin(t * 1.3f) else 0f
        him.left = round(a[0] + wide / 2 - 12 * u + drift); him.top = round(a[3] - 12 * u - (jump + breath) * u)
        // He watches the finger, and otherwise whatever is going on.
        var ex = 0f; var ey = 0f
        val f = finger
        if (f != null) { ex = ((f.x - him.left - 12 * u) / (wide / 2) * 3).coerceIn(-3f, 3f); ey = ((f.y - him.top - 6 * u) / (high / 2) * 2).coerceIn(-2f, 2f) }
        else if (mood == Mood.WORK) { ey = 2f; ex = 2 * sin(t * 1.7f) }
        else if (mood == Mood.IDLE) { val look = (t / 2.6f).toInt() % 7; ex = round(floatArrayOf(0f, 0f, -3f, 0f, 3f, 0f, 0f)[look]) }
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

    private fun fight(g: Canvas, now: Long, t: Float, x: Float, top: Float, wide: Float, high: Float, boss: Boss, drift: Float) {
        val u = max(1f, floor(min(wide / 76f, (high - 64 * d) / 34f)))
        val ground = top + high - 8 * d
        val blow = crowd.blow
        val since = if (blow == null) 99f else (now - blow.at) / 1000f
        val fixed = blow?.fixed ?: 0
        val isHit = since < 1.4f && fixed > 0; val isHurt = since < 1.4f && fixed < 0
        val step = (now - crowd.step) / 1000f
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
        const val PENS = "waYgbc"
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
