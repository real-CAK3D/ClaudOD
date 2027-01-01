package com.cak3d.claudod

import android.content.Context

class Prefs(c: Context) {
    private val p = c.getSharedPreferences("claudod", Context.MODE_PRIVATE)
    private fun flag(key: String, default: Boolean) = p.getBoolean(key, default)
    private fun put(key: String, on: Boolean) = p.edit().putBoolean(key, on).apply()

    var isOn: Boolean get() = flag("on", false); set(v) = put("on", v)
    var isPest: Boolean get() = flag("pest", true); set(v) = put("pest", v)
    var showsDone: Boolean get() = flag("done", true); set(v) = put("done", v)
    var showsWords: Boolean get() = flag("words", true); set(v) = put("words", v)
    /** Whether news also pops up as a notification. */
    var pops: Boolean get() = flag("pops", true); set(v) = put("pops", v)
    /** He stays away until then. */
    var quietUntil: Long get() = p.getLong("quiet", 0); set(v) = p.edit().putLong("quiet", v).apply()
    var buzzes: Boolean get() = flag("buzz", true); set(v) = put("buzz", v)
    var corner: Corner get() = Corner.entries.getOrElse(p.getInt("corner", 0)) { Corner.SMALL }; set(v) = p.edit().putInt("corner", v.ordinal).apply()
    /** Whether only the one he is there for is to be seen on the stand. */
    var isAlone: Boolean get() = flag("alone", false); set(v) = put("alone", v)
}
