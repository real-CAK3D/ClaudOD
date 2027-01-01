package com.cak3d.claudod

/**
 * When he bugs you. He is a pest at first, and takes the hint when nobody answers: then you are busy, and he comes by
 * less and less, until he only leaves a quiet notification. Times are in milliseconds, and nothing in here knows Android.
 */
class Pester(var isPest: Boolean = true) {
    data class Ask(val id: String, val guest: Guest?, val since: Long)

    private val asks = LinkedHashMap<String, Ask>()
    /** How many times he has come by for what is waiting now. */
    var visits = 0; private set
    /** When he comes by next, or null if he won't. */
    var due: Long? = null; private set

    val waiting: Boolean get() = asks.isNotEmpty()
    /** Who waits, the latest last. */
    val guests: List<Guest> get() = asks.values.mapNotNull { it.guest }
    /** Whether he has understood that you are busy. */
    val tookTheHint: Boolean get() = visits >= hintAt

    private val gaps: List<Long> get() = if (isPest) PEST else GENTLE
    private val hintAt: Int get() = if (isPest) PEST_VISITS else 1

    /** Claude needs an answer. Something new while he is keeping away brings him by once, and does not make him a pest again. */
    fun need(id: String, guest: Guest?, now: Long) {
        if (id in asks) return
        if (asks.isEmpty()) visits = 0
        asks[id] = Ask(id, guest, now)
        due = now
    }

    fun has(id: String) = id in asks
    /** That chat goes on or is over, so whatever it asked is settled, also if nobody said so. */
    fun settled(chat: String): Boolean {
        if (!asks.values.removeAll { it.guest?.chat == chat }) return false
        if (asks.isEmpty()) reset()
        return true
    }

    /** He has just been there. */
    fun came(now: Long) {
        due = gaps.getOrNull(visits)?.let { now + it }
        visits++
    }

    /** Not a good moment, such as a call: he comes back later, and it does not count. */
    fun later(now: Long, by: Long) { if (waiting) due = now + by }

    /** You flicked him away: that is a hint as well. */
    fun flicked(now: Long) {
        if (!waiting) return
        visits = maxOf(visits, hintAt)
        due = gaps.getOrNull(visits - 1)?.let { now + it }
    }

    /** It was answered. True if nothing else is waiting. */
    fun answered(id: String): Boolean {
        if (asks.remove(id) == null) return false
        if (asks.isEmpty()) reset()
        return asks.isEmpty()
    }

    /** The computer may have gone to sleep without a word, so nothing waits forever. */
    fun forgetOld(now: Long) {
        if (asks.values.removeAll { now - it.since > OLD } && asks.isEmpty()) reset()
    }

    private fun reset() { visits = 0; due = null }

    companion object {
        private const val S = 1000L
        private const val M = 60 * S
        const val PEST_VISITS = 4
        /** After each visit, how long until the next. */
        val PEST = listOf(25 * S, 45 * S, 90 * S, 10 * M, 30 * M, 60 * M)
        val GENTLE = listOf(10 * M, 60 * M)
        const val OLD = 8 * 60 * M
    }
}
