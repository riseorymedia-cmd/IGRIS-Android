package com.igris.assistant

import java.util.Locale

sealed interface IgrisAction {
    data object TellTime : IgrisAction
    data object TellDate : IgrisAction
    data object UnlockRequest : IgrisAction
    data class OpenApp(val query: String) : IgrisAction
    data class DraftWhatsApp(val message: String) : IgrisAction
    data class SetAlarm(val hour: Int, val minute: Int) : IgrisAction
    data class SearchShopping(val query: String) : IgrisAction
    data class SensitiveAction(val description: String) : IgrisAction
    data object Help : IgrisAction
}

/** A deliberately conservative, offline command router for IGRIS alpha. */
class CommandRouter {
    fun route(rawInput: String): IgrisAction {
        val input = rawInput.trim()
            .replace(Regex("(?i)^\\s*(hey\\s+)?igris[,:! ]*"), "")
            .trim()
        val lower = input.lowercase(Locale.ROOT)

        if (input.isBlank()) return IgrisAction.Help

        // Never accept or store spoken device PINs/passwords.
        if (listOf("unlock", "phone kholo", "phone khol", "पासवर्ड", "password", "pin bolo", "फोन खोल").any { lower.contains(it) }) {
            return IgrisAction.UnlockRequest
        }

        // High-impact actions are recognized but not executed in this alpha.
        if (listOf("pay", "payment", "transfer money", "send money", "buy now", "purchase", "place order", "delete", "permanently remove", "पैसे भेज", "पेमेंट", "खरीद लो", "ऑर्डर कर").any { lower.contains(it) }) {
            return IgrisAction.SensitiveAction(input)
        }

        if (listOf("what time", "time kya", "time bata", "kitne baje", "samay", "समय", "टाइम", "कितने बजे", "वक्त क्या").any { lower.contains(it) }) {
            return IgrisAction.TellTime
        }
        if (listOf("what date", "today's date", "date bata", "aaj ki date", "tarikh", "तारीख", "दिनांक", "आज कौन सा दिन").any { lower.contains(it) }) {
            return IgrisAction.TellDate
        }

        val alarm = parseAlarm(input)
        if (alarm != null) return alarm

        val whatsappMessage = extractWhatsAppMessage(input)
        if (whatsappMessage != null) return IgrisAction.DraftWhatsApp(whatsappMessage)

        if (lower.contains("shopping") || lower.contains("product search") || lower.contains("products dhoond") || lower.contains("product dhoond")) {
            val query = input
                .replace(Regex("(?i)shopping|product search|products dhoondho|product dhoondo"), "")
                .trim()
                .ifBlank { "popular products" }
            return IgrisAction.SearchShopping(query)
        }

        val openMatch = Regex("(?i)^(?:open|launch|start|khol|kholo|ओपन|खोलो)\\s+(.+)$").find(input)
        if (openMatch != null) return IgrisAction.OpenApp(openMatch.groupValues[1].trim())

        if (lower == "help" || lower.contains("what can you do") || lower.contains("kya kar sakte") || lower.contains("madad")) {
            return IgrisAction.Help
        }

        // A direct app-name command is convenient for common apps.
        val knownApps = listOf("whatsapp", "youtube", "instagram", "capcut", "chrome", "camera", "settings", "photos", "gallery")
        val app = knownApps.firstOrNull { lower == it || lower == "$it kholo" || lower == "$it open" }
        if (app != null) return IgrisAction.OpenApp(app)

        return IgrisAction.Help
    }

    private fun extractWhatsAppMessage(input: String): String? {
        val patterns = listOf(
            Regex("(?i)^(?:send\\s+)?(?:a\\s+)?(?:whatsapp|wa)\\s+(?:message|msg)\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^whatsapp\\s+par\\s+(?:message|msg)\\s+(?:likho|bhejo)\\s*[:,-]?\\s*(.+)$"),
            Regex("(?i)^message\\s+on\\s+whatsapp\\s*[:,-]?\\s*(.+)$")
        )
        return patterns.firstNotNullOfOrNull { regex -> regex.find(input)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotBlank() } }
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
    private val hindiWords = listOf("kya", "hai", "hain", "kaise", "kitna", "kitne", "batao", "karo", "kholo", "bhejo", "mera", "mere", "aaj", "kal", "abhi", "samay")

    fun detect(text: String): ReplyLanguage {
        if (text.any { it in '\u0900'..'\u097F' }) return ReplyLanguage.HINDI
        val words = text.lowercase(Locale.ROOT).split(Regex("[^a-z]+"))
        return if (words.any { it in hindiWords }) ReplyLanguage.HINDI else ReplyLanguage.ENGLISH
    }
}
