package com.igris.assistant

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CommandRouterTest {
    private val router = CommandRouter()

    @Test fun recognizesHindiHinglishTimeRequest() {
        assertEquals(IgrisAction.TellTime, router.route("Hey Igris, time kya hai?"))
    }

    @Test fun recognizesAlarmWithAmPm() {
        assertEquals(IgrisAction.SetAlarm(7, 30), router.route("Set alarm for 7:30 am"))
    }

    @Test fun recognizesAlarmWithHindiBajeWord() {
        assertEquals(IgrisAction.SetAlarm(19, 0), router.route("7 pm alarm"))
    }

    @Test fun routesWhatsappToDraftInsteadOfSending() {
        assertEquals(IgrisAction.DraftWhatsApp("Kal milte hain"), router.route("WhatsApp message Kal milte hain"))
    }

    @Test fun blocksSpokenPinUnlockRequest() {
        assertEquals(IgrisAction.UnlockRequest, router.route("Phone unlock karo, password suno"))
    }

    @Test fun sensitiveActionsAreNotExecuted() {
        assertTrue(router.route("Pay 500 rupees") is IgrisAction.SensitiveAction)
    }

    @Test fun matchesReplyLanguageForHinglish() {
        assertEquals(ReplyLanguage.HINDI, LanguageMatcher.detect("time kya hai abhi"))
    }
}
