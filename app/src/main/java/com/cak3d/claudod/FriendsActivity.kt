package com.cak3d.claudod

import android.app.Activity
import android.app.AlertDialog
import android.content.*
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputFilter
import android.view.*
import android.widget.*

/** Your friends: who they are, what each may see, and their Clawds. A link to here only asks. Nothing happens until you press something. */
class FriendsActivity : Activity() {
    private lateinit var list: LinearLayout
    private lateinit var scroll: ScrollView
    private var invited: Invitation? = null
    private var link: String? = null
    private var isBusy = false
    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()
    private val service get() = LinkService.current

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(12), dp(20), dp(32)) }
        scroll = ScrollView(this).apply {
            setBackgroundColor(BACK); clipToPadding = false; addView(list)
            setOnApplyWindowInsetsListener { v, i -> i.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()).let { v.setPadding(it.left, it.top, it.right, it.bottom) }; i }
        }
        setContentView(scroll)
        window.insetsController?.setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
        // Opened anew, such as by folding, it goes on with what was asked, and not with what was answered.
        if (b == null) open(intent) else b.getString("link")?.let(::read)
    }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); open(i) }
    override fun onSaveInstanceState(b: Bundle) { super.onSaveInstanceState(b); if (invited != null) b.putString("link", link) }
    private fun open(i: Intent) { i.data?.fragment?.let(::read) }
    private fun read(link: String) { this.link = link; invited = reader(this).read(link); if (invited == null) say("That is no invitation, or not all of it") }
    override fun onResume() {
        super.onResume(); if (Prefs(this).isOn) LinkService.sync(this)
        LinkService.onFriends = ::fill; fill(); scroll.postDelayed({ service?.mail?.run(Friends::greet) { runOnUiThread(::fill) } }, 600)
    }
    override fun onPause() { super.onPause(); LinkService.onFriends = null }

    private fun say(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
    /** Does it on the other thread, and shows how things are then. */
    private fun act(oops: String?, what: (Friends) -> Boolean, then: () -> Unit = {}) {
        val mail = service?.mail ?: return say("Turn Clawd on in the app first")
        isBusy = true; fill()
        mail.run(what) { ok -> runOnUiThread { isBusy = false; if (ok == true) then() else if (oops != null) say(oops); fill() } }
    }

    internal fun fill() {
        // Not while somebody types.
        if (list.findFocus() is EditText) return
        val at = scroll.scrollY; list.removeAllViews()
        val book = service?.mail?.book ?: reader(this)
        words("Friends", 28f, PAPER)
        if (service == null) words("Clawd is off. Turn him on in the app, or nobody hears anything.", 15f, GOLD)
        if (isBusy) words("One moment…", 15f, GOLD)

        invited?.let { i ->
            section("${i.name} invites you")
            words("You would see each other’s Clawds, but only those that each of you picks. ${i.name} gets your name from below.", 15f, PAPER)
            button("Accept") {
                if (book.name == null) say("First write what friends call you") else act("That didn’t work. An invitation is good for one person and one day.", { it.accept(i) }) { invited = null }
            }
            button("No, thanks") { invited = null; fill() }
        }

        section("What friends call you")
        list.addView(EditText(this).apply {
            setText(book.name ?: ""); hint = "Your name"; textSize = 17f; setTextColor(PAPER); setHintTextColor(SOFT); isSingleLine = true; filters = arrayOf(InputFilter.LengthFilter(24)); minHeight = dp(48)
            imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            fun keep() { book.name = text.toString() }
            setOnFocusChangeListener { _, has -> if (!has) keep() }
            setOnEditorActionListener { v, _, _ -> keep(); v.clearFocus(); getSystemService(android.view.inputmethod.InputMethodManager::class.java).hideSoftInputFromWindow(v.windowToken, 0); fill(); true }
        })

        val all = book.all()
        for (f in all) friend(book, f)

        section(if (all.isEmpty()) "Invite someone" else "More friends")
        if (book.relay == null) words("To invite someone, a relay has to be online: it takes the messages from phone to phone. The guide tells how, and it is free. If a friend invites you, you need nothing.", 14f, SOFT)
        else {
            words("The link is good for one person and one day. Send it only to them.", 14f, SOFT)
            button("Invite a friend") {
                var link: String? = null
                if (book.name == null) say("First write what friends call you") else act("The relay can’t be reached just now", { link = it.invite(); link != null }) {
                    startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "Let’s see each other’s Clawds in ClawdOD: $link"), "Invite a friend"))
                }
            }
        }
        button("Paste an invitation") { val s = getSystemService(ClipboardManager::class.java).primaryClip?.getItemAt(0)?.coerceToText(this)?.toString(); if (s == null) say("Nothing was copied") else read(s.trim().split(Regex("\\s+")).last()); fill() }
        if (all.any { it.sees.isNotEmpty() }) { button("Stop all sharing") { val gone = book.cut(); act(null, { it.tellGone(gone); true }) }; words("Nobody sees any of your chats then. You stay friends.", 13f, SOFT) }
        scroll.post { scroll.scrollTo(0, at) }
    }

    private fun friend(book: Friends, f: Friend) {
        section((if (f.state == Friend.State.ON) if (book.isThere(f)) "● " else "○ " else "") + f.name, if (f.state == Friend.State.ON && book.isThere(f)) MINT else CLAY)
        val code = f.code.chunked(3).joinToString(" ")
        when (f.state) {
            Friend.State.ASKS -> {
                words("${f.name} accepted your invitation.", 16f, PAPER); words(code, 34f, PAPER)
                words("Call them, or ask them in person, which number they see. If it is the same one, it is really them, and nobody is in between.", 14f, SOFT)
                button("It is the same: be friends") { act(null, { it.admit(f.id); true }) }; button("No") { act(null, { it.remove(f.id); true }) }
            }
            Friend.State.ASKED -> { if (f.code.isEmpty()) words("Waiting for ${f.name}’s phone. The number to compare comes here as soon as it answers.", 15f, SOFT) else { words(code, 34f, PAPER); words("${f.name} has to say yes now, and will ask you for this number. If theirs is another one, take it back: somebody may be in between.", 14f, SOFT) }; button("Take it back") { act(null, { it.remove(f.id); true }) } }
            Friend.State.ON -> {
                words(if (book.isThere(f)) "There now" else "Not there just now", 14f, if (book.isThere(f)) MINT else SOFT)
                val theirs = service?.theirs?.all(System.currentTimeMillis()).orEmpty().filter { it.guest?.friend == f.id }
                if (theirs.isEmpty()) words("Nothing of theirs to see yet.", 14f, SOFT)
                for (some in theirs.chunked(3)) list.addView(LinearLayout(this).apply { for (c in some) addView(clawd(c, f), LinearLayout.LayoutParams(0, -2, 1f).apply { setMargins(dp(4), dp(4), dp(4), dp(4)) }); repeat(3 - some.size) { addView(View(context), LinearLayout.LayoutParams(0, 1, 1f)) } })
                toggle("${f.name}’s Clawds come up on this phone", f.pops) { on -> act(null, { it.pops(f.id, on); true }) }
                words("What ${f.name} sees of yours", 16f, CLAY)
                val mine = book.known()
                if (mine.isEmpty()) words("Your chats are here as soon as your computer tells of them.", 14f, SOFT)
                for (c in mine.sortedByDescending { it.id in f.sees }.take(15)) toggle(listOfNotNull(c.called, c.project?.takeIf { c.title != null }).joinToString(" · "), c.id in f.sees) { on -> if (on) act(null, { it.show(f.id, c.id, true); true }) else { val gone = book.cut(f.id, c.id); act(null, { it.tellGone(gone); true }) } }
                words("Of those: the names of the chat and the project, his costume, and whether he works, waits or is done. Nothing of what is written.", 13f, SOFT)
                button("Remove ${f.name}") { AlertDialog.Builder(this).setMessage("Remove ${f.name}? You won’t see each other’s Clawds any more.").setPositiveButton("Remove") { _, _ -> book.cut(f.id); act(null, { it.remove(f.id); true }) }.setNegativeButton("Keep", null).show() }
            }
        }
    }
    private fun clawd(c: Chat, f: Friend) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; background = card()
        addView(CostumeActivity.Look(context, Costume.parse(c.costume) ?: Costume.NONE), LinearLayout.LayoutParams(-1, dp(92)))
        for ((s, color) in listOf((c.name ?: "A chat") to PAPER, when (c.state) { "work" -> "works"; "ask" -> "needs ${f.name}"; "done" -> "is done"; "fail" -> "had a problem"; else -> "rests" } to SOFT))
            addView(TextView(context).apply { text = s; textSize = 12f; setTextColor(color); gravity = Gravity.CENTER; maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END; setPadding(dp(4), 0, dp(4), dp(6)) })
    }

    private fun card() = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(CARD) }
    private fun words(s: String, size: Float, color: Int) = list.addView(TextView(this).apply { text = s; textSize = size; setTextColor(color); setPadding(0, dp(4), 0, dp(4)) })
    private fun section(s: String, color: Int = CLAY) = list.addView(TextView(this).apply { text = s; textSize = 20f; setTextColor(color); setPadding(0, dp(26), 0, dp(4)); isAccessibilityHeading = true })
    private fun button(s: String, press: () -> Unit) = list.addView(Button(this).apply { text = s; isAllCaps = false; textSize = 15f; setTextColor(PAPER); minHeight = dp(48); background = card(); isEnabled = !isBusy; setOnClickListener { list.findFocus()?.clearFocus(); press() } }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) })
    private fun toggle(name: String, isOn: Boolean, change: (Boolean) -> Unit) = list.addView(Switch(this).apply { text = name; textSize = 15f; setTextColor(PAPER); isChecked = isOn; minHeight = dp(48); isEnabled = !isBusy; setOnCheckedChangeListener { _, on -> change(on) } }, LinearLayout.LayoutParams(-1, -2))

    companion object {
        /** For looking only, when he is off. */
        private fun reader(c: Context) = Friends(c) { _, _, _, _ -> 0 to org.json.JSONObject() }
        private val BACK = Color.parseColor("#1F1E1D"); private val CARD = Color.parseColor("#3A3835"); private val PAPER = Color.parseColor("#F4F1EA")
        private val SOFT = Color.parseColor("#B5B0A6"); private val CLAY = Color.parseColor("#E58A6B"); private val MINT = Color.parseColor("#8FD0B1"); private val GOLD = Color.parseColor("#F2BD4B")
    }
}
