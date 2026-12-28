# IGRIS — Android personal assistant (Alpha 0.1.1 build-ready)

IGRIS is a native Kotlin Android starter project for a personal, voice-driven phone assistant. The current milestone is intentionally conservative: it proves basic voice I/O and a small set of safe Android actions before adding broader automation.

## Implemented in this alpha

- Native Android app screen branded **IGRIS**.
- Microphone permission requested only when the user taps **Talk to IGRIS**.
- Android `SpeechRecognizer` voice input and `TextToSpeech` spoken replies.
- Simple Hindi/Hinglish/English response-language heuristic; on Android 14+ the request also asks compatible speech services to switch between Hindi and English automatically.
- Current time and date responses.
- Alarm creation through the system Clock app (`ACTION_SET_ALARM`). The user confirms the alarm in Clock.
- Open a launcher app by installed app label (e.g. WhatsApp, YouTube, CapCut, Chrome).
- WhatsApp share intent that prepares a message draft. The user selects the chat and presses Send; this app does not silently send WhatsApp messages.
- Shopping search opened in the browser. No checkout or payment is performed.
- Android Assistant role request using `RoleManager.ROLE_ASSISTANT` and an `ACTION_ASSIST` intent filter.
- `TwoStepApprovalGate` helper and tests for two distinct confirmations before a future high-impact adapter can proceed.
- No app-side recording or persistent transcript history.

## Important platform boundaries

1. **Voice PIN unlock is not implemented and must not be implemented.** IGRIS will never ask the user to speak their Android PIN, password, or recovery code. Device unlock stays with Android's secure PIN/pattern/biometric UI.
2. **"Hey Igris" always-on wake word is not implemented in alpha 0.1.** Selecting IGRIS as Android's assistant does not by itself make a custom wake phrase available. A real always-on hotword needs an eligible `VoiceInteractionService` hotword integration, device/OEM support and, where applicable, a compatible enrolled keyphrase model. Do not emulate this with a permanent `SpeechRecognizer` loop.
3. **Lock-screen scope is limited.** An assistant affordance may show assistant UI over the keyguard, but Android keeps protected device content and unlock gated by the system.
4. **WhatsApp personal-account auto-send is not implemented.** The current flow creates a draft/share handoff; it does not bypass the user's review/send action.
5. **Video editing is not automated in this alpha.** IGRIS can launch CapCut if installed. Direct timeline inspection, cuts, trims and export need a separate, user-enabled editor integration and device testing.
6. **Payments, purchases, money transfers, destructive operations and other high-impact actions are blocked.** The two-step helper is included, but no financial or destructive adapter is connected. Future integrations must show the exact action, amount/recipient/item, then require two separate user confirmations before proceeding.
7. Speech recognition and TTS quality/language availability depend on Android's installed speech and voice services. The alpha starts recognition in `hi-IN` and applies a best-effort Hindi/Hinglish/English reply heuristic.

## Build APK using GitHub Actions (works from a phone browser)

This project includes `.github/workflows/build-apk.yml`. After the project files are pushed to a GitHub repository, the workflow runs unit tests, compiles the debug APK, and publishes it as an Actions artifact. The artifact is named `IGRIS-debug-APK`. GitHub-hosted runners download the Android SDK and Gradle during the workflow.

1. On GitHub, create a new empty repository.
2. Extract this ZIP so the repository root contains `settings.gradle.kts`, `build.gradle.kts`, `app/`, and `.github/` (do not upload the ZIP as a single file).
3. Upload the extracted project contents to the repository's `main` branch and commit them.
4. Open the repository's **Actions** tab and select **Build IGRIS APK**. Wait for the run to finish successfully.
5. Open the completed workflow run and download the `IGRIS-debug-APK` artifact. Extract it; install `app-debug.apk` on your Android phone. Android may ask you to allow installation from that browser/file manager.

The debug APK is signed with Android's debug key by the build runner. It is suitable for personal testing, not a Play Store release. A successful GitHub build has not yet been observed from this workspace.

## Build in Android Studio

1. Install a recent Android Studio version with Android SDK Platform 35 and JDK 17.
2. Open this `IGRIS-Android` folder as an existing Gradle project.
3. Let Android Studio sync Gradle and download the Android Gradle Plugin/Kotlin plugin dependencies.
4. Connect an Android phone with USB debugging enabled, or use an emulator.
5. Run the `app` configuration. Grant microphone permission when asked.
6. Tap **Set IGRIS as default Android assistant** and approve the system dialog if you want to test the assistant role.
7. Tap **Talk to IGRIS** and try: `time kya hai`, `aaj ki date batao`, `set alarm for 7:30 am`, `open YouTube`, `WhatsApp message Kal milte hain`, or `shopping headphones`.

To generate a debug APK in Android Studio, choose **Build > Build Bundle(s) / APK(s) > Build APK(s)**. The output is usually under `app/build/outputs/apk/debug/`.

## Known build environment limitation

This source project was created in an environment without Android SDK, Gradle, or an Android device/emulator attached. Therefore it has **not** been compiled, installed, or device-tested here, and no verified APK is included. The unit tests are included for Android Studio/Gradle execution.

## Suggested next milestones

- Compile, install and fix device-specific issues on the target Oppo/Android 16 phone.
- Add a proper Android `VoiceInteractionService` session and evaluate whether the target firmware exposes supported custom hotword enrollment for "Hey Igris".
- Add local contacts-based WhatsApp recipient selection and a careful message-review flow, subject to supported APIs.
- Add a user-enabled accessibility/editor adapter for selected editing workflows, with a visible foreground indicator and per-app allowlist.
- Add shopping provider integrations with item/price/merchant review and two-step purchase confirmation.
- Expand test coverage across Hindi, Roman Hindi, Hinglish, English, app labels and action failures.
