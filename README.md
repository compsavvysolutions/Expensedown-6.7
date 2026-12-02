# ExpenceDown (Android)

By Compsavvy – *where technology meets business*. Logo: the Compsavvy corner brackets framing a down arrow.

Kotlin • Jetpack Compose (Material 3) • Room • ML Kit on-device OCR • Navigation with glide transitions.
Min Android 8.0 (API 26), targets Android 15 (API 35).

## Build
1. Install **Android Studio Ladybug (2024.2) or newer**.
2. *File → Open* → select this folder. Let Gradle sync (Android Studio creates the Gradle wrapper itself).
3. Run on a phone/emulator, or *Build → Build APK(s)*.
4. Unit tests: right-click `app/src/test` → *Run Tests* (they encode real OCR output from the supplied screenshots).

If sync reports a version mismatch, let Android Studio apply the suggested AGP / Kotlin upgrade.

## How the features map to your list
| Request | Where |
|---|---|
| Glide page transitions | `ui/Nav.kt` (direction-aware slide + fade) |
| Logo / icon | adaptive icon combining the Compsavvy brackets with a down arrow (`res/drawable/ic_launcher_foreground.xml`), full logo on splash/welcome |
| Register + time-based welcome | `ui/screens/Onboarding.kt` ("Good morning/afternoon/evening/night, <Name>", "from Compsavvy") |
| Screenshot reading | `core/Ocr.kt` (ML Kit) + `core/Parsing.kt` `ScreenshotParser` |
| Paid vs received | "Paid to/Payment to" + "Debited from" = expense; "Received from" + "Credited to" = income (never counted as expense); "Failed" rows skipped |
| Approve each / add without checking | `ui/screens/Review.kt`, switch on Import, Review and Settings; doubtful entries always ask |
| Animations | scanning laser, success tick, staggered cards, animated charts, gauges |
| UPI entries | Screenshots, Share/paste of a payment or bank-SMS text, voice. (Background SMS / notification reading was removed: it makes Google Play Protect block sideloaded installs.) |
| Gemini, all languages | Share → ExpenceDown, or select text → "Add to ExpenceDown"; optional Gemini API key for every language |
| Dashboard / reports | Home + Reports (donut, bars, 6-month trend, top places), CSV export |
| Optional limits | Limits screen; dashboard gauges turn amber at 75%, red + pulsing when exceeded; nothing shown if unset |
| Profile photo | Register + Profile, shown on dashboard |
| Extras | recurring expenses, merchant-category learning, duplicate detection, search/filter, swipe-delete + undo, app lock, dark mode, voice input |

## Honest limits
* Android cannot read other UPI apps' data directly; notifications + SMS are the supported route and need user permission.
  Google Play restricts SMS permission – fine for personal/sideloaded use, needs a declaration for Play Store release.
* Gemini cannot push data into apps. Use Share / text-selection (or the optional API key for multilingual parsing).
* The Gemini key is stored in app-private SharedPreferences (not encrypted).
* Screenshot layouts other than the PhonePe-style rows (Paid to / Received from) may need parser tweaks – send samples.

## Continuous integration
`.github/workflows/android.yml` runs the unit tests and builds a debug APK on every push (download it from the
workflow's *Artifacts*). To create a Gradle wrapper for local use, run `gradle wrapper` once in Android Studio's terminal.

## Privacy
No data leaves the phone except optional Gemini calls (only when you add an API key). Never commit API keys or keystores.

## Get the APK from GitHub (no Android Studio needed)
1. Push this repo to GitHub (branch `main`).
2. Open the **Actions** tab → **Android CI** → it starts automatically (or click **Run workflow**).
3. When it turns green (usually 5–12 minutes; first run is slowest), open the run → **Artifacts** → download
   `expencedown-debug-apk` → unzip → copy `app-debug.apk` to your phone and install (allow "install unknown apps").
The debug APK is signed with a debug key – fine for personal use. A Play Store release needs your own keystore.

## Voice (v1.1)
* **Mic button** in the centre of the bottom menu → Voice screen: live waveform rings, language chips (Auto-detect + 11 languages),
  transcript, detected script, result message in the centre of the screen.
* Multi-entry sentences: "lunch 200 and auto 50". Optional Gemini key understands any language.
* **Lock-screen capture** – `VoiceCaptureActivity` shows only a small voice card over the lock screen, saves entries as *waiting for
  approval* (always, even with auto-add on) and closes. Launch it from: Quick Settings tile "Expence Voice", second app icon
  "Expence Voice", long-press shortcut, or a Google Assistant routine ("When I say: Expence → Open Expence Voice").
* An always-on spoken wake word is not offered: Android does not let normal apps listen to the microphone continuously.
* Permission used: microphone only (no SMS / notification access, so Play Protect does not block the APK).

## v1.2 – screenshots and voice
* **Screenshot reading** is two-pass: whole screen (names, dates, paid / received / failed) + a zoomed re-read of each row's
  amount column. Entries are saved on the date printed on the screenshot (18 Nov, 23 Nov…); relative dates ("1 day ago")
  are counted from the screenshot's own file date (or a date you choose on the Scan tab).
* `RealScreensTest` reproduces the four supplied screenshots (22 payments, 2 failed, 1 received) as a regression test.
* **Voice**: forces Google's speech service (works for Marathi and other Indian languages on Xiaomi/Redmi/Oppo phones whose own
  service lacks them), "Google voice window" fallback, type/paste box, spoken numbers in English / Hindi / Marathi
  ("तीनशे रुपये" = 300, "दोन हजार पाचशे" = 2500), Indian-language filler words and categories.

## v1.3 – accounts, reports, PDFs, any language
* **Continue with Google** (Register / Profile › E-mail & WhatsApp reports): uses the phone's own Google account chooser to take the verified
  address of an account signed in on the phone. (Full Google OAuth sign-in needs a Google Cloud project; not used here.)
* **E-mail** is sent from the user's own mailbox with a Gmail *App password* over SMTP (`mail/SmtpClient.java`, no server, no API key):
  welcome mail after setup, optional daily report with CSV attachment (WorkManager, time of your choice). The password is stored with
  Android Keystore AES-GCM. `tools/smtp-test` contains a mock SMTP server + test used to verify the client.
* **WhatsApp**: WhatsApp can't be sent silently by an app without the paid Business API or an accessibility hack (blocked by Play Protect).
  A daily notification opens `wa.me/<number>?text=<report>` – one tap to send.
* **PDF + screenshot import**: Scan tab accepts images and PDFs. History-list screenshots (PhonePe/GPay/Paytm) and statement PDFs
  (PhonePe-, GPay-style, bank statements with Withdrawal/Deposit/Balance columns) – `StatementParser`, tested in `StatementParserTest`.
* **Any language without Gemini**: ML Kit language-id + on-device translation (one-time model download per language) feeds the same rules.
* Extras: smart insights, PDF report export, backup/restore (JSON), limit-exceeded notification.
