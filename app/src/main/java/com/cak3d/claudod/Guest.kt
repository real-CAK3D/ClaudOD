package com.cak3d.claudod

import org.json.JSONArray
import org.json.JSONObject

/** One Clawd of a visit: which chat he comes from, what he has to say, and what he wears. */
data class Guest(val chat: String, val scene: Scene, val costume: String? = null, val project: String? = null, val title: String? = null,
    /** Where the Claude app finds the chat, and which computer it is on if there are several. */
    val open: String? = null, val computer: String? = null,
    /** Which friend he is from, if he isn't yours. Their name is in `computer` then. */
    val friend: String? = null) {
    /** What tells him from the others: the chat's name, or else the project's. */
    val name get() = title ?: project
    /** The computer and the project. */
    val place get() = listOfNotNull(computer, project).joinToString(" · ").ifEmpty { null }
    /** In one line, such as for a notification. */
    val says get() = if (name == null) words else "$name $does"
    val does get() = doesIn(scene)
    fun doesIn(s: Scene) = if (friend != null && s == Scene.NEED) "needs $computer" else s.does
    val words get() = if (friend != null) "$computer’s Claude $does" else scene.words

    companion object {
        fun pack(all: List<Guest>): String = JSONArray(all.map { JSONObject().put("chat", it.chat).put("scene", it.scene.name).putOpt("costume", it.costume).putOpt("project", it.project).putOpt("title", it.title).putOpt("open", it.open).putOpt("computer", it.computer).putOpt("friend", it.friend) }).toString()
        fun unpack(s: String?): List<Guest> = try {
            val a = JSONArray(s ?: "[]")
            List(a.length()) { i ->
                val o = a.getJSONObject(i)
                fun of(k: String) = if (o.has(k)) o.getString(k) else null
                Guest(o.getString("chat"), Scene.valueOf(o.getString("scene")), of("costume"), of("project"), of("title"), of("open"), of("computer"), of("friend"))
            }
        } catch (_: Exception) { emptyList() }
        /** A name from outside: one line without anything that can't be seen, and not too long. */
        fun tidy(s: String?): String? = s?.replace(Regex("[\\p{C}\\s]+"), " ")?.trim()?.take(80)?.ifEmpty { null }
    }
}

/** Who comes along on a visit: everyone who needs an answer, and who was done lately and wasn't seen yet. No clock and no Android in here. */
class Party {
    private class Done(val guest: Guest, val at: Long, var isSeen: Boolean = false)
    private val finished = LinkedHashMap<String, Done>()

    fun finish(g: Guest, now: Long) { finished.remove(g.chat); finished[g.chat] = Done(g, now) }
    /** That chat goes on, or is over, or somebody had a look at it. */
    fun forget(chat: String) { finished.remove(chat) }
    /** They don't come along any more. Their notifications stay. */
    fun seen() = finished.values.forEach { it.isSeen = true }
    /** Those who ask come first, and a chat comes once. */
    fun guests(asks: List<Guest>, now: Long): List<Guest> = first(asks) { !it.isSeen && now - it.at <= KEEPS }.take(MOST)
    /** Everyone with news that nobody has looked at yet, however long you were away. */
    fun news(asks: List<Guest>, now: Long): List<Guest> { finished.values.removeAll { now - it.at > STAYS }; return first(asks) { true }.take(MOST) }
    private fun first(asks: List<Guest>, which: (Done) -> Boolean) = (asks.asReversed() + finished.values.filter(which).map { it.guest }.asReversed()).distinctBy { it.chat }
    companion object { const val KEEPS = 30 * 60_000L; const val STAYS = 12 * 3600_000L; const val MOST = 12 }
}
