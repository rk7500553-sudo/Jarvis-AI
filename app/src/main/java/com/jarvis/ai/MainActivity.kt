
package com.jarvis.ai

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.widget.*
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {

    private lateinit var chat: LinearLayout
    private lateinit var input: EditText
    private lateinit var tts: TextToSpeech
    private var recognizer: SpeechRecognizer? = null

    private var languageCode = "bn-BD"
    private var voiceLocale = Locale("bn", "BD")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tts = TextToSpeech(this, this)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 30, 24, 20)
            setBackgroundColor(0xFF07111F.toInt())
        }

        val title = TextView(this).apply {
            text = "JARVIS AI"
            textSize = 30f
            gravity = Gravity.CENTER
            setTextColor(0xFF62D9FF.toInt())
        }
        root.addView(title)

        val subtitle = TextView(this).apply {
            text = "YOUR PERSONAL AI ASSISTANT"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(0xFF9BB6C9.toInt())
        }
        root.addView(subtitle)

        val languages = LinearLayout(this).apply {
            gravity = Gravity.CENTER
        }

        addLanguage(languages, "বাংলা", "bn-BD", Locale("bn", "BD"))
        addLanguage(languages, "English", "en-US", Locale.US)
        addLanguage(languages, "हिन्दी", "hi-IN", Locale("hi", "IN"))

        root.addView(languages)

        val scroll = ScrollView(this)
        chat = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(4, 15, 4, 15)
        }
        scroll.addView(chat)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0, 1f
            )
        )

        input = EditText(this).apply {
            hint = "এখানে লিখুন..."
            setTextColor(0xFFFFFFFF.toInt())
            setHintTextColor(0xFF9BB6C9.toInt())
            setPadding(14, 12, 14, 12)
        }
        root.addView(input)

        val buttons = LinearLayout(this)

        val mic = Button(this).apply {
            text = "🎙 Speak"
            setOnClickListener { startListening() }
        }

        val send = Button(this).apply {
            text = "Send"
            setOnClickListener { sendMessage() }
        }

        buttons.addView(mic, LinearLayout.LayoutParams(0, -2, 1f))
        buttons.addView(send, LinearLayout.LayoutParams(0, -2, 1f))

        root.addView(buttons)

        setContentView(root)

        addMessage(
            "Jarvis",
            "নমস্কার! আমি Jarvis AI। কীভাবে সাহায্য করতে পারি?"
        )
    }

    private fun addLanguage(
        row: LinearLayout,
        label: String,
        code: String,
        locale: Locale
    ) {
        val button = Button(this).apply {
            text = label
            setOnClickListener {
                languageCode = code
                voiceLocale = locale
                if (::tts.isInitialized) tts.language = locale
                Toast.makeText(
                    this@MainActivity,
                    "$label selected",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
        row.addView(button)
    }

    private fun startListening() {

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            Toast.makeText(
                this,
                "Speech Recognition unavailable",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO)
            != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(
                arrayOf(Manifest.permission.RECORD_AUDIO), 10
            )
            return
        }

        recognizer?.destroy()

        recognizer = SpeechRecognizer.createSpeechRecognizer(this)

        recognizer?.setRecognitionListener(object : RecognitionListener {

            override fun onReadyForSpeech(params: Bundle?) {
                Toast.makeText(
                    this@MainActivity,
                    "Listening...",
                    Toast.LENGTH_SHORT
                ).show()
            }

            override fun onResults(results: Bundle?) {
                val words = results?.getStringArrayList(
                    SpeechRecognizer.RESULTS_RECOGNITION
                )

                input.setText(words?.firstOrNull() ?: "")
                sendMessage()
            }

            override fun onError(error: Int) {
                Toast.makeText(
                    this@MainActivity,
                    "Voice error: $error",
                    Toast.LENGTH_SHORT
                ).show()
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(value: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(bundle: Bundle?) {}
            override fun onEvent(type: Int, bundle: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageCode)
        }

        recognizer?.startListening(intent)
    }

    private fun sendMessage() {

        val message = input.text.toString().trim()
        if (message.isEmpty()) return

        addMessage("You", message)
        input.text.clear()

        val reply = when (languageCode) {
            "en-US" ->
                "I heard you. My AI Brain will be connected next."

            "hi-IN" ->
                "मैंने आपकी बात सुनी। AI Brain अगले चरण में जुड़ेगा।"

            else ->
                "তোমার কথা শুনেছি। পরবর্তী ধাপে আমার AI Brain যুক্ত হবে।"
        }

        addMessage("Jarvis", reply)

        if (::tts.isInitialized) {
            tts.speak(
                reply,
                TextToSpeech.QUEUE_FLUSH,
                null,
                "jarvis_reply"
            )
        }
    }

    private fun addMessage(sender: String, message: String) {

        val text = TextView(this).apply {
            this.text = "$sender\n$message"
            textSize = 16f
            setTextColor(0xFFB8EDFF.toInt())
            setPadding(16, 14, 16, 14)
            setBackgroundColor(0xFF10283A.toInt())
        }

        chat.addView(
            text,
            LinearLayout.LayoutParams(-1, -2).apply {
                bottomMargin = 12
            }
        )
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            tts.language = voiceLocale
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(
            requestCode, permissions, grantResults
        )

        if (requestCode == 10 &&
            grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED
        ) {
            startListening()
        }
    }

    override fun onDestroy() {
        recognizer?.destroy()
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }
}
