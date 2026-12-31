package com.cak3d.claudod

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle

/** Him on the lock screen. It never unlocks anything: only you do, after a tap on him. */
class PeekActivity : Activity() {
    private var costume: Costume = Costume.NONE

    override fun onCreate(b: Bundle?) { super.onCreate(b); current = this; play(intent) }
    override fun onNewIntent(i: Intent) { super.onNewIntent(i); play(i) }

    private fun play(i: Intent) {
        costume = Costume.parse(i.getStringExtra("costume")) ?: Costume.NONE
        show(Scene.entries.firstOrNull { it.name == i.getStringExtra("scene") } ?: return finish(), i.getBooleanExtra("calm", false))
    }
    private fun show(scene: Scene, calm: Boolean = false) {
        val view = ClawdView(this, scene, costume, Prefs(this).showsWords, calm)
        view.setBackgroundColor(0xFF000000.toInt())
        view.onKnock = { LinkService.current?.buzz() }
        view.onOver = ::finish
        view.onElsewhere = ::finish
        view.onFlicked = { LinkService.current?.flicked(); finish() }
        view.onTapped = ::unlock
        setContentView(view)
    }
    fun thanks() = show(Scene.THANKS)

    private fun unlock() {
        val km = getSystemService(KeyguardManager::class.java)
        if (!km.isKeyguardLocked) { LinkService.openClaude(this); return finish() }
        km.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
            override fun onDismissSucceeded() { LinkService.openClaude(this@PeekActivity); finish() }
            override fun onDismissCancelled() = finish()
            override fun onDismissError() = finish()
        })
    }

    override fun onDestroy() { if (current === this) current = null; super.onDestroy() }
    companion object { var current: PeekActivity? = null; private set }
}
