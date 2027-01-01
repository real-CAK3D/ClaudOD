package com.cak3d.claudod

import org.json.JSONObject
import java.io.InputStream
import java.net.*
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.TimeUnit

/** What the computer said. */
data class Said(val kind: String, val id: String, val costume: String?, val news: News? = null, val chat: String = id, val project: String? = null, val title: String? = null, val open: String? = null, val from: Computer? = null)

/** What goes on in a chat, for him on the stand: what `state` it is in, and how many tests fail and did at most, if it has a boss. */
data class News(val state: String, val left: Int?, val most: Int?)

/** The pairing code on the phone's screen: good for two minutes, for one computer, and for five tries. */
class Pairing(private val now: () -> Long = System::currentTimeMillis) {
    private var code: String? = null
    private var until = 0L
    private var tries = 0
    @Synchronized fun open(): String {
        code = "%06d".format(SecureRandom().nextInt(1_000_000)); until = now() + 120_000; tries = 0
        return code!!
    }
    @Synchronized fun close() { code = null }
    @Synchronized fun matches(given: String): Boolean {
        val right = code ?: return false
        if (now() > until || ++tries > 5) { code = null; return false }
        if (!same(right, given)) return false
        code = null
        return true
    }
}

fun same(a: String, b: String) = MessageDigest.isEqual(a.toByteArray(), b.toByteArray())
fun newToken() = ByteArray(32).also { SecureRandom().nextBytes(it) }.joinToString("") { "%02x".format(it) }

/**
 * Listens for the paired computer, on this phone's Tailscale address only, so nothing on the Wi-Fi or the mobile network can reach it.
 * Tailscale encrypts what comes, and the token says who it is from.
 */
class Link(private val pairing: Pairing, private val who: (String) -> Computer?, private val paired: (String?) -> String, private val onStand: () -> Boolean = { false },
    private val hasCloset: (Computer, String) -> Boolean = { _, _ -> true }, private val closet: (Computer, JSONObject) -> Boolean = { _, _ -> false },
    private val relay: (String) -> Boolean = { false }, private val said: (Said) -> Unit) {
    @Volatile private var socket: ServerSocket? = null
    val address: String? get() = socket?.takeIf { !it.isClosed }?.inetAddress?.hostAddress

    @Synchronized fun open(at: InetAddress?) {
        if (at != null && address == at.hostAddress) return
        close()
        if (at == null) return
        val s = ServerSocket()
        try { s.reuseAddress = true; s.bind(InetSocketAddress(at, PORT), 8) } catch (_: Exception) { s.close(); return }
        socket = s
        Thread({ while (!s.isClosed) try { s.accept().use(::serve) } catch (_: Exception) { if (!s.isClosed) TimeUnit.MILLISECONDS.sleep(50) } }, "clawdod-link").apply { isDaemon = true }.start()
    }
    @Synchronized fun close() { socket?.close(); socket = null }

    private fun serve(s: Socket) {
        s.soTimeout = 4000
        val (status, body) = answer(Hurried(s.getInputStream()))
        val bytes = body.toByteArray()
        s.getOutputStream().apply {
            write("HTTP/1.1 $status\r\nContent-Type: application/json\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
            write(bytes); flush()
        }
    }

    /** Nobody gets to hold up the others by sending a letter now and then. */
    private class Hurried(from: InputStream) : java.io.FilterInputStream(from) {
        private val until = System.nanoTime() + TimeUnit.SECONDS.toNanos(8)
        private fun look() { if (System.nanoTime() > until) throw SocketTimeoutException() }
        override fun read(): Int { look(); return super.read() }
        override fun read(b: ByteArray, off: Int, len: Int): Int { look(); return super.read(b, off, len) }
    }

    internal fun answer(input: InputStream): Pair<String, String> {
        val bad = "400 Bad Request" to "{}"
        val head = StringBuilder()
        while (!head.endsWith("\r\n\r\n")) {
            val b = input.read()
            if (b < 0 || head.length > 4096) return bad
            head.append(b.toChar())
        }
        val lines = head.trim().split("\r\n")
        val path = lines[0].split(" ").let { if (it.size == 3 && it[0] == "POST") it[1] else return bad }
        val headers = lines.drop(1).associate { it.substringBefore(":").trim().lowercase() to it.substringAfter(":", "").trim() }
        // A web page can't send this without asking first, and nobody answers such a question here.
        if (headers["content-type"] != "application/json") return bad
        val long = headers["content-length"]?.toIntOrNull()?.takeIf { it in 2..(if (path == "/closet") 400_000 else 20_000) } ?: return bad
        // Who it is comes before what is said.
        val from = if (path == "/pair") null else who(headers["authorization"] ?: "") ?: return "401 Unauthorized" to "{}"
        val bytes = ByteArray(long)
        var got = 0
        while (got < long) { val n = input.read(bytes, got, long - got); if (n < 0) return bad; got += n }
        val o = try { Json.of(String(bytes)) } catch (_: Exception) { return bad }
        if (path == "/pair") {
            if (!pairing.matches(o.optString("code"))) return "403 Forbidden" to "{}"
            return "200 OK" to JSONObject().put("token", paired(Guest.tidy(o.opt("pc") as? String)?.take(40))).toString()
        }
        if (path == "/closet" && from != null) return if (closet(from, o)) "200 OK" to "{}" else bad
        if (path == "/relay") return "200 OK" to "{\"in\":${relay(o.optString("url"))}}"
        if (path != "/say") return "404 Not Found" to "{}"
        val kind = o.optString("kind"); val id = o.optString("id")
        if (kind !in KINDS || !Regex("[0-9a-f]{1,64}").matches(id)) return bad
        val news = if (kind != "live") null else {
            val state = o.optString("is")
            if (state !in STATES) return bad
            val (left, most) = listOf("left", "most").map { if (o.has(it)) o.optInt(it, -1) else null }
            if (left != null && (most == null || left !in 0..99_999 || most !in maxOf(1, left)..99_999)) return bad
            News(state, left, most.takeIf { left != null })
        }
        val (chat, project, title) = listOf("chat", "project", "title").map { Guest.tidy(o.opt(it) as? String) }
        said(Said(kind, id, o.optJSONObject("costume")?.toString(), news, chat ?: id, project, title, (o.opt("open") as? String)?.takeIf { Regex("session_\\w{8,80}").matches(it) },
            Guest.tidy(o.opt("pc") as? String)?.take(40)?.let { from?.copy(name = it) } ?: from))
        val mark = Guest.tidy(o.opt("closet") as? String); val isFull = mark == null || from == null || hasCloset(from, mark)
        // So that the computer needn't tell of every step while nobody sees him.
        return "200 OK" to "{\"ok\":true,\"stand\":${onStand()},\"closet\":$isFull,\"app\":\"${BuildConfig.VERSION_NAME}\"}"
    }

    companion object {
        const val PORT = 47621
        val KINDS = setOf("need", "done", "fail", "clear", "hello", "live")
        val STATES = setOf("work", "ask", "done", "fail", "rest", "gone")
        /** This phone's address in the tailnet. Mobile networks use the same numbers, so it has to be on the VPN's interface. */
        fun tailscale(): InetAddress? {
            if (BuildConfig.ON_LOOPBACK) return InetAddress.getByName("127.0.0.1")
            return try {
                NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && it.name.startsWith("tun") }
                    .flatMap { it.inetAddresses.asSequence() }.firstOrNull { it is Inet4Address && isTailnet(it.address) }
            } catch (_: Exception) { null }
        }
        fun isTailnet(a: ByteArray) = a[0] == 100.toByte() && (a[1].toInt() and 0xC0) == 64
    }
}
