package com.cak3d.claudod

/** A line somebody drew. Its points are x, y, x, y, … as parts of the pad's shorter side, so it stays itself on any screen. */
class Line(val color: Char, val points: MutableList<Float> = ArrayList())

/** What is on the drawing pad. */
class Doodle(val lines: MutableList<Line> = ArrayList()) {
    private var wiped: List<Line>? = null
    fun begin(color: Char, x: Float, y: Float) { wiped = null; if (lines.sumOf { it.points.size } < MOST) lines += Line(color, arrayListOf(x, y)) }
    fun go(x: Float, y: Float) { val line = lines.lastOrNull() ?: return; if (line.points.size < MOST / 4) { line.points += x; line.points += y } }
    fun wipe() { if (lines.isNotEmpty()) { wiped = lines.toList(); lines.clear() } }
    /** Takes the last line back, or brings back what was just wiped. */
    fun undo() { val back = wiped; if (back != null) { lines += back; wiped = null } else lines.removeLastOrNull2() }
    private fun MutableList<Line>.removeLastOrNull2() { if (isNotEmpty()) removeAt(size - 1) }

    fun write() = lines.joinToString("\n") { "${it.color} ${it.points.joinToString(" ") { p -> "%.4f".format(java.util.Locale.ROOT, p) }}" }
    companion object {
        private const val MOST = 40_000
        fun read(text: String) = Doodle(text.lines().mapNotNullTo(ArrayList()) { row ->
            val parts = row.split(" ")
            val points = parts.drop(1).map { it.toFloatOrNull()?.takeIf(Float::isFinite) ?: return@mapNotNullTo null }
            if (parts[0].length == 1 && points.size >= 2 && points.size % 2 == 0) Line(parts[0][0], points.toMutableList()) else null
        })
    }
}
