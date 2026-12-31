package com.cak3d.claudod

enum class Mood { ASLEEP, IDLE, WORK, ASK, DONE, FAIL }

/** How many tests still fail, and how many did at most. At 0 it is beaten. */
data class Boss(val left: Int, val most: Int)

/** What happened in the fight, for the drawing: when, and how many tests were fixed, or broken if it is below 0. */
data class Blow(val at: Long, val fixed: Int)

/** What goes on in all chats at once, and what he makes of it. No clock and no Android in here, so that it can be tested. */
class Crowd {
    private class Chat(val state: String, val at: Long, val costume: String?, val boss: Boss?)
    private val chats = LinkedHashMap<String, Chat>()
    private var last = 0L
    /** When something ended, and whether it went well. */
    private var ended = 0L
    private var endedWell = true
    /** The last step that Claude took, which has him swing at the boss. */
    var step = 0L; private set
    var blow: Blow? = null; private set
    /** The chat whose costume and boss are to be seen: the one that was heard of last. */
    private var front: String? = null

    fun hear(id: String, news: News, costume: String?, now: Long) {
        val was = chats[id]?.boss
        val boss = news.left?.let { Boss(it, news.most ?: maxOf(1, it)) }
        if (boss != null && was != null && boss.left != was.left) blow = Blow(now, was.left - boss.left)
        if (news.state == "work") step = now
        if (news.state == "done" || news.state == "fail") end(news.state == "done", now)
        // A beaten boss is only good for one look.
        chats[id] = Chat(news.state, now, costume, if (boss?.left == 0 && was == null) null else boss)
        front = id; last = now
        while (chats.size > 50) chats.remove(chats.keys.first())
    }
    fun end(well: Boolean, now: Long) { ended = now; endedWell = well; last = now }
    /** Somebody is there. */
    fun touch(now: Long) { last = now }

    /** Nothing was heard of it for so long that it must be over, such as after a computer was switched off. */
    private fun isOn(c: Chat, now: Long) = when (c.state) { "work" -> now - c.at < WORKS; "ask" -> now - c.at < ASKS; else -> false }
    fun working(now: Long) = chats.values.count { it.state == "work" && isOn(it, now) }
    fun mood(now: Long, isNeeded: Boolean): Mood = when {
        isNeeded || chats.values.any { it.state == "ask" && isOn(it, now) } -> Mood.ASK
        now - ended < SHOWS -> if (endedWell) Mood.DONE else Mood.FAIL
        working(now) > 0 -> Mood.WORK
        now - last > SLEEPY -> Mood.ASLEEP
        else -> Mood.IDLE
    }
    val costume get() = chats[front]?.costume
    /** The one to fight, if there is any. Once beaten it is there for as long as it takes to fall. */
    fun boss(now: Long): Boss? = chats[front]?.let { c -> c.boss?.takeIf { now - c.at < WORKS && (it.left > 0 || now - (blow?.at ?: 0) < FALLS) } }

    companion object {
        const val WORKS = 30 * 60_000L
        const val ASKS = 8 * 3600_000L
        const val SHOWS = 7_000L
        const val SLEEPY = 10 * 60_000L
        const val FALLS = 6_000L
    }
}
