package com.cak3d.claudod

import org.json.JSONArray
import org.json.JSONObject

/** A picture of letters, one for each of his pixels, with its upper left corner. His head begins at 0, 0 and he is 24 wide and 16 high. */
class Sprite(val rows: List<String>, val x: Float, val y: Float) {
    val width get() = rows[0].length
}

/**
 * A costume in the format of cak3d-clawd and busy-clawd, whose shapes and colors these are (MIT, see the readme).
 * It comes from the computer, so anything that is not a small picture of letters is refused.
 */
class Costume(val hat: Sprite?, val clothes: Sprite?, val sleeves: Char?, val held: Sprite?, val worn: Sprite?, val wing: Sprite?, private val own: Map<Char, Int>) {
    fun color(letter: Char): Int? = own[letter] ?: COLORS[letter]

    companion object {
        const val CLAY = 0xFFD97757.toInt()
        const val HAND = 0xFFBF5F3E.toInt()
        const val INK = 0xFF1F1E1D.toInt()
        private fun c(hex: Int) = hex or 0xFF000000.toInt()
        val COLORS: Map<Char, Int> = mapOf(
            'x' to CLAY, 'i' to INK, 'r' to c(0xC8323C), 'R' to c(0x9C2430), 'e' to c(0xE8505A), 'a' to c(0xF58A2C), 'A' to c(0xD96A1C),
            'o' to c(0xF2BD4B), 'O' to c(0xD9982B), 'Y' to c(0xF9D74C), 'h' to c(0xEFD291), 't' to c(0xCFA468), 'T' to c(0x8F5D3B), 'd' to c(0x6B4430),
            'g' to c(0x2F8560), 'G' to c(0x62B96C), 'L' to c(0xC3DC35), 'm' to c(0x8FD0B1), 'q' to c(0x2F9C9C), 'b' to c(0x6AABF1), 'f' to c(0x45B4E0),
            'u' to c(0x3F70B8), 'n' to c(0x3F4C6B), 'N' to c(0x56658A), 'v' to c(0x8763C4), 'V' to c(0x6A48A3), 'c' to c(0xEE8FB4), 'C' to c(0xC9527F),
            'w' to c(0xF4F1EA), 'p' to c(0xC9D6CE), 'l' to c(0x9AA8A0), 'y' to c(0x7F958A), 'K' to c(0x6D7286), 'k' to c(0x4D5162),
        )
        val NONE = Costume(null, null, null, null, null, null, emptyMap())

        /** The costume, or null if this is not one. */
        fun parse(json: String?): Costume? = try { if (json.isNullOrBlank() || json.length > 16_000) null else from(JSONObject(json)) } catch (_: Exception) { null }

        private fun from(o: JSONObject): Costume? {
            val own = HashMap<Char, Int>()
            o.optJSONObject("colors")?.let { all ->
                for (key in all.keys()) {
                    val hex = all.getString(key)
                    if (key.length != 1 || !Regex("#[0-9a-fA-F]{6}").matches(hex)) return null
                    own[key[0]] = c(hex.drop(1).toInt(16))
                }
            }
            val hat = o.optJSONObject("hat")?.let { h -> rows(h.getJSONArray("picture"), 36, 26).let { Sprite(it, middle(it), (h.optInt("down", 1) - it.size).toFloat()) } }
            val c = o.optJSONObject("clothes")
            // Six rows of them are to be seen, and what `up` adds.
            val up = c?.optInt("up", 0)?.coerceIn(0, 10) ?: 0
            val clothes = c?.let { rows(it.getJSONArray("picture"), 30, 26).take(6 + up).let { r -> Sprite(r, middle(r), 10f - up) } }
            val sleeves = if (c == null) null else if (c.has("sleeves")) c.getString("sleeves").firstOrNull() else clothes!!.rows[0].trimStart('.').firstOrNull()
            val a = o.optJSONObject("accessory")
            val picture = a?.let { rows(it.getJSONArray("picture"), 36, 24) }
            val down = a?.optInt("down", 0)?.coerceIn(-10, 10) ?: 0
            val on = a?.optString("on")
            fun at(x: Float, y: Float) = Sprite(picture!!, x, y + down)
            return Costume(
                hat, clothes, sleeves,
                held = if (on == "hand") at(-2f - picture!![0].length / 2f, 8f - picture.size) else null,
                worn = when (on) {
                    "eyes" -> at(middle(picture!!), 6f - picture.size / 2)
                    "nose" -> at(middle(picture!!), 8f)
                    "neck" -> at(middle(picture!!), 10f)
                    else -> null
                },
                wing = if (on == "back") at(1f - picture!![0].length, 5f) else null,
                own,
            )
        }

        private fun middle(rows: List<String>) = 12f - rows[0].length / 2f
        private fun rows(a: JSONArray, wide: Int, high: Int): List<String> {
            val all = List(a.length()) { a.getString(it) }
            require(all.size in 1..high && all[0].length in 1..wide && all.all { it.length == all[0].length })
            return all
        }
    }
}
