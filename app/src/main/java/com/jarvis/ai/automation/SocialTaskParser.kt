package com.jarvis.ai.automation

data class SocialDraft(val packageName: String, val postText: String, val tagName: String?)

object SocialTaskParser {
    fun parse(raw: String): SocialDraft? {
        val s = raw.lowercase().replace('ё','е').replace(Regex("\\s+"), " ").trim()
        val isFacebook = listOf("facebook", "ফেসবুক", "ফেইসবুক").any { s.contains(it) }
        val asksPost = listOf("post", "পোস্ট", "লিখে দাও", "লিখে পোস্ট", "publish").any { s.contains(it) }
        if (!isFacebook || !asksPost) return null
        val tag = Regex("""(?:([\p{L}][\p{L} .'-]{1,40}?)\s*(?:কে\s*)?(?:tag|ট্যাগ)(?:\s*করো|\s*করুন)?|(?:tag|ট্যাগ)\s+([\p{L}][\p{L} .'-]{1,40}))""", RegexOption.IGNORE_CASE)
            .find(raw)?.let { it.groupValues[1].ifBlank { it.groupValues[2] }.trim().trimEnd(',', '.') }
        val post = Regex("""(?:একটা|একটি|এক)\s+(.+?)\s+(?:লিখে|লিখে দাও|দিয়ে|দিয়ে)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
            ?: Regex("""(?:write|post)\s+["“]?(.+?)["”]?\s+(?:and\s+)?(?:tag|ট্যাগ)""", RegexOption.IGNORE_CASE).find(raw)?.groupValues?.get(1)
            ?: "Hi"
        return SocialDraft("com.facebook.katana", post.trim().trim('"', '“', '”', '\''), tag?.takeIf { it.isNotBlank() })
    }
}
