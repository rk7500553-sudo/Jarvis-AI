package com.jarvis.ai.automation

import android.accessibilityservice.AccessibilityService
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import org.json.JSONObject

/** Best-effort guided Facebook draft helper. It never selects a person or publishes. */
class JarvisAutomationService : AccessibilityService() {
    private val prefs by lazy { getSharedPreferences("jarvis_automation", MODE_PRIVATE) }
    private val phoneAutomation by lazy { PhoneAutomationEngine(this) }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        phoneAutomation.onAccessibilityEvent(event)
        if (event == null || event.packageName?.toString() != "com.facebook.katana") return
        val task = try { JSONObject(prefs.getString("social_task", null) ?: return) } catch (_: Exception) { return }
        val root = rootInActiveWindow ?: return
        when (task.optInt("stage", 0)) {
            0 -> findText(root, listOf("what's on your mind", "what’s on your mind", "create post", "মনে কী আছে", "আপনি কী ভাবছেন", "পোস্ট তৈরি"))?.let {
                if (clickNode(it)) update(task, 1)
            }
            1 -> findEditable(root)?.let { node ->
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, task.optString("text")) }
                if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) update(task, 2)
            }
            2 -> {
                if (task.optString("tag").isBlank()) update(task, 4)
                else findText(root, listOf("tag people", "tag friends", "ট্যাগ", "মানুষকে ট্যাগ"))?.let {
                    if (clickNode(it)) update(task, 3)
                }
            }
            3 -> findEditable(root)?.let { node ->
                val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, task.optString("tag")) }
                if (node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) update(task, 4)
            }
        }
    }

    private fun update(task: JSONObject, stage: Int) {
        task.put("stage", stage)
        prefs.edit().putString("social_task", task.toString())
            .putString("last_status", if (stage == 4) "draft_ready_manual_review" else "working").apply()
    }

    private fun findText(root: AccessibilityNodeInfo, labels: List<String>): AccessibilityNodeInfo? {
        val wanted = labels.map { it.lowercase() }
        fun walk(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null) return null
            val value = (node.text?.toString() + " " + node.contentDescription?.toString()).lowercase()
            if (wanted.any { value.contains(it) }) return node
            for (i in 0 until node.childCount) walk(node.getChild(i))?.let { return it }
            return null
        }
        return walk(root)
    }

    private fun findEditable(root: AccessibilityNodeInfo): AccessibilityNodeInfo? {
        if (root.isEditable) return root
        for (i in 0 until root.childCount) findEditable(root.getChild(i))?.let { return it }
        return null
    }

    private fun clickNode(node: AccessibilityNodeInfo): Boolean {
        var current: AccessibilityNodeInfo? = node
        while (current != null) {
            if (current.isClickable) return current.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            current = current.parent
        }
        return false
    }

    override fun onInterrupt() = Unit
}
