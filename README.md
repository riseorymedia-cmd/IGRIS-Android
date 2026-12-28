# IGRIS Android Assistant — 1.0.0

IGRIS is a native Android voice-command assistant. This release is a practical phone-control companion, not an unrestricted system replacement.

## Included in this release

- Hindi/Hinglish/English speech input via the phone's installed Android speech-recognition provider.
- Spoken replies via Android Text-to-Speech, with Hindi/English language selection based on the spoken command.
- Time, date and battery level.
- Alarms and countdown timers through the phone's Clock app.
- Launch installed apps (subject to Android package visibility and app launch availability).
- WhatsApp message drafts (the user chooses the chat and presses Send).
- SMS drafts and phone dialer hand-off (the user presses Send/Call).
- Wi-Fi, internet, Bluetooth, NFC, volume and battery settings panels.
- Media volume up/down/mute/set percentage.
- Web search, shopping search and Google Maps navigation hand-off.
- Local notes saved on the device, with a screen to view/clear them.
- Built-in MP4 trim tool: select a video, set start/end, save a new file in Movies/IGRIS. Start time is keyframe-based and may snap slightly earlier.
- Share a selected video to CapCut when installed, otherwise show compatible editors.
- Two separate confirmations before opening a UPI app for a clearly parsed payment command. IGRIS does not enter a UPI PIN or execute bank authorization.

## Example voice commands

- Hey Igris, time kya hai?
- Aaj ki date batao
- Battery kitni hai?
- Set alarm for 7:30 am
- Set timer for 5 minutes
- WhatsApp message: Kal milte hain
- Wi-Fi kholo / Bluetooth settings kholo
- Volume up / Set volume to 35 / Mute
- Call 9876543210
- SMS 9876543210 saying I am on my way
- Navigate to railway station
- Search Google for RBI news
- Shopping headphones
- Note: buy milk
- Trim video / Edit video

## Important Android and third-party app limits

- Android's secure lock-screen PIN, pattern or biometric must remain under Android control. IGRIS never asks for or stores a spoken device PIN/password.
- The app can request the Android default-assistant role. Invoking IGRIS from the system assistant surface may work on the device lock screen, subject to OEM policy and security state.
- This APK does not include a custom always-on Hey Igris hotword engine. Hotword availability requires Android/OEM voice-interaction and supported hotword hardware/enrollment. A normal app cannot guarantee permanent background microphone access on every Android phone.
- WhatsApp's consumer app does not expose a general public API for silently sending personal messages. IGRIS prepares a draft; you review and send it.
- CapCut's internal timeline is not a public automation API. IGRIS can trim a video itself or pass a clip to CapCut, but does not silently tap/cut CapCut's private UI.
- For UPI, IGRIS asks for two separate confirmations and then opens a UPI app with the amount and VPA. Verify the recipient and amount again in the UPI app and enter the UPI PIN only there.
- Generic shopping checkout, purchases, deletion and account changes are not automated in this release; the app will not pretend those actions were performed.

## Privacy

- No IGRIS voice recordings or transcript history are persisted by the app.
- The installed Android speech-recognition service may process audio according to its own settings and privacy policy.
- Notes are saved locally in app-private preferences.
- The app requires microphone permission only when voice input is used. Volume control uses Android's normal audio-settings permission.

## Build and verification

- Android application ID: com.igris.assistant
- Version: 1.0.0
- Minimum Android version: Android 10 (API 29)
- Target/compile SDK: 35
- Build task: :app:assembleDebug
- Unit tests: :app:testDebugUnitTest

A debug APK is for direct installation/testing. For public distribution, create a release build signed with a user-controlled release key and test it on the target phone.
