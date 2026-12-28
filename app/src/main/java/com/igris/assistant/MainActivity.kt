package com.igris.assistant

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val router = CommandRouter()
    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceEngine: TextToSpeech? = null
    private var ttsReady = false

    private lateinit var statusView: TextView
    private lateinit var transcriptView: TextView
    private lateinit var responseView: TextView
    private lateinit var listenButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voiceEngine = TextToSpeech(this, this)
        if (intent?.action == Intent.ACTION_ASSIST) {
            // The OS may invoke the selected assistant from the keyguard.
            // Showing the assistant UI is not the same as unlocking the device.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        buildScreen()
        if (intent?.action == Intent.ACTION_ASSIST && hasMicrophonePermission()) {
            statusView.text = "IGRIS opened by Android Assistant. Listening for your command…"
            window.decorView.post { startListening() }
        } else if (intent?.action == Intent.ACTION_ASSIST) {
            statusView.text = "IGRIS is ready. Grant microphone permission to use voice commands."
        }
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(24))
            setBackgroundColor(Color.rgb(11, 13, 20))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(page)

        val eyebrow = text("PERSONAL PHONE ASSISTANT", 11f, Color.rgb(155, 140, 255), true)
        eyebrow.letterSpacing = 0.16f
        page.addView(eyebrow)

        val title = text("IGRIS", 38f, Color.WHITE, true).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        }
        page.addView(title)
        page.addView(text("Your voice. Your phone. Your rules.", 14f, Color.rgb(172, 178, 196), false))
        page.addView(space(24))

        val statusCard = card()
        statusView = text("Ready. Tap the microphone and speak.", 15f, Color.WHITE, false)
        statusView.setPadding(dp(16), dp(15), dp(16), dp(15))
        statusCard.addView(statusView)
        page.addView(statusCard)
        page.addView(space(18))

        listenButton = button("🎙  Talk to IGRIS") {
            if (hasMicrophonePermission()) startListening() else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
        page.addView(listenButton, fullWidth())
        page.addView(space(10))

        val assistantButton = button("Set IGRIS as default Android assistant") { requestAssistantRole() }
        page.addView(assistantButton, fullWidth())
        page.addView(space(22))

        page.addView(sectionTitle("YOU SAID"))
        transcriptView = text("Your voice command will appear here.", 15f, Color.rgb(215, 219, 231), false)
        transcriptView.setPadding(dp(2), dp(7), dp(2), dp(17))
        page.addView(transcriptView)

        page.addView(sectionTitle("IGRIS RESPONSE"))
        responseView = text("I will reply in the language you use.", 15f, Color.rgb(215, 219, 231), false)
        responseView.setPadding(dp(2), dp(7), dp(2), dp(18))
        page.addView(responseView)

        page.addView(sectionTitle("FIRST-BUILD CAPABILITIES"))
        val capabilities = listOf(
            "•  Voice input and spoken replies (Hindi / Hinglish / English)",
            "•  Tell current time and date",
            "•  Set an alarm using the Android Clock app",
            "•  Open installed apps such as WhatsApp, YouTube and CapCut",
            "•  Prepare a WhatsApp message draft (you choose the chat and send)",
            "•  Open a shopping search in your browser"
        )
        capabilities.forEach { line ->
            page.addView(text(line, 13f, Color.rgb(176, 183, 201), false).apply {
                setPadding(0, dp(5), 0, dp(5))
            })
        }
        page.addView(space(16))
        val safety = text(
            "SAFETY: IGRIS will never ask you to speak your phone PIN/password. Payments, purchases, deletion and other high-impact actions stay blocked until a two-step approval flow and the relevant secure integration are implemented.",
            12f, Color.rgb(226, 190, 138), false
        )
        safety.setPadding(dp(13), dp(13), dp(13), dp(13))
        safety.background = rounded(Color.rgb(39, 30, 25), dp(12))
        page.addView(safety)
        page.addView(space(18))
        page.addView(text("IGRIS Alpha 0.1.0 • No audio or command history is saved by this app.", 11f, Color.rgb(119, 127, 148), false))

        setContentView(scroll)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showReply("Speech recognition is not available on this phone. Please install or enable a speech recognition service.", ReplyLanguage.ENGLISH)
            return
        }
        try {
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        statusView.text = "Listening… Speak naturally."
                        listenButton.text = "Listening…"
                    }
                    override fun onBeginningOfSpeech() { statusView.text = "I’m listening." }
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() { statusView.text = "Processing your command…" }
                    override fun onError(error: Int) {
                        listenButton.text = "🎙  Talk to IGRIS"
                        statusView.text = "Could not hear clearly. Tap the mic and try again. (Code $error)"
                    }
                    override fun onResults(results: Bundle?) {
                        listenButton.text = "🎙  Talk to IGRIS"
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        transcriptView.text = spoken.ifBlank { "No speech was detected." }
                        if (spoken.isNotBlank()) handleCommand(spoken)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                        if (!partial.isNullOrBlank()) transcriptView.text = partial
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }

            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                if (Build.VERSION.SDK_INT >= 34) {
                    // Ask compatible speech services to switch between Hindi and English.
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, arrayListOf("hi-IN", "en-IN"))
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye, IGRIS sun raha hai")
            }
            speechRecognizer?.startListening(request)
        } catch (error: Exception) {
            listenButton.text = "🎙  Talk to IGRIS"
            statusView.text = "Voice input could not start: ${error.javaClass.simpleName}"
        }
    }

    private fun handleCommand(spoken: String) {
        val language = LanguageMatcher.detect(spoken)
        when (val action = router.route(spoken)) {
            IgrisAction.TellTime -> {
                val time = SimpleDateFormat("h:mm a", Locale("en", "IN")).format(Date())
                val reply = if (language == ReplyLanguage.HINDI) "Abhi $time baj rahe hain." else "The time is $time."
                showReply(reply, language)
            }
            IgrisAction.TellDate -> {
                val locale = if (language == ReplyLanguage.HINDI) Locale("hi", "IN") else Locale("en", "IN")
                val date = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(Date())
                val reply = if (language == ReplyLanguage.HINDI) "Aaj $date hai." else "Today is $date."
                showReply(reply, language)
            }
            IgrisAction.UnlockRequest -> {
                val reply = if (language == ReplyLanguage.HINDI)
                    "Main aapka phone PIN ya password voice se nahi loonga. Phone ko Android ke apne PIN, pattern ya fingerprint se unlock kijiye."
                else "I cannot collect or speak your phone PIN or password. Please unlock the phone with Android's own PIN, pattern or fingerprint screen."
                showReply(reply, language)
            }
            is IgrisAction.OpenApp -> openInstalledApp(action.query, language)
            is IgrisAction.DraftWhatsApp -> prepareWhatsAppDraft(action.message, language)
            is IgrisAction.SetAlarm -> setAlarm(action.hour, action.minute, language)
            is IgrisAction.SearchShopping -> searchShopping(action.query, language)
            is IgrisAction.SensitiveAction -> {
                val reply = if (language == ReplyLanguage.HINDI)
                    "Yeh sensitive action hai: ${action.description}. Is alpha build mein payment, purchase ya delete execute nahi hota. Future integration mein do alag confirmations mandatory rahenge."
                else "This is a sensitive action: ${action.description}. This alpha does not execute payments, purchases or deletion. Future integrations will require two separate confirmations."
                showReply(reply, language)
            }
            IgrisAction.Help -> {
                val reply = if (language == ReplyLanguage.HINDI)
                    "Abhi main time aur date bata sakta hoon, alarm set kar sakta hoon, supported apps khol sakta hoon, WhatsApp draft bana sakta hoon aur shopping search khol sakta hoon."
                else "I can tell the time and date, set an alarm, open supported apps, prepare a WhatsApp draft and open a shopping search."
                showReply(reply, language)
            }
        }
    }

    private fun openInstalledApp(query: String, language: ReplyLanguage) {
        val cleaned = query.lowercase(Locale.ROOT)
            .replace("app", "")
            .replace("application", "")
            .replace("cap cut", "capcut")
            .trim()
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = packageManager.queryIntentActivities(mainIntent, 0)
        val match = matches.firstOrNull { info ->
            val label = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT)
            label == cleaned || label.contains(cleaned) || cleaned.contains(label)
        }
        if (match == null) {
            showReply(if (language == ReplyLanguage.HINDI) "Mujhe $query app nahi mili. App install hai ya nahi, check kijiye." else "I couldn't find $query. Please check whether the app is installed.", language)
            return
        }
        val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
        if (launch == null) {
            showReply("This app cannot be opened using its standard launch action.", ReplyLanguage.ENGLISH)
            return
        }
        try {
            startActivity(launch)
            val label = match.loadLabel(packageManager).toString()
            val extra = if (cleaned.contains("capcut") || label.contains("CapCut", true)) {
                if (language == ReplyLanguage.HINDI) " CapCut open ho gaya. Is alpha build mein direct timeline cut/trim control abhi available nahi hai." else " CapCut is open. Direct timeline cut/trim control is not available in this alpha yet."
            } else ""
            showReply(if (language == ReplyLanguage.HINDI) "$label khol raha hoon.$extra" else "Opening $label.$extra", language)
        } catch (_: ActivityNotFoundException) {
            showReply("Android could not launch that app.", ReplyLanguage.ENGLISH)
        }
    }

    private fun prepareWhatsAppDraft(message: String, language: ReplyLanguage) {
        try {
            val share = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                setPackage("com.whatsapp")
                putExtra(Intent.EXTRA_TEXT, message)
            }
            startActivity(share)
            showReply(
                if (language == ReplyLanguage.HINDI) "WhatsApp draft ready hai. Ab aap chat select karke message check aur send kar sakte hain." else "Your WhatsApp draft is ready. Choose the chat, review it and press send.",
                language
            )
        } catch (_: ActivityNotFoundException) {
            val url = Uri.parse("https://wa.me/?text=${Uri.encode(message)}")
            try {
                startActivity(Intent(Intent.ACTION_VIEW, url))
                showReply("WhatsApp link opened. Select the chat and review the draft before sending.", ReplyLanguage.ENGLISH)
            } catch (_: Exception) {
                showReply("WhatsApp is not installed or could not be opened.", ReplyLanguage.ENGLISH)
            }
        }
    }

    private fun setAlarm(hour: Int, minute: Int, language: ReplyLanguage) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "IGRIS alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        try {
            startActivity(intent)
            val time = String.format(Locale("en", "IN"), "%02d:%02d", hour, minute)
            showReply(if (language == ReplyLanguage.HINDI) "$time ke liye alarm screen khol di hai. Clock app mein save confirm kijiye." else "Opened the Clock app to set an alarm for $time. Confirm it in the Clock app.", language)
        } catch (_: Exception) {
            showReply("No compatible Clock app was found.", ReplyLanguage.ENGLISH)
        }
    }

    private fun searchShopping(query: String, language: ReplyLanguage) {
        val uri = Uri.parse("https://www.google.com/search?tbm=shop&q=${Uri.encode(query)}")
        try {
            startActivity(Intent(Intent.ACTION_VIEW, uri))
            showReply(if (language == ReplyLanguage.HINDI) "Shopping search khol di hai. Main abhi khud se checkout ya payment nahi karunga." else "I opened a shopping search. I will not check out or pay automatically in this alpha.", language)
        } catch (_: Exception) {
            showReply("No browser is available to open the shopping search.", ReplyLanguage.ENGLISH)
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            showReply("This Android version does not support the modern assistant role request.", ReplyLanguage.ENGLISH)
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (manager == null || !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            showReply("Your Android build does not expose the assistant role to this app.", ReplyLanguage.ENGLISH)
            return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            showReply("IGRIS is already selected as the default assistant. Hey Igris hotword still depends on device support.", ReplyLanguage.ENGLISH)
            return
        }
        try {
            startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), REQUEST_ASSISTANT_ROLE)
        } catch (_: Exception) {
            showReply("Android could not open the default-assistant selection screen.", ReplyLanguage.ENGLISH)
        }
    }

    @Deprecated("Android role result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ASSISTANT_ROLE) {
            showReply(
                if (resultCode == RESULT_OK) "IGRIS was selected as the default assistant. System-level hotword support still depends on your phone." else "IGRIS was not selected as the default assistant.",
                ReplyLanguage.ENGLISH
            )
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
            else showReply("Microphone permission was not granted. You can enable it in Android Settings.", ReplyLanguage.ENGLISH)
        }
    }

    private fun showReply(message: String, language: ReplyLanguage) {
        responseView.text = message
        statusView.text = "IGRIS replied."
        speak(message, language)
    }

    private fun speak(message: String, language: ReplyLanguage) {
        val tts = voiceEngine ?: return
        if (!ttsReady) return
        val locale = if (language == ReplyLanguage.HINDI) Locale("hi", "IN") else Locale("en", "IN")
        val languageResult = tts.setLanguage(locale)
        if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
            tts.language = Locale.getDefault()
        }
        tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "igris_reply")
    }

    override fun onInit(status: Int) {
        ttsReady = status == TextToSpeech.SUCCESS
        if (ttsReady) voiceEngine?.setLanguage(Locale("hi", "IN"))
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == Intent.ACTION_ASSIST) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                setShowWhenLocked(true)
            } else {
                @Suppress("DEPRECATION")
                window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
            }
            if (hasMicrophonePermission()) {
                statusView.text = "IGRIS assistant invoked. Listening for your command…"
                window.decorView.post { startListening() }
            } else {
                statusView.text = "Grant microphone permission, then invoke IGRIS again."
            }
        }
    }

    override fun onDestroy() {
        speechRecognizer?.cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
        voiceEngine?.stop()
        voiceEngine?.shutdown()
        voiceEngine = null
        super.onDestroy()
    }

    private fun text(value: String, size: Float, color: Int, bold: Boolean): TextView = TextView(this).apply {
        text = value
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = true
    }

    private fun sectionTitle(value: String) = text(value, 11f, Color.rgb(155, 140, 255), true).apply {
        letterSpacing = 0.12f
        setPadding(0, dp(5), 0, dp(4))
    }

    private fun card() = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        background = rounded(Color.rgb(26, 30, 44), dp(16))
    }

    private fun button(label: String, action: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        textSize = 14f
        setTextColor(Color.WHITE)
        background = rounded(Color.rgb(86, 72, 168), dp(14))
        setPadding(dp(12), dp(10), dp(12), dp(10))
        setOnClickListener { action() }
    }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = radius.toFloat()
    }

    private fun space(heightDp: Int) = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(1, dp(heightDp))
    }

    private fun fullWidth() = LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_MIC = 4101
        private const val REQUEST_ASSISTANT_ROLE = 4102
    }
}
