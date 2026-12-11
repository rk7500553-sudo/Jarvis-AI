package com.jarvis.ai

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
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
    private lateinit var sendButton: Button
    private lateinit var tts: TextToSpeech
    private var ttsReady = false
    private var pendingSpeech: String? = null
    private var recognizer: SpeechRecognizer? = null
    private val executor: ExecutorService = Executors.newSingleThreadExecutor()
    private val history = JSONArray()
    private var languageCode = "bn-BD"
    private var voiceLocale = Locale("bn", "BD")
    private val prefs by lazy { getSharedPreferences("jarvis_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 30, 24, 20)
            setBackgroundColor(0xFF07111F.toInt())
        }
        root.addView(TextView(this).apply {
            text = "JARVIS AI"; textSize = 30f; gravity = Gravity.CENTER
            setTextColor(0xFF62D9FF.toInt())
        })
        root.addView(TextView(this).apply {
            text = "YOUR PERSONAL AI ASSISTANT"; textSize = 12f; gravity = Gravity.CENTER
            setTextColor(0xFF9BB6C9.toInt())
        })
        val languages = LinearLayout(this).apply { gravity = Gravity.CENTER }
        addLanguage(languages, "বাংলা", "bn-BD", Locale("bn", "BD"))
        addLanguage(languages, "ENGLISH", "en-US", Locale.US)
        addLanguage(languages, "हिन्दी", "hi-IN", Locale("hi", "IN"))
        root.addView(languages)
        root.addView(Button(this).apply {
            text = "⚙ API KEY SETTINGS"; setOnClickListener { showApiKeyDialog() }
        })
        scroll = ScrollView(this)
        chat = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(4, 15, 4, 15) }
        scroll.addView(chat)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        input = EditText(this).apply {
            hint = "এখানে লিখুন..."; setTextColor(-1); setHintTextColor(0xFF9BB6C9.toInt())
            setPadding(14, 12, 14, 12)
        }
        root.addView(input)
        val buttons = LinearLayout(this)
        buttons.addView(Button(this).apply {
            text = "🎙 SPEAK"; setOnClickListener { startListening() }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        sendButton = Button(this).apply { text = "SEND"; setOnClickListener { sendMessage() } }
        buttons.addView(sendButton, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(buttons)
        setContentView(root)
        addMessage("Jarvis", "নমস্কার! আমি Jarvis AI। কীভাবে সাহায্য করতে পারি?")
        if (prefs.getString("gemini_api_key", "").isNullOrBlank()) root.postDelayed({ showApiKeyDialog() }, 600)
    }

    private fun addLanguage(row: LinearLayout, label: String, code: String, locale: Locale) {
        row.addView(Button(this).apply {
            text = label
            setOnClickListener {
                languageCode = code; voiceLocale = locale
                if (ttsReady) applyTtsLanguage(locale)
                Toast.makeText(this@MainActivity, "$label selected", Toast.LENGTH_SHORT).show()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
    }

    private fun showApiKeyDialog() {
        val field = EditText(this).apply {
            hint = "Gemini API Key"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            setText(prefs.getString("gemini_api_key", ""))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 8, 24, 0); addView(field) }
        AlertDialog.Builder(this).setTitle("Connect Jarvis AI")
            .setMessage("Google AI Studio থেকে Gemini API key নিয়ে এখানে দিন। Key এই ফোনেই সংরক্ষিত থাকবে।")
            .setView(box).setPositiveButton("SAVE") { _, _ ->
                val key = field.text.toString().trim()
                if (key.isNotEmpty()) {
                    prefs.edit().putString("gemini_api_key", key).apply()
                    Toast.makeText(this, "API key saved", Toast.LENGTH_SHORT).show()
                } else Toast.makeText(this, "API key is empty", Toast.LENGTH_SHORT).show()
            }.setNegativeButton("CANCEL", null).show()
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(this, "Speech Recognition unavailable", Toast.LENGTH_LONG).show(); return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 10); return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { Toast.makeText(this@MainActivity, "Listening...", Toast.LENGTH_SHORT).show() }
            override fun onResults(results: Bundle?) {
                input.setText(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull() ?: "")
                sendMessage()
            }
            override fun onError(error: Int) { Toast.makeText(this@MainActivity, "Voice error: $error", Toast.LENGTH_SHORT).show() }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(value: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(bundle: Bundle?) {}
            override fun onEvent(type: Int, bundle: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, languageCode)
        }
        recognizer?.startListening(intent)
    }

    private fun sendMessage() {
        val message = input.text.toString().trim()
        if (message.isEmpty()) return
        val apiKey = prefs.getString("gemini_api_key", "").orEmpty()
        if (apiKey.isBlank()) { showApiKeyDialog(); return }
        addMessage("You", message); input.text.clear()
        sendButton.isEnabled = false; sendButton.text = "THINKING..."
        val loading = addMessage("Jarvis", "ভাবছি...")
        executor.execute {
            try {
                val answer = askGemini(apiKey, message)
                runOnUiThread { chat.removeView(loading); addMessage("Jarvis", answer); speak(answer); finishSending() }
            } catch (e: Exception) {
                runOnUiThread {
                    chat.removeView(loading)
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
            .put("systemInstruction", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", "You are Jarvis, a helpful, safe, friendly multilingual Android AI assistant. $languageInstruction If the user writes in another language, understand it, but prefer the selected language. Be accurate. Never claim you performed phone actions unless actually done. Keep answers clear and useful."))))
            .put("contents", contents)
            .put("generationConfig", JSONObject().put("temperature", 0.7).put("maxOutputTokens", 1024))
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val responseText = stream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            if (status !in 200..299) {
                val detail = try { JSONObject(responseText).optJSONObject("error")?.optString("message") } catch (_: Exception) { null }
                throw Exception("HTTP $status: ${detail ?: responseText.take(250)}")
            }
            val parts = JSONObject(responseText).optJSONArray("candidates")?.optJSONObject(0)?.optJSONObject("content")?.optJSONArray("parts")
            val answer = buildString {
                if (parts != null) for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i)
                    if (part?.has("text") == true) append(part.optString("text"))
                }
            }.trim()
            if (answer.isBlank()) throw Exception("Gemini returned an empty answer")
            history.put(JSONObject().put("role", "user").put("parts", JSONArray().put(JSONObject().put("text", userMessage))))
            history.put(JSONObject().put("role", "model").put("parts", JSONArray().put(JSONObject().put("text", answer))))
            while (history.length() > 20) history.remove(0)
            return answer
        } finally { connection.disconnect() }
    }

    private fun addMessage(sender: String, message: String): TextView {
        val text = TextView(this).apply {
            this.text = "$sender\n$message"; textSize = 16f; setTextColor(0xFFB8EDFF.toInt())
            setPadding(16, 14, 16, 14); setBackgroundColor(0xFF10283A.toInt())
        }
        chat.addView(text, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = 12 })
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
        return text
    }

    private fun applyTtsLanguage(locale: Locale) {
        if (!::tts.isInitialized || !ttsReady) return
        var result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            if (locale.language == "bn") result = tts.setLanguage(Locale("bn"))
        }
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
            Toast.makeText(this, "এই ভাষার voice data নেই। Google Speech Services থেকে Bengali voice data install করুন।", Toast.LENGTH_LONG).show()
        }
    }

    private fun speak(text: String) {
        if (!::tts.isInitialized) return
        if (!ttsReady) {
            pendingSpeech = text
            return
        }
        val result = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_reply")
        if (result == TextToSpeech.ERROR) {
            Toast.makeText(this, "Voice চালু করা যায়নি। ফোনের Text-to-speech settings পরীক্ষা করুন।", Toast.LENGTH_LONG).show()
        }
    }
    private fun finishSending() { sendButton.isEnabled = true; sendButton.text = "SEND" }
    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            ttsReady = true
            tts.setSpeechRate(1.0f)
            applyTtsLanguage(voiceLocale)
            pendingSpeech?.let {
                pendingSpeech = null
                speak(it)
            }
        } else {
            Toast.makeText(this, "Text-to-Speech engine চালু হয়নি। Google Speech Services install/enable করুন।", Toast.LENGTH_LONG).show()
        }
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
