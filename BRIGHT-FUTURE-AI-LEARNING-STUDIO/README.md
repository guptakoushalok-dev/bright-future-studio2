# BRIGHT FUTURE AI LEARNING STUDIO – Smart Chapter Engine (Android)

Kotlin + Android WebView wrapper around your original single-file web app.
Package: `com.brightfuture.ai.learningstudio` · minSdk 24 · compile/target SDK 36.

> **Build status – please read.** This project was written without access to the Android SDK or Gradle,
> so it has **not been compiled, installed or tested**. Expect to do a first sync/build yourself.
> Dependency versions were chosen from versions I know exist (AGP 8.9.1, Gradle 8.11.1, Kotlin 2.1.0,
> webkit 1.12.1, …). If Android Studio proposes newer compatible ones, accept them.
> Gradle wrapper JAR / `gradlew` scripts could not be generated here; Android Studio does this
> automatically (see "Build").

## 1. Project structure

```
BRIGHT-FUTURE-AI-LEARNING-STUDIO/
├── settings.gradle.kts · build.gradle.kts · gradle.properties · .gitignore
├── gradle/wrapper/gradle-wrapper.properties
├── play_store_icon_512.png                  (extra) 512px icon for Play Console
├── scripts/fetch_offline_libs.sh            (extra, optional, untested) bundle CDN libs
└── app/
    ├── build.gradle.kts · proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml
        ├── assets/index.html                YOUR app + Android adapter block (see §3)
        ├── java/com/brightfuture/ai/learningstudio/
        │   ├── AppConfig.kt                 (extra) mode switch, URLs, trusted hosts
        │   ├── MainActivity.kt              layout, edge-to-edge, back button, error UI, lifecycle
        │   ├── WebViewManager.kt            WebView settings + asset loader
        │   ├── WebViewClientHandler.kt      navigation policy, SSL/network errors
        │   ├── WebChromeHandler.kt          progress, file chooser, alert()/confirm()
        │   ├── FileChooserManager.kt        PDF/TXT picker (Storage Access Framework)
        │   ├── DownloadHandler.kt           save/share exports, print (see note)
        │   ├── AndroidBridge.kt             (extra) JS -> native calls
        │   └── NetworkUtils.kt              (extra) connectivity check
        └── res/ layout, values (strings, colors, themes), drawable (logo, icon),
                 mipmap-* (legacy PNG icons) + mipmap-anydpi-v26 (adaptive icon), xml/file_paths.xml
```
`DownloadHandler.kt` replaces the suggested `DownloadManager.kt` to avoid confusion with
`android.app.DownloadManager`. Exports use the Storage Access Framework / share sheet, so no storage permission is needed.

## 2. What I found in your HTML and how it is handled

| Finding in `index_html.html` | Problem on Android | Solution |
|---|---|---|
| `confirm()` in Reset / Clear history, `alert()` for copy messages | Silently ignored by WebView; `confirm()` returns false so **Reset would never work** | `WebChromeHandler.onJsAlert/onJsConfirm` show native dialogs |
| `triggerDownload()` uses `Blob` + `<a download>` (TXT, DOC) and the audio `.wav` link | WebView ignores blob downloads | Adapter sends the file to `AndroidBridge.saveFile`; user chooses **Save to device** or **Share** |
| `window.print()` | Does nothing in WebView | Redirected to `PrintManager` (Print / Save as PDF) |
| `<input type=file accept=".pdf,.txt">` | Needs `onShowFileChooser` | `FileChooserManager` (document picker, cancel handled) |
| Drag & drop | Not available on phones | Tap-to-pick works; drop zone remains for tablets/desktop-mode |
| PDF.js worker from cdnjs | Cross-origin worker | PDF.js 3.x falls back to a wrapper / main-thread worker; works. Bundling avoids it (§9) |
| Tailwind (play CDN), PDF.js, Lucide, Google Fonts load from CDNs | Page needs internet at start | Offline screen with Retry; optional bundling script |
| API key in `localStorage` (`bfa_gemini_api_key`), history in `bfa_chapter_history` | Persists only if DOM storage is on and the origin is stable | DOM storage enabled; local mode uses the fixed origin `https://appassets.androidplatform.net`; backups disabled so the key is not copied to cloud backup |
| Dark mode toggle not persisted | – | Adapter saves it as `bfa_theme` |
| No file-size check | Large PDFs can freeze a phone | Adapter rejects empty files and files > 25 MB |
| `navigator.clipboard.writeText` | Can be unavailable | Falls back to native clipboard |
| Gemini TTS audio + `speechSynthesis` ("Read aloud") | Autoplay blocked; speechSynthesis depends on the device TTS engine | `mediaPlaybackRequiresUserGesture=false`. Read-aloud is **not** guaranteed on every device – test it |

**Beyond the seven modules,** your page also contains an audio/read-aloud bar and a Gemini TTS model chain. They are untouched.

## 3. Exact changes to your HTML (Rule 9)

Only one change: **a single `<script>` block was inserted immediately before the final `</body>`**
(94 added lines, 0 lines of your original code changed or removed). It is marked
`ANDROID ADAPTER`. Items marked *[all platforms]* also run in a normal browser:

1. *[all platforms]* Persist Light/Dark mode; tell the app so the status bar matches.
2. *[all platforms]* Wrap `handleFile` to reject empty / >25 MB files.
3. *[all platforms]* Reset the file input so the same file can be picked again after Clear.
4. Android only: override `triggerDownload`, intercept `<a download href="blob:…">` clicks.
5. Android only: `window.print` → native print.
6. Android only: clipboard fallback.

Deleting that block returns the original page.

## 4. Local vs hosted mode

Edit `AppConfig.kt`:

* **Option B – Local (default):** `LOAD_MODE = LoadMode.LOCAL`. Serves `assets/index.html` at
  `https://appassets.androidplatform.net/assets/index.html` through `WebViewAssetLoader`.
  I deliberately did **not** use `file:///android_asset/index.html`: it needs file access enabled, gives
  `localStorage` and `fetch` a weaker `null` origin, and your brief forbids unsafe file access.
* **Option A – Hosted:** set `LOAD_MODE = LoadMode.HOSTED` and `HOSTED_URL = "https://your-site.com"`.
  Upload the **modified** `index.html` (with the adapter block) to that site, otherwise downloads, print and
  clipboard will not work. While `HOSTED_URL` still contains `YOUR-WEBSITE-URL`, the app falls back to local mode.
* `localStorage` is per origin: a key saved in local mode is **not** visible in hosted mode (and vice versa).

## 5. Build instructions

1. Install **Android Studio** (current stable). It bundles a JDK 17+ (Settings → Build → Gradle → *Gradle JDK*: choose "jbr-17" or newer; JDK 17 is required).
2. **File → Open** and select the project folder. Let Gradle sync; accept prompts to install the
   Android SDK Platform 36 and build tools. (Android Studio downloads Gradle 8.11.1 from `gradle-wrapper.properties`.)
3. *Command-line builds only:* run `gradle wrapper --gradle-version 8.11.1` once (needs a local Gradle) to create `gradlew`, `gradlew.bat` and the wrapper JAR.
4. **Emulator:** Device Manager → Create device (e.g. Pixel, API 34 or 36) → press ▶ Run.
5. **Physical phone:** enable Developer options → USB debugging, connect, choose the device, ▶ Run.
6. **Debug APK:** Build → Build App Bundle(s)/APK(s) → Build APK(s), or `./gradlew assembleDebug`.
   Output: `app/build/outputs/apk/debug/app-debug.apk`.
7. **Manual install:** copy the APK to the phone, open it, allow "Install unknown apps" for your file manager; or `adb install app-debug.apk`.
8. **Signed release:** Build → Generate Signed App Bundle / APK → create a keystore (keep it and its passwords safe; never commit it) → choose *release* → APK for sideloading, **AAB** for Play Store. `isMinifyEnabled` is on; `proguard-rules.pro` already keeps the bridge.
9. **Play Store:** use an AAB; fill in the Data safety form (the app sends user-provided chapter text and the user's own API key to Google's Gemini API); add a privacy policy URL; use `play_store_icon_512.png`; target the API level Google currently requires (check Play Console; raise `targetSdk` if needed and re-test).

### How to change things
* **App name:** `res/values/strings.xml` → `app_name`.
* **Package name:** Refactor → Rename the package in Android Studio, then change `namespace` and `applicationId` in `app/build.gradle.kts`.
* **Icon:** replace `drawable/ic_launcher_foreground.xml` (adaptive) and the PNGs in `mipmap-*` (Android Studio: right-click `res` → New → Image Asset).
* **Website URL / mode:** `AppConfig.kt`.
* **Minimum Android version:** `minSdk` in `app/build.gradle.kts`.
* **Gemini backend URL:** see §7; the URL lives in the HTML (`GEMINI_BASE` and the model-list `fetch`) – change it there to point at your proxy.

## 6. Behaviour summary

* **Navigation:** only `https` pages on the trusted host stay in the app. Other `http(s)`, `mailto:`, `tel:` links (Google AI Studio, etc.) open in the system browser/app. `file:`, `blob:`, `data:`, `intent:` navigations are blocked. `target=_blank` / `window.open` are routed the same way.
* **Back button:** closes the "Saved chapters" dialog if open → WebView history → otherwise "Press back again to exit".
* **Rotation / keyboard:** the activity is not recreated on rotation (generation in progress is not lost); the layout resizes for the keyboard.
* **Errors:** offline screen + Retry, HTTP/SSL errors, crashed renderer is rebuilt, file-picker cancel returns cleanly, failed save/share/print show a message.
* **Splash:** system splash (indigo + logo) via `core-splashscreen`.

## 7. Security and API key (important)

* No API key exists in the source, `index.html`, Gradle files or logs (`DEFAULT_API_KEY` in your HTML is an empty string; keep it that way). The app does not forward JS console output to logcat.
* **Local key (current design):** each user pastes their own key; it is kept in the WebView's `localStorage` on their phone and sent directly to Google. That is acceptable for personal use, but anyone with root/ADB or a malicious page in the WebView could read it. App backup is disabled (`allowBackup=false`).
* **Never put your own key in the app or a public website:** an APK can be unpacked in minutes, and a key in a public page is visible to everyone.
* **For public distribution use a backend proxy:** the app calls `https://api.yourdomain.com/…` with a user/session token; the server holds the Gemini key, enforces authentication, per-user rate limits, quotas, and request-size limits, and forwards the request to Gemini. Change `GEMINI_BASE` (and the `/models` listing call) in the HTML to the proxy, remove the key box, and add your domain to `EXTRA_TRUSTED_HOSTS` only if you navigate there.
* WebView hardening in place: file/content access off, mixed content blocked, Safe Browsing on, SSL errors always cancelled (never `proceed()`), cleartext traffic disabled, permission requests denied, bridge calls ignored unless the current page is a trusted https origin, filenames/MIME types sanitized, bridge payload size capped.
* The `addJavascriptInterface` bridge is exposed to the loaded page. This is safe only because the WebView is restricted to your own origin; do not add untrusted hosts to `EXTRA_TRUSTED_HOSTS`.

## 8. Testing checklist (not yet run by me)

**Install** ☐ installs ☐ launches without crash ☐ splash + name + icon correct
**WebView** ☐ page loads and is styled (Tailwind) ☐ buttons/tabs work ☐ Student/Teacher toggle ☐ Light/Dark works and survives restart ☐ status bar follows theme ☐ API key & history survive force-stop ☐ Google AI Studio link opens in browser ☐ back button behaviour (§6) ☐ rotation keeps the generated content
**Files** ☐ PDF picks and extracts ☐ TXT loads ☐ cancel picker → try again works ☐ same file twice works ☐ >25 MB / empty file rejected ☐ scanned PDF shows warning ☐ corrupted PDF shows error ☐ Short Notes .txt, Complete .txt, Word .doc → Save and Share both work (open the saved file) ☐ Print / Save as PDF produces a readable PDF ☐ audio .wav download ☐ read-aloud
**Gemini** ☐ save / show-hide / clear key ☐ invalid key message ☐ airplane mode message ☐ all 7 modules generate ☐ quiz scoring ☐ reset asks for confirmation (native dialog) ☐ clear history asks for confirmation ☐ history restore
**Devices** ☐ emulator ☐ real phone ☐ one old version (API 24–26) ☐ a tablet / landscape

## 9. Offline mode (optional)

Tailwind, PDF.js and Lucide are loaded from CDNs, so the page needs internet at start. To bundle them,
run `bash scripts/fetch_offline_libs.sh` (untested) on a connected computer, then set
`REQUIRE_INTERNET_AT_LAUNCH = false`. Gemini still needs internet. Google Fonts are not bundled (system font fallback).

## 9b. Build the APK online (no Android Studio)

1. Create a free GitHub account and a new repository.
2. Upload the **contents** of this project folder (including the hidden `.github` folder) to it.
3. Open the repository's **Actions** tab -> "Build Android APK" -> **Run workflow** (it also runs on every push).
4. After a few minutes open the finished run and download **BrightFuture-debug-apk** under *Artifacts*. Unzip it to get `app-debug.apk`.

The workflow is untested; if it fails, open the failed step and send me the error text.

## 10. Troubleshooting

| Symptom | Fix |
|---|---|
| Gradle sync fails on plugin/dependency version | Use Android Studio's suggested upgrade; make sure Gradle JDK is 17+ |
| "Gradle wrapper jar missing" on command line | `gradle wrapper --gradle-version 8.11.1` |
| Page is blank/unstyled | No internet or CDN blocked → tap Retry; check device date/time |
| White screen in hosted mode | URL wrong/not https; hosted page must be the modified file |
| `.txt` files greyed out in picker | Set `ALLOWED_MIME_TYPES = arrayOf("*/*")` in `AppConfig.kt` |
| Download dialog never appears | The page is not on a trusted https host or the adapter block is missing |
| Print shows only part of the page | Switch to Light mode and open a content tab before printing; long pages are paginated by Android |
| Key lost after switching modes | `localStorage` is per origin (§4) |
| Debug in Chrome | Debug builds allow `chrome://inspect` for the WebView |

## 11. Known limitations

* Not compiled or tested (see top). * First start needs internet unless libs are bundled. * Read-aloud depends on the device's speech engine. * The Gemini model names in your HTML (`gemini-3.5-flash-lite`, …, TTS `gemini-3.1-flash-tts-preview`) were not verified by me; the page already auto-discovers available models. * Client-side API keys are not suitable for a public release (§7).
