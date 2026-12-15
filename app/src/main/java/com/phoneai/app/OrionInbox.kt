package com.phoneai.app

import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.media.RingtoneManager
import org.json.JSONArray
import org.json.JSONObject

/**
 * Everything Orion tells the owner through a notification is also written here, so the owner can open one page and
 * see what was sent and when, even after dismissing it. Quiet notifications get a short chime of their own;
 * ones whose channel already makes a sound are left alone so nothing rings twice.
 */
internal object OrionInbox {
    private const val PREFS = "orion_inbox"
    private const val KEEP = 200
    @Volatile var ctx: Context? = null

    data class Entry(val at: Long, val source: String, val title: String, val text: String)

    internal fun shouldChime(importance: Int, ongoing: Boolean, enabled: Boolean): Boolean = enabled && !ongoing && importance < NotificationManager.IMPORTANCE_DEFAULT

    internal fun isDuplicate(last: Entry?, title: String, text: String, now: Long): Boolean =
        last != null && last.title == title && last.text == text && now - last.at < 60_000

    fun soundEnabled(c: Context): Boolean = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("sound", true)
    fun setSound(c: Context, on: Boolean) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("sound", on).apply() }

    /** Post a notification and remember it. Drop-in for NotificationManager.notify. */
    fun notify(nm: NotificationManager, id: Int, n: Notification) {
        nm.notify(id, n)
        runCatching { record(nm, n) }
    }

    private fun record(nm: NotificationManager, n: Notification) {
        val c = ctx ?: return
        val ongoing = (n.flags and (Notification.FLAG_ONGOING_EVENT or Notification.FLAG_FOREGROUND_SERVICE)) != 0
        if (ongoing) return
        val ex = n.extras
        val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
        val text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
        if (title.isEmpty() && text.isEmpty()) return
        if (title == "Orion is working") return
        val channel = if (android.os.Build.VERSION.SDK_INT >= 26) n.channelId?.let { nm.getNotificationChannel(it) } else null
        val now = System.currentTimeMillis()
        val list = load(c)
        if (isDuplicate(list.lastOrNull(), title, text, now)) return
        list += Entry(now, channel?.name?.toString().orEmpty().ifBlank { "Orion" }, title.take(120), text.take(600))
        save(c, list)
        val importance = channel?.importance ?: NotificationManager.IMPORTANCE_DEFAULT
        if (shouldChime(importance, ongoing, soundEnabled(c))) chime(c)
    }

    fun chime(c: Context) {
        runCatching { RingtoneManager.getRingtone(c, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))?.play() }
    }

    fun load(c: Context): MutableList<Entry> {
        val arr = runCatching { JSONArray(c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("items", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            Entry(o.optLong("at"), o.optString("source"), o.optString("title"), o.optString("text"))
        }.toMutableList()
    }

    private fun save(c: Context, list: List<Entry>) {
        val arr = JSONArray()
        list.takeLast(KEEP).forEach { arr.put(JSONObject().put("at", it.at).put("source", it.source).put("title", it.title).put("text", it.text)) }
        c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString("items", arr.toString()).apply()
    }

    fun clear(c: Context) { c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove("items").apply() }
}
