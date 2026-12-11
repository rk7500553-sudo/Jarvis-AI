package com.jarvis.ai

import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray
import org.json.JSONObject

class JarvisNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null || sbn.packageName == packageName) return
        val extras = sbn.notification.extras
        val title = extras.getCharSequence("android.title")?.toString().orEmpty()
        val text = extras.getCharSequence("android.text")?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        val prefs = getSharedPreferences("jarvis_notifications", MODE_PRIVATE)
        val saved = try { JSONArray(prefs.getString("recent", "[]")) } catch (_: Exception) { JSONArray() }
        saved.put(JSONObject()
            .put("app", sbn.packageName.substringAfterLast('.'))
            .put("title", title.take(180))
            .put("text", text.take(500))
            .put("time", sbn.postTime))
        val trimmed = JSONArray()
        val start = (saved.length() - 30).coerceAtLeast(0)
        for (i in start until saved.length()) trimmed.put(saved.getJSONObject(i))
        prefs.edit().putString("recent", trimmed.toString()).apply()
    }
}
