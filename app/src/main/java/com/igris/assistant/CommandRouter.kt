package com.igris.assistant

import java.util.Locale

enum class SettingsPanel { WIFI, INTERNET, BLUETOOTH, NFC, VOLUME, BATTERY }

sealed interface IgrisAction {
    data object TellTime : IgrisAction
    data object TellDate : IgrisAction
    data object TellBattery : IgrisAction
    data object UnlockRequest : IgrisAction
    data object Help : IgrisAction
    data class OpenApp(val query: String) : IgrisAction
    data class DraftWhatsApp(val message: String) : IgrisAction
    data class SetAlarm(val hour: Int, val minute: Int) : IgrisAction
    data class SetTimer(val seconds: Int) : IgrisAction
    data class SearchShopping(val query: String) : IgrisAction
    data class SearchWeb(val query: String) : IgrisAction
    data class Navigate(val destination: String) : IgrisAction
    data class Dial(val number: String) : IgrisAction
    data class DraftSms(val number: String, val message: String) : IgrisAction
    data class AdjustVolume(val direction: VolumeDirection) : IgrisAction
    data class SetVolume(val percent: Int) : IgrisAction
    data class OpenPanel(val panel: SettingsPanel) : IgrisAction
    data class SaveNote(val note: String) : IgrisAction
    data object OpenVideoEditor : IgrisAction
    data object OpenCamera : IgrisAction
    data object OpenGallery : IgrisAction
    data class SensitiveAction(val description: String) : IgrisAction
}

enum class VolumeDirection { UP, DOWN, MUTE }

/** Conservative, offline command router. Actions are explicit and never execute payments. */
class CommandRouter {
    fun route(rawInput: String): IgrisAction {
        val input = rawInput.trim()
            .replace(Regex("(?i)^\\s*(hey\\s+)?igris[,:! ]*"), "")
            .trim()
        val lower = input.lowercase(Locale.ROOT)
        if (input.isBlank()) return IgrisAction.Help

        if (listOf("unlock", "phone kholo", "phone khol", "पासवर्ड", "password", "pin bolo", "फोन खोल", "फोन अनलॉक")
                .any { lower.contains(it) }) return IgrisAction.UnlockRequest

        if (listOf("pay", "payment", "transfer money", "send money", "buy now", "purchase",
                "place order", "checkout", "delete", "permanently remove", "पैसे भेज", "पेमेंट",
                "खरीद लो", "ऑर्डर कर", "डिलीट कर")
                .any { lower.contains(it) }) return IgrisAction.SensitiveAction(input)

        if (listOf("what time", "time kya", "time bata", "kitne baje", "samay", "समय", "टाइम",
                "कितने बजे", "वक्त क्या", "abhi time")
                .any { lower.contains(it) }) return IgrisAction.TellTime
        if (listOf("what date", "today's date", "date bata", "aaj ki date", "tarikh", "तारीख",
                "दिनांक", "आज कौन सा दिन", "aaj date")
                .any { lower.contains(it) }) return IgrisAction.TellDate
        if (listOf("battery", "battery percentage", "battery kitni", "बैटरी", "चार्ज कितना")
                .any { lower.contains(it) }) return IgrisAction.TellBattery

        parseTimer(input)?.let { return it }
        parseAlarm(input)?.let { return it }

        val whatsappMessage = extractWhatsAppMessage(input)
        if (whatsappMessage != null) return IgrisAction.DraftWhatsApp(whatsappMessage)

        val sms = Regex("(?i)^(?:sms|text message)\\s+(?:to\\s+)?([+0-9][0-9 -]{4,})\\s+(?:saying|message|likho)\\s+(.+)$").find(input)
        if (sms != null) return IgrisAction.DraftSms(sms.groupValues[1].replace(" ", "").replace("-", ""), sms.groupValues[2].trim())

        val dial = Regex("(?i)^(?:call|dial|phone lagao|कॉल करो)\\s+([+0-9][0-9 -]{4,})$").find(input)
        if (dial != null) return IgrisAction.Dial(dial.groupValues[1].replace(" ", "").replace("-", ""))

        if (lower.contains("shopping") || lower.contains("product search") || lower.contains("products dhoond") ||
            lower.contains("product dhoond") || lower.contains("shop for")) {
            val query = input.replace(Regex("(?i)shopping|product search|products dhoondho|product dhoondo|shop for"), "").trim()
                .ifBlank { "popular products" }
            return IgrisAction.SearchShopping(query)
        }

        val destination = Regex("(?i)^(?:navigate|directions|route|rasta batao|map par jao)\\s+(?:to\\s+)?(.+)$").find(input)
        if (destination != null) return IgrisAction.Navigate(destination.groupValues[1].trim())

        if (lower.contains("wifi") || lower.contains("wi-fi") || lower.contains("वाईफाई")) return IgrisAction.OpenPanel(SettingsPanel.WIFI)
        if (lower.contains("internet") || lower.contains("mobile data") || lower.contains("नेट")) return IgrisAction.OpenPanel(SettingsPanel.INTERNET)
        if (lower.contains("bluetooth") || lower.contains("ब्लूटूथ")) return IgrisAction.OpenPanel(SettingsPanel.BLUETOOTH)
        if (lower.contains("nfc")) return IgrisAction.OpenPanel(SettingsPanel.NFC)
        if (lower.contains("volume settings") || lower.contains("sound settings") || lower.contains("आवाज़ सेटिंग")) return IgrisAction.OpenPanel(SettingsPanel.VOLUME)
        if (lower.contains("battery saver") || lower.contains("power saving")) return IgrisAction.OpenPanel(SettingsPanel.BATTERY)

        if (listOf("volume up", "awaz badhao", "आवाज़ बढ़ाओ", "volume badhao").any { lower.contains(it) }) {
            return IgrisAction.AdjustVolume(VolumeDirection.UP)
        }
        if (listOf("volume down", "awaz kam", "आवाज़ कम", "volume kam").any { lower.contains(it) }) {
            return IgrisAction.AdjustVolume(VolumeDirection.DOWN)
        }
        if (listOf("mute", "sound off", "आवाज़ बंद").any { lower.contains(it) }) {
            return IgrisAction.AdjustVolume(VolumeDirection.MUTE)
        }
        Regex("(?i)(?:set )?volume(?: to)?\\s+(\\d{1,3})").find(input)?.let {
            val percent = it.groupValues[1].toIntOrNull()?.coerceIn(0, 100) ?: return@let
            return IgrisAction.SetVolume(percent)
        }

        if (listOf("edit video", "trim video", "cut video", "video edit", "video trim", "वीडियो एडिट", "वीडियो काट")
                .any { lower.contains(it) }) return IgrisAction.OpenVideoEditor
        if (listOf("open camera", "camera kholo", "कैमरा खोलो").any { lower.contains(it) }) return IgrisAction.OpenCamera
        if (listOf("open gallery", "gallery kholo", "photos kholo", "गैलरी खोलो").any { lower.contains(it) }) return IgrisAction.OpenGallery

        val note = Regex("(?i)^(?:note|save note|yaad rakhna|note kar lo|नोट लिखो)\\s*[:,-]?\\s*(.+)$").find(input)
        if (note != null) return IgrisAction.SaveNote(note.groupValues[1].trim())

        val webSearch = Regex("(?i)^(?:search(?: google)?(?: for)?|google|find)\\s+(.+)$").find(input)
        if (webSearch != null) return IgrisAction.SearchWeb(webSearch.groupValues[1].trim())

        val openMatch = Regex("(?i)^(?:open|launch|start|khol|kholo|ओपन|खोलो)\\s+(.+)$").find(input)
        if (openMatch != null) return IgrisAction.OpenApp(openMatch.groupValues[1].trim())

        if (lower == "help" || lower.contains("what can you do") || lower.contains("kya kar sakte") || lower.contains("madad")) {
            return IgrisAction.Help
        }

        val knownApps = listOf("whatsapp", "youtube", "instagram", "capcut", "chrome", "camera",
            "settings", "photos", "gallery", "calculator", "maps", "phone", "messages", "gmail",
            "spotify", "youtube music")
        val app = knownApps.firstOrNull { lower == it || lower == "$it kholo" || lower == "$it open" }
        if (app != null) return IgrisAction.OpenApp(app)

        return IgrisAction.Help
    }

    private fun extractWhatsAppMessage(input: String): String? {
        val patterns = listOf(
            Regex("(?i)^(?:send\\s+)?(?:a\\s+)?(?:whatsapp|wa)\\s+(?:message|msg)\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^whatsapp\\s+par\\s+(?:message|msg)\\s+(?:likho|bhejo)\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^message\\s+on\\s+whatsapp\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^whatsapp\\s+message\\s+likho\\s+(.+)$")
        )
        return patterns.firstNotNullOfOrNull { regex ->
            regex.find(input)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() }
        }
    }

    private fun parseTimer(input: String): IgrisAction.SetTimer? {
        val match = Regex("(?i)(?:set\\s+)?timer(?:\\s+for)?\\s+(\\d{1,4})\\s*(seconds?|secs?|minutes?|mins?|hours?|hrs?)").find(input)
            ?: return null
        val amount = match.groupValues[1].toIntOrNull() ?: return null
        val unit = match.groupValues[2].lowercase(Locale.ROOT)
        val seconds = when {
            unit.startsWith("hour") || unit.startsWith("hr") -> amount * 3600
            unit.startsWith("min") -> amount * 60
            else -> amount
        }
        if (seconds !in 1..86400) return null
        return IgrisAction.SetTimer(seconds)
    }

    private fun parseAlarm(input: String): IgrisAction.SetAlarm? {
        val regex = Regex(
            "(?i)(?:alarm|अलार्म|wake me|remind me at).*?(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?|" +
                "(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?\\s*(?:baje|बजे)?\\s*(?:alarm|अलार्म)"
        )
        val match = regex.find(input) ?: return null
        val firstForm = match.groupValues[1].isNotBlank()
        val hourText = if (firstForm) match.groupValues[1] else match.groupValues[4]
        val minuteText = if (firstForm) match.groupValues[2] else match.groupValues[5]
        val suffix = (if (firstForm) match.groupValues[3] else match.groupValues[6]).lowercase(Locale.ROOT)
        var hour = hourText.toIntOrNull() ?: return null
        val minute = minuteText.toIntOrNull() ?: 0
        if (minute !in 0..59) return null
        if (suffix == "am") {
            if (hour !in 1..12) return null
            if (hour == 12) hour = 0
        } else if (suffix == "pm") {
            if (hour !in 1..12) return null
            if (hour != 12) hour += 12
        } else if (hour !in 0..23) return null
        return IgrisAction.SetAlarm(hour, minute)
    }
}

enum class ReplyLanguage { HINDI, ENGLISH }

object LanguageMatcher {
    private val hindiWords = setOf(
        "kya", "hai", "hain", "kaise", "kaisa", "kitna", "kitne", "batao", "bata", "karo",
        "kholo", "khol", "bhejo", "likho", "mera", "mere", "meri", "aaj", "kal", "abhi",
        "samay", "banao", "karna", "chahiye", "mujhe", "tum", "aap", "please", "bhai",
        "baj", "baje", "lagao", "badhao", "kam", "dikhao", "sunao", "yaad", "rakhna"
    )

    fun detect(text: String): ReplyLanguage {
        if (text.any { it in '\\u0900'..'\\u097F' }) return ReplyLanguage.HINDI
        val words = text.lowercase(Locale.ROOT).split(Regex("[^a-z]+")).filter { it.isNotBlank() }
        val hindiCount = words.count { it in hindiWords }
        return if (hindiCount > 0) ReplyLanguage.HINDI else ReplyLanguage.ENGLISH
    }
}
