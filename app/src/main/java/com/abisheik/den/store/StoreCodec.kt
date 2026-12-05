package com.abisheik.den.store

import org.json.JSONArray
import org.json.JSONObject

/** StoreData <-> JSON. Unknown keys are ignored and missing keys take their defaults. */
object StoreCodec {
    private const val VERSION = 1

    fun encode(data: StoreData): String {
        val groups = JSONArray()
        data.groups.forEach { g -> groups.put(JSONObject().put("name", g.name).put("packages", JSONArray(g.packages))) }
        val dismissed = JSONObject()
        data.dismissed.toSortedMap().forEach { (k, v) -> dismissed.put(k, v) }
        return JSONObject()
            .put("version", VERSION)
            .put("dock", JSONArray(data.dock))
            .put("pinned", JSONArray(data.pinned))
            .put("hidden", JSONArray(data.hidden.sorted()))
            .put("recents", JSONArray(data.recents))
            .put("groups", groups)
            .put("enabledChannels", JSONArray(data.enabledChannels.sorted()))
            .put("dismissed", dismissed)
            .put("showContinueWatching", data.showContinueWatching)
            .put("resumeHiddenApps", JSONArray(data.resumeHiddenApps.sorted()))
            .put("greetingName", data.greetingName)
            .toString(2)
    }

    fun decode(text: String): StoreData {
        val json = JSONObject(text)
        val d = StoreData()
        return StoreData(
            dock = json.strings("dock") ?: d.dock,
            pinned = json.strings("pinned") ?: d.pinned,
            hidden = json.strings("hidden")?.toSet() ?: d.hidden,
            recents = json.strings("recents")?.take(StoreData.MAX_RECENTS) ?: d.recents,
            groups = json.optJSONArray("groups")?.let { a ->
                List(a.length()) { i ->
                    val g = a.getJSONObject(i)
                    AppGroup(g.getString("name"), g.strings("packages") ?: emptyList())
                }
            } ?: d.groups,
            enabledChannels = json.optJSONArray("enabledChannels")?.let { a -> List(a.length()) { a.getLong(it) }.toSet() }
                ?: d.enabledChannels,
            dismissed = json.optJSONObject("dismissed")?.let { o -> o.keys().asSequence().associateWith { o.getLong(it) } }
                ?: d.dismissed,
            showContinueWatching = if (json.has("showContinueWatching")) json.getBoolean("showContinueWatching") else d.showContinueWatching,
            resumeHiddenApps = json.strings("resumeHiddenApps")?.toSet() ?: d.resumeHiddenApps,
            greetingName = if (json.has("greetingName")) json.getString("greetingName") else d.greetingName,
        )
    }

    private fun JSONObject.strings(key: String): List<String>? =
        optJSONArray(key)?.let { array -> List(array.length()) { array.getString(it) } }
}
