package com.jarvis.ai.automation

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONArray
import org.json.JSONObject

/** Local, observable phone-control bridge for MAYA. */
class PhoneAutomationEngine(private val service: AccessibilityService) {
    private val prefs by lazy { service.getSharedPreferences("jarvis_automation", 0) }

    fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val raw = prefs.getString(KEY_COMMAND, null) ?: return
        prefs.edit().remove(KEY_COMMAND).apply()
        val command = try { JSONObject(raw) } catch (_: Exception) {
            finish("", false, "Invalid command JSON")
            return
        }
        val id = command.optString("id")
        try {
            val result = when (command.optString("action")) {
                "read_screen" -> readScreen()
                "tap" -> tap(command)
                "type_text" -> typeText(command)
                "scroll" -> scroll(command)
                "open_app" -> openApp(command.optString("app"))
                "press" -> press(command.optString("button"))
                else -> throw IllegalArgumentException("Unsupported action")
            }
            finish(id, true, result)
        } catch (e: Exception) {
            finish(id, false, e.message ?: "Action failed")
        }
    }

    private fun readScreen(): String {
        val root = service.rootInActiveWindow ?: return "No active app window"
        val items = JSONArray()
        collect(root, items, 0)
        return JSONObject().put("elements", items).toString()
    }

    private fun collect(node: AccessibilityNodeInfo?, out: JSONArray, depth: Int) {
        if (node == null || out.length() >= MAX_NODES || depth > MAX_DEPTH) return
        val text = node.text?.toString().orEmpty()
        val desc = node.contentDescription?.toString().orEmpty()
        val bounds = android.graphics.Rect().also { node.getBoundsInScreen(it) }
        if (text.isNotBlank() || desc.isNotBlank() || node.isClickable || node.isEditable) {
            out.put(JSONObject()
                .put("id", out.length())
                .put("text", text)
                .put("description", desc)
                .put("class", node.className?.toString().orEmpty())
                .put("clickable", node.isClickable)
                .put("editable", node.isEditable)
                .put("scrollable", node.isScrollable)
                .put("bounds", JSONArray().put(bounds.left).put(bounds.top).put(bounds.right).put(bounds.bottom)))
        }
        for (i in 0 until node.childCount) collect(node.getChild(i), out, depth + 1)
    }

    private fun tap(command: JSONObject): String {
        val target = command.optString("target").trim()
        require(target.isNotEmpty()) { "tap requires a visible text/description target" }
        val root = service.rootInActiveWindow ?: error("No active app window")
        val node = find(root) { n ->
            n.text?.toString()?.contains(target, true) == true ||
                n.contentDescription?.toString()?.contains(target, true) == true
        } ?: error("Target not found: " + target)

        val label = (node.text?.toString().orEmpty() + " " + node.contentDescription?.toString().orEmpty()).lowercase()
        if (RISKY.any { label.contains(it) } && !command.optBoolean("approved", false)) {
            return JSONObject().put("approval_required", true)
                .put("target", target).put("message", "Explicit user approval is required before this action.")
                .toString()
        }
        var clickable: AccessibilityNodeInfo? = node
        while (clickable != null && !clickable.isClickable) clickable = clickable.parent
        if (clickable?.performAction(AccessibilityNodeInfo.ACTION_CLICK) != true) error("Could not tap target")
        return "Tapped: " + target
    }

    private fun typeText(command: JSONObject): String {
        val value = command.optString("text")
        require(value.isNotEmpty()) { "type_text requires text" }
        val root = service.rootInActiveWindow ?: error("No active app window")
        val target = command.optString("target")
        val field = if (target.isBlank()) find(root) { it.isEditable && it.isFocused }
            else find(root) { it.isEditable && (it.text?.toString()?.contains(target, true) == true ||
                it.hintText?.toString()?.contains(target, true) == true) }
        val node = field ?: error("Editable field not found")
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, value)
        }
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) error("Could not enter text")
        return "Text entered (" + value.length + " characters). Not submitted."
    }

    private fun scroll(command: JSONObject): String {
        val direction = command.optString("direction", "down")
        val root = service.rootInActiveWindow ?: error("No active app window")
        val action = if (direction == "up" || direction == "left")
            AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD else AccessibilityNodeInfo.ACTION_SCROLL_FORWARD
        val target = find(root) { it.isScrollable } ?: root
        if (!target.performAction(action)) error("The current screen could not be scrolled")
        return "Scrolled " + direction
    }

    private fun openApp(nameOrPackage: String): String {
        require(nameOrPackage.isNotBlank()) { "open_app requires an app name or package" }
        val pm = service.packageManager
        val packageName = if (nameOrPackage.contains('.')) nameOrPackage else {
            val apps = pm.getInstalledApplications(0)
            apps.firstOrNull { pm.getApplicationLabel(it).toString().equals(nameOrPackage, true) }?.packageName
                ?: apps.firstOrNull { pm.getApplicationLabel(it).toString().contains(nameOrPackage, true) }?.packageName
        } ?: error("Installed app not found: " + nameOrPackage)
        val launch = pm.getLaunchIntentForPackage(packageName) ?: error("App cannot be launched: " + packageName)
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        service.startActivity(launch)
        return "Opened " + packageName
    }

    private fun press(button: String): String {
        val action = when (button.lowercase()) {
            "back" -> AccessibilityService.GLOBAL_ACTION_BACK
            "home" -> AccessibilityService.GLOBAL_ACTION_HOME
            "recents" -> AccessibilityService.GLOBAL_ACTION_RECENTS
            "notifications" -> AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS
            else -> error("Unsupported system button: " + button)
        }
        if (!service.performGlobalAction(action)) error("System action failed")
        return "Pressed " + button
    }

    private fun find(root: AccessibilityNodeInfo, predicate: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (predicate(root)) return root
        for (i in 0 until root.childCount) find(root.getChild(i), predicate)?.let { return it }
        return null
    }

    private fun finish(id: String, success: Boolean, message: String) {
        val result = JSONObject().put("id", id).put("success", success).put("result", message)
        prefs.edit().putString(KEY_RESULT, result.toString()).apply()
    }

    companion object {
        const val KEY_COMMAND = "phone_command"
        const val KEY_RESULT = "phone_result"
        private const val MAX_NODES = 180
        private const val MAX_DEPTH = 18
        private val RISKY = listOf("send", "post", "publish", "delete", "remove", "pay", "buy", "purchase", "call", "transfer", "confirm")
    }
}
