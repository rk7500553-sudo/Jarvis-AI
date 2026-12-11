package com.jarvis.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private lateinit var chat: LinearLayout
    private lateinit var input: EditText
    private lateinit var scroll: ScrollView
    private lateinit var sendButton: TextView
    private lateinit var voiceButton: TextView
    private lateinit var statusText: TextView
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var recognizer: SpeechRecognizer? = null
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private var history = JSONArray()
    private var transcript = JSONArray()
    private var languageCode = "bn-BD"
    private var voiceLocale = Locale("bn", "BD")
    private var voiceReplies = true
    private var conversationMode = false
    private var busy = false
    private val prefs by lazy { getSharedPreferences("jarvis_settings", MODE_PRIVATE) }

    private val bg = Color.rgb(5, 13, 27)
    private val panel = Color.rgb(13, 29, 48)
    private val cyan = Color.rgb(73, 213, 255)
    private val muted = Color.rgb(145, 173, 195)
    private val white = Color.rgb(231, 245, 255)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        tts = TextToSpeech(this, this)
        voiceReplies = prefs.getBoolean("voice_replies", true)
        conversationMode = prefs.getBoolean("conversation_mode", false)
        restoreConversation()
        buildInterface()
        if (transcript.length() == 0) {
            addMessage("Jarvis", "নমস্কার! আমি Jarvis AI। প্রথমে Settings থেকে নিজের Gemini API Key যুক্ত করুন, তারপর কথা বলুন অথবা লিখুন।")
            persistConversation()
        }
        if (prefs.getString("gemini_api_key", "").isNullOrBlank()) {
            window.decorView.postDelayed({ showApiKeyDialog() }, 650)
        }
    }

    private fun buildInterface() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(14), dp(18), dp(12))
            background = gradient(bg, Color.rgb(8, 24, 42), 0)
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val brand = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        brand.addView(TextView(this).apply {
            text = "JARVIS"; textSize = 25f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(cyan); letterSpacing = 0.14f
        })
        brand.addView(TextView(this).apply {
            text = "PERSONAL AI  •  YOUR OWN API KEY"; textSize = 9f; letterSpacing = 0.08f
            setTextColor(muted)
        })
        header.addView(brand, LinearLayout.LayoutParams(0, -2, 1f))
        header.addView(actionChip("HISTORY", "◷") { showHistoryDialog() })
        header.addView(space(8))
        header.addView(actionChip("NEW", "+") { startNewChat() })
        root.addView(header)

        val statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(13), dp(10), dp(13), dp(10))
            background = rounded(panel, 16, Color.rgb(29, 65, 88), 1)
        }
        val orb = TextView(this).apply {
            text = "✦"; textSize = 19f; gravity = Gravity.CENTER
            setTextColor(cyan); background = rounded(Color.rgb(17, 65, 89), 30)
        }
        statusCard.addView(orb, LinearLayout.LayoutParams(dp(36), dp(36)))
        val statusColumn = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(10), 0, 0, 0) }
        statusColumn.addView(TextView(this).apply {
            text = "JARVIS ONLINE"; textSize = 12f; typeface = Typeface.DEFAULT_BOLD; setTextColor(white)
        })
        val hasKey = !prefs.getString("gemini_api_key", "").isNullOrBlank()
        statusText = TextView(this).apply {
            text = if (hasKey) "Your Gemini API key is connected" else "API key required — tap Settings"
            textSize = 11f; setTextColor(if (hasKey) muted else cyan)
        }
        statusColumn.addView(statusText)
        statusCard.addView(statusColumn, LinearLayout.LayoutParams(0, -2, 1f))
        statusCard.addView(actionChip("SETUP", "⚙") { showApiKeyDialog() })
        val statusParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(16) }
        root.addView(statusCard, statusParams)

        val languageRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        languageRow.addView(TextView(this).apply {
            text = "LANGUAGE"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD; setTextColor(muted)
        }, LinearLayout.LayoutParams(0, -2, 1f))
        languageRow.addView(languageChip("বাংলা", "bn-BD", Locale("bn", "BD")))
        languageRow.addView(space(6))
        languageRow.addView(languageChip("EN", "en-US", Locale.US))
        languageRow.addView(space(6))
        languageRow.addView(languageChip("हिन्दी", "hi-IN", Locale("hi", "IN")))
        root.addView(languageRow, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(13) })

        scroll = ScrollView(this).apply { isFillViewport = true; clipToPadding = false; setPadding(0, dp(12), 0, dp(8)) }
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(chat)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val modeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        val modeLabel = if (conversationMode) "VOICE CONVERSATION: ON" else "VOICE CONVERSATION: OFF"
        modeRow.addView(actionChip(modeLabel, "◉") { toggleConversationMode() }, LinearLayout.LayoutParams(0, -2, 1f))
        modeRow.addView(space(8))
        modeRow.addView(actionChip(if (voiceReplies) "VOICE ON" else "VOICE OFF", "♫") { toggleVoiceReplies() })
        root.addView(modeRow, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(10) })

        val composer = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(7), dp(6), dp(7), dp(6))
            background = rounded(Color.rgb(14, 31, 49), 22, Color.rgb(38, 77, 101), 1)
        }
        input = EditText(this).apply {
            hint = "Ask Jarvis anything..."; setHintTextColor(muted); setTextColor(white); textSize = 15f
            background = null; setPadding(dp(10), dp(9), dp(5), dp(9)); maxLines = 4; imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) { sendMessage(); true } else false
            }
        }
        composer.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        voiceButton = TextView(this).apply {
            text = "🎙"; textSize = 19f; gravity = Gravity.CENTER; setTextColor(cyan)
            background = rounded(Color.rgb(20, 54, 75), 18); setOnClickListener { startListening() }
        }
        composer.addView(voiceButton, LinearLayout.LayoutParams(dp(44), dp(44)))
        composer.addView(space(7))
        sendButton = TextView(this).apply {
            text = "➤"; textSize = 21f; gravity = Gravity.CENTER; typeface = Typeface.DEFAULT_BOLD
            setTextColor(Color.BLACK); background = rounded(cyan, 18); setOnClickListener { sendMessage() }
        }
        composer.addView(sendButton, LinearLayout.LayoutParams(dp(46), dp(44)))
        root.addView(composer)
        root.addView(TextView(this).apply {
            text = "YOUR API KEY • YOUR ACCOUNT • YOUR USAGE BILLING"
            textSize = 9f; gravity = Gravity.CENTER; setTextColor(Color.rgb(91, 119, 143))
        }, LinearLayout.LayoutParams(-1, dp(24)))
        setContentView(root)
        renderTranscript()
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()
    private fun space(width: Int): View = View(this).apply { layoutParams = LinearLayout.LayoutParams(dp(width), 1) }
    private fun rounded(color: Int, radius: Int, stroke: Int? = null, strokeWidth: Int = 1): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radius).toFloat(); if (stroke != null) setStroke(dp(strokeWidth), stroke) }
    private fun gradient(top: Int, bottom: Int, radius: Int): GradientDrawable =
        GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, intArrayOf(top, bottom)).apply { cornerRadius = dp(radius).toFloat() }

    private fun actionChip(label: String, icon: String = "", onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = if (icon.isEmpty()) label else "$icon  $label"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(cyan); gravity = Gravity.CENTER; setPadding(dp(10), dp(10), dp(10), dp(10))
            background = rounded(Color.rgb(16, 42, 62), 13, Color.rgb(34, 79, 105), 1)
            setOnClickListener { onClick() }
        }

    private fun languageChip(label: String, code: String, locale: Locale): TextView =
        TextView(this).apply {
            text = label; textSize = 11f; gravity = Gravity.CENTER
            setTextColor(if (languageCode == code) Color.BLACK else white)
            setPadding(dp(11), dp(8), dp(11), dp(8)); background = rounded(if (languageCode == code) cyan else panel, 12)
            setOnClickListener {
                languageCode = code; voiceLocale = locale
                if (ttsReady) applyTtsLanguage(locale)
                buildInterface()
                Toast.makeText(this@MainActivity, "$label selected", Toast.LENGTH_SHORT).show()
            }
        }

    private fun toggleVoiceReplies() {
        voiceReplies = !voiceReplies; prefs.edit().putBoolean("voice_replies", voiceReplies).apply(); buildInterface()
    }
    private fun toggleConversationMode() {
        conversationMode = !conversationMode; prefs.edit().putBoolean("conversation_mode", conversationMode).apply()
        buildInterface(); if (conversationMode) startListening()
    }

    private fun restoreConversation() {
        try {
            history = JSONArray(prefs.getString("current_history", "[]"))
            transcript = JSONArray(prefs.getString("current_transcript", "[]"))
        } catch (_: Exception) { history = JSONArray(); transcript = JSONArray() }
    }
    private fun persistConversation() {
        prefs.edit().putString("current_history", history.toString()).putString("current_transcript", transcript.toString()).apply()
    }
    private fun addMessage(sender: String, message: String): TextView {
        transcript.put(JSONObject().put("sender", sender).put("text", message)); persistConversation(); return addBubble(sender, message)
    }

    private fun addBubble(sender: String, message: String): TextView {
        val isUser = sender == "You"
        val wrap = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = if (isUser) Gravity.END else Gravity.START }
        wrap.addView(TextView(this).apply {
            text = if (isUser) "YOU" else "✦ JARVIS"; textSize = 9f; typeface = Typeface.DEFAULT_BOLD
            setTextColor(if (isUser) muted else cyan); setPadding(dp(5), 0, dp(5), dp(5))
        })
        val bubble = TextView(this).apply {
            text = message; textSize = 15f; setTextColor(white); setPadding(dp(14), dp(12), dp(14), dp(12))
            background = rounded(if (isUser) Color.rgb(18, 56, 78) else Color.rgb(15, 33, 52), 17,
                if (isUser) Color.rgb(31, 103, 132) else Color.rgb(30, 66, 91), 1)
        }
        wrap.addView(bubble, LinearLayout.LayoutParams(
            if (isUser) ViewGroup.LayoutParams.WRAP_CONTENT else ViewGroup.LayoutParams.MATCH_PARENT, -2
        ).apply { if (isUser) leftMargin = dp(42) else rightMargin = dp(24) })
        chat.addView(wrap, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(13) })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return bubble
    }

    private fun renderTranscript() {
        chat.removeAllViews()
        for (i in 0 until transcript.length()) {
            val item = transcript.optJSONObject(i) ?: continue
            addBubble(item.optString("sender"), item.optString("text"))
        }
    }

    private fun startNewChat() {
        if (transcript.length() > 0) {
            val firstUser = (0 until transcript.length()).mapNotNull { transcript.optJSONObject(it) }
                .firstOrNull { it.optString("sender") == "You" }?.optString("text").orEmpty()
            val archives = try { JSONArray(prefs.getString("chat_archives", "[]")) } catch (_: Exception) { JSONArray() }
            archives.put(JSONObject().put("title", firstUser.take(48).ifBlank { "Conversation" })
                .put("history", history.toString()).put("transcript", transcript.toString()).put("savedAt", System.currentTimeMillis()))
            while (archives.length() > 30) archives.remove(0)
            prefs.edit().putString("chat_archives", archives.toString()).apply()
        }
        history = JSONArray(); transcript = JSONArray(); persistConversation()
        addMessage("Jarvis", "নতুন conversation শুরু হলো। কী নিয়ে কথা বলবেন?")
        buildInterface()
    }

    private fun showHistoryDialog() {
        val archives = try { JSONArray(prefs.getString("chat_archives", "[]")) } catch (_: Exception) { JSONArray() }
        if (archives.length() == 0) {
            AlertDialog.Builder(this).setTitle("Chat History")
                .setMessage("এখনো কোনো পুরোনো conversation নেই। New Chat চাপলে বর্তমান chat history-তে সংরক্ষিত হবে।")
                .setPositiveButton("OK", null).show(); return
        }
        val titles = ArrayList<String>()
        for (i in archives.length() - 1 downTo 0) titles.add(archives.optJSONObject(i)?.optString("title", "Conversation") ?: "Conversation")
        AlertDialog.Builder(this).setTitle("Your conversations").setItems(titles.toTypedArray()) { _, which ->
            val item = archives.optJSONObject(archives.length() - 1 - which) ?: return@setItems
            history = JSONArray(item.optString("history", "[]")); transcript = JSONArray(item.optString("transcript", "[]"))
            persistConversation(); buildInterface()
        }.setNegativeButton("CLOSE", null).show()
    }

    private fun showApiKeyDialog() {
        val keyField = EditText(this).apply {
            hint = "Paste your Gemini API key here"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setSingleLine(true); setText(prefs.getString("gemini_api_key", ""))
        }
        val instructions = TextView(this).apply {
            text = "১. নিচের বাটনে Google AI Studio খুলুন।\n২. নিজের Google account দিয়ে sign in করুন।\n৩. Create API key চাপুন এবং key copy করুন।\n৪. এখানে paste করে SAVE KEY চাপুন।\n\nপ্রতিটি ব্যবহারকারী নিজের API key ব্যবহার করবেন। আপনার key অন্য কারও সঙ্গে share করবেন না।"
            textSize = 13f; setTextColor(white); setPadding(0, 0, 0, dp(12))
        }
        val getKey = TextView(this).apply {
            text = "↗  GET YOUR FREE GEMINI API KEY"
            textSize = 12f; typeface = Typeface.DEFAULT_BOLD; gravity = Gravity.CENTER
            setTextColor(Color.BLACK); setPadding(dp(12), dp(13), dp(12), dp(13))
            background = rounded(cyan, 12)
            setOnClickListener {
                try { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))) }
                catch (_: Exception) { Toast.makeText(this@MainActivity, "Browser পাওয়া যায়নি", Toast.LENGTH_SHORT).show() }
            }
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(22), dp(8), dp(22), 0)
            addView(instructions); addView(getKey)
            addView(TextView(this@MainActivity).apply {
                text = "YOUR API KEY"; textSize = 10f; typeface = Typeface.DEFAULT_BOLD
                setTextColor(cyan); setPadding(0, dp(16), 0, dp(5))
            })
            addView(keyField)
            addView(TextView(this@MainActivity).apply {
                text = "Key এই ডিভাইসের app storage-এ রাখা হবে। App data clear বা uninstall করলে key মুছে যেতে পারে।"
                textSize = 10f; setTextColor(muted); setPadding(0, dp(8), 0, 0)
            })
        }
        AlertDialog.Builder(this).setTitle("Connect your own API key").setView(container)
            .setPositiveButton("SAVE KEY") { _, _ ->
                val key = keyField.text.toString().trim()
                if (key.isBlank()) {
                    Toast.makeText(this, "আগে নিজের Gemini API key paste করুন", Toast.LENGTH_LONG).show()
                } else {
                    prefs.edit().putString("gemini_api_key", key).apply()
                    if (::statusText.isInitialized) statusText.text = "Your Gemini API key is connected"
                    Toast.makeText(this, "নিজের API key সংরক্ষণ হয়েছে", Toast.LENGTH_SHORT).show()
                }
            }
            .setNeutralButton("REMOVE KEY") { _, _ ->
                prefs.edit().remove("gemini_api_key").apply()
                if (::statusText.isInitialized) statusText.text = "API key required — tap Settings"
                Toast.makeText(this, "API key মুছে ফেলা হয়েছে", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("CANCEL", null).show()
    }

    private fun startListening() {
        if (busy) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech Recognition unavailable", Toast.LENGTH_LONG).show(); return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        recognizer?.destroy(); recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { statusText.text = "Listening…"; voiceButton.text = "●" }
            override fun onResults(results: Bundle?) {
                val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                voiceButton.text = "🎙"
                if (spoken.isNotBlank()) { input.setText(spoken); sendMessage() } else statusText.text = "Ready to assist you"
            }
            override fun onError(error: Int) {
                voiceButton.text = "🎙"; statusText.text = "Ready to assist you"
                if (error != SpeechRecognizer.ERROR_CLIENT) Toast.makeText(this@MainActivity, "Voice input error ($error)", Toast.LENGTH_SHORT).show()
            }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(value: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { voiceButton.text = "…" }
            override fun onPartialResults(bundle: Bundle?) {}
            override fun onEvent(type: Int, bundle: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode); putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageCode)
        }
        recognizer?.startListening(intent)
    }

    private fun sendMessage() {
        if (busy) return
        val message = input.text.toString().trim()
        if (message.isEmpty()) return
        val apiKey = prefs.getString("gemini_api_key", "").orEmpty()
        if (apiKey.isBlank()) { showApiKeyDialog(); return }
        addMessage("You", message); input.text.clear()
        busy = true; sendButton.isEnabled = false; sendButton.alpha = 0.45f; statusText.text = "Thinking…"
        val loading = addBubble("Jarvis", "ভাবছি…")
        executor.execute {
            try {
                val answer = askGemini(apiKey, message)
                runOnUiThread {
                    chat.removeView(loading.parent as View); addMessage("Jarvis", answer)
                    if (voiceReplies) speak(answer) else finishSending()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    (loading.parent as? View)?.let { chat.removeView(it) }
                    addMessage("Jarvis", "দুঃখিত, AI-তে সংযোগ করা যায়নি। API key, internet বা quota পরীক্ষা করুন।\nবিস্তারিত: ${e.message ?: "Unknown error"}")
                    finishSending()
                }
            }
        }
    }

    private fun askGemini(apiKey: String, userMessage: String): String {
        val connection = (URL("https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"; connectTimeout = 20000; readTimeout = 60000; doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            setRequestProperty("x-goog-api-key", apiKey)
        }
        val contents = JSONArray()
        val start = (history.length() - 10).coerceAtLeast(0)
        for (i in start until history.length()) contents.put(history.getJSONObject(i))
        contents.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userMessage))))
        val languageInstruction = when (languageCode) {
            "en-US" -> "Reply in English."
            "hi-IN" -> "Reply in Hindi."
            else -> "বাংলায় উত্তর দাও।"
        }
        val body = JSONObject()
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text",
                "You are Jarvis, a helpful, safe, friendly multilingual Android AI assistant. $languageInstruction If the user writes in another language, understand it, but prefer the selected language. Be accurate. Never claim you performed phone actions unless actually done. Keep answers clear and useful."
            ))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 1024))
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val responseText = (if (status in 200..299) connection.inputStream else connection.errorStream)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (status !in 200..299) {
                val detail = try { JSONObject(responseText).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw Exception("HTTP $status: ${detail ?: responseText.take(250)}")
            }
            val parts = JSONObject(responseText).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val answer = buildString {
                if (parts != null) for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i); if (part?.has("text") == true) append(part.optString("text"))
                }
            }.trim()
            if (answer.isBlank()) throw Exception("Gemini returned an empty answer")
            history.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userMessage))))
            history.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", answer))))
            while (history.length() > 20) history.remove(0)
            runOnUiThread { persistConversation() }
            return answer
        } finally { connection.disconnect() }
    }

    private fun applyTtsLanguage(locale: Locale) {
        if (!ttsReady) return
        var result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (locale.language == "bn") result = tts.setLanguage(Locale("bn"))
        }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED)
            Toast.makeText(this, "এই ভাষার voice data install করুন।", Toast.LENGTH_LONG).show()
    }

    private fun speak(text: String) {
        if (!ttsReady) { pendingSpeech = text; return }
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
        if (result == TextToSpeech.ERROR) { finishSending(); Toast.makeText(this, "Text-to-Speech unavailable", Toast.LENGTH_LONG).show() }
    }

    private fun finishSending() {
        busy = false; sendButton.isEnabled = true; sendButton.alpha = 1f
        statusText.text = "Your Gemini API key is connected"
        if (conversationMode && !tts.isSpeaking) startListening()
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true; tts.setSpeechRate(1.0f); applyTtsLanguage(voiceLocale)
            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {}
                override fun onDone(utteranceId: String?) { runOnUiThread { if (busy) finishSending() else if (conversationMode) startListening() } }
                override fun onError(utteranceId: String?) { runOnUiThread { finishSending() } }
            })
            pendingSpeech?.let { pendingSpeech = null; speak(it) }
        } else Toast.makeText(this, "Text-to-Speech engine চালু হয়নি।", Toast.LENGTH_LONG).show()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 10 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
    }

    override fun onDestroy() {
        recognizer?.destroy(); executor.shutdownNow()
        if (::tts.isInitialized) { tts.stop(); tts.shutdown() }
        super.onDestroy()
    }
}
