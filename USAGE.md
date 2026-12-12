# Voice Panel user guide

Tap the mic, say what you want, and the phone does it. Everything runs on your phone, for free.
This guide covers installing, the one-time setup, every command, and how to get the best out of it.

- [1. Install](#1-install)
- [2. One-time setup](#2-one-time-setup)
- [3. Talking to it](#3-talking-to-it)
- [4. Commands](#4-commands)
- [5. Your own shortcuts](#5-your-own-shortcuts)
- [6. YouTube API key (optional, free)](#6-youtube-api-key-optional-free)
- [7. Best recognition on low-end phones](#7-best-recognition-on-low-end-phones)
- [8. Known limits](#8-known-limits)
- [9. Troubleshooting](#9-troubleshooting)

## 1. Install

1. On GitHub, open the repo's **Actions** tab, then **Build APK**. Open the newest run with a
   green tick on `main` and, under **Artifacts**, download **voice-panel-release**
   (you need to be signed in to GitHub to download).
2. The download is a zip. Unzip it on the phone (the Files app can) or on a computer and copy the
   `.apk` to the phone.
3. Tap the APK. Android asks to allow **Install unknown apps** for the app you opened it from
   (Files, Chrome…). Allow it, go back, tap **Install**.
4. Updating later: install the newer APK the same way. Every build uses the same signing key, so it
   installs over the old one and keeps your permissions and shortcuts.

If Play Protect warns "unsafe app", tap **More details > Install anyway**. It warns because the app
isn't from the Play Store.

## 2. One-time setup

Open Voice Panel. The **Setup** screen appears on first launch (it's also reachable from the main
screen later). Do it once and you're done.

### Step 1: Allow restricted settings (Android 13 and newer)

Android 13+ blocks sideloaded apps from Accessibility and Notification access until you allow it.
Do this **before** the Accessibility and Notification steps, or those switches stay greyed out.

1. In Setup, tap **Allow restricted settings** (it opens Voice Panel's App info page).
   You can also go to **Settings > Apps > Voice Panel**.
2. Tap **⋮** at the top right, then **Allow restricted settings**, and confirm with your PIN or fingerprint.
3. If the ⋮ menu has no such item, first try to turn on Voice Panel under Accessibility once
   (it'll be refused), then come back: the item appears after that first attempt.

Android 10–12 don't need this step.

### Step 2: Grant all permissions

Tap **Grant all permissions** and allow each prompt. What each is for:

| Permission | Why it's needed | Without it |
|---|---|---|
| Microphone \* | Hears your command when you tap the mic | The app can't work (you can still type) |
| Contacts | Finds "mom" or "Rahul" for calls, SMS, WhatsApp | You'd have to say numbers |
| Phone calls | Places calls directly | Opens the dialer for you to press call |
| Phone state | Knows a call is active (answer, hang up, speaker) | Call controls are unreliable |
| Answer and end calls | "Answer", "hang up", "reject" | Those commands fail |
| Call log | "Redial", "call back", "who called me" | Those commands fail |
| Send SMS | Sends texts by voice | SMS commands fail |
| Read SMS | "Read my last message" | SMS reading fails |
| Notifications (Android 13+) | Shows reminder and status notifications | You won't see some reminders |
| Nearby devices / Bluetooth (Android 12+) | Bluetooth on/off | Bluetooth toggle fails |

### Step 3: Special access (one tap each, then a switch)

| Access | Why it's needed | Without it |
|---|---|---|
| **Screen control (Accessibility)** | Presses buttons in other apps: WhatsApp's Send, the Wi‑Fi switch, the first YouTube video, screenshots, lock screen, recent apps | Those pages open but you finish with a tap |
| **Notification access** | Reads notifications aloud, replies to them, clears them | Notification commands fail |
| **Modify system settings** | Brightness | Brightness commands fail |
| **Do Not Disturb access** | Silent, vibrate, DND on/off | Those commands fail |
| **Alarms and reminders** (Android 12+) | Exact-time reminders | Reminders may be late |

For Accessibility: open it, find **Voice Panel** under *Installed apps* / *Downloaded apps*, switch
it on. Voice Panel only acts on the screen while you're running a command; it doesn't read or send
anything otherwise.

### Step 4 (optional): Open it with the assistant gesture

**Settings > Apps > Default apps > Digital assistant app > Voice Panel.** Now long-pressing home
(or the corner swipe / power button, depending on the phone) opens Voice Panel ready to listen.
Easiest way to use it hands-free-ish.

## 3. Talking to it

- Tap the **mic**, speak, wait for the reply. It shows and speaks the result.
- Talk naturally. "Please", "can you", "hey" and "thanks" are ignored.
- English, Hindi words in Roman script (Hinglish) and mixes all work: "mom ko call karo".
- If it asks a question back ("Which Rahul?", "What should I say?"), just answer. It listens again
  automatically. Say **cancel** / **rehne do** to drop it.
- You can also **type** a command in the text box. Handy for long ones or in a quiet room.
- Say **"what can you do"** for a quick list on screen.

## 4. Commands

Words in *italics* are examples; say your own. Each feature works in English and Hinglish.

### Calls

| Say | What happens |
|---|---|
| "call *mom*", "ring *Rahul*", "call *98765 43210*" | Calls the contact or number. If several match, it asks which one |
| "call *mom* on speaker", "*papa* ko speaker pe call karo" | Calls with speaker on |
| "*Rahul* ko call karo", "*didi* ko phone lagao" | Hinglish |
| "answer", "pick up", "answer on speaker", "call uthao" | Answers a ringing call |
| "hang up", "reject the call", "call kaat do" | Ends or rejects |
| "speaker on" / "speaker off" | During a call |
| "redial", "call again", "dobara call karo" | Calls the last number you dialed |
| "call back", "return the missed call", "wapas call karo" | Calls whoever last called you |
| "who called me", "any missed calls", "kisne call kiya" | Reads the last caller / missed calls |

### SMS

| Say | What happens |
|---|---|
| "text *mom* saying *I'm running late*" | Sends straight away (no confirmation) |
| "send a message to *Rahul* saying *see you at 5*" | Same |
| "send *ok* to *Priya*" | Same |
| "*Rahul* ko message bhejo ki *main aa raha hoon*" | Hinglish |
| "message *Rahul*" | Asks what to say |
| "read my last message", "any new messages", "messages padho" | Reads SMS aloud; after reading you can say "reply *ok*" |
| "read messages from *mom*", "what did *Rahul* text me", "*mom* ka message sunao" | From one person |

Naming WhatsApp, Telegram or email in the sentence sends it there instead of SMS.

### WhatsApp

| Say | What happens |
|---|---|
| "WhatsApp *Rahul* *I'm running late*" | Opens the chat, types and presses Send |
| "send *good morning* to *mom* on WhatsApp" | Same |
| "send a WhatsApp to *Priya* saying *call me*" | Same |
| "*Rahul* ko WhatsApp karo ki *main late hoon*" | Hinglish |
| "WhatsApp pe *mom* ko bolo *khana kha liya*" | Hinglish |
| "open WhatsApp chat with *Priya*", "*Rahul* ka WhatsApp chat kholo" | Opens the chat only |
| "... on WhatsApp Business" | Uses WhatsApp Business |

Pressing Send needs Screen control on. Without it the message is typed in and you tap Send.

### YouTube and music

| Say | What happens |
|---|---|
| "play *lofi* on YouTube", "YouTube pe *arijit songs* chalao" | Plays the top video |
| "play *kesariya*", "*kesariya* bajao" | Same, YouTube is assumed |
| "play the second one", "number 3", "teesra wala chalao", "next one" | Picks another result from the last search |
| "search *cooking videos* on YouTube", "YouTube pe *news* dhundo" | Opens results without playing |
| "pause", "resume", "next song", "previous song", "gaana band karo", "agla gaana" | Controls whatever is playing (YouTube, Spotify, any player) |
| "volume up", "louder", "volume down", "volume 50 percent", "volume 7", "mute", "unmute", "volume badhao", "awaaz kam karo" | Media volume |
| "what's the volume" | Reads it |

With a YouTube API key (section 6) videos open instantly. Without one, it opens the results page and
taps the first video (needs Screen control).

### Alarms, timers, reminders, calendar

| Say | What happens |
|---|---|
| "alarm 6 am", "set an alarm for 7:30", "wake me up at 7 every weekday" | Sets the alarm in your Clock app |
| "subah 6 baje ka alarm laga do", "mujhe 5 baje utha dena" | Hinglish |
| "timer 10 minutes", "set a timer for 12 minutes for pasta", "5 minute ka timer lagao" | Starts a timer |
| "remind me at 8 to drink water", "remind me in 10 minutes to check the oven" | Reminder (see below) |
| "mujhe 8 baje paani peene ki yaad dilana" | Hinglish reminder |
| "add a meeting with *Rahul* tomorrow at 5 pm", "add *dentist* to my calendar on Friday at 11" | Calendar event |
| "show my alarms", "show my timers", "stop the timer", "cancel the 6 am alarm", "turn off all alarms" | Manage them |

Reminders within the next 24 hours become a labelled alarm or timer in the Clock app, so they ring
even if Voice Panel is closed. Further out they become a calendar event with a notification.

### Phone controls

| Say | What happens |
|---|---|
| "turn on wifi", "bluetooth off", "mobile data on", "airplane mode on", "location on", "NFC off", "wifi band karo" | Opens the system switch and flips it (Screen control) |
| "torch on", "flashlight off", "torch jalao" | Flashlight |
| "brightness 30 percent", "increase brightness", "dim the screen", "auto brightness on", "brightness kam karo" | Screen brightness |
| "silent mode", "vibrate mode", "normal mode", "phone silent karo", "turn on do not disturb", "DND off" | Ringer and DND |
| "ringer volume up", "set alarm volume to 80 percent", "mute ringer" | Ringer / alarm / call volume (plain "volume" is media) |
| "battery level", "is the phone charging", "battery kitni hai" | Battery |
| "take a photo", "take a selfie", "record a video", "open camera", "photo lo" | Camera |
| "take a screenshot", "screenshot lo" | Screenshot |
| "go home", "recent apps", "open quick settings", "open notifications panel", "lock the phone", "power menu" | Navigation |
| "open *Instagram*", "launch calculator", "*PhonePe* kholo" | Opens any installed app by name (nicknames like insta, yt, gpay work) |
| "search for *weather tomorrow*", "google *best biryani near me*", "*cricket score* google karo" | Web search |
| "navigate to *the airport*", "take me home", "walking directions to *the park*", "*India Gate* ka rasta dikhao" | Google Maps |

### Notifications

| Say | What happens |
|---|---|
| "read my notifications", "any new notifications", "notifications sunao" | Reads them aloud, then offers to reply |
| "read my WhatsApp notifications", "Instagram ke notifications padho" | From one app |
| "reply to *Rahul* *I'm on my way*", "*Rahul* ko reply karo *ok*" | Replies from the notification (WhatsApp, Telegram, Messages, most chat apps) |
| "clear my notifications", "clear WhatsApp notifications", "saare notifications hata do" | Dismisses them |

### Basics and app settings

| Say | What happens |
|---|---|
| "what time is it", "kitne baje hain", "what's the date" | Time and date |
| "what can you do", "help" | Command list |
| "set language to Hindi" / "set language to English" / "set language to default", "Hindi mein bolo" | Recognizer language (from the next tap) |
| "offline recognition on" / "off" | Ask the recognizer to stay on the phone (section 7) |
| "set youtube key *…*", "remove youtube key", "is my youtube key set" | YouTube API key (section 6) |

## 5. Your own shortcuts

One phrase can run several commands.

- **Create:** "create shortcut *good night* to turn on do not disturb and turn off wifi and set alarm
  for 6 am". Steps are split on "and", "then", "after that", "phir", "aur" or commas.
  Also works: "when I say *leaving home* then turn off wifi and turn on bluetooth".
- **Run:** just say the name: "good night".
- **List:** "list my shortcuts". **Delete:** "delete shortcut *good night*".
- Saying "create a shortcut" alone makes it ask for the name and steps.

A "good night" shortcut is added on first run (DND on, torch off). Change it by creating one
with the same name. Shortcuts beat built-in commands, so don't name one "call mom".

Ideas: "good morning" (DND off, normal mode, play *bhajan* on YouTube, battery level),
"driving" (bluetooth on, navigate to office), "meeting" (silent mode, brightness 20 percent).

## 6. YouTube API key (optional, free)

The key lets "play X on YouTube" open the exact video instantly instead of tapping the results page.
Free tier: 10,000 units a day, about 100 searches a day, which is plenty for one person. No card needed.

1. Go to <https://console.cloud.google.com/> and sign in with any Google account.
2. Top bar: **Select a project > New project**, name it "voice panel", **Create**.
3. Menu **APIs & Services > Library**, search **YouTube Data API v3**, open it, **Enable**.
4. **APIs & Services > Credentials > Create credentials > API key**. Copy the key (starts with `AIza`).
5. Optional but wise: **Edit API key > API restrictions > Restrict key > YouTube Data API v3**.
6. In Voice Panel, **type** in the text box: `set youtube key AIza...` (paste the key). It's saved on the
   phone only. Check with "is my youtube key set".

Alternative for builds: add a GitHub repository secret named `YOUTUBE_API_KEY`
(Settings > Secrets and variables > Actions); the next build includes it. A key set on the phone wins.

If it says the daily limit is used up, it falls back to the results page until midnight Pacific time.

## 7. Best recognition on low-end phones

- **Use Google's speech services.** Install or update *Speech Recognition & Synthesis from Google*
  (or the Google app) from the Play Store. It's the engine Voice Panel uses.
- **Download offline speech** for your language: Settings > System > Languages & input > On-screen /
  Virtual keyboard > Google voice typing > **Offline speech recognition** > add English (India) and Hindi.
  Then say "offline recognition on". It is faster and works without data. If it stops understanding you,
  say "offline recognition off".
- **Pick the right language.** Mostly Hinglish with Indian names? Try "set language to Hindi".
  Mostly English? "set language to English" (uses Indian English, good with Indian names).
- **Speak after the beep / when the mic turns active**, a normal pace, one command at a time. Hold the
  phone 20–30 cm away; avoid fans and TV.
- **Contact names:** save contacts the way you say them ("Mom", "Papa", "Rahul Office"). Short,
  distinct names recognise best. If a name is often misheard, add a nickname in the contact.
- **Speed:** keep Voice Panel open in recents instead of swiping it away, and set it as the digital
  assistant (setup step 4) so it opens in one gesture. Turn off battery optimisation only if the
  phone kills it mid-command (Settings > Apps > Voice Panel > Battery > Unrestricted).
- **Typing works too:** long WhatsApp messages are more accurate typed in the text box.
- Use the **release** APK; it's smaller and faster than the debug one.

## 8. Known limits

- **Tap to talk only.** No wake word and nothing listens in the background (by design, saves battery).
  Android also only allows the mic while Voice Panel is on screen.
- **WhatsApp voice/video calls** aren't supported yet. Messages and opening chats are.
- **Wi‑Fi, Bluetooth, mobile data, airplane mode, location, NFC:** Android 10+ doesn't let apps flip
  these directly. Voice Panel opens the switch and taps it with Screen control. Without it you tap.
  Mobile data and airplane mode pages differ a lot between brands, so they may need your tap.
- **SMS is sent immediately**, no read-back. Say it carefully, or type.
- **Buttons in other apps change with updates.** If WhatsApp or YouTube redesign, tapping Send / the
  first video can stop working until the app is updated. Labels are used (not screen positions),
  with on-screen text recognition as a fallback on Android 11+ with Google Play services.
- **Reminders** use your Clock and Calendar apps. Phones without a calendar app can't take reminders
  more than a day out.
- **Hindi in Devanagari script** isn't matched; Hindi is understood when the recognizer writes it in
  Roman script, which it usually does for Hinglish. If "set language to Hindi" returns Devanagari
  text that isn't understood, switch back to English.
- **Notification reply** works only for apps whose notifications have a Reply button.
- Some brands (Xiaomi/MIUI, Oppo, Vivo, Realme) block "pop up windows while running in background"
  or "autostart": if apps don't open from Voice Panel, allow those for it in the app's permission page.

## 9. Troubleshooting

| Problem | Fix |
|---|---|
| Accessibility / Notification switch greyed out | Do setup step 1 (Allow restricted settings) |
| "Screen control is off" | Settings > Accessibility > Voice Panel > on. Some phones turn it off after updates or when the app is killed; turn it on again |
| "I need the … permission" | Open Setup from the main screen and grant it |
| It hears the wrong thing | Section 7; or type the command |
| "Sorry, I don't know how to do that" | Rephrase closer to the examples above, or say "what can you do" |
| Calls the wrong contact | Say the full name, or answer its "Which one?" question |
| YouTube opens results but doesn't play | Turn on Screen control, or add an API key |
| New APK won't install over the old one | Only happens if the old one came from a different build source; uninstall it and install again |
