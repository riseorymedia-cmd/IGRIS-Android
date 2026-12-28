package com.igris.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.role.RoleManager
import android.content.ActivityNotFoundException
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
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.EditText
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
    private var speechRecognizer: SpeechRecognizer? = null
    private var voiceEngine: TextToSpeech? = null
    private var ttsReady = false
    private var lastReplyLanguage = ReplyLanguage.HINDI

    private lateinit var statusView: TextView
    private lateinit var transcriptView: TextView
    private lateinit var responseView: TextView
    private lateinit var listenButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        voiceEngine = TextToSpeech(this, this)
        if (intent?.action == Intent.ACTION_ASSIST) configureAssistantWindow()
        buildScreen()
        if (intent?.action == Intent.ACTION_ASSIST) {
            if (hasMicrophonePermission()) {
                statusView.text = "IGRIS assistant opened. Boliye…"
                window.decorView.post { startListening() }
            } else {
                statusView.text = "Microphone permission allow karke assistant dobara open kijiye."
            }
        }
    }

    private fun configureAssistantWindow() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
        } else {
            @Suppress("DEPRECATION")
            window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
    }

    private fun buildScreen() {
        val page = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(26), dp(22), dp(24))
            setBackgroundColor(Color.rgb(11, 13, 20))
        }
        val scroll = ScrollView(this).apply { isFillViewport = true }
        scroll.addView(page)

        val eyebrow = text("PERSONAL ANDROID ASSISTANT", 11f, Color.rgb(155, 140, 255), true)
        eyebrow.letterSpacing = 0.16f
        page.addView(eyebrow)
        page.addView(text("IGRIS", 38f, Color.WHITE, true).apply {
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(2))
        })
        page.addView(text("Your voice. Your phone. Your rules.", 14f, Color.rgb(172, 178, 196), false))
        page.addView(space(22))

        val statusCard = card()
        statusView = text("Ready. Mic dabao aur naturally bolo.", 15f, Color.WHITE, false)
        statusView.setPadding(dp(16), dp(15), dp(16), dp(15))
        statusCard.addView(statusView)
        page.addView(statusCard)
        page.addView(space(14))

        listenButton = button("🎙  Talk to IGRIS") {
            if (hasMicrophonePermission()) startListening()
            else requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
        }
        page.addView(listenButton, fullWidth())
        page.addView(space(9))
        page.addView(button("Set IGRIS as default Android assistant") { requestAssistantRole() }, fullWidth())
        page.addView(space(9))
        page.addView(button("Show my saved notes") { showNotes() }, fullWidth())
        page.addView(space(20))

        page.addView(sectionTitle("YOU SAID"))
        transcriptView = text("Tumhari voice command yahan dikhegi.", 15f, Color.rgb(215, 219, 231), false)
        transcriptView.setPadding(dp(2), dp(7), dp(2), dp(16))
        page.addView(transcriptView)

        page.addView(sectionTitle("IGRIS RESPONSE"))
        responseView = text("Main tumhari language mein jawab dunga.", 15f, Color.rgb(215, 219, 231), false)
        responseView.setPadding(dp(2), dp(7), dp(2), dp(18))
        page.addView(responseView)

        page.addView(sectionTitle("VOICE COMMAND EXAMPLES"))
        listOf(
            "•  Igris, time kya hua hai?",
            "•  7:30 AM ka alarm lagao / 5 minute ka timer lagao",
            "•  WhatsApp message: Kal milte hain",
            "•  Wi-Fi settings kholo / Bluetooth kholo",
            "•  Volume up / Set volume to 40",
            "•  Battery kitni hai? / Call 9876543210",
            "•  SMS 9876543210 saying I am on my way",
            "•  Navigate to railway station / Search Google for…",
            "•  Shopping search headphones / Note: buy milk",
            "•  Trim video / Open CapCut / Camera kholo"
        ).forEach { line ->
            page.addView(text(line, 13f, Color.rgb(176, 183, 201), false).apply {
                setPadding(0, dp(4), 0, dp(4))
            })
        }
        page.addView(space(14))
        val safety = text(
            "PRIVACY: PIN/password voice se kabhi mat bolo. Android ka apna secure unlock use karo. Payments with a valid UPI ID will show two separate confirmations before opening your UPI app; final UPI PIN/biometric sirf UPI app mein enter hoga. Unsupported purchases/deletions stay blocked.",
            12f, Color.rgb(226, 190, 138), false
        )
        safety.setPadding(dp(13), dp(13), dp(13), dp(13))
        safety.background = rounded(Color.rgb(39, 30, 25), dp(12))
        page.addView(safety)
        page.addView(space(15))
        page.addView(text(
            "IGRIS 1.0.0 • Audio is processed by the phone's selected speech service. IGRIS does not save voice recordings or PINs.",
            11f, Color.rgb(119, 127, 148), false
        ))
        setContentView(scroll)
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            showReply("Speech recognition is not available. Phone settings mein speech service enable kijiye.", ReplyLanguage.HINDI)
            return
        }
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(this).also { recognizer ->
                recognizer.setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        statusView.text = "Listening… Bolo, main sun raha hoon."
                        listenButton.text = "Listening…"
                    }
                    override fun onBeginningOfSpeech() { statusView.text = "Sun raha hoon…" }
                    override fun onRmsChanged(rmsdB: Float) = Unit
                    override fun onBufferReceived(buffer: ByteArray?) = Unit
                    override fun onEndOfSpeech() { statusView.text = "Command samajh raha hoon…" }
                    override fun onError(error: Int) {
                        listenButton.text = "🎙  Talk to IGRIS"
                        statusView.text = "Awaaz clear nahi aayi. Mic dabakar dobara bolo. (Code $error)"
                    }
                    override fun onResults(results: Bundle?) {
                        listenButton.text = "🎙  Talk to IGRIS"
                        val spoken = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                        transcriptView.text = spoken.ifBlank { "Speech detect nahi hui." }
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
            statusView.text = "Voice input start nahi ho paya: ${error.javaClass.simpleName}"
        }
    }

    private fun handleCommand(spoken: String) {
        val language = LanguageMatcher.detect(spoken)
        lastReplyLanguage = language
        when (val action = router.route(spoken)) {
            IgrisAction.TellTime -> {
                val time = SimpleDateFormat("h:mm a", Locale("en", "IN")).format(Date())
                showReply(if (language == ReplyLanguage.HINDI) "Abhi $time baj rahe hain." else "The time is $time.", language)
            }
            IgrisAction.TellDate -> {
                val locale = if (language == ReplyLanguage.HINDI) Locale("hi", "IN") else Locale("en", "IN")
                val date = SimpleDateFormat("EEEE, d MMMM yyyy", locale).format(Date())
                showReply(if (language == ReplyLanguage.HINDI) "Aaj $date hai." else "Today is $date.", language)
            }
            IgrisAction.TellBattery -> {
                val battery = getSystemService(BatteryManager::class.java)
                val level = battery?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
                showReply(if (level in 0..100) {
                    if (language == ReplyLanguage.HINDI) "Phone ki battery $level percent hai." else "Your phone battery is at $level percent."
                } else "Battery level read nahi ho paaya.", language)
            }
            IgrisAction.UnlockRequest -> showReply(
                if (language == ReplyLanguage.HINDI) "Main tumhara PIN ya password voice se nahi loonga. Phone ko Android ke PIN, pattern ya fingerprint se unlock karo."
                else "I cannot collect your PIN or password by voice. Use Android's secure PIN, pattern or fingerprint.",
                language
            )
            is IgrisAction.OpenApp -> openInstalledApp(action.query, language)
            is IgrisAction.DraftWhatsApp -> prepareWhatsAppDraft(action.message, language)
            is IgrisAction.SetAlarm -> setAlarm(action.hour, action.minute, language)
            is IgrisAction.SetTimer -> setTimer(action.seconds, language)
            is IgrisAction.SearchShopping -> searchShopping(action.query, language)
            is IgrisAction.SearchWeb -> searchWeb(action.query, language)
            is IgrisAction.Navigate -> navigate(action.destination, language)
            is IgrisAction.Dial -> openDialer(action.number, language)
            is IgrisAction.DraftSms -> draftSms(action.number, action.message, language)
            is IgrisAction.AdjustVolume -> adjustVolume(action.direction, language)
            is IgrisAction.SetVolume -> setVolume(action.percent, language)
            is IgrisAction.OpenPanel -> openSettingsPanel(action.panel, language)
            is IgrisAction.SaveNote -> saveNote(action.note, language)
            IgrisAction.OpenVideoEditor -> chooseVideoForEditor()
            IgrisAction.OpenCamera -> openCamera(language)
            IgrisAction.OpenGallery -> openGallery(language)
            is IgrisAction.SensitiveAction -> requestSensitiveApproval(action.description, language)
            IgrisAction.Help -> showReply(
                if (language == ReplyLanguage.HINDI) "Main time, date, battery, alarm, timer, volume, Wi-Fi aur Bluetooth settings, apps, WhatsApp draft, SMS draft, dialer, maps, web search, shopping search, notes aur video ko CapCut mein share kar sakta hoon."
                else "I can handle time, date, battery, alarms, timers, volume, Wi-Fi/Bluetooth settings, apps, WhatsApp/SMS drafts, dialer, maps, web and shopping searches, notes, and sharing a video to CapCut.",
                language
            )
        }
    }

    private fun openInstalledApp(query: String, language: ReplyLanguage) {
        val cleaned = query.lowercase(Locale.ROOT)
            .replace("application", "").replace("app", "").replace("cap cut", "capcut").trim()
        val aliases = mapOf("maps" to "google maps", "photos" to "google photos", "gallery" to "photos")
        val target = aliases[cleaned] ?: cleaned
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val match = packageManager.queryIntentActivities(launcher, 0).firstOrNull { info ->
            val label = info.loadLabel(packageManager).toString().lowercase(Locale.ROOT)
            label == target || label.contains(target) || target.contains(label)
        }
        if (match == null) {
            showReply(if (language == ReplyLanguage.HINDI) "$query app nahi mili. Check karo ki install hai." else "I couldn't find $query. Check whether it is installed.", language)
            return
        }
        val launch = packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
        if (launch == null) {
            showReply("Android is not exposing a launch shortcut for that app.", language)
            return
        }
        try {
            startActivity(launch)
            showReply(if (language == ReplyLanguage.HINDI) "${match.loadLabel(packageManager)} open kar raha hoon." else "Opening ${match.loadLabel(packageManager)}.", language)
        } catch (_: ActivityNotFoundException) {
            showReply("Android app launch nahi kar paaya.", language)
        }
    }

    private fun prepareWhatsAppDraft(message: String, language: ReplyLanguage) {
        val packageNames = listOf("com.whatsapp", "com.whatsapp.w4b")
        for (pkg in packageNames) {
            try {
                val share = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    setPackage(pkg)
                    putExtra(Intent.EXTRA_TEXT, message)
                }
                startActivity(share)
                showReply(if (language == ReplyLanguage.HINDI) "WhatsApp draft ready hai. Chat select karo, message check karo aur Send tum khud dabana." else "WhatsApp draft is ready. Select the chat, review the text and press Send yourself.", language)
                return
            } catch (_: ActivityNotFoundException) { }
        }
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/?text=${Uri.encode(message)}")))
            showReply("WhatsApp chat link open ho gaya. Message review karke manually send karo.", language)
        } catch (_: Exception) {
            showReply("WhatsApp open nahi ho paaya.", language)
        }
    }

    private fun setAlarm(hour: Int, minute: Int, language: ReplyLanguage) {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            putExtra(AlarmClock.EXTRA_MESSAGE, "IGRIS alarm")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        safeStart(intent, if (language == ReplyLanguage.HINDI) "Alarm screen khol di hai. Clock app mein save confirm karo." else "Alarm screen opened. Confirm and save it in your Clock app.", language)
    }

    private fun setTimer(seconds: Int, language: ReplyLanguage) {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, "IGRIS timer")
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
        }
        val duration = when {
            seconds % 3600 == 0 -> "${seconds / 3600} hour"
            seconds % 60 == 0 -> "${seconds / 60} minute"
            else -> "$seconds seconds"
        }
        safeStart(intent, if (language == ReplyLanguage.HINDI) "$duration ka timer set karne ke liye Clock app khol di hai." else "Opened Clock to set a $duration timer.", language)
    }

    private fun openSettingsPanel(panel: SettingsPanel, language: ReplyLanguage) {
        val (panelAction, fallback) = when (panel) {
            SettingsPanel.WIFI -> "android.settings.panel.action.WIFI" to Settings.ACTION_WIFI_SETTINGS
            SettingsPanel.INTERNET -> "android.settings.panel.action.INTERNET_CONNECTIVITY" to Settings.ACTION_NETWORK_OPERATOR_SETTINGS
            SettingsPanel.BLUETOOTH -> "android.settings.panel.action.BLUETOOTH" to Settings.ACTION_BLUETOOTH_SETTINGS
            SettingsPanel.NFC -> "android.settings.panel.action.NFC" to Settings.ACTION_NFC_SETTINGS
            SettingsPanel.VOLUME -> "android.settings.panel.action.VOLUME" to Settings.ACTION_SOUND_SETTINGS
            SettingsPanel.BATTERY -> "android.settings.panel.action.BATTERY_SAVER" to Settings.ACTION_BATTERY_SAVER_SETTINGS
        }
        try {
            val panelIntent = Intent(panelAction)
            if (panelIntent.resolveActivity(packageManager) != null) startActivity(panelIntent)
            else startActivity(Intent(fallback))
            showReply(if (language == ReplyLanguage.HINDI) "Phone ki ${panel.name.lowercase()} settings khol di hain." else "Opened ${panel.name.lowercase()} settings.", language)
        } catch (_: Exception) {
            showReply("Yeh settings panel is phone par available nahi hai.", language)
        }
    }

    private fun adjustVolume(direction: VolumeDirection, language: ReplyLanguage) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        when (direction) {
            VolumeDirection.UP -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
            VolumeDirection.DOWN -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
            VolumeDirection.MUTE -> audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
        }
        showReply(if (language == ReplyLanguage.HINDI) "Media volume update kar diya." else "Media volume updated.", language)
    }

    private fun setVolume(percent: Int, language: ReplyLanguage) {
        val audio = getSystemService(AUDIO_SERVICE) as AudioManager
        val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        val value = (max * percent / 100f).toInt().coerceIn(0, max)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value, AudioManager.FLAG_SHOW_UI)
        showReply(if (language == ReplyLanguage.HINDI) "Media volume $percent percent kar diya." else "Media volume set to $percent percent.", language)
    }

    private fun openDialer(number: String, language: ReplyLanguage) {
        safeStart(Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number")),
            if (language == ReplyLanguage.HINDI) "Dialer mein $number open kar diya. Call button tum khud dabana." else "Opened the dialer for $number. You press Call.", language)
    }

    private fun draftSms(number: String, message: String, language: ReplyLanguage) {
        val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$number")).apply { putExtra("sms_body", message) }
        safeStart(intent, if (language == ReplyLanguage.HINDI) "SMS draft ready hai. Review karke Send tum khud karna." else "SMS draft is ready. Review it and press Send yourself.", language)
    }

    private fun searchShopping(query: String, language: ReplyLanguage) {
        val uri = Uri.parse("https://www.google.com/search?tbm=shop&q=${Uri.encode(query)}")
        safeStart(Intent(Intent.ACTION_VIEW, uri),
            if (language == ReplyLanguage.HINDI) "Shopping search open kar di. Order aur payment tumhari double confirmation ke baad bhi merchant/UPI app mein complete hoga." else "Shopping search opened. Final order/payment still needs your confirmation in the merchant or UPI app.", language)
    }

    private fun searchWeb(query: String, language: ReplyLanguage) {
        safeStart(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=${Uri.encode(query)}")),
            if (language == ReplyLanguage.HINDI) "Google search khol di." else "Opened the Google search.", language)
    }

    private fun navigate(destination: String, language: ReplyLanguage) {
        val uri = Uri.parse("google.navigation:q=${Uri.encode(destination)}")
        val intent = Intent(Intent.ACTION_VIEW, uri).setPackage("com.google.android.apps.maps")
        try {
            if (intent.resolveActivity(packageManager) != null) startActivity(intent)
            else startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(destination)}")))
            showReply(if (language == ReplyLanguage.HINDI) "$destination ke liye map khol diya." else "Opened maps for $destination.", language)
        } catch (_: Exception) {
            showReply("Maps app open nahi ho paaya.", language)
        }
    }

    private fun saveNote(note: String, language: ReplyLanguage) {
        val prefs = getSharedPreferences("igris_notes", MODE_PRIVATE)
        val old = try { JSONArray(prefs.getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        val updated = JSONArray()
        updated.put(JSONObject().put("text", note).put("createdAt", System.currentTimeMillis()))
        for (i in 0 until old.length().coerceAtMost(49)) updated.put(old.optJSONObject(i) ?: JSONObject().put("text", old.optString(i)))
        prefs.edit().putString("items", updated.toString()).apply()
        showReply(if (language == ReplyLanguage.HINDI) "Note save kar diya: $note" else "Saved your note: $note", language)
    }

    private fun showNotes() {
        val notes = try { JSONArray(getSharedPreferences("igris_notes", MODE_PRIVATE).getString("items", "[]")) } catch (_: Exception) { JSONArray() }
        val content = if (notes.length() == 0) "Abhi koi note saved nahi hai." else (0 until notes.length()).joinToString("\n\n") { index ->
            val item = notes.optJSONObject(index)
            "• " + (item?.optString("text") ?: notes.optString(index))
        }
        AlertDialog.Builder(this).setTitle("IGRIS – Saved Notes").setMessage(content)
            .setPositiveButton("Close", null)
            .setNeutralButton("Clear notes") { _, _ ->
                AlertDialog.Builder(this).setTitle("Clear all notes?")
                    .setMessage("This cannot be undone.")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Clear") { _, _ ->
                        getSharedPreferences("igris_notes", MODE_PRIVATE).edit().clear().apply()
                        Toast.makeText(this, "Notes cleared", Toast.LENGTH_SHORT).show()
                    }.show()
            }.show()
    }

    private fun chooseVideoForEditor() {
        val picker = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "video/*"
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            startActivityForResult(picker, REQUEST_VIDEO)
            statusView.text = "Video select karo. IGRIS use CapCut/editor ko share karega."
        } catch (_: Exception) {
            showReply("Video picker open nahi ho paaya.", lastReplyLanguage)
        }
    }

    private fun shareVideoToEditor(uri: Uri) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "video/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(contentResolver, "Selected video", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val capCut = Intent(send).setPackage("com.lemon.lvoverseas")
        try {
            if (capCut.resolveActivity(packageManager) != null) {
                startActivity(capCut)
                showReply("Video CapCut ko share kar diya. Timeline mein cut/trim handle tumhe CapCut ke andar karna hoga.", lastReplyLanguage)
            } else {
                startActivity(Intent.createChooser(send, "Open video in an editor"))
                showReply("CapCut installed nahi mila, isliye compatible video editor chooser khola.", lastReplyLanguage)
            }
        } catch (_: Exception) {
            showReply("Video editor open nahi ho paaya.", lastReplyLanguage)
        }
    }

    private fun openCamera(language: ReplyLanguage) {
        safeStart(Intent(MediaStore.ACTION_IMAGE_CAPTURE),
            if (language == ReplyLanguage.HINDI) "Camera open karne ki koshish kar raha hoon." else "Opening camera.", language)
    }

    private fun openGallery(language: ReplyLanguage) {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply { type = "image/*" }
        safeStart(intent, if (language == ReplyLanguage.HINDI) "Gallery picker khol diya." else "Opened the gallery picker.", language)
    }

    private fun requestSensitiveApproval(description: String, language: ReplyLanguage) {
        approvalGate.begin(description)
        val upi = parseUpiPayment(description)
        val detail = if (upi != null) "Pay ₹${upi.first} to ${upi.second}" else description
        AlertDialog.Builder(this)
            .setTitle("First confirmation")
            .setMessage("You asked IGRIS to do:\n\n$detail\n\nThis is sensitive. Continue to the second confirmation?")
            .setNegativeButton("Cancel") { _, _ -> approvalGate.cancel(); showReply("Action cancel kar diya.", language) }
            .setPositiveButton("Continue") { _, _ -> showSecondConfirmation(detail, upi, language) }
            .setOnCancelListener { approvalGate.cancel() }
            .show()
    }

    private fun showSecondConfirmation(
        detail: String,
        upi: Pair<String, String>?,
        language: ReplyLanguage
    ) {
        if (approvalGate.stage != TwoStepApprovalGate.Stage.FIRST_CONFIRMATION_REQUIRED) return
        approvalGate.confirm()
        AlertDialog.Builder(this)
            .setTitle("Final confirmation – 2 of 2")
            .setMessage("Final check:\n\n$detail\n\nOnly continue if the amount and recipient are correct.")
            .setNegativeButton("Cancel") { _, _ -> approvalGate.cancel(); showReply("Action cancel kar diya.", language) }
            .setPositiveButton(if (upi != null) "Open UPI app" else "Confirm twice") { _, _ ->
                approvalGate.confirm()
                val approved = approvalGate.consumeApproval()
                if (approved == null) {
                    showReply("Approval complete nahi hua.", language)
                } else if (upi != null) {
                    launchUpiApp(upi.first, upi.second, language)
                } else {
                    showReply("Do confirmations complete ho gaye. Lekin is action ke liye supported merchant/service integration available nahi hai, isliye kuch execute nahi kiya.", language)
                }
            }
            .setOnCancelListener { approvalGate.cancel() }
            .show()
    }

    private fun parseUpiPayment(command: String): Pair<String, String>? {
        val match = Regex("(?i)\\bpay\\s+(?:₹|rs\\.?\\s*)?([0-9]+(?:\\.[0-9]{1,2})?)\\s+(?:to\\s+)?([a-z0-9._-]+@[a-z0-9.-]+)\\b").find(command)
            ?: return null
        val amount = match.groupValues[1].toBigDecimalOrNull() ?: return null
        if (amount <= java.math.BigDecimal.ZERO || amount > java.math.BigDecimal("1000000")) return null
        return amount.stripTrailingZeros().toPlainString() to match.groupValues[2]
    }

    private fun launchUpiApp(amount: String, upiId: String, language: ReplyLanguage) {
        val uri = Uri.Builder().scheme("upi").authority("pay")
            .appendQueryParameter("pa", upiId)
            .appendQueryParameter("pn", upiId)
            .appendQueryParameter("am", amount)
            .appendQueryParameter("cu", "INR")
            .appendQueryParameter("tn", "IGRIS approved payment")
            .build()
        try {
            startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, uri), "Choose your UPI app"))
            showReply(
                if (language == ReplyLanguage.HINDI) "UPI app khul rahi hai. Recipient aur amount dobara verify karna. UPI PIN sirf apne UPI app mein enter karna."
                else "Opening your UPI app. Verify the recipient and amount again. Enter your UPI PIN only inside your trusted UPI app.",
                language
            )
        } catch (_: Exception) {
            showReply("UPI app open nahi ho paayi. Koi payment nahi hua.", language)
        }
    }

    private fun safeStart(intent: Intent, reply: String, language: ReplyLanguage) {
        try {
            startActivity(intent)
            showReply(reply, language)
        } catch (_: Exception) {
            showReply("Yeh action is phone par available nahi hai ya compatible app nahi mili.", language)
        }
    }

    private fun requestAssistantRole() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            showReply("Is Android version par assistant role available nahi hai.", ReplyLanguage.HINDI)
            return
        }
        val manager = getSystemService(RoleManager::class.java)
        if (manager == null || !manager.isRoleAvailable(RoleManager.ROLE_ASSISTANT)) {
            showReply("Phone ka Android build third-party assistant role expose nahi karta.", ReplyLanguage.HINDI)
            return
        }
        if (manager.isRoleHeld(RoleManager.ROLE_ASSISTANT)) {
            showReply("IGRIS default assistant hai. Custom Hey Igris hotword hardware aur Android enrollment par depend karega.", ReplyLanguage.HINDI)
            return
        }
        try {
            startActivityForResult(manager.createRequestRoleIntent(RoleManager.ROLE_ASSISTANT), REQUEST_ASSISTANT_ROLE)
        } catch (_: Exception) {
            showReply("Default assistant selection screen open nahi ho paayi.", ReplyLanguage.HINDI)
        }
    }

    @Deprecated("Android role result callback")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_ASSISTANT_ROLE) {
            showReply(
                if (resultCode == RESULT_OK) "IGRIS default assistant select ho gaya. Hey Igris always-on wake phrase phir bhi device support par depend karta hai."
                else "IGRIS ko default assistant select nahi kiya gaya.",
                ReplyLanguage.HINDI
            )
        } else if (requestCode == REQUEST_VIDEO && resultCode == RESULT_OK) {
            data?.data?.let { shareVideoToEditor(it) }
        }
    }

    private fun hasMicrophonePermission(): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) startListening()
            else showReply("Microphone permission allow nahi hui. Android Settings mein enable kar sakte ho.", ReplyLanguage.HINDI)
        }
    }

    private fun showReply(message: String, language: ReplyLanguage) {
        lastReplyLanguage = language
        responseView.text = message
        statusView.text = "IGRIS replied."
        speak(message, language)
    }

    private fun speak(message: String, language: ReplyLanguage) {
        val tts = voiceEngine ?: return
        if (!ttsReady) return
        val locale = if (language == ReplyLanguage.HINDI) Locale("hi", "IN") else Locale("en", "IN")
        val result = tts.setLanguage(locale)
        if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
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
            configureAssistantWindow()
            if (hasMicrophonePermission()) {
                statusView.text = "IGRIS assistant invoked. Bolo…"
                window.decorView.post { startListening() }
            } else {
                statusView.text = "Microphone permission required."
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
        private const val REQUEST_VIDEO = 4103
    }
}
