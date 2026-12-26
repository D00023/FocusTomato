package com.focus.tomato.data

import com.focus.tomato.domain.model.PauseSpan
import com.focus.tomato.domain.model.SessionTrace
import org.json.JSONArray
import org.json.JSONObject

/** 计时快照、SQLite 和导出备份共用同一份暂停记录编码。 */
internal fun SessionTrace.toJson(): JSONObject = JSONObject().apply {
    put("token", token)
    put("continuous", continuous)
    val spans = JSONArray()
    for (pause in pauses) {
        spans.put(JSONObject().apply {
            put("start", pause.start)
            put("end", pause.end)
            put("activeMs", pause.activeMs)
            put("durationMs", pause.durationMs)
        })
    }
    put("pauses", spans)
}

internal fun JSONObject?.readTrace(): SessionTrace {
    if (this == null) return SessionTrace()
    val spans = optJSONArray("pauses") ?: JSONArray()
    val pauses = List(spans.length()) { index ->
        val item = spans.getJSONObject(index)
        PauseSpan(
            start = item.getLong("start"),
            end = item.getLong("end"),
            activeMs = item.getLong("activeMs").coerceAtLeast(0),
            durationMs = item.getLong("durationMs").coerceAtLeast(0),
        )
    }
    return SessionTrace(optString("token").takeIf { it.isNotBlank() }, optBoolean("continuous"), pauses)
}
