# Krillion Client

An unofficial fan client for **Krillion**, the daily dive at [krillion.io](https://krillion.io).
It is a native app for Android and iPhone. Questions, answers, scores and the archive all come from krillion.io's own server. The app does not invent questions and does not fake a login.

> Not affiliated with Krillion or its creator. Krillion is made by one person ("kp"). If you like the game, support the real site.

## Download

Get the newest files from the [Releases page](https://github.com/skoped/krillion-client/releases/latest):

| File | Platform | Notes |
| --- | --- | --- |
| `app-debug.apk` | Android 8.0+ | Debug-signed. Installs directly on a phone. |
| `krillion.ipa` | iOS 17+ (Liquid Glass on iOS 26) | **Unsigned** build from source. See below. |

### Install the Android APK

1. Download `app-debug.apk` to your phone.
2. Open it. Android asks you to allow installs from this source. Allow it.
3. Tap Install.

Or with adb: `adb install -r app-debug.apk`

The APK uses the standard debug key. It is not on Google Play.

### Install the iOS IPA

`krillion.ipa` is built from this repo's source by GitHub Actions on a macOS runner. It is **not decrypted from the App Store** — it is our own unsigned build. Apple will not install an unsigned app as-is, so you must sign it on your device first:

* Use **SideStore**, **AltStore**, **Sideloadly** or a similar tool with your own Apple ID / development certificate (a free Apple ID works, with the usual 7-day limit).
* Then open the signed app on the phone.

The IPA is built for arm64 devices (not the simulator). It targets iOS 17 and uses the iOS 26 SDK, so Liquid Glass (the glass bubble, glass cards, glass buttons) shows on iOS 26 and newer. Older iOS gets a thin-material fallback.

## What the app does

* **Today's dive** — the same 7 prompts as krillion.io, 25 seconds each, type an answer, rarer answers score more. Every point sinks the krill 10 metres; 700 points is the 7,000 m trench. Scores, tiers ("Plankton", "Too Clever", "Schooler", "Rare", "Deep Cut", "One in a Krillion"), autocomplete corrections, rejected answers, `better than X%` and the score spread all come from the real server calls.
* **Archive** — every earlier dive from day #1 to yesterday, newest first, with the date of each day. Tap a day to play it. See "Archive and the unlock" below for what the real site allows.
* **Sinking animation** — when an answer scores, the krill drops smoothly to its new depth with bubbles and a depth gauge:
  * **Android**: bubble forms, pops, then the krill drops and sinks with a spring-like curve while the ocean darkens.
  * **iOS**: a **Liquid Glass bubble** wraps the krill (`glassEffect`), the bubble pops, then the krill drops and sinks on score. Glass cards and glass buttons are used for the prompt, feedback and results.
* **Settings tab** — Google sign-in / sign-out, **Dark mode** toggle (dark / light), and on Android a **Monet colours** toggle (wallpaper colours / Material You on Android 12+; off = the app's own palette).
* **Local history** — finished dives and best archive scores stay on the device.
* **Placeholder icon** — a simple krill dive mark. Swap it later (see "Changing the app icon").

## How sign-in works (and what it needs)

krillion.io uses **Google sign-in through Firebase Auth** and its own backend. The site has no password login. The app does not ask for or store your password in any form.

What the app does when you tap **Sign in with Google** in Settings:

1. It opens **krillion.io's own account page** inside an in-app WebView (Android) / WKWebView (iOS).
2. It runs a **Firebase redirect sign-in** against krillion.io's own public Firebase project config (read from the site's JS bundle) with Google's provider. You see Google's real sign-in sheet and pick your account.
3. The page returns the Firebase session. The app keeps the **refresh token** in private app storage (Android `SharedPreferences`) or the **Keychain** (iOS), and gets fresh ID tokens from Google's secure-token endpoint.
4. With that ID token the app calls the site's own account endpoints, exactly like the website:
   * `POST /api/restore` with `{idToken}` — restores your purchases and returns the archive unlock token. The app stores that token and sends it as `x-krillion-unlock` on archive requests.
   * `GET /api/account/purchases` and `GET /api/account/progress` are reachable with the same token (used by the site for purchase and history sync).

**What works**

* Real Google sign-in through krillion.io's Firebase project, no password in the app.
* The session survives app restarts.
* Restoring the archive unlock ("Unlock Unlimited") that is linked to your Google account, so unlocked archive days play in the app.
* Guest play stays available at all times. If sign-in fails or is cancelled, the app says so in Settings and keeps working as a guest.

**What does not work (and why)**

* **Syncing finished dives into "My Krillion" history is not done by this app.** Completed dives are saved on the device only. The website's history sync uploads its own internal record format; the client does not write to it to avoid corrupting your account's saved games. Viewing your history on krillion.io is unaffected.
* **Google can refuse embedded WebView sign-in on some phones/versions.** Google sometimes blocks sign-in from embedded browsers with "This browser or app may not be secure". The app uses a normal browser user agent to avoid this, but it is not guaranteed. If it happens, sign in at krillion.io in your normal browser instead and keep playing there; the app still works as a guest.
* **Purchases cannot be bought inside the app.** Buying the $5 unlock (or packs) happens on krillion.io in your browser (Stripe). After you buy it with your Google account linked, come back to the app, sign in and tap **Restore purchases**.

## Archive and the unlock (important)

Earlier days on krillion.io are **not free**. The site puts them behind a one-time **$5 "Unlock Unlimited"** (the archive page on the website shows the same lock). `GET /api/archive/{day}` returns HTTP 402 `{"error":"locked"}` until the device has the unlock token.

This app does not bypass that. It behaves like the site:

* The **Archive tab lists every earlier day** (#1 to yesterday) and lets you tap any of them.
* Without an unlock you get a clear "This day is locked" card with a button to open [krillion.io/unlimited/classic](https://krillion.io/unlimited/classic) and a **Restore purchase** button if you are signed in.
* If you already own the unlock on your Google account, sign in and tap **Restore purchase** (`POST /api/restore`). The app stores the returned token and sends it as `x-krillion-unlock`; all earlier days then load and play with the real server scoring.
* Archive submissions and completions use the site's archive endpoints: `POST /api/archive/{day}/submit` (sends `round`, `answer`, `version`, `playerId`, `runId`, `x-krillion-unlock`) and `POST /api/archive/{day}/complete`.

Today's dive is free and works without an account. One daily dive is recorded per day, like the site.

## The API calls this client makes

All read-only facts below were found by reading krillion.io's HTML and JS bundles:

| Call | Used for |
| --- | --- |
| `GET /api/today` | Today's 7 prompts, day number, reset time |
| `POST /api/submit` | Score one daily answer (`date`, `promptId`, `answer`, `playerId`, `runId`, `previewCorrection`) |
| `POST /api/today/complete` | Record a finished daily dive (`date`, `playerId`, `score`, `record:true`, `runId`, `receipts`) → `betterThan`, `dist` |
| `GET /api/archive/{day}` | Load an earlier dive (needs `x-krillion-unlock` when locked) |
| `POST /api/archive/{day}/submit` | Score one archive answer (`round`, `answer`, `version`, `playerId`, `runId`) |
| `POST /api/archive/{day}/complete` | Record a finished archive dive (`playerId`, `score`, `receipts`, `version`) |
| `POST /api/restore` | Exchange a Firebase ID token for the account's purchase/unlock tokens |
| `POST https://securetoken.googleapis.com/v1/token` | Refresh the Firebase ID token from the stored refresh token |
| Firebase JS SDK on krillion.io page | Google sign-in with the site's public Firebase config |

Missed rounds get an empty-answer receipt at completion, which is the same trick the website uses so its completion call accepts the dive.

## Project layout

```
.github/workflows/android.yml   Builds app-debug.apk and attaches it to the release
.github/workflows/ios.yml       Builds krillion.ipa on a macOS runner (Xcode 26) and attaches it
android/                        Android app (Kotlin + Jetpack Compose, Material 3 Expressive)
  app/src/main/java/io/krillion/client/
    Api.kt                      Endpoints, models, session/prefs
    AppViewModel.kt             Dive state machine, timer, account actions
    DiveScreen.kt               Today/archive dive UI, sinking animation, results
    ArchiveScreen.kt            Full archive list
    SettingsScreen.kt           Account, dark mode, Monet toggle, about
    LoginScreen.kt              WebView sign-in bridge
    KrillArt.kt                 Krill, bubble, ocean, icons
    Theme.kt                    Material 3 Expressive theme + dynamic colour
  app/src/main/res/drawable/    Placeholder icon (vector)
ios/                            iOS app (SwiftUI, iOS 26 Liquid Glass)
  Krillion.xcodeproj            Real Xcode project (synchronized source folder)
  Krillion/
    KrillionApp.swift           App entry, tabs
    Models.swift                Tiers, bands, models
    KrillionAPI.swift           Endpoints
    AppModel.swift              Session (Keychain), prefs, unlock, restore
    DiveEngine.swift            Dive state machine, timer
    DiveView.swift              Dive UI, Liquid Glass bubble → pop → drop → sink, results
    KrillView.swift             Krill + animated ocean
    Glass.swift                 Liquid Glass helpers with older-iOS fallback
    ArchiveView.swift           Full archive list
    SettingsView.swift          Account, dark mode, about
    LoginView.swift             WKWebView sign-in bridge
    Assets.xcassets/            Placeholder app icon + accent colour
scripts/make-icon.py            Regenerates the placeholder icon PNG
```

## Build it yourself

### Android

Tools: JDK 17, Gradle 9.8.2, Android SDK platform `37.1`, build-tools `37.0.0`.
AGP 9.5.3, Kotlin 2.4.21, Compose BOM 2026.11.01, Material 3 (Expressive theme, `MaterialExpressiveTheme` + `MotionScheme.expressive()`).

```bash
cd android
ANDROID_HOME=/path/to/android-sdk gradle :app:assembleDebug
# -> app/build/outputs/apk/debug/app-debug.apk
```

The GitHub workflow does the same on `ubuntu-latest`. Pushing to `main` or a `v*` tag builds the APK and attaches it to release `v1.0.0` (or the tag name) as `app-debug.apk`.

### iOS

Tools: macOS with Xcode 26+ (iOS 26 SDK). CI uses the `macos-latest` macOS runner and selects the newest Xcode 26 installed (Xcode 26.6 with the iOS 26.5 SDK on the current image).

```bash
xcodebuild -project ios/Krillion.xcodeproj -scheme Krillion -configuration Release \
  -sdk iphoneos -derivedDataPath build/DerivedData \
  CODE_SIGNING_ALLOWED=NO CODE_SIGNING_REQUIRED=NO CODE_SIGN_IDENTITY="" build
mkdir -p build/Payload && cp -R build/DerivedData/Build/Products/Release-iphoneos/Krillion.app build/Payload/
(cd build && zip -qry krillion.ipa Payload)
```

The workflow does this on `macos-latest`, packages `Payload/` and attaches `krillion.ipa` to the same release. The result is unsigned; sign it on your device (SideStore/AltStore style) to install.

## Changing the app icon

The placeholder icon is a small krill on deep water. Each platform reads it from one place:

* **Android**: `android/app/src/main/res/drawable/ic_launcher_foreground.xml` (vector) and `ic_launcher_background.xml`. Replace the vector, or replace the adaptive icon XML in `mipmap-anydpi-v26/`. The monochrome layer (themed icons) uses the same foreground.
* **iOS**: `ios/Krillion/Assets.xcassets/AppIcon.appiconset/icon-1024.png` (1024×1024). Drop in the new PNG, or adjust `scripts/make-icon.py` and run `python3 scripts/make-icon.py`.

## Credits

* **Krillion** by kp — [krillion.io](https://krillion.io). All prompts, answer sets, rarity scoring, tiers and the archive belong to the site.
* **Kotlin**, **Jetpack Compose**, **Material 3** and **AndroidX** — Apache License 2.0.
* **SwiftUI**, **WebKit** and **Firebase JS SDK** (loaded from gstatic inside the sign-in page) — Open source / Apple / Google.
* This client is by [skoped](https://github.com/skoped) and is not affiliated with Krillion.

## License

MIT. See [`LICENSE`](LICENSE).
