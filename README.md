# Voice Panel

A personal Android voice control panel. Tap the mic, say a command ("call mom",
"send hi to Rahul on WhatsApp", "play lofi on YouTube"), and the phone does it.

- Native Kotlin, Android 10+ (minSdk 29), built to stay light on low-end phones
  (no Compose, no AppCompat, no background work).
- 100% free and on-device: Android's speech recognizer, rule-based command matching, Android TTS.
- Listens only when you tap the mic. No wake word, nothing runs in the background.
- Sideloaded APK, not on the Play Store.

**Using the app? Read the [user guide (USAGE.md)](USAGE.md):** install, one-time setup, every command
in English and Hinglish, custom shortcuts, YouTube key, and tips for low-end phones.

## Install

1. Open the repo's **Actions** tab, pick the latest green **Build APK** run, and download
   `voice-panel-release` (recommended, smaller and faster) or `voice-panel-debug`.
2. Unzip and install the APK on the phone (allow "install unknown apps" when asked).
3. Open Voice Panel. The **Setup** screen appears once: tap **Grant all permissions**,
   then open each special access in the list.
   - **Android 13+:** sideloaded apps can't get Accessibility or Notification access until
     you allow it: Settings > Apps > Voice Panel > ⋮ (top right) > **Allow restricted settings**.
     The Setup screen has a button that opens this page.
4. Optional: set Voice Panel as the default **digital assistant app** (Settings > Apps >
   Default apps) so the assistant gesture/button opens it.

Every build is signed with the same key (`app/debug.keystore`), so new APKs install over
old ones and keep your permissions.

### YouTube API key (optional, free)

Used by the media feature to open a video directly. Add a repository secret named
`YOUTUBE_API_KEY` (Settings > Secrets and variables > Actions), or for local builds put
`YOUTUBE_API_KEY=...` in `local.properties`. Read it in code as `BuildConfig.YOUTUBE_API_KEY`
(empty string when not set, so handle that).

Or set it on the phone: type `set youtube key <your key>` in Voice Panel's text box (saved on the
device, overrides the build key; `remove youtube key` deletes it). Without a key, "play X on
YouTube" opens the results page and taps the first video by its label.

## How it works

```
mic tap -> SpeechInput (SpeechRecognizer, up to 5 alternatives)
        -> CommandRouter: TextNormalizer, then every handler's match() on every alternative
        -> best match's execute(command, match, ctx)  -> CommandResult
        -> shown on screen + spoken by Speaker (TTS)
        -> FollowUp results ask a question and listen again for the answer
```

| Path (`app/src/main/java/app/voicepanel/`) | What |
|---|---|
| `core/CommandHandler.kt` | The handler interface, `Match`, `TemplateHandler` base class |
| `core/Templates.kt` | Phrase templates: `[optional] (a\|b) {slot}` |
| `core/TextNormalizer.kt` | Lowercasing, filler removal, mis-hearing fixes |
| `core/CommandRouter.kt` | Picks the handler, handles follow-ups and errors |
| `core/HandlerContext.kt` | What handlers get: `launch(intent)`, permissions, contacts, automator |
| `core/ContactsResolver.kt`, `core/NameMatcher.kt` | Fuzzy contact lookup (shared by calls/SMS/WhatsApp) |
| `accessibility/UiAutomator.kt` | Find by text/desc/id, click, type, scroll, wait, gestures, global actions |
| `accessibility/ScreenOcr.kt` | ML Kit OCR fallback for tapping a label (Android 11+) |
| `notifications/PanelNotificationListener.kt` | Live list of notifications, with reply actions |
| `features/<name>/` | **One folder per feature.** Each has an `XxxFeature` object |
| `FeatureRegistry.kt` | Lists every feature (already includes all planned ones) |

## Adding a handler

Each feature owns one folder and one `Feature` object, which are already registered:

| Feature | Folder | Object |
|---|---|---|
| Calls & SMS | `features/calls/` | `CallsFeature` |
| WhatsApp | `features/whatsapp/` | `WhatsAppFeature` |
| YouTube & media | `features/media/` | `MediaFeature` |
| Alarms, timers, reminders | `features/alarms/` | `AlarmsFeature` |
| Phone controls & opening apps | `features/phonecontrol/` | `PhoneControlFeature` |
| Notifications | `features/notifications/` | `NotificationsFeature` |

1. Create a handler file in your feature folder:

```kotlin
package app.voicepanel.features.calls

import android.Manifest
import android.content.Intent
import android.net.Uri
import app.voicepanel.core.*

object DialHandler : TemplateHandler(
    "[make a] (call|dial|phone|ring) {name}",
    "call to {name}",
    "{name} ko (call|phone) karo",        // Hinglish
) {
    override val id = "calls.dial"
    override val examples = listOf("call mom", "dial Rahul")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        ctx.requirePermission(Manifest.permission.CALL_PHONE, "phone call")
        val people = ctx.contacts.people(ctx.contacts.find(match["name"]!!))
        return when (people.size) {
            0 -> CommandResult.Failure("I couldn't find ${match["name"]} in your contacts.")
            1 -> call(people[0].contact, ctx)
            else -> CommandResult.FollowUp(
                "Which one? " + people.take(3).joinToString(", or ") { it.contact.name }
            ) { answer, c ->
                val pick = c.contacts.find(answer.text).firstOrNull()
                if (pick == null) CommandResult.Failure("Sorry, I didn't get that.")
                else call(pick.contact, c)
            }
        }
    }

    private fun call(c: ContactsResolver.Contact, ctx: HandlerContext): CommandResult =
        if (ctx.launch(Intent(Intent.ACTION_CALL, Uri.parse("tel:" + c.number))))
            CommandResult.Success("Calling ${c.name}.")
        else CommandResult.Failure("I couldn't start the call.")
}
```

2. List it in your feature object: `override fun handlers() = listOf(DialHandler, ...)`.
3. Add template tests in `app/src/test/java/app/voicepanel/features/<name>/` (plain JUnit,
   see `core/TemplatesTest.kt`). `./gradlew testDebugUnitTest` runs them.

### Rules that keep features robust and parallel work conflict-free

- **Stay in your folder.** Only edit `features/<your feature>/` and your tests. Shared files
  (`core/`, `accessibility/`, `AndroidManifest.xml`, `FeatureRegistry.kt`) should rarely
  change; if you must, keep the change small and additive. In the manifest, add components
  only in the "Feature components" area at the end of `<application>`. Permissions for all
  planned features are already declared.
- **`match()` is cheap and pure:** text matching only. Do I/O in `execute()`
  (`withContext(Dispatchers.IO)` for blocking calls).
- **Intents first.** Use a system intent or deep link (`ctx.launch`, `ctx.launchUri`,
  `ctx.launchPackage`) whenever one exists. Use the accessibility automator only for steps
  no intent covers (e.g. pressing WhatsApp's Send).
- **Tap by label, never by position.** `automator.clickAny("Send", "भेजें")` searches text and
  content descriptions, waits for the element, and falls back to OCR. Prefer stable view
  ids (`Selector.id("com.whatsapp:id/send")`) with labels as fallback.
- **Always wait, never sleep blindly:** `waitFor`, `waitForPackage`, `waitForAny`.
- **Fail out loud.** Return `CommandResult.Failure("...")` with a short spoken reason, or throw
  `HandlerException("...")`. The router also catches crashes and missing permissions.
- **Confidence:** `TemplateHandler` returns 1.0. For fuzzy/catch-all handlers (e.g.
  "open {app}") return a lower confidence (0.6 to 0.8) or set `priority` so specific
  handlers win.
- **Hindi / Hinglish:** add templates in Roman script ("{name} ko call karo"). Global
  rewrites go in `TextNormalizer.rewrites`. Set Prefs.LANGUAGE to "hi-IN" or "en-IN" to change
  the recognizer language.
- **Low-end phones:** no background services, no polling loops outside a command, keep
  dependencies minimal, lazy-init anything heavy.

## Build locally

Android Studio (JDK 17) opens the project as is. Or: `./gradlew assembleDebug`.

## Limits worth knowing

- Mic access only while the app is on screen (Android rule). Follow-up questions are best
  asked before a handler switches to another app.
- OCR fallback needs Android 11+ and Google Play services (model downloads on first use).
