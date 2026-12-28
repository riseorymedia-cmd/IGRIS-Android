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

    @Test fun recognizesTimerInMinutes() {
        assertEquals(IgrisAction.SetTimer(300), router.route("set timer for 5 minutes"))
    }

    @Test fun routesWhatsappToDraftInsteadOfSending() {
        assertEquals(IgrisAction.DraftWhatsApp("Kal milte hain"), router.route("WhatsApp message Kal milte hain"))
    }

    @Test fun recognizesWifiSettingsPanel() {
        assertEquals(IgrisAction.OpenPanel(SettingsPanel.WIFI), router.route("wifi kholo"))
    }

    @Test fun recognizesBluetoothSettingsPanel() {
        assertEquals(IgrisAction.OpenPanel(SettingsPanel.BLUETOOTH), router.route("open bluetooth settings"))
    }

    @Test fun recognizesVolumeUp() {
        assertEquals(IgrisAction.AdjustVolume(VolumeDirection.UP), router.route("volume up"))
    }

    @Test fun recognizesVolumePercentage() {
        assertEquals(IgrisAction.SetVolume(35), router.route("set volume to 35"))
    }

    @Test fun recognizesDialRequest() {
        assertEquals(IgrisAction.Dial("9876543210"), router.route("call 98765 43210"))
    }

    @Test fun recognizesSmsDraft() {
        assertEquals(IgrisAction.DraftSms("9876543210", "I am on my way"), router.route("sms 98765 43210 saying I am on my way"))
    }

    @Test fun recognizesNavigationRequest() {
        assertEquals(IgrisAction.Navigate("railway station"), router.route("navigate to railway station"))
    }

    @Test fun recognizesVideoEditingIntent() {
        assertEquals(IgrisAction.OpenVideoEditor, router.route("trim video"))
    }

    @Test fun recognizesNote() {
        assertEquals(IgrisAction.SaveNote("Buy milk"), router.route("note Buy milk"))
    }

    @Test fun recognizesShoppingSearch() {
        assertEquals(IgrisAction.SearchShopping("headphones"), router.route("shopping headphones"))
    }

    @Test fun blocksSpokenPinUnlockRequest() {
        assertEquals(IgrisAction.UnlockRequest, router.route("Phone unlock karo, password suno"))
    }

    @Test fun sensitiveActionsAreNotExecuted() {
        assertTrue(router.route("Pay 500 to ayush@upi") is IgrisAction.SensitiveAction)
    }

    @Test fun matchesReplyLanguageForHinglish() {
        assertEquals(ReplyLanguage.HINDI, LanguageMatcher.detect("time kya hai abhi"))
    }

    @Test fun matchesEnglishLanguage() {
        assertEquals(ReplyLanguage.ENGLISH, LanguageMatcher.detect("Tell me the current time"))
    }
}
