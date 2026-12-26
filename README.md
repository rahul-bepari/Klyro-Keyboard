<p align="center">
  <img src="docs/logo.png" alt="Klyro Keyboard logo: a shield with the letter K and a padlock above a keyboard" width="140">
</p>
<h1 align="center">Klyro Keyboard</h1>
<p align="center"><b>Offline. Private. Lightweight.</b><br>A glass-style Android keyboard that has no internet permission.</p>

## Screenshots

| Dark | Light | Wallpaper |
|---|---|---|
| <img src="docs/screenshots/dark.png" alt="Keyboard in the dark glass theme" width="240"> | <img src="docs/screenshots/light.png" alt="Keyboard in the light glass theme" width="240"> | <img src="docs/screenshots/wallpaper.png" alt="Keyboard over a fern wallpaper" width="240"> |

| Emoji | Settings |
|---|---|
| <img src="docs/screenshots/emoji.png" alt="Emoji panel with category tabs" width="240"> | <img src="docs/screenshots/settings.png" alt="Settings screen with grouped cards" width="240"> |

## Privacy
- **One permission: vibration**, for key taps. No internet or microphone access.
- No accounts, analytics, ads or third-party services.
- Typed text is not saved or logged.
- Clipboard history stays in memory and is cleared when Android closes the keyboard.
- Shortcuts and wallpaper that you add are stored encrypted on your phone.

Details: [Privacy policy](PRIVACY.md).

## Features
**Typing**
- QWERTY with number row, symbol pages and number pad
- Word predictions, spelling and simple grammar underline (English)
- Auto-capitalization, double space for full stop, long-press accents
- My shortcuts for your phone number or email
- Text editing keys and one-handed mode
- Haptic tap and optional typing sound; the grammar panel can be switched off

- Bangla, Hindi, Arabic, Spanish and French layouts with word predictions
- Optional auto-correction (off by default) and a sentence check above the keys
- Copied emails, phone numbers and links are saved as separate clips

**Look**
- Dark and light glass themes, or your own wallpaper
- Adjustable corner radius, key opacity and dimming

**Panels**
- Emoji with search, skin tones and recents (your phone's font decides which show)
- Clipboard history: up to 200 entries, search, pin, 24-hour expiry

## Install
Requires Android 8.0 or newer.

1. Download `Klyro-Keyboard-v1.2.0.apk` from [Releases](../../releases).
2. Open it and allow installation if Android asks.
3. Open Klyro Keyboard, tap **Enable**, then **Choose keyboard**.

Android warns that any new keyboard may collect what you type. This is shown for every third-party keyboard.
Some countries and newer Android versions restrict apps from unverified developers.

## Build from source (Windows)
```powershell
powershell -ExecutionPolicy Bypass -File .\build-apk.ps1   # first time: downloads the tools
powershell -ExecutionPolicy Bypass -File .\release.ps1     # signed APK and checks
```
`build-apk.ps1` downloads Java, the Android SDK and Gradle into `C:\glass-tools` and asks you to accept Google's licences.
`release.ps1` stops if it finds any permission except vibration, or a debuggable build, and scans the code for network and logging calls.

## Known limits
- No floating mode, voice typing or swipe typing.
- Spelling, grammar and auto-correction are English only, and grammar covers a few common mistakes.
- Some apps do not show the red underline inside their text box.
- On some Samsung phones, opening the Assistant menu may close the keyboard.

## Security
No software can be guaranteed unhackable. A rooted or infected phone, a harmful accessibility app or a modified copy of this APK can expose typing. Download only from this repository. To report a security problem, email rahulbepari35@gmail.com.

## Licence
Code: [Apache-2.0](LICENSE). Word lists and emoji data: see [NOTICE](NOTICE.md). [Terms of use](TERMS.md).

Developed by Rahul Bepari.
