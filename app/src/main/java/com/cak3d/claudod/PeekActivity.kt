package com.cak3d.claudod

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle

/** Him on the lock screen. It never unlocks anything: only you do, after a tap on him. */
class PeekActivity : Activity() {
    var view: ClawdView? = null; private set

    override fun onCreate(b: Bundle?) { super.onCreate(b); current = this; play(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); play(i) }

    private fun play(i: Intent) {
        val guests = Guest.unpack(i.getStringExtra("guests")).ifEmpty { return finish() }
        val view = ClawdView(this, guests, Prefs(this).showsWords, i.getBooleanExtra("calm", false))
        view.isQuiet = i.getBooleanExtra("quiet", false)
        view.setBackgroundColor(0xFF000000.toInt())
        view.onKnock = { LinkService.current?.buzz() }
        view.onOver = ::finish
        view.onElsewhere = { LinkService.current?.seen(); finish() }
        view.onFlicked = { LinkService.current?.flicked(); finish() }
        view.onTapped = { LinkService.current?.seen(); unlock { LinkService.openClaude(this, it.open) } }
        view.onHeld = { unlock { startActivity(CostumeActivity.intent(this, it)) } }
        this.view = view
        setContentView(view)
    }

    private fun unlock(then: () -> Unit) {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { then(); return finish() }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { then(); finish() }
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
    }

    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
    companion object { var current: PeekActivity? = null; private set }
}
