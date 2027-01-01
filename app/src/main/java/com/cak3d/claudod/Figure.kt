package com.cak3d.claudod

import android.graphics.Canvas
import android.graphics.Paint
import kotlin.math.round

enum class Eyes { OPEN, SHUT, HAPPY, HURT }

/** Clawd himself in what he wears. One of his pixels is `u` wide, and his head begins at `left`, `top`. */
class Figure(var costume: Costume) {
    var u = 1f
    var left = 0f
    var top = 0f
    private val paint = Paint()

    fun box(g: Canvas, x: Float, y: Float, w: Float, h: Float, color: Int) {
        paint.color = color
        // On whole pixels of the screen, or there would be thin lines between his.
        g.drawRect(round(left + x * u), round(top + y * u), round(left + (x + w) * u), round(top + (y + h) * u), paint)
    }
    private fun sprite(g: Canvas, s: Sprite, lift: Float = 0f, mirrored: Boolean = false, onRight: Boolean = false) = s.rows.forEachIndexed { j, row ->
        row.forEachIndexed { i, letter ->
            val color = costume.color(letter)
            if (letter != '.' && color != null) box(g, if (mirrored || onRight) 23 - s.x - i else s.x + i, s.y + j - lift, 1f, 1f, color)
        }
    }

    /** `legs` is how long each of them is. What he holds is in his left hand, or the right one if `swings`. */
    fun draw(g: Canvas, armL: Float = 0f, armR: Float = 0f, ex: Float = 0f, ey: Float = 0f, eyes: Eyes = Eyes.OPEN, legs: (Int) -> Float = { 4f }, holds: Boolean = true, swings: Boolean = false) {
        costume.wing?.let { sprite(g, it); sprite(g, it, mirrored = true) }
        for ((i, x) in listOf(2f, 6f, 16f, 20f).withIndex()) box(g, x, 16f, 2f, legs(i), Costume.CLAY)
        box(g, 0f, 0f, 24f, 16f, Costume.CLAY)
        costume.clothes?.let { sprite(g, it) }
        for (x in listOf(4f, 18f)) {
            val at = x + ex
            when (eyes) {
                Eyes.HAPPY -> { box(g, at - 1, 5f, 1f, 2f, Costume.INK); box(g, at, 4f, 2f, 1f, Costume.INK); box(g, at + 2, 5f, 1f, 2f, Costume.INK) }
                Eyes.SHUT -> box(g, at, 6f, 2f, 1f, Costume.INK)
                Eyes.HURT -> for (i in 0..3) { box(g, at - 1 + i, 4f + i, 1f, 1f, Costume.INK); box(g, at + 2 - i, 4f + i, 1f, 1f, Costume.INK) }
                Eyes.OPEN -> box(g, at, 4f + ey, 2f, 4f, Costume.INK)
            }
        }
        costume.worn?.let { sprite(g, it) }
        costume.hat?.let { sprite(g, it) }
        val sleeve = costume.sleeves?.let(costume::color) ?: Costume.CLAY
        box(g, -2f, 8 - armL, 2f, 4f, sleeve); box(g, -4f, 8 - armL, 2f, 4f, Costume.CLAY)
        box(g, 24f, 8 - armR, 2f, 4f, sleeve); box(g, 26f, 8 - armR, 2f, 4f, Costume.CLAY)
        if (holds) costume.held?.let { sprite(g, it, if (swings) armR else armL, onRight = swings) }
    }

    /** Him as a small picture, such as for a notification. */
    fun picture(size: Int): android.graphics.Bitmap {
        val b = android.graphics.Bitmap.createBitmap(size, size, android.graphics.Bitmap.Config.ARGB_8888)
        u = maxOf(1f, kotlin.math.floor(minOf(size / 38f, size / 34f))); left = round(size / 2f - 12 * u); top = round(size / 2f - 7 * u)
        draw(Canvas(b)); return b
    }

    /** The one that gave out: a dark screen with a red cross. */
    fun laptop(g: Canvas) {
        val c = Costume.COLORS
        box(g, 5f, 9f, 14f, 9f, c['l']!!); box(g, 6f, 10f, 12f, 7f, Costume.INK); box(g, 3f, 18f, 18f, 2f, c['y']!!)
        for (i in 0..4) { box(g, 9.5f + i, 11f + i, 1f, 1f, c['e']!!); box(g, 13.5f - i, 11f + i, 1f, 1f, c['e']!!) }
    }
    /** What Claude works on: he looks down at it, and its light changes as he types. */
    fun desk(g: Canvas, t: Float) {
        val c = Costume.COLORS
        box(g, 5f, 11f, 14f, 7f, c['l']!!); box(g, 11f, 13.5f, 2f, 2f, if ((t * 3).toInt() % 2 == 0) c['w']!! else c['p']!!); box(g, 3f, 18f, 18f, 2f, c['y']!!)
    }

    fun bubble(g: Canvas, t: Float) {
        val y = -20f - (if ((t * 2).toInt() % 2 == 0) 0f else 1f); val paper = Costume.COLORS['w']!!; val red = Costume.COLORS['r']!!
        // Over him, clear of any hat.
        box(g, 8f, y, 8f, 11f, paper); box(g, 7f, y + 1, 10f, 9f, paper); box(g, 11f, y + 11, 2f, 1f, paper)
        box(g, 11f, y + 2, 2f, 4f, red); box(g, 11f, y + 7, 2f, 2f, red)
    }
}
