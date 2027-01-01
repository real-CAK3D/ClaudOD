package com.cak3d.claudod

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** A computer that may send him. The name is what it calls itself. */
data class Computer(val id: String, val name: String?, val token: String) { val called get() = name ?: "Your computer" }

/** The paired computers. Each has a token of its own, so that one can be forgotten and the others stay. All of these share one lock, as the app and the service have one each. Asked from the thread that listens as well. */
class Computers(c: Context) {
    private val p = c.getSharedPreferences("claudod", Context.MODE_PRIVATE)
    init {
        // Up to 0.4.0 there was only one, without a name.
        p.getString("token", null)?.let { if (!p.contains(KEY)) save(listOf(Computer("first", null, it))); p.edit().remove("token").apply() }
    }

    fun all(): List<Computer> = try {
        val a = JSONArray(p.getString(KEY, "[]"))
        List(a.length()) { i -> a.getJSONObject(i).let { Computer(it.getString("id"), if (it.has("name")) it.getString("name") else null, it.getString("token")) } }
    } catch (_: Exception) { emptyList() }
    private fun save(all: List<Computer>) = p.edit().putString(KEY, JSONArray(all.map { JSONObject().put("id", it.id).putOpt("name", it.name).put("token", it.token) }).toString()).apply()

    /** One that is paired again takes its old place. */
    fun add(name: String?): Computer = synchronized(KEY) { Computer(newToken().take(12), name, newToken()).also { one -> save((all().filter { it.name == null || it.name != name } + one).takeLast(MOST)) } }
    fun forget(id: String) = synchronized(KEY) { save(all().filter { it.id != id }) }
    /** Who it is that sends this, if that is known. */
    fun by(authorization: String): Computer? { var found: Computer? = null; for (one in all()) if (same("Bearer ${one.token}", authorization)) found = one; return found }
    fun named(id: String, name: String) = synchronized(KEY) { val all = all(); if (all.any { it.id == id && it.name != name }) save(all.map { if (it.id == id) it.copy(name = name) else it }) }

    companion object { private const val KEY = "computers"; const val MOST = 20 }
}
