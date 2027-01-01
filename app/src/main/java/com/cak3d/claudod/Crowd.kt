package com.cak3d.claudod

enum class Mood { ASLEEP, IDLE, WORK, ASK, DONE, FAIL }

/** How many tests still fail, and how many did at most. At 0 it is beaten. */
data class Boss(val left: Int, val most: Int)

/** What happened in the fight, for the drawing: when, and how many tests were fixed, or broken if it is below 0. */
data class Blow(val at: Long, val fixed: Int)

/** One chat, as it was last heard of. `step` is when Claude last did something, which has him swing at the boss. */
class Chat(val id: String, val state: String, val at: Long, val costume: String?, private val foe: Boss?, val blow: Blow?, val step: Long, val guest: Guest? = null) {
    val name get() = guest?.name
    /** Nothing was heard of it for so long that it must be over, such as after a computer was switched off. */
    val isStale: (Long) -> Boolean = { now -> now - at >= when (state) { "work" -> Crowd.WORKS; "ask" -> Crowd.ASKS; else -> Crowd.STAYS } }
    fun boss(now: Long): Boss? = foe?.takeIf { now - at < Crowd.WORKS && (it.left > 0 || now - (blow?.at ?: 0) < Crowd.FALLS) }
    fun mood(now: Long, touched: Long = 0): Mood = when {
        state == "ask" && !isStale(now) -> Mood.ASK
        state == "work" && !isStale(now) -> Mood.WORK
        state == "done" && now - at < Crowd.SHOWS -> Mood.DONE
        state == "fail" && now - at < Crowd.SHOWS -> Mood.FAIL
        now - maxOf(at, touched) > Crowd.SLEEPY -> Mood.ASLEEP
        else -> Mood.IDLE
    }
    internal val left get() = foe?.left
}

/** What goes on in all chats at once, and which of them he is there for. No clock and no Android in here, so that it can be tested. */
class Crowd {
    private val chats = LinkedHashMap<String, Chat>()
    private var touched = 0L
    /** The chat somebody picked for him, if any, and the one he is there for otherwise. */
    var picked: String? = null; private set
    private var front: String? = null

    fun hear(id: String, news: News, costume: String?, now: Long, guest: Guest? = null) {
        if (news.state == "gone") { chats.remove(id); if (picked == id) picked = null; return }
        val was = chats[id]
        val boss = news.left?.let { Boss(it, news.most ?: maxOf(1, it)) }
        val blow = if (boss != null && was?.left != null && boss.left != was.left) Blow(now, was.left!! - boss.left) else was?.blow
        // A chat keeps its place, so that nobody changes seats. A beaten boss that was never there is none.
        chats[id] = Chat(id, news.state, now, costume, if (boss?.left == 0 && was?.left == null) null else boss, blow, if (news.state == "work") now else was?.step ?: 0, guest ?: was?.guest)
        while (chats.size > 50) chats.remove(chats.values.filter { it.id != picked }.minBy { it.at }.id)
    }
    /** Somebody is there. */
    fun touch(now: Long) { touched = now }
    fun pick(id: String) { picked = if (picked == id) null else id }

    /** All there is to see, in the order they came. Of too many, the ones that were heard of last. */
    fun all(now: Long, most: Int = MOST): List<Chat> {
        val there = chats.values.filter { !it.isStale(now) || it.id == picked }
        if (there.size <= most) return there
        val last = there.sortedByDescending { if (it.id == picked) Long.MAX_VALUE else it.at }.take(most).toSet()
        return there.filter { it in last }
    }
    /** The one he is there for: who was picked, or who needs an answer, or the one he was with for as long as it is busy, or whoever is busy. */
    fun focus(now: Long): Chat? {
        picked?.let { chats[it] }?.let { return it }
        val there = all(now, Int.MAX_VALUE)
        fun busy(c: Chat) = c.mood(now).let { it == Mood.WORK || it == Mood.DONE || it == Mood.FAIL }
        val one = there.filter { it.state == "ask" }.maxByOrNull { it.at } ?: there.firstOrNull { it.id == front && busy(it) } ?: there.filter(::busy).maxByOrNull { it.at } ?: there.maxByOrNull { it.at }
        front = one?.id
        return one
    }
    /** His own mood. `isNeeded` is when something waits, whoever it is from: then he says so, unless he is there for another one that was picked. */
    fun mood(now: Long, isNeeded: Boolean): Mood {
        val one = focus(now)
        if (isNeeded && picked == null) return Mood.ASK
        return one?.mood(now, touched) ?: if (now - touched > SLEEPY) Mood.ASLEEP else Mood.IDLE
    }
    /** Whether anyone but the one he is there for needs an answer. */
    fun othersAsk(now: Long): Boolean { val one = focus(now)?.id; return chats.values.any { it.id != one && it.mood(now) == Mood.ASK } }

    companion object {
        const val WORKS = 30 * 60_000L
        const val ASKS = 8 * 3600_000L
        const val STAYS = 2 * 3600_000L
        const val SHOWS = 7_000L
        const val SLEEPY = 10 * 60_000L
        const val FALLS = 6_000L
        const val MOST = 12
    }
}
