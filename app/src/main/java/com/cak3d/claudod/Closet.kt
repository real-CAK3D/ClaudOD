package com.cak3d.claudod

import android.content.Context
import org.json.JSONObject
import java.io.File

/** The costumes that the computers have, and what was picked for him on the phone. That counts here only, and before what a computer says. */
class Closet(private val c: Context) {
    private val p = c.getSharedPreferences("closet", Context.MODE_PRIVATE)
    private fun file(computer: String) = File(c.filesDir, "closet-${computer.filter { it.isLetterOrDigit() }}.json")

    fun has(computer: String, mark: String) = p.getString("mark:$computer", null) == mark && file(computer).exists()
    /** False if that is no closet. What is in there and no costume is left out. */
    fun fill(computer: String, o: JSONObject): Boolean {
        val mark = Guest.tidy(o.opt("mark") as? String) ?: return false; val all = o.optJSONObject("costumes") ?: return false
        val good = JSONObject()
        for (name in all.keys().asSequence().take(300)) all.optJSONObject(name)?.let { if (Costume.parse(it.toString()) != null) good.put(name, it) }
        file(computer).writeText(good.toString()); p.edit().putString("mark:$computer", mark).apply()
        return true
    }
    fun forget(computer: String) { file(computer).delete(); p.edit().remove("mark:$computer").apply() }
    /** Every costume by its name, of all computers. */
    fun costumes(): Map<String, JSONObject> {
        val all = sortedMapOf<String, JSONObject>()
        for (f in c.filesDir.listFiles { f -> f.name.startsWith("closet-") }.orEmpty().sorted()) try { val o = JSONObject(f.readText()); for (name in o.keys()) all.getOrPut(name) { o.getJSONObject(name) } } catch (_: Exception) {}
        return all
    }

    private fun key(g: Guest, isProject: Boolean) = if (isProject) "project:${g.project}" else "chat:${g.chat}"
    fun picked(g: Guest, isProject: Boolean): String? = p.getString(key(g, isProject), null)
    /** With null he goes by the computer again. */
    fun pick(g: Guest, isProject: Boolean, costume: String?) = p.edit().putString(key(g, isProject), costume).apply()
    fun worn(g: Guest): String? = picked(g, false) ?: (if (g.project == null) null else picked(g, true)) ?: g.costume
}

/** The parts of a costume that can be picked each by itself. */
enum class Part(val label: String, val key: String) { HAT("Hat", "hat"), CLOTHES("Clothes", "clothes"), THING("Extra", "accessory") }

/** One costume out of parts of several. Each may have given the same letter another color, so they get letters of their own. */
fun sewn(parts: Map<Part, JSONObject?>): JSONObject {
    val all = JSONObject(); val colors = LinkedHashMap<Char, String>()
    for ((part, from) in parts) {
        val piece = from?.optJSONObject(part.key) ?: continue
        val its = HashMap<Char, Char>()
        from.optJSONObject("colors")?.let { own ->
            for (k in own.keys()) {
                val color = own.getString(k)
                val letter = colors.entries.firstOrNull { it.value == color }?.key ?: SPARE.firstOrNull { it !in colors } ?: continue
                its[k[0]] = letter; colors[letter] = color
            }
        }
        fun inked(s: String) = s.map { its[it] ?: it }.joinToString("")
        val copy = JSONObject(piece.toString()); copy.remove("back")
        val rows = piece.getJSONArray("picture")
        copy.put("picture", org.json.JSONArray(List(rows.length()) { inked(rows.getString(it)) }))
        if (piece.has("sleeves")) copy.put("sleeves", inked(piece.getString("sleeves")))
        all.put(part.key, copy)
    }
    return all.put("name", "Picked").put("colors", JSONObject(colors.mapKeys { it.key.toString() }))
}
private const val SPARE = "0123456789BDEFHIJMPQSUWXZjsz"
