package com.cak3d.claudod

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle

/** What a tap on a notification goes through, to note that this chat was looked at. It is never seen itself. */
class OpenActivity : Activity() {
    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Guest.unpack(intent.getStringExtra("guest")).firstOrNull()?.let { LinkService.current?.touched(it.chat); LinkService.openGuest(this, it) }
        finish()
    }
    companion object {
        /** The address is only there to tell them apart. */
        fun intent(c: Context, g: Guest): Intent = Intent(c, OpenActivity::class.java).setData(Uri.fromParts("chat", g.chat, null)).putExtra("guest", Guest.pack(listOf(g.copy(costume = null)))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
}
