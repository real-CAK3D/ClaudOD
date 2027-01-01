package com.cak3d.claudod

import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.*

/** Keeps the line to your mailbox open and sends what friends are to see. All of it happens on one thread of its own. */
class Mail(private val friends: (Mail) -> Friends, private val onHeard: (Heard) -> Unit, private val onLine: () -> Unit = {}) {
    private val thread = ScheduledThreadPoolExecutor(1) { Thread(it, "clawdod-mail").apply { isDaemon = true } }.apply { setExecuteExistingDelayedTasksAfterShutdownPolicy(false) }
    private val http = OkHttpClient.Builder().followRedirects(false).callTimeout(12, TimeUnit.SECONDS).build()
    private val long = http.newBuilder().callTimeout(0, TimeUnit.SECONDS).readTimeout(0, TimeUnit.SECONDS).pingInterval(4, TimeUnit.MINUTES).build()
    val book: Friends = friends(this)
    private var line: WebSocket? = null
    private var tries = 0
    private var again: ScheduledFuture<*>? = null
    @Volatile var isOnline = false; private set

    fun post(relay: String, path: String, key: String, body: String): Pair<Int, JSONObject> = try {
        http.newCall(Request.Builder().url(relay + path).header("Authorization", "Bearer $key").post(body.toRequestBody("application/json".toMediaType())).build()).execute().use { r ->
            r.code to try { Json.of(r.peekBody(4096).string()) } catch (_: Exception) { JSONObject() }
        }
    } catch (_: Exception) { 0 to JSONObject() }

    /** Does something with the friends, and then says so. */
    fun <T> run(what: (Friends) -> T, then: (T?) -> Unit = {}) { try { thread.execute { then(try { what(book) } catch (_: Exception) { null }); listen() } } catch (_: RejectedExecutionException) {} }
    /** The same, for who can wait for it. */
    fun <T> ask(what: (Friends) -> T): T? = try { thread.submit(Callable { what(book).also { listen() } }).get(20, TimeUnit.SECONDS) } catch (_: Exception) { null }
    /** Anew, such as after another network. What came meanwhile is told then, so nothing is lost by it. */
    fun renew() { try { thread.execute { drop(); tries = 0; listen(); try { book.retry() } catch (_: Exception) {} } } catch (_: RejectedExecutionException) {} }
    fun close() { try { thread.execute { drop(); thread.shutdownNow() } } catch (_: RejectedExecutionException) {} }

    private fun drop() { again?.cancel(false); line?.cancel(); line = null; say(false) }
    private fun say(on: Boolean) { if (isOnline != on) { isOnline = on; onLine() } }
    private fun listen() {
        if (!book.isInUse) return drop()
        if (line != null) return
        again?.cancel(false)
        line = long.newWebSocket(Request.Builder().url("${book.relay}/listen").header("Authorization", "Bearer ${book.key}").build(), object : WebSocketListener() {
            /** On our own thread, and only while this is still the line. */
            private fun here(ws: WebSocket, what: () -> Unit) { try { thread.execute { if (ws === line) what() } } catch (_: RejectedExecutionException) {} }
            override fun onOpen(webSocket: WebSocket, response: Response) = here(webSocket) { tries = 0; say(true) }
            override fun onMessage(webSocket: WebSocket, text: String) = here(webSocket) {
                try {
                    val o = Json.of(text); val got = JSONObject().put("got", o.getLong("n")).toString()
                    // Also what makes no sense was got, or it would come again and again.
                    try { book.hear(o.getString("body"))?.let(onHeard) } finally { webSocket.send(got) }
                } catch (_: Exception) {}
            }
            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) { webSocket.close(1000, null); gone(webSocket) }
            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) = gone(webSocket)
            private fun gone(ws: WebSocket) = here(ws) { line = null; say(false); again = thread.schedule(::listen, minOf(300L, 2L shl minOf(tries++, 8)) * 1000 + (0..999).random(), TimeUnit.MILLISECONDS) }
        })
    }
}
