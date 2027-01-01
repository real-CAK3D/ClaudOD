package com.cak3d.claudod

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Someone whose Clawds you see, and who sees those you share. `ASKS` is when you still have to say yes, and `ASKED` when they have to. */
data class Friend(val id: String, val name: String, val state: State, val code: String, val relay: String, val box: String, val theirKey: String, val myKey: String,
    val out: String, val into: String, val sent: Long = 0, val got: Long = 0, val sees: Set<String> = emptySet(), val pops: Boolean = true,
    /** What the six digits are made with, your own number for them, and what the other one is held to: the seal of theirs, or their key if you invited them. */
    val check: String = "", val number: String = "", val mark: String = "",
    /** What is sent again until they answer, and since when they haven't. */
    val hello: String = "", val at: Long = 0) {
    enum class State { ASKS, ASKED, ON }
}
/** One of your own chats, to pick from when sharing. */
data class Known(val id: String, val title: String?, val project: String?, val at: Long) { val called get() = title ?: project ?: "A chat without a name" }
/** An invitation as it is in the link. */
class Invitation(val id: String, val relay: String, val box: String, val key: String, val ticket: String, val secret: String, val public: String, val seal: String, val name: String)
/** What came from a friend. */
sealed class Heard { class Changed(val asks: Friend? = null) : Heard(); class News(val from: Friend, val o: JSONObject) : Heard() }

/**
 * Your friends, and how you become friends: you send an invitation, they accept, and then you say yes as well.
 * Nothing of yours is seen until you pick a chat for a friend. All of it is kept on this phone only, and everything here may take
 * a while, so it has a thread of its own.
 */
class Friends(c: Context, private val now: () -> Long = System::currentTimeMillis, private val mayBePlain: Boolean = false, file: String = "friends", private val post: (String, String, String, String) -> Pair<Int, JSONObject>) {
    private val p = c.applicationContext.getSharedPreferences(file, Context.MODE_PRIVATE)
    /** What was last said of each chat, for a friend who gets to see it only now. */
    private val latest = HashMap<String, JSONObject>()
    private val isThere = java.util.concurrent.ConcurrentHashMap<String, Boolean>()

    var name: String? get() = p.getString("name", null); set(v) = p.edit().putString("name", Guest.tidy(v)?.take(24)).apply()
    /** Your own mailbox: on which relay, and the key that opens it. */
    val relay: String? get() = p.getString("relay", null)
    val key: String? get() = p.getString("key", null)
    /** Whether there is anything to listen for. */
    val isInUse get() = key != null && (all().isNotEmpty() || invites().isNotEmpty())
    fun isThere(f: Friend) = isThere[f.id] == true

    // ---- What is kept ----

    private fun rows(k: String) = try { JSONArray(p.getString(k, "[]")).let { a -> List(a.length()) { a.getJSONObject(it) } } } catch (_: Exception) { emptyList() }
    private fun keep(k: String, all: List<JSONObject>) = p.edit().putString(k, JSONArray(all).toString()).commit()
    fun all(): List<Friend> = rows("all").map { o ->
        Friend(o.getString("id"), o.getString("name"), Friend.State.valueOf(o.getString("state")), o.getString("code"), o.getString("relay"), o.getString("box"), o.getString("theirKey"), o.getString("myKey"),
            o.getString("out"), o.getString("into"), o.getLong("sent"), o.getLong("got"), o.getJSONArray("sees").let { a -> List(a.length()) { a.getString(it) }.toSet() }, o.getBoolean("pops"),
            o.optString("check"), o.optString("number"), o.optString("mark"), o.optString("hello"), o.optLong("at"))
    }
    private fun row(f: Friend) = JSONObject().put("id", f.id).put("name", f.name).put("state", f.state.name).put("code", f.code).put("relay", f.relay).put("box", f.box).put("theirKey", f.theirKey).put("myKey", f.myKey)
        .put("out", f.out).put("into", f.into).put("sent", f.sent).put("got", f.got).put("sees", JSONArray(f.sees.toList())).put("pops", f.pops)
        .put("check", f.check).put("number", f.number).put("mark", f.mark).put("hello", f.hello).put("at", f.at)
    @Synchronized private fun put(f: Friend) = keep("all", all().let { l -> if (l.any { it.id == f.id }) l.map { if (it.id == f.id) f else it } else l + f }.map(::row))
    @Synchronized private fun change(id: String, how: (Friend) -> Friend): Friend? = all().firstOrNull { it.id == id }?.let { how(it).also(::put) }
    @Synchronized private fun drop(id: String) { keep("all", all().filter { it.id != id }.map(::row)); isThere.remove(id) }
    private fun invites() = rows("invites").filter { it.getLong("until") > now() }

    // ---- The mailbox ----

    private fun isRelay(s: String) = Regex("https://[a-z0-9.-]{3,120}(:\\d{1,5})?").matches(s) || (mayBePlain && Regex("http://127\\.0\\.0\\.1:\\d+").matches(s))
    private fun isKey(s: String) = Regex("[0-9a-f]{64}").matches(s)
    /** Takes a mailbox on a relay: as its first one, or with a ticket. */
    fun settle(at: String, from: String? = null, ticket: String? = null): Boolean {
        if (!isRelay(at)) return false
        if (relay == at) return true
        // Friends know the old one.
        if (relay != null && isInUse) return false
        // Kept before it is sent: if only the answer is lost, the mailbox is there, and no other key opens it.
        val key = p.getString("nextKey", null)?.takeIf { p.getString("nextRelay", null) == at } ?: newToken().also { p.edit().putString("nextKey", it).putString("nextRelay", at).commit() }
        if (post(at, "/open", key, JSONObject().putOpt("from", from).putOpt("ticket", ticket).toString()).first != 200) return false
        return p.edit().putString("relay", at).putString("key", key).remove("nextKey").remove("nextRelay").commit()
    }
    private fun own(path: String, given: String) = post(relay!!, path, key!!, JSONObject().put("key", Lock.hash(given)).toString()).first == 200
    /** Takes back a friend's key. If the relay can't be reached it is tried again later. */
    private fun forbid(given: String) {
        val row = JSONObject().put("key", given); val others = rows("forbids").filter { it.getString("key") != given }
        keep("forbids", others + row); if (own("/forbid", given)) keep("forbids", others)
    }
    /** What didn't get through: keys to take back, and a yes that wasn't answered yet. */
    fun retry() {
        if (key == null) return
        for (o in rows("forbids")) forbid(o.getString("key"))
        for (f in all()) if (f.state == Friend.State.ASKED && f.hello.isNotEmpty()) {
            if (now() - f.at > 2 * DAY || post(f.relay, "/to/${f.box}", f.theirKey, f.hello).first == 403) { drop(f.id); forbid(f.myKey) }
        }
    }

    // ---- Becoming friends ----

    /** A link for one friend, good for a day, or null if that doesn't work just now. */
    fun invite(): String? {
        val (at, mine, me) = Triple(relay ?: return null, key ?: return null, name ?: return null)
        // Old ones can't be used any more, so their keys go as well.
        val good = invites().takeLast(9); val kept = good.map { it.getString("id") }
        for (old in rows("invites")) if (old.getString("id") !in kept && all().none { it.id == old.getString("id") }) forbid(old.getString("key"))
        val (id, theirs, ticket, secret) = List(4) { newToken() }
        if (!own("/allow", theirs) || !own("/ticket", ticket)) return null
        val pair = Lock.newPair(); val public = Lock.b64(pair.public.encoded); val number = newToken()
        keep("invites", good + JSONObject().put("id", id.take(32)).put("key", theirs).put("secret", secret).put("public", public).put("private", Lock.b64(pair.private.encoded)).put("number", number).put("until", now() + DAY))
        val o = JSONObject().put("v", 2).put("c", Lock.seal(id.take(32), number)).put("i", id.take(32)).put("r", at).put("b", Lock.hash(mine)).put("w", theirs).put("t", ticket).put("s", secret).put("p", public).put("n", me)
        return "$at/i#${Lock.b64(o.toString().toByteArray())}"
    }
    /** What an invitation says, or null if it is none. Nothing happens by that yet. */
    fun read(link: String): Invitation? = try {
        val o = Json.of(String(Lock.unb64(link.trim().substringAfterLast('#'))))
        Invitation(o.getString("i"), o.getString("r"), o.getString("b"), o.getString("w"), o.getString("t"), o.getString("s"), o.getString("p"), o.getString("c"), Guest.tidy(o.getString("n"))!!.take(24))
            .takeIf { o.getInt("v") == 2 && Regex("[0-9a-f]{32}").matches(it.id) && isRelay(it.relay) && listOf(it.box, it.key, it.ticket, it.secret, it.seal).all(::isKey) }
    } catch (_: Exception) { null }

    /** Says yes to an invitation. The friend has to say yes as well. */
    fun accept(i: Invitation): Boolean {
        val me = name ?: return false
        if (all().any { it.id == i.id } || key?.let(Lock::hash) == i.box) return false
        if (key == null && !settle(i.relay, i.box, i.ticket)) return false
        val theirs = newToken()
        if (!own("/allow", theirs)) return false
        return try {
            val pair = Lock.newPair(); val public = Lock.b64(pair.public.encoded); val number = newToken()
            val k = Lock.agree(pair.private, pair.public, i.public, i.secret, i.id, i.public, public)
            val about = JSONObject().put("n", me).put("r", relay).put("b", Lock.hash(key!!)).put("w", theirs).put("x", number).toString()
            val hello = JSONObject().put("h", i.id).put("p", public).put("c", Lock.shut(first(i.secret), "hello ${i.id} $public", about)).toString()
            // Kept before it is sent, as the answer may come at once.
            put(Friend(i.id, i.name, Friend.State.ASKED, "", i.relay, i.box, i.key, theirs, k.fromGuest, k.fromInviter, check = k.check, number = number, mark = i.seal, hello = hello, at = now()))
            // Without an answer it may have arrived all the same, so it stays and is sent again.
            (post(i.relay, "/to/${i.box}", i.key, hello).first in listOf(200, 0)).also { if (!it) { drop(i.id); forbid(theirs) } }
        } catch (_: Exception) { drop(i.id); forbid(theirs); false }
    }
    private fun first(secret: String) = Lock.b64(Lock.derive(secret.toByteArray(), "claudod hello", 32))

    /** Says yes to somebody who accepted your invitation. */
    fun admit(id: String) { change(id) { if (it.state == Friend.State.ASKS) it.copy(state = Friend.State.ON) else it }?.let(::answer) }
    /** To a guest: your number for the six digits, and whether you said yes. */
    private fun answer(f: Friend) = tell(f, JSONObject().put("k", if (f.state == Friend.State.ON) "ok" else "code").put("x", f.number), true)
    /** They see nothing from then on, and can't send anything either. */
    fun remove(id: String) {
        val f = all().firstOrNull { it.id == id } ?: return
        tell(f, JSONObject().put("k", "bye"), true); drop(id); forbid(f.myKey)
    }

    // ---- What is said ----

    /** Relays that didn't answer, how often, and until when they are left alone: one that hangs must not hold up the others. */
    private val rests = HashMap<String, Pair<Int, Long>>()
    /** Who missed something meanwhile. */
    private val behind = HashSet<String>()
    /** False if the friend's mailbox didn't take it. What `matters` is tried in any case. */
    private fun tell(f: Friend, o: JSONObject, matters: Boolean = false): Boolean {
        if (!matters && now() < (rests[f.relay]?.second ?: 0)) { behind += f.id; isThere[f.id] = false; return false }
        val n = change(f.id) { it.copy(sent = it.sent + 1) }?.sent ?: return false
        val (status, answer) = post(f.relay, "/to/${f.box}", f.theirKey, JSONObject().put("f", f.id).put("c", Lock.shut(f.out, "news ${f.id}", o.put("n", n).toString())).toString())
        isThere[f.id] = status == 200 && answer.optBoolean("there")
        if (status == 0) rests[f.relay] = ((rests[f.relay]?.first ?: 0) + 1).let { it to now() + minOf(10 * 60_000L, 15_000L shl minOf(it, 8)) } else rests.remove(f.relay)
        if (status != 200) behind += f.id
        else if (behind.remove(f.id)) all().firstOrNull { it.id == f.id && it.state == Friend.State.ON }?.let { g -> for (chat in g.sees) latest[chat]?.let { send(g, chat, it) } }
        return status == 200
    }
    /** To see who is there. */
    fun greet() { for (f in all()) if (f.state == Friend.State.ON) tell(f, JSONObject().put("k", "hi")) }

    /** What came into the mailbox. Null if that is nothing, such as from somebody who is no friend any more. */
    fun hear(body: String): Heard? = try {
        val o = Json.of(body)
        if (o.has("h")) hello(o) else {
            val f = all().firstOrNull { it.id == o.getString("f") }
            val said = f?.let { Lock.open(it.into, "news ${it.id}", o.getString("c")) }?.let(Json::of)
            // Each counts once: nobody can send an old one again.
            if (f == null || said == null || said.getLong("n") <= f.got) null else {
                val kind = said.getString("k"); val x = said.optString("x")
                val g = change(f.id) {
                    var g = it.copy(got = said.getLong("n"))
                    if (g.state == Friend.State.ASKED && g.code.isEmpty() && isKey(x) && Lock.seal(g.id, x) == g.mark) g = g.copy(code = Lock.code(g.check, x, g.number))
                    // All but the number is only said by somebody who said yes. Without the digits that doesn't count.
                    if (g.state == Friend.State.ASKED && g.code.isNotEmpty() && kind in listOf("ok", "hi", "news")) g.copy(state = Friend.State.ON, hello = "") else g
                }!!
                when (kind) {
                    "ok", "code" -> { isThere[g.id] = true; Heard.Changed() }
                    "bye" -> { drop(g.id); forbid(g.myKey); Heard.Changed() }
                    "news" -> if (g.state == Friend.State.ON) { isThere[g.id] = true; Heard.News(g, said) } else null
                    "hi" -> { isThere[g.id] = true; Heard.Changed() }
                    else -> null
                }
            }
        }
    } catch (_: Exception) { null }

    private fun hello(o: JSONObject): Heard? {
        // Once more from somebody who is known already: they didn't get the answer.
        all().firstOrNull { it.id == o.getString("h") }?.let { if (it.state != Friend.State.ASKED && it.mark == o.getString("p")) answer(it); return null }
        val i = invites().firstOrNull { it.getString("id") == o.getString("h") } ?: return null
        val public = o.getString("p"); val id = i.getString("id"); val secret = i.getString("secret")
        val about = Json.of(Lock.open(first(secret), "hello $id $public", o.getString("c")) ?: return null)
        val (relay, box, key, number) = listOf("r", "b", "w", "x").map(about::getString)
        if (!isRelay(relay) || !isKey(box) || !isKey(key) || !isKey(number)) return null
        val mine = java.security.KeyFactory.getInstance("EC").generatePublic(java.security.spec.X509EncodedKeySpec(Lock.unb64(i.getString("public"))))
        val k = Lock.agree(Lock.privateOf(i.getString("private")), mine, public, secret, id, i.getString("public"), public)
        val f = Friend(id, Guest.tidy(about.getString("n"))!!.take(24), Friend.State.ASKS, Lock.code(k.check, i.getString("number"), number), relay, box, key, i.getString("key"), k.fromInviter, k.fromGuest, number = i.getString("number"), mark = public, at = now())
        // An invitation is for one.
        put(f); keep("invites", invites().filter { it.getString("id") != id })
        answer(f)
        return Heard.Changed(f)
    }

    // ---- What they see ----

    fun known(): List<Known> = rows("chats").map { Known(it.getString("id"), if (it.has("title")) it.getString("title") else null, if (it.has("project")) it.getString("project") else null, it.getLong("at")) }.sortedByDescending { it.at }
    private fun know(g: Guest) {
        val all = known(); val was = all.firstOrNull { it.id == g.chat }
        if (was != null && was.title == g.title && was.project == g.project && now() - was.at < 60_000) return
        keep("chats", (listOf(Known(g.chat, g.title, g.project, now())) + all.filter { it.id != g.chat }).take(30).map { JSONObject().put("id", it.id).putOpt("title", it.title).putOpt("project", it.project).put("at", it.at) })
    }
    /** Something happened in a chat of yours: tells the friends who may see that one. Of its steps only what changes. */
    fun share(kind: String, g: Guest, news: News?) {
        know(g)
        val o = JSONObject().put("k", "news").put("kind", kind).putOpt("is", news?.state).putOpt("left", news?.left).putOpt("most", news?.most).putOpt("title", g.title).putOpt("project", g.project).putOpt("costume", g.costume?.takeIf { it.length <= 10_000 })
        if (kind == "live") { if (latest[g.chat]?.toString() == o.toString()) return; latest[g.chat] = o; if (news?.state == "gone") latest.remove(g.chat) }
        for (f in all()) if (f.state == Friend.State.ON && g.chat in f.sees) send(f, g.chat, o)
    }
    /** Each friend gets another id for it, so that two of them can't tell by it that they see the same one. */
    private fun send(f: Friend, chat: String, o: JSONObject) = tell(f, JSONObject(o.toString()).put("chat", idFor(f, chat)))
    private fun idFor(f: Friend, chat: String) = Lock.hash("${f.id} $chat").take(12)
    fun show(id: String, chat: String, isSeen: Boolean) {
        val f = change(id) { it.copy(sees = if (isSeen) it.sees + chat else it.sees - chat) } ?: return
        if (f.state == Friend.State.ON) if (isSeen) latest[chat]?.let { send(f, chat, it) } else tellGone(listOf(id to chat))
    }
    /** Ends sharing at once, without the network: all of it, or what is meant. Says what there is to tell about it then. */
    @Synchronized fun cut(id: String? = null, chat: String? = null): List<Pair<String, String>> = all().filter { id == null || it.id == id }.flatMap { f ->
        val gone = f.sees.filter { chat == null || it == chat }; if (gone.isNotEmpty()) change(f.id) { it.copy(sees = it.sees - gone.toSet()) }; gone.map { f.id to it } }
    fun tellGone(all: List<Pair<String, String>>) { for ((id, chat) in all) all().firstOrNull { it.id == id && it.state == Friend.State.ON }?.let { tell(it, GONE.put("chat", idFor(it, chat)), true) } }
    fun showNothing() = tellGone(cut())
    fun pops(id: String, isOn: Boolean) { change(id) { it.copy(pops = isOn) } }

    companion object {
        private const val DAY = 24 * 3600_000L
        private val GONE get() = JSONObject().put("k", "news").put("kind", "live").put("is", "gone")
        /** What a friend said as a Clawd, or null if it makes no sense. It is from outside, so everything is looked at. */
        fun guest(h: Heard.News): Said? {
            val kind = h.o.optString("kind"); val chat = h.o.optString("chat"); val state = h.o.optString("is")
            if (kind !in Link.KINDS || !Regex("[0-9a-f]{12}").matches(chat) || (kind == "live" && state !in Link.STATES)) return null
            val costume = h.o.optString("costume").takeIf { Costume.parse(it) != null }
            return Said(kind, chat, costume, if (kind == "live") News(state, null, null) else null, "friend-${h.from.id.take(8)}-$chat", Guest.tidy(h.o.opt("project") as? String), Guest.tidy(h.o.opt("title") as? String))
        }
    }
}
