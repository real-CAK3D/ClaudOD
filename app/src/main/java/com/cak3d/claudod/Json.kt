package com.cak3d.claudod

import org.json.JSONException
import org.json.JSONObject

/** For what comes from outside. Android's own reader goes as deep as it is led, until the app falls over, so this looks first. */
object Json {
    private const val DEEP = 12
    fun of(s: String): JSONObject {
        var depth = 0; var isText = false; var isEscaped = false; var last = ' '
        for (c in s) {
            if (isText) { if (isEscaped) isEscaped = false else if (c == '\\') isEscaped = true else if (c == '"') isText = false; continue }
            when (c) {
                ' ', '\t', '\r', '\n' -> continue
                '{', '[' -> if (++depth > DEEP) throw JSONException("too deep")
                '}', ']' -> depth--
                // Only where a text can begin, or it would be read in another way than it is counted here.
                '"' -> if (last in "{[,:") isText = true else throw JSONException("a stray quote")
                ',', ':', '-', '+', '.', in '0'..'9', in 'a'..'z', 'E' -> {}
                else -> throw JSONException("not strict")
            }
            last = c
        }
        return JSONObject(s)
    }
}
