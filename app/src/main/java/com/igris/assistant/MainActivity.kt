package com.igris.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ClipData
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.MediaStore
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity(), TextToSpeech.OnInitListener {
    private val router = CommandRouter()
    private val approvalGate = TwoStepApprovalGate()
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var replyLanguage = ReplyLanguage.HINDI

    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var response: TextView
    private lateinit var micButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        tts = TextToSpeech(this, this)
        if (intent?.action == Intent.ACTION_ASSIST) setAssistantWindow()
        buildUi()
        if (intent?.action == Intent.ACTION_ASSIST) {
            if (hasMicPermission()) window.decorView.post { listen() }
            else status.text = "Microphone permission allow karke IGRIS dobara invoke karo."
        }
    }

    private fun setAssistantWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) setShowWhenLocked(true)
        else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun buildUi() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(25), dp(22), dp(24))
            setBackgroundColor(Color.rgb(11, 13, 20))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(page)
        page.addView(label("PERSONAL ANDROID ASSISTANT", 11f, 0xFF9B8CFF.toInt(), true))
        page.addView(label("IGRIS", 38f, Color.WHITE, true))
        page.addView(label("Your voice. Your phone. Your rules.", 14f, 0xFFACB2C4.toInt()))
        page.addView(gap(20))
        val stateCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(13), dp(15), dp(13))
            background = rounded(0xFF1A1E2C.toInt(), dp(15))
        }
        status = label("Ready. Mic dabao aur naturally bolo.", 15f, Color.WHITE)
        stateCard.addView(status)
        page.addView(stateCard)
        page.addView(gap(12))
        micButton = actionButton("🎙  Talk to IGRIS") {
            if (hasMicPermission()) listen()
            else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
        page.addView(micButton, fullWidth())
        page.addView(gap(8))
        page.addView(actionButton("Set IGRIS as default Android assistant") { requestAssistantRole() }, fullWidth())
        page.addView(gap(8))
        page.addView(actionButton("Show saved notes") { showNotes() }, fullWidth())
        page.addView(gap(18))
        page.addView(section("YOU SAID"))
        transcript = label("Tumhari voice command yahan dikhegi.", 14f, 0xFFD7DBE7.toInt())
        page.addView(transcript)
        page.addView(gap(10))
        page.addView(section("IGRIS RESPONSE"))
        response = label("Main tumhari language mein jawab dunga.", 14f, 0xFFD7DBE7.toInt())
        page.addView(response)
        page.addView(gap(16))
        page.addView(section("TRY THESE COMMANDS"))
        listOf(
            "• Igris, time kya hua hai? / Aaj ki date batao",
            "• 7:30 AM alarm lagao / 5 minute ka timer lagao",
            "• WhatsApp message: Kal milte hain",
            "• Wi-Fi kholo / Bluetooth settings kholo",
            "• Volume up / Set volume to 35 / Mute",
            "• Battery kitni hai? / Call 9876543210",
            "• SMS 9876543210 saying I am on my way",
            "• Navigate to railway station / Search Google for…",
            "• Shopping headphones / Note: buy milk",
            "• Trim video / Edit video / Camera kholo"
        ).forEach { page.addView(label(it, 13f, 0xFFB0B7C9.toInt()).apply { setPadding(0, dp(4), 0, dp(4)) }) }
        page.addView(gap(15))
        val safety = label(
            "SECURITY: IGRIS never asks for a phone PIN/password. Payments with a valid UPI ID require two separate confirmations before opening a UPI app; final UPI PIN/biometric is entered only in that app. Unsupported purchases and deletion stay blocked.",
            12f, 0xFFE2BE8A.toInt()
        )
        safety.setPadding(dp(13), dp(12), dp(13), dp(12))
        safety.background = rounded(0xFF271E19.toInt(), dp(12))
        page.addView(safety)
        page.addView(gap(12))
        page.addView(label("IGRIS 1.0.0 • No voice recordings or transcript history are saved by IGRIS.", 11f, 0xFF777F94.toInt()))
        setContentView(scroll)
    }

    private fun listen() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            reply("Speech recognition service available nahi hai. Android settings mein enable karo.", ReplyLanguage.HINDI)
            return
        }
        try {
            recognizer?.cancel()
            recognizer?.destroy()
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).also { service ->
                service.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) { status.text = "Listening… bolo."; micButton.text = "Listening…" }
                    override fun onBeginningOfSpeech() { status.text = "Sun raha hoon…" }
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() { status.text = "Command samajh raha hoon…" }
                    override fun onError(error: Int) { micButton.text = "🎙  Talk to IGRIS"; status.text = "Awaaz clear nahi aayi. Dobara bolo. ($error)" }
                    override fun onResults(results: Bundle?) {
                        micButton.text = "🎙  Talk to IGRIS"
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        transcript.text = spoken
                        if (spoken.isNotBlank()) handle(spoken)
                    }
                    override fun onPartialResults(partialResults: Bundle?) {
                        partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let { transcript.text = it }
                    }
                    override fun onEvent(eventType: Int, params: Bundle?) = Unit
                })
            }
            val request = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "hi-IN")
                if (Build.VERSION.SDK_INT >= 34) {
                    putExtra(RecognizerIntent.EXTRA_ENABLE_LANGUAGE_SWITCH, RecognizerIntent.LANGUAGE_SWITCH_BALANCED)
                    putStringArrayListExtra(RecognizerIntent.EXTRA_LANGUAGE_SWITCH_ALLOWED_LANGUAGES, arrayListOf("hi-IN", "en-IN"))
                }
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PROMPT, "Boliye, IGRIS sun raha hai")
            }
            recognizer?.startListening(request)
        } catch (e: Exception) {
            micButton.text = "🎙  Talk to IGRIS"
            status.text = "Voice input start nahi ho paaya: ${e.javaClass.simpleName}"
        }
    }

    private fun handle(text: String) {
        val lang = LanguageMatcher.detect(text)
        replyLanguage = lang
        when (val command = router.route(text)) {
            IgrisAction.TellTime -> {
                val now = SimpleDateFormat("h:mm a", Locale("en", "IN")).format(Date())
                reply(if (lang == ReplyLanguage.HINDI) "Abhi $now baj rahe hain." else "The time is $now.", lang)
            }
            IgrisAction.TellDate -> {
                val locale = if (lang == ReplyLanguage.HINDI) Locale("hi", "IN") else Locale("en", "IN")
                val date = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(Date())
                reply(if (lang == ReplyLanguage.HINDI) "Aaj $date hai." else "Today is $date.", lang)
            }
            IgrisAction.TellBattery -> {
                val percent = getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                reply(if (percent in 0..100) "Phone ki battery $percent percent hai." else "Battery level read nahi ho paaya.", lang)
            }
            IgrisAction.UnlockRequest -> reply(
                if (lang == ReplyLanguage.HINDI) "Main PIN ya password voice se nahi loonga. Phone ko Android ke PIN, pattern ya fingerprint se unlock karo."
                else "I cannot collect a PIN or password by voice. Use Android's secure PIN, pattern or fingerprint.", lang
            )
            is IgrisAction.OpenApp -> openApp(command.query, lang)
            is IgrisAction.DraftWhatsApp -> whatsAppDraft(command.message, lang)
            is IgrisAction.SetAlarm -> setAlarm(command.hour, command.minute, lang)
            is IgrisAction.SetTimer -> setTimer(command.seconds, lang)
            is IgrisAction.SearchShopping -> openWeb("https://www.google.com/search?tbm=shop&q=${Uri.encode(command.query)}", "Shopping search opened.", lang)
            is IgrisAction.SearchWeb -> openWeb("https://www.google.com/search?q=${Uri.encode(command.query)}", "Google search opened.", lang)
            is IgrisAction.Navigate -> navigate(command.destination, lang)
            is IgrisAction.Dial -> safeIntent(Intent(Intent.ACTION_DIAL, Uri.parse("tel:${command.number}")), "Dialer open kiya. Call tum khud press karna.", lang)
            is IgrisAction.DraftSms -> {
                val sms = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:${command.number}")).apply { putExtra("sms_body", command.message) }
                safeIntent(sms, "SMS draft ready hai. Review karke Send tum khud karna.", lang)
            }
            is IgrisAction.AdjustVolume -> adjustVolume(command.direction, lang)
            is IgrisAction.SetVolume -> setVolume(command.percent, lang)
            is IgrisAction.OpenPanel -> openPanel(command.panel, lang)
            is IgrisAction.SaveNote -> saveNote(command.note, lang)
            IgrisAction.OpenVideoEditor -> chooseVideo()
            IgrisAction.OpenCamera -> safeIntent(Intent(MediaStore.ACTION_IMAGE_CAPTURE), "Camera open kar raha hoon.", lang)
            IgrisAction.OpenGallery -> safeIntent(Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }, "Gallery picker open kiya.", lang)
            is IgrisAction.SensitiveAction -> confirmSensitive(command.description, lang)
            IgrisAction.Help -> reply(
                if (lang == ReplyLanguage.HINDI) "Main time, date, battery, alarm, timer, apps, WhatsApp aur SMS draft, dialer, Wi-Fi/Bluetooth settings, volume, maps, web/shopping search, notes aur video trim kar sakta hoon."
                else "I can handle time, date, battery, alarms, timers, apps, WhatsApp/SMS drafts, dialer, Wi-Fi/Bluetooth panels, volume, maps, web/shopping search, notes and video trimming.", lang
            )
        }
    }

    private fun openApp(query: String, lang: ReplyLanguage) {
        val q = query.lowercase(Locale.ROOT).replace("application", "").replace("app", "").replace("cap cut", "capcut").trim()
        val alias = mapOf("maps" to "google maps", "photos" to "google photos")
        val target = alias[q] ?: q
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = packageManager.queryIntentActivities(launcher, 0).firstOrNull { info ->
            val name = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT)
            name == target || name.contains(target) || target.contains(name)
        }
        if (match == null) { reply("Mujhe $query app nahi mili. Install hai ya nahi check karo.", lang); return }
        val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
        if (launch == null) { reply("Android is app ka launch shortcut expose nahi karta.", lang); return }
        safeIntent(launch, "${match.loadLabel(packageManager)} open kar raha hoon.", lang)
    }

    private fun whatsAppDraft(message: String, lang: ReplyLanguage) {
        for (pkg in listOf("com.whatsapp", "com.whatsapp.w4b")) {
            try {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"; setPackage(pkg); putExtra(Intent.EXTRA_TEXT, message)
                }
                startActivity(share)
                reply("WhatsApp draft ready hai. Chat select karo, message review karo aur Send tum khud dabana.", lang)
                return
            } catch (_: Exception) { }
        }
        openWeb("https://wa.me/?text=${Uri.encode(message)}", "WhatsApp link open hua. Review karke manually send karo.", lang)
    }

    private fun setAlarm(hour: Int, minute: Int, lang: ReplyLanguage) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "IGRIS alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        safeIntent(intent, "Alarm screen open kar di. Clock app mein Save confirm karo.", lang)
    }

    private fun setTimer(seconds: Int, lang: ReplyLanguage) {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "IGRIS timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        safeIntent(intent, "Clock app mein timer set karne ke liye screen open kar di.", lang)
    }

    private fun openPanel(panel: SettingsPanel, lang: ReplyLanguage) {
        val pair = when (panel) {
            SettingsPanel.WIFI -> "android.settings.panel.action.WIFI" to Settings.ACTION_WIFI_SETTINGS
            SettingsPanel.INTERNET -> "android.settings.panel.action.INTERNET_CONNECTIVITY" to Settings.ACTION_NETWORK_OPERATOR_SETTINGS
            SettingsPanel.BLUETOOTH -> "android.settings.panel.action.BLUETOOTH" to Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsPanel.NFC -> "android.settings.panel.action.NFC" to Settings.ACTION_NFC_SETTINGS
            SettingsPanel.VOLUME -> "android.settings.panel.action.VOLUME" to Settings.ACTION_SOUND_SETTINGS
            SettingsPanel.BATTERY -> "android.settings.panel.action.BATTERY_SAVER" to Settings.ACTION_BATTERY_SAVER_SETTINGS
        }
        try {
            val panelIntent = Intent(pair.first)
            startActivity(if (panelIntent.resolveActivity(packageManager) != null) panelIntent else Intent(pair.second))
            reply("${panel.name.lowercase(Locale.ROOT)} settings open kar di.", lang)
        } catch (_: Exception) { reply("Yeh settings panel is phone par available nahi hai.", lang) }
    }

    private fun adjustVolume(direction: VolumeDirection, lang: ReplyLanguage) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        when (direction) {
            VolumeDirection.UP -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            VolumeDirection.DOWN -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            VolumeDirection.MUTE -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
        }
        reply("Media volume update kar diya.", lang)
    }

    private fun setVolume(percent: Int, lang: ReplyLanguage) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (max * percent / 100f).toInt().coerceIn(0, max), AudioManager.FLAG_SHOW_UI)
        reply("Media volume $percent percent kar diya.", lang)
    }

    private fun navigate(destination: String, lang: ReplyLanguage) {
        val mapIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(destination)}")).setPackage("com.google.android.apps.maps")
        try {
            if (mapIntent.resolveActivity(packageManager) != null) startActivity(mapIntent)
            else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(destination)}")))
            reply("Map mein $destination open kar diya.", lang)
        } catch (_: Exception) { reply("Maps app open nahi ho paayi.", lang) }
    }

    private fun openWeb(url: String, message: String, lang: ReplyLanguage) =
        safeIntent(Intent(Intent.ACTION_VIEW, Uri.parse(url)), message, lang)

    private fun saveNote(note: String, lang: ReplyLanguage) {
        val prefs = getSharedPreferences("igris_notes", MODE_PRIVATE)
        val old = runCatching { JSONArray(prefs.getString("items", "[]")) }.getOrElse { JSONArray() }
        val updated = JSONArray().put(JSONObject().put("text", note).put("at", System.currentTimeMillis()))
        for (i in 0 until old.length().coerceAtMost(49)) updated.put(old.optJSONObject(i) ?: JSONObject().put("text", old.optString(i)))
        prefs.edit().putString("items", updated.toString()).apply()
        reply("Note save kar diya: $note", lang)
    }

    private fun showNotes() {
        val items = runCatching { JSONArray(getSharedPreferences("igris_notes", MODE_PRIVATE).getString("items", "[]")) }.getOrElse { JSONArray() }
        val message = if (items.length() == 0) "Abhi koi note nahi hai." else (0 until items.length()).joinToString("\n\n") { i ->
            "• " + (items.optJSONObject(i)?.optString("text") ?: items.optString(i))
        }
        AlertDialog.Builder(this).setTitle("IGRIS – Saved Notes").setMessage(message)
            .setPositiveButton("Close", null)
            .setNeutralButton("Clear all") { _, _ ->
                AlertDialog.Builder(this).setTitle("Clear saved notes?").setMessage("This cannot be undone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear") { _, _ ->
                        getSharedPreferences("igris_notes", MODE_PRIVATE).edit().clear().apply()
                        Toast.makeText(this, "Notes cleared", Toast.LENGTH_SHORT).show()
                    }.show()
            }.show()
    }

    private fun chooseVideo() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "video/*"; addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try { startActivityForResult(picker, REQUEST_VIDEO); status.text = "Gallery se video select karo." }
        catch (_: Exception) { reply("Video picker open nahi ho paaya.", replyLanguage) }
    }

    private fun chooseVideoAction(uri: Uri) {
        AlertDialog.Builder(this).setTitle("Video selected")
            .setItems(arrayOf("Trim video inside IGRIS", "Share video to CapCut/editor", "Cancel")) { dialog, choice ->
                when (choice) {
                    0 -> try {
                        startActivity(Intent(this, VideoTrimActivity::class.java).setData(uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
                    } catch (_: Exception) { reply("IGRIS video cutter open nahi ho paaya.", replyLanguage) }
                    1 -> shareVideo(uri)
                    else -> dialog.dismiss()
                }
            }.show()
    }

    private fun shareVideo(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"; putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "Selected video", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            val capcut = Intent(send).setPackage("com.lemon.lvoverseas")
            startActivity(if (capcut.resolveActivity(packageManager) != null) capcut else Intent.createChooser(send, "Open video editor"))
            reply("Video editor open ho gaya. CapCut timeline mein exact cut/trim tum confirm karoge.", replyLanguage)
        } catch (_: Exception) { reply("Video editor open nahi ho paaya.", replyLanguage) }
    }

    private fun confirmSensitive(description: String, lang: ReplyLanguage) {
        approvalGate.begin(description)
        val payment = parseUpiPayment(description)
        val detail = if (payment != null) "Pay ₹${payment.first} to ${payment.second}" else description
        AlertDialog.Builder(this).setTitle("First confirmation")
            .setMessage("Requested action:\n\n$detail\n\nSensitive action. Continue to final confirmation?")
            .setNegativeButton("Cancel") { _, _ -> approvalGate.cancel(); reply("Action cancel kar diya.", lang) }
            .setPositiveButton("Continue") { _, _ -> secondConfirmation(detail, payment, lang) }
            .setOnCancelListener { approvalGate.cancel() }.show()
    }

    private fun secondConfirmation(detail: String, payment: Pair<String, String>?, lang: ReplyLanguage) {
        if (approvalGate.stage != TwoStepApprovalGate.Stage.FIRST_CONFIRMATION_REQUIRED) return
        approvalGate.confirm()
        AlertDialog.Builder(this).setTitle("Final confirmation – 2 of 2")
            .setMessage("Final check:\n\n$detail\n\nRecipient and amount check kar lo.")
            .setNegativeButton("Cancel") { _, _ -> approvalGate.cancel(); reply("Action cancel kar diya.", lang) }
            .setPositiveButton(if (payment != null) "Open UPI app" else "Confirm twice") { _, _ ->
                approvalGate.confirm()
                if (approvalGate.consumeApproval() == null) reply("Approval complete nahi hua.", lang)
                else if (payment != null) openUpi(payment.first, payment.second, lang)
                else reply("Dono confirmations complete hue, lekin is action ke liye supported service integration nahi hai. Kuch execute nahi kiya.", lang)
            }.setOnCancelListener { approvalGate.cancel() }.show()
    }

    private fun parseUpiPayment(text: String): Pair<String, String>? {
        val match = Regex("(?i)\\bpay\\s+(?:₹|rs\\.?\\s*)?([0-9]+(?:\\.[0-9]{1,2})?)\\s+(?:to\\s+)?([a-z0-9._-]+@[a-z0-9.-]+)\\b").find(text) ?: return null
        val amount = match.groupValues[1].toBigDecimalOrNull() ?: return null
        if (amount <= java.math.BigDecimal.ZERO || amount > java.math.BigDecimal("1000000")) return null
        return amount.stripTrailingZeros().toPlainString() to match.groupValues[2]
    }

    private fun openUpi(amount: String, vpa: String, lang: ReplyLanguage) {
        val uri = Uri.Builder().scheme("upi").authority("pay")
            .appendQueryParameter("pa", vpa).appendQueryParameter("pn", vpa)
            .appendQueryParameter("am", amount).appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", "IGRIS approved payment").build()
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), "Choose your UPI app"))
            reply("UPI app open ho rahi hai. Amount aur recipient dobara verify karo. UPI PIN sirf UPI app mein enter karo.", lang)
        } catch (_: Exception) { reply("UPI app open nahi hui. Koi payment nahi hua.", lang) }
    }

    private fun safeIntent(intent: Intent, message: String, lang: ReplyLanguage) {
        try { startActivity(intent); reply(message, lang) }
        catch (_: Exception) { reply("Compatible app/action nahi mili ya Android ne action allow nahi kiya.", lang) }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { reply("Assistant role is Android version par available nahi hai.", ReplyLanguage.HINDI); return }
        val manager = getSystemService(RoleManager::class.java)
        if (manager == null || !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            reply("Phone ka Android build third-party assistant role expose nahi karta.", ReplyLanguage.HINDI); return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            reply("IGRIS default assistant hai. Custom Hey Igris wake phrase device support aur enrollment par depend karta hai.", ReplyLanguage.HINDI); return
        }
        runCatching { startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), REQUEST_ASSISTANT) }
            .onFailure { reply("Default assistant selection open nahi ho paaya.", ReplyLanguage.HINDI) }
    }

    @Deprecated("Android role and document-picker callbacks")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ASSISTANT && resultCode == RESULT_OK) reply("IGRIS default assistant select ho gaya. Hey Igris hotword phir bhi phone support par depend karta hai.", ReplyLanguage.HINDI)
        if (requestCode == REQUEST_VIDEO && resultCode == RESULT_OK) data?.data?.let { chooseVideoAction(it) }
    }

    private fun hasMicPermission() =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M || checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) listen()
            else reply("Microphone permission allow nahi hui. Android settings mein enable kar sakte ho.", ReplyLanguage.HINDI)
        }
    }

    private fun reply(message: String, lang: ReplyLanguage) {
        replyLanguage = lang
        response.text = message
        status.text = "IGRIS replied."
        val engine = tts
        if (!ttsReady || engine == null) return
        val locale = if (lang == ReplyLanguage.HINDI) Locale("hi", "IN") else Locale("en", "IN")
        val result = engine.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) engine.language = Locale.getDefault()
        engine.speak(message, TextToSpeech.QUEUE_FLUSH, null, "igris_reply")
    }

    override fun onInit(result: Int) {
        ttsReady = result == TextToSpeech.SUCCESS
        if (ttsReady) tts?.setLanguage(Locale("hi", "IN"))
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent?.action == Intent.ACTION_ASSIST) {
            setAssistantWindow()
            if (hasMicPermission()) window.decorView.post { listen() }
            else status.text = "Microphone permission required."
        }
    }

    override fun onDestroy() {
        recognizer?.cancel(); recognizer?.destroy(); recognizer = null
        tts?.stop(); tts?.shutdown(); tts = null
        super.onDestroy()
    }

    private fun label(value: String, size: Float, color: Int, bold: Boolean = false) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        if (bold) setTypeface(typeface, Typeface.BOLD)
        includeFontPadding = true
    }
    private fun section(value: String) = label(value, 11f, 0xFF9B8CFF.toInt(), true).apply { letterSpacing = 0.12f; setPadding(0, dp(4), 0, dp(4)) }
    private fun actionButton(value: String, callback: () -> Unit) = Button(this).apply {
        text = value; isAllCaps = false; textSize = 14f; setTextColor(Color.WHITE)
        background = rounded(0xFF5648A8.toInt(), dp(13)); setPadding(dp(10), dp(8), dp(10), dp(8))
        setOnClickListener { callback() }
    }
    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply { setColor(color); cornerRadius = radius.toFloat() }
    private fun gap(height: Int) = View(this).apply { layoutParams = LinearLayout.LayoutParams(1, dp(height)) }
    private fun fullWidth() = LinearLayout.LayoutParams(-1, -2)
    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    companion object {
        private const val REQUEST_MIC = 7101
        private const val REQUEST_ASSISTANT = 7102
        private const val REQUEST_VIDEO = 7103
    }
}
