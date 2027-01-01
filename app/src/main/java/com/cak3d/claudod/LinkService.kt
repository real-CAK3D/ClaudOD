package com.cak3d.claudod

import android.app.*
import android.content.*
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.hardware.*
import android.media.AudioManager
import android.net.*
import android.os.*
import android.provider.Settings
import android.view.*

/** Hears from the computer, and sends Clawd out when it is time. Everything but the listening happens on the main thread. */
class LinkService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val pester = Pester()
    /** What goes on in all chats, and whether any of them needs an answer. */
    val crowd = Crowd()
    val isNeeded get() = pester.waiting
    private lateinit var prefs: Prefs
    private lateinit var computers: Computers
    lateinit var closet: Closet; private set
    /** One until his next visit, and one for a moment. With only one, the moment would end the other. */
    private lateinit var wake: PowerManager.WakeLock
    private lateinit var brief: PowerManager.WakeLock
    private lateinit var link: Link
    lateinit var mail: Mail; private set
    /** What goes on in the chats of friends. */
    val theirs = Crowd()
    private val party = Party()
    private var overlay: ClawdView? = null
    private var lockTries = 0

    private val network = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(n: Network) = rebind()
        override fun onLost(n: Network) = rebind()
        override fun onLinkPropertiesChanged(n: Network, p: LinkProperties) = rebind()
    }
    /** The line to the mailbox doesn't live through a change of network. */
    private val way = object : ConnectivityManager.NetworkCallback() { override fun onAvailable(n: Network) = mail.renew() }
    private fun rebind() { handler.removeCallbacks(bind); handler.postDelayed(bind, 500) }
    private val bind = Runnable { link.open(Link.tailscale()); changed() }

    override fun onCreate() {
        super.onCreate()
        current = this
        prefs = Prefs(this); computers = Computers(this); closet = Closet(this)
        wake = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "clawdod:visit").apply { setReferenceCounted(false) }
        brief = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "clawdod:news").apply { setReferenceCounted(false) }
        getSystemService(NotificationManager::class.java).apply {
            createNotificationChannel(NotificationChannel("deck", "Clawd on deck", NotificationManager.IMPORTANCE_LOW).apply { description = "What Claude is at, with his icon at the top of the screen"; setShowBadge(false) })
            createNotificationChannel(NotificationChannel("need", "News in the list", NotificationManager.IMPORTANCE_LOW))
            // He knocks himself, so this one makes no sound of its own.
            createNotificationChannel(NotificationChannel("pop", "News that pops up", NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null); enableVibration(false) })
        }
        // The system may start this again at a moment when it doesn't allow that. The app does it the next time it is opened.
        try { startForeground(1, deck(Status.of(emptyList(), emptyList(), 0, isQuiet)), ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE) } catch (_: IllegalStateException) { stopSelf() }
        // The one of earlier versions, without an icon.
        getSystemService(NotificationManager::class.java).deleteNotificationChannel("link")
        registerReceiver(screen, IntentFilter().apply { addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT) })
        mail = Mail({ m -> Friends(this, post = m::post) }, { h -> brief.acquire(15_000); handler.post { hear(h) } }) { handler.post { onFriends?.invoke() } }
        link = Link(pairing, computers::by, { name -> computers.add(name).token.also { handler.post(::changed) } }, { StandActivity.isOpen }, { from, mark -> closet.has(from.id, mark) }, { from, all -> closet.fill(from.id, all) }, { url -> (mail.ask { it.settle(url) } == true).also { handler.post { onFriends?.invoke() } } }, { said ->
            if (said.kind != "live") brief.acquire(15_000)
            handler.post { hear(said) }
        })
        getSystemService(ConnectivityManager::class.java).registerNetworkCallback(
            NetworkRequest.Builder().removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN).build(), network)
        getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(way)
        rebind(); nextLook(); status()
    }

    override fun onStartCommand(i: Intent?, f: Int, id: Int): Int {
        if (!prefs.isOn) stopSelf() else if (i?.action == DUE) { brief.acquire(15_000); visit() } else if (i?.action == LOOK) { brief.acquire(15_000); mail.renew(); nextLook() }
        else if (i?.action == QUIET) { prefs.quietUntil = if (isQuiet) 0 else System.currentTimeMillis() + HOUR; hideOverlay(); status(true) }
        else if (i?.action == SWIPED) i.getStringExtra("chat")?.let(::touched)
        return START_STICKY
    }

    override fun onDestroy() {
        getSystemService(ConnectivityManager::class.java).apply { unregisterNetworkCallback(network); unregisterNetworkCallback(way) }
        getSystemService(AlarmManager::class.java).cancel(lookLater()); mail.close()
        unregisterReceiver(screen); handler.removeCallbacksAndMessages(null)
        alarm(null); hideOverlay(); link.close(); getSystemService(NotificationManager::class.java).apply { cancel(2); cancel(3); for (chat in posted.keys) cancel(chat, NEWS) }
        if (wake.isHeld) wake.release(); if (brief.isHeld) brief.release()
        current = null
        super.onDestroy()
    }
    override fun onBind(i: Intent?): IBinder? = null

    val address get() = link.address

    // ---- What he hears ----

    internal fun hear(s: Said) {
        val now = System.currentTimeMillis()
        pester.isPest = prefs.isPest
        s.from?.name?.let { computers.named(s.from.id, it) }
        // With only one computer there is no need to say which.
        val computer = if (computers.all().size > 1) s.from?.called else null
        fun guest(scene: Scene) = Guest(s.chat, scene, s.costume, s.project, s.title, s.open, computer)
        if (s.kind != "hello") guest(Scene.DONE).let { g -> val dressed = g.copy(costume = closet.worn(g)); mail.run({ it.share(s.kind, dressed, s.news) }) }
        when (s.kind) {
            // The computer repeats it now and then, in case this was not running.
            "need" -> if (!pester.has(s.id)) { party.forget(s.chat); hushed.remove(s.chat); pester.need(s.id, guest(Scene.NEED), now); note(); schedule() }
            "clear" -> {
                pester.answered(s.id); if (pester.guests.none { it.chat == s.chat }) missed.remove(s.chat); note(); schedule()
                StandActivity.current?.look()
                // He is only seen to be glad if he was there anyway, and that chat asks nothing else.
                if (pester.guests.none { it.chat == s.chat }) { overlay?.thanks(s.chat); PeekActivity.current?.view?.thanks(s.chat) }
            }
            "live" -> {
                crowd.hear(s.id, s.news ?: return, s.costume, now, guest(Scene.DONE))
                if (s.news.state in listOf("done", "fail", "rest", "gone") && pester.settled(s.chat)) { missed.remove(s.chat); note(); schedule() }
                if (s.news.state == "work" || s.news.state == "gone") { party.forget(s.chat); note() }
                status(); StandActivity.current?.look()
            }
            "done", "fail" -> if (prefs.showsDone) {
                hushed.remove(s.chat); party.finish(guest(if (s.kind == "done") Scene.DONE else Scene.FAIL), now); note()
                // Who waits comes along, without a knock: that has its own times.
                val all = party.guests(pester.guests, now)
                if (isBadMoment()) miss(all) else show(all, calm = true, quiet = true)
            }
        }
    }

    /** While the phone sleeps, a mobile network drops a quiet line without a word. So it is opened anew now and then, which also brings what was missed. */
    private fun lookLater() = PendingIntent.getForegroundService(this, 3, Intent(this, LinkService::class.java).setAction(LOOK), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    private fun nextLook() = getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + 15 * 60_000, lookLater())

    /** From a friend. He comes by once for that, and never as a pest. */
    internal fun hear(h: Heard) {
        val now = System.currentTimeMillis()
        if (h is Heard.Changed) h.asks?.let(::asksYou)
        if (h is Heard.News) {
            val s = Friends.guest(h) ?: return
            fun guest(scene: Scene) = Guest(s.chat, scene, s.costume, s.project, s.title, null, h.from.name, h.from.id)
            val news = s.news ?: News(when (s.kind) { "need" -> "ask"; "clear" -> "work"; else -> s.kind }, null, null)
            theirs.hear(s.chat, news, s.costume, now, guest(Scene.DONE))
            val scene = when (s.kind) { "need" -> Scene.NEED; "done" -> Scene.DONE; "fail" -> Scene.FAIL; else -> null }
            if (scene == null) { if (news.state == "work" || news.state == "gone") { party.forget(s.chat); missed.remove(s.chat); note() } }
            else if (h.from.pops) { hushed.remove(s.chat); party.finish(guest(scene), now); note(); val all = party.guests(pester.guests, now); if (isBadMoment()) miss(all) else show(all, calm = true, quiet = true) }
        }
        onFriends?.invoke()
    }
    private fun asksYou(f: Friend) {
        val open = PendingIntent.getActivity(this, 4, Intent(this, FriendsActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        getSystemService(NotificationManager::class.java).notify(3, Notification.Builder(this, "need").setSmallIcon(R.drawable.ic_note).setContentTitle("${f.name} accepted your invitation").setContentText("Say yes to see each other’s Clawds").setContentIntent(open).setAutoCancel(true).build())
    }

    /** Also what the buttons in the app do. */
    fun show(guests: List<Guest>, calm: Boolean = false, quiet: Boolean = false) { lockTries = 0; whenClear { if (it) present(guests, calm, quiet) else miss(guests) } }

    // ---- When he comes by ----

    private val dueNow = Runnable { visit() }
    private fun schedule() {
        handler.removeCallbacks(dueNow); alarm(null)
        val wait = (pester.due ?: return) - System.currentTimeMillis()
        // Soon: stay awake for it. Later: let the phone sleep and be woken.
        if (wait < 3 * 60_000) { wake.acquire(maxOf(0, wait) + 15_000); handler.postDelayed(dueNow, maxOf(0, wait)) } else alarm(pester.due)
    }
    private fun alarm(at: Long?) {
        val am = getSystemService(AlarmManager::class.java)
        val p = PendingIntent.getForegroundService(this, 1, Intent(this, LinkService::class.java).setAction(DUE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        // A minute more or less doesn't matter here, so there is no need for the permission for exact alarms.
        if (at == null) am.cancel(p) else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, p)
    }

    private fun visit() {
        val now = System.currentTimeMillis()
        pester.forgetOld(now)
        note()
        if (!pester.waiting) return
        if ((pester.due ?: return) > now + 500) return schedule()
        if (isBadMoment()) { pester.later(now, if (inCall()) 60_000 else 10 * 60_000); return schedule() }
        val calm = pester.tookTheHint
        pester.came(now); schedule()
        lockTries = 0
        whenClear { clear -> if (clear) present(party.guests(pester.guests, now), calm, false) else { buzz(); miss(pester.guests) } }
    }

    private fun inCall() = getSystemService(AudioManager::class.java).mode != AudioManager.MODE_NORMAL
    private val isQuiet get() = System.currentTimeMillis() < prefs.quietUntil
    private fun isBadMoment() = isQuiet || inCall() || getSystemService(NotificationManager::class.java).currentInterruptionFilter.let {
        it != NotificationManager.INTERRUPTION_FILTER_ALL && it != NotificationManager.INTERRUPTION_FILTER_UNKNOWN }

    /** Whether anything covers the screen, such as a pocket. There is no point in lighting that up. */
    private fun whenClear(then: (Boolean) -> Unit) {
        val sm = getSystemService(SensorManager::class.java)
        val near = sm.getDefaultSensor(Sensor.TYPE_PROXIMITY)
        if (near == null || getSystemService(PowerManager::class.java).isInteractive) return then(true)
        var isSettled = false
        lateinit var ear: SensorEventListener
        fun settle(clear: Boolean) { if (isSettled) return; isSettled = true; sm.unregisterListener(ear); then(clear) }
        ear = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) = settle(e.values[0] >= minOf(near.maximumRange, 5f))
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        sm.registerListener(ear, near, SensorManager.SENSOR_DELAY_FASTEST, handler)
        handler.postDelayed({ settle(true) }, 600)
    }

    // ---- Where he is seen ----

    private fun present(all: List<Guest>, calm: Boolean, quiet: Boolean) {
        if (!Settings.canDrawOverlays(this) || all.isEmpty()) return
        val guests = all.map { if (it.friend != null) it else it.copy(costume = closet.worn(it)) }
        val km = getSystemService(KeyguardManager::class.java)
        val isLit = getSystemService(PowerManager::class.java).isInteractive
        // On the stand he is there already.
        StandActivity.current?.let { val one = guests.firstOrNull { g -> g.friend == null } ?: return; it.show(one.scene, one.costume); if (!quiet && one.scene == Scene.NEED) buzz(); return }
        // Who is there already goes on, and the others join him.
        if (isLit && (overlay ?: PeekActivity.current?.view)?.join(guests, quiet) == true) return
        if (isLit && !km.isKeyguardLocked) return overApps(guests, calm, quiet)
        // Lighting the screen before the lock has closed would leave the phone unlocked, so wait for it.
        if (!isLit && km.isDeviceSecure && !km.isDeviceLocked && !km.isKeyguardLocked) {
            if (++lockTries >= 30) { if (!quiet) buzz(); miss(guests) } else handler.postDelayed({ if (guests.any { it.scene != Scene.NEED || it.friend != null } || pester.waiting) present(guests, calm, quiet) }, 500)
            return
        }
        miss(guests)
        startActivity(Intent(this, PeekActivity::class.java).putExtra("guests", Guest.pack(guests)).putExtra("calm", calm).putExtra("quiet", quiet)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION))
    }

    private fun overApps(guests: List<Guest>, calm: Boolean, quiet: Boolean) {
        hideOverlay()
        val view = ClawdView(this, guests, words = true, isCalm = calm, most = prefs.corner.pixel)
        view.isQuiet = quiet
        view.onKnock = ::buzz
        view.onOver = ::hideOverlay
        view.onTapped = { hideOverlay(); touched(it.chat); openGuest(this, it) }
        view.onHeld = { hideOverlay(); holdGuest(this, it) }
        view.onElsewhere = { hideOverlay(); seen() }
        view.onFlicked = { hideOverlay(); flicked() }
        val at = WindowManager.LayoutParams(0, 0, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT)
        fun size() = view.cornerSize().let { (w, h) -> at.width = w; at.height = h }
        size()
        at.gravity = Gravity.BOTTOM or Gravity.END
        at.x = (10 * resources.displayMetrics.density).toInt()
        val wm = getSystemService(WindowManager::class.java)
        view.onGrown = { size(); try { wm.updateViewLayout(view, at) } catch (_: Exception) {} }
        try { wm.addView(view, at); overlay = view } catch (_: Exception) { overlay = null }
    }
    internal val corner: ClawdView? get() = overlay
    internal fun hideOverlay() { overlay?.let { try { getSystemService(WindowManager::class.java).removeView(it) } catch (_: Exception) {} }; overlay = null }

    fun flicked() { pester.flicked(System.currentTimeMillis()); schedule(); seen() }
    /** Somebody was there, so who is done needn't come along again. The notifications stay until they are looked at. */
    fun seen() { party.seen(); missed.clear() }
    /** This chat was looked at, or its notification was swiped away. */
    fun touched(chat: String) { party.forget(chat); missed.remove(chat); if (pester.guests.any { it.chat == chat }) hushed += chat; note() }

    // ---- Once more, when the phone is opened ----

    /** Who came by while the phone was locked, or couldn't. */
    private val missed = LinkedHashSet<String>()
    private fun miss(guests: List<Guest>) { if (getSystemService(KeyguardManager::class.java).isKeyguardLocked || !getSystemService(PowerManager::class.java).isInteractive) missed += guests.map { it.chat } }
    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_ON) status(true)
            if (i.action == Intent.ACTION_USER_PRESENT) { PeekActivity.current?.makeWay(); handler.postDelayed(again, 900) }
        }
    }
    private val again = Runnable { greet() }
    internal fun greet() {
        val all = party.news(pester.guests, System.currentTimeMillis()).filter { it.chat in missed }
        missed.clear()
        if (all.isNotEmpty() && !isBadMoment()) present(all, calm = true, quiet = true)
    }

    fun buzz() {
        if (!prefs.buzzes) return
        getSystemService(VibratorManager::class.java).defaultVibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 45, 200, 45, 200, 45), -1),
            VibrationAttributes.createForUsage(VibrationAttributes.USAGE_NOTIFICATION))
    }

    // ---- The notifications ----

    /** What is in the list now, and the chats that somebody looked at while they still wait. */
    private val posted = HashMap<String, Pair<Guest, String>>()
    private val hushed = HashSet<String>()
    /** One for everyone with news, which leads to that chat. */
    private fun note() {
        val nm = getSystemService(NotificationManager::class.java)
        hushed.retainAll(pester.guests.map { it.chat }.toSet())
        val all = party.news(pester.guests, System.currentTimeMillis()).filter { it.chat !in hushed }.map { g -> if (g.friend != null) g else g.copy(costume = closet.worn(g)) }.map { if (prefs.showsWords) it else it.copy(project = null, title = null) }
        for (chat in posted.keys - all.map { it.chat }.toSet()) { nm.cancel(chat, NEWS); posted.remove(chat) }
        val channel = if (prefs.pops && !isBadMoment()) "pop" else "need"
        for (g in all) {
            val was = posted[g.chat]
            if (was?.first == g) continue
            // Anew if it is other news, or it wouldn't pop up again.
            if (was != null && was.first.scene != g.scene) nm.cancel(g.chat, NEWS)
            posted[g.chat] = g to channel
            val id = g.chat.hashCode()
            val b = Notification.Builder(this, channel).setSmallIcon(R.drawable.ic_note).setColor(Costume.CLAY).setLargeIcon(Figure(Costume.parse(g.costume) ?: Costume.NONE).picture(192))
                .setContentTitle(g.says).setContentText(g.place.takeIf { g.title != null } ?: if (g.scene == Scene.NEED && g.friend == null) "Something is waiting for your answer" else null)
                .setContentIntent(PendingIntent.getActivity(this, id, OpenActivity.intent(this, g), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setDeleteIntent(PendingIntent.getForegroundService(this, id, Intent(this, LinkService::class.java).setAction(SWIPED).setData(Uri.fromParts("chat", g.chat, null)).putExtra("chat", g.chat), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
                .setVisibility(Notification.VISIBILITY_PUBLIC).setAutoCancel(true).setOnlyAlertOnce(true).setGroup("news").setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setSortKey(if (g.scene == Scene.NEED) "a" else "b")
            nm.notify(g.chat, NEWS, b.build())
        }
        // What holds them together. It stays as long as there is one, as Android takes the last one away along with it. A tap on all of them leads to the first.
        if (all.isNotEmpty()) nm.notify(2, Notification.Builder(this, "need").setSmallIcon(R.drawable.ic_note).setColor(Costume.CLAY).setContentTitle(if (all.size == 1) all[0].says else "News from ${all.size} chats").setContentIntent(PendingIntent.getActivity(this, all[0].chat.hashCode(), OpenActivity.intent(this, all[0]), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)).setContentText(all.joinToString(", ") { it.says })
            .setVisibility(Notification.VISIBILITY_PUBLIC).setGroup("news").setGroupSummary(true).setGroupAlertBehavior(Notification.GROUP_ALERT_CHILDREN).setOnlyAlertOnce(true).build()) else nm.cancel(2)
        status()
    }

    /** The one that is always there: what Claude is at, in the words Claude has for it. */
    private var turn = (0..999).random()
    private var said: Any? = null
    private val nextWord = Runnable { turn++; status(true) }
    private fun status(isNew: Boolean = false) {
        val now = System.currentTimeMillis(); val chats = crowd.all(now, Int.MAX_VALUE)
        fun name(g: Guest?) = if (prefs.showsWords) g?.name else null
        val waits = (pester.guests.map { it.chat to name(it) } + chats.filter { it.state == "ask" }.map { (it.guest?.chat ?: it.id) to name(it.guest) }).distinctBy { it.first }.map { it.second }
        val works = chats.filter { it.state == "work" }.map { name(it.guest) }
        handler.removeCallbacks(nextWord)
        // Nobody reads it while the screen is off.
        if ((works.isNotEmpty() || isQuiet) && getSystemService(PowerManager::class.java).isInteractive) handler.postDelayed(nextWord, 12_000)
        val key = listOf(waits, works, isQuiet); if (key == said && !isNew) return
        said = key
        getSystemService(NotificationManager::class.java).notify(1, deck(Status.of(waits, works, turn, isQuiet)))
    }
    private fun deck(s: Status): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val quiet = PendingIntent.getForegroundService(this, 5, Intent(this, LinkService::class.java).setAction(QUIET), PendingIntent.FLAG_IMMUTABLE)
        val b = Notification.Builder(this, "deck").setSmallIcon(R.drawable.ic_note).setColor(Costume.CLAY).setContentTitle(s.title).setContentText(s.text).setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true).setShowWhen(false)
            .setVisibility(Notification.VISIBILITY_PUBLIC).setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(Notification.Action.Builder(null, if (isQuiet) "Wake Clawd" else "Quiet for an hour", quiet).build())
        // Newer phones can show a small one beside the clock. They decide whether they do.
        if (Build.VERSION.SDK_INT >= 36 && s.chip != null) { b.setShortCriticalText(s.chip); b.addExtras(Bundle().apply { putBoolean("android.requestPromotedOngoing", true) }) }
        return b.build()
    }

    companion object {
        private const val DUE = "com.cak3d.claudod.DUE"
        private const val LOOK = "com.cak3d.claudod.LOOK"
        private const val QUIET = "com.cak3d.claudod.QUIET"
        private const val SWIPED = "com.cak3d.claudod.SWIPED"
        const val NEWS = 10
        private const val HOUR = 3600_000L
        /** The screen with the friends, while it is there. */
        var onFriends: (() -> Unit)? = null
        val pairing = Pairing()
        var current: LinkService? = null; private set
        /** The app's own screen, while it is there. */
        var onChanged: (() -> Unit)? = null
        private fun changed() { onChanged?.invoke() }

        fun sync(c: Context) { val i = Intent(c, LinkService::class.java); if (Prefs(c).isOn) c.startForegroundService(i) else c.stopService(i) }
        /** The Claude app, at that chat if it is known where that is. These links are in Anthropic's help: "Open the Claude mobile app with a link". */
        fun claude(c: Context, chat: String? = null): Intent? {
            if (chat != null) for (link in listOf("claude://code/$chat", "https://claude.ai/code/$chat")) {
                val i = Intent(Intent.ACTION_VIEW, Uri.parse(link)).setPackage(CLAUDE)
                if (i.resolveActivity(c.packageManager) != null) return i
            }
            return c.packageManager.getLaunchIntentForPackage(CLAUDE)
        }
        /** A friend's chat is on their account, so there is only their Clawd to see. */
        fun openGuest(c: Context, g: Guest) = if (g.friend != null) friends(c) else openClaude(c, g.open)
        fun holdGuest(c: Context, g: Guest) = if (g.friend != null) friends(c) else c.startActivity(CostumeActivity.intent(c, g))
        private fun friends(c: Context) = c.startActivity(Intent(c, FriendsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        private const val CLAUDE = "com.anthropic.claude"
        fun openClaude(c: Context, chat: String? = null) {
            val at = claude(c, chat) ?: Intent(c, MainActivity::class.java)
            try { c.startActivity(at.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) { c.startActivity((claude(c) ?: Intent(c, MainActivity::class.java)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        }
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { if (Prefs(c).isOn) LinkService.sync(c) }
}
