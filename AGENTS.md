# AGENTS.md

This file provides guidance to coding agents (Claude Code, etc.) when working with code in this repository.

## What this app is

**RB-Avionics Remote** (`com.xiaprojects.rb`, Play Store name "RB-Avionics") is part of the
RB-Avionics project. It is a thin, full-screen Android **WebView kiosk** that shows the
**RB-01 HMI** served by an RB-01/RB-03 unit over that unit's own Wi-Fi access point.

- Default target: `https://192.168.10.1/RB-01` (`app/src/main/res/values/strings.xml` →
  `defaultUrl`, `defaultUrlPath`).
- The web app itself is **not in this repo**. It lives in the sibling repo
  `../roastbeef` (Stratux fork, Go daemon + AngularJS UI under `web/RB-01/`, served at
  `/RB-01/` by `main/managementinterface.go`). See `../roastbeef/AGENTS.md`, section
  "The RB-01 HMI". Any change to what is *displayed* belongs there, not here.
- This app only provides: connection check, URL configuration, full-screen/immersive mode,
  keep-screen-on, back-button policy, self-signed TLS acceptance, and mirroring onto
  secondary displays.

## Build

Standard Gradle Android project, single module `:app` (Kotlin, AGP 8.13, compile/target SDK
36, min SDK 24, Java/JVM 11). Versions are in `gradle/libs.versions.toml`.

| Command | Result |
|---|---|
| `./gradlew assembleDebug` | Debug APK in `app/build/outputs/apk/debug/` |
| `./gradlew installDebug` | Build and install on the connected device (`adb devices`) |
| `./gradlew assembleRelease` / `bundleRelease` | Release APK / AAB (signing is configured outside the repo) |
| `./gradlew test` | JVM unit tests (only the template `ExampleUnitTest`) |
| `./gradlew connectedAndroidTest` | Instrumented tests (only the template) |

There is no real test suite. Verify changes on a device connected to an RB unit, or point
the URL at a locally running `stratuxrun` from `../roastbeef`.

**Release/version bump:** edit `versionCode` and `versionName` in `app/build.gradle.kts`.
Commit as `update to v<versionName> (<versionCode>)`, for example `update to v1.4.1 (9)`.

## CI/CD (`.github/workflows/`)

- **`ci.yml`** runs on PRs, on pushes to `main` and by hand. It runs `assembleDebug` and
  `testDebugUnitTest`, plus `lintDebug`, which only reports for now
  (`continue-on-error: true`). It uploads the debug APK and the reports as artifacts. It
  uses JDK 17 (needed by AGP 8.x).
- **`release.yml`** runs when you push a tag `X.Y.Z` that equals `versionName`; it fails
  if they differ. It builds a **signed** release APK and AAB and creates a **draft** GitHub
  release (`RB-Avionics-X.Y.Z.apk/.aab`). Publishing the draft and uploading to the Play
  Store are done by hand.
- Signing: `app/build.gradle.kts` reads `RB_KEYSTORE_FILE`, `RB_KEYSTORE_PASSWORD`,
  `RB_KEY_ALIAS` and `RB_KEY_PASSWORD` from the environment. Without them, the release
  build is unsigned, so local builds work unchanged. Required repo secrets:
  `RB_KEYSTORE_BASE64` (`base64 -w0 release.jks`), `RB_KEYSTORE_PASSWORD`,
  `RB_KEY_ALIAS` and `RB_KEY_PASSWORD`. Never commit the keystore (`*.jks` is gitignored).
- Release flow: bump `versionCode`/`versionName` → commit `update to vX.Y.Z (N)` →
  `git tag X.Y.Z && git push origin main X.Y.Z`.

## Important: the root `src/` folder is stale

`settings.gradle.kts` only includes `:app`. The top-level `src/` tree, `proguard-rules.pro`
and `src/main/res/xml/network_security_config.xml` are an **old copy that is not built**.
Edit only `app/src/...`. Don't "fix" things in the root `src/`, and don't copy from it
without checking: it predates the settings screen, translations and error icons.

## Architecture (`app/src/main/java/com/xiaprojects/rb/`)

Process start: `RBApplication` → `WifiNetworkBinder` (when `wifiOnly` is on)

Launch flow: `SplashScreenActivity` → (`SettingsActivity` | `MainActivity` [+ `SecondActivity` per extra display])

- **`SplashScreenActivity.kt`** is the launcher entry point. It holds the shared constants
  `SettingsConst` (preference keys) and `ExtraBundleConst` (intent extras).
  - If no URL is saved, or it was started with `openSettings`, it opens `SettingsActivity`.
  - Otherwise it runs a **connection probe**: OkHttp `GET <host>/radio` (`apiRelUrl`) with a
    trust-all TLS client. The probe succeeds only if the response is a JSON array whose first
    object has `Name`, `FrequencyActive` and `FrequencyStandby`. That array is roastbeef's
    radio REST handler (`handleRadioRest` in `../roastbeef/main/managementinterface.go`). If
    that payload changes in roastbeef, this check breaks.
  - On success it starts `MainActivity` with extra `app_url`. On failure it shows the
    inline URL editor (Retry / Save). `fixUrl()` appends `/RB-01` when the path is empty.
- **`RBApplication.kt` / `WifiNetworkBinder.kt`** handle **Wi-Fi only** routing. The RB
  access point has no internet. With mobile data on, Android keeps the Wi-Fi connected but
  routes traffic over cellular, so `192.168.10.1` becomes unreachable. `WifiNetworkBinder`
  calls `requestNetwork(TRANSPORT_WIFI, without NET_CAPABILITY_INTERNET)` and then
  `bindProcessToNetwork()`. From then on, every socket in the process uses Wi-Fi, including
  the WebView and OkHttp. `RBApplication` starts or stops the binder as the `wifiOnly`
  preference changes. The splash screen waits up to 3 s for the binding (`awaitBound`)
  before it runs the probe. Side effect: while bound, the app has no internet, which is
  intended.
- **`MainActivity.kt`** contains three classes:
  - `FullScreenWebViewActivity` (open base class): hides the system bars (immersive sticky),
    applies `keepScreenOn`, configures the WebView (JS, DOM storage,
    `LOAD_CACHE_ELSE_NETWORK`), handles SSL errors, and applies the back-button policy.
  - `MainActivity`: loads the URL and shows a settings `ImageButton` that fades out after
    `settingsTimeout` seconds (bottom-right, 100dp). For every non-default
    `Display` it launches `SecondActivity` there through `ActivityOptions.launchDisplayId`.
  - `SecondActivity`: the same WebView on a secondary display (`singleTask`, own task affinity).
- **`SettingsActivity.kt`** is a `PreferenceFragmentCompat` over `res/xml/root_preferences.xml`.
  It confirms before setting the settings-button timeout to ≤1 s, because the button would
  then be practically unreachable. It shows the app version. It fills the app-switch
  target list with the launchable apps (pre-selects one whose package contains `easyvfr`)
  and, when the switch is turned on without permission, opens the system
  "Display over other apps" screen.
- **`AppSwitchService.kt`**: optional floating app-switch button (`appSwitchButton`, off by
  default), asked for by the owner to switch to EasyVFR4 and back in flight with one tap,
  because edge swipes / Recents double-tap are not precise enough in turbulence.
  - A `specialUse` foreground service adds a 72dp `TYPE_APPLICATION_OVERLAY` button.
    Tap = switch; a tap never moves it. Long-press (800 ms) then drag = move; the position
    is saved (`appSwitchButtonX/Y`). Taps within 1 s are ignored (turbulence double-hits).
  - `AppForegroundTracker` (registered in `RBApplication`) counts our resumed activities on
    the main display (ignores `SecondActivity`). RB in front → launch `appSwitchTarget`
    (`getLaunchIntentForPackage`); otherwise → bring the last RB activity back with
    `NEW_TASK | REORDER_TO_FRONT` (the WebView is not reloaded).
  - `AppSwitchService.sync()` starts/stops it to match the preference and the overlay
    permission. It runs from `MainActivity.onResume`, `SettingsActivity.onResume` and the
    preference listener in `RBApplication`, always while we are in the foreground, because
    Android 12+ refuses a foreground-service start from the background. Starting activities
    from the background works because the app holds `SYSTEM_ALERT_WINDOW`.

### Preferences (default SharedPreferences)

| Key | Type | Default | Meaning |
|---|---|---|---|
| `siteUrl` | String | `defaultUrl` | Page to open |
| `backButton` | String | `history_and_exit` | `history_and_exit` / `history_only` / `exit_only` / `nothing` |
| `apiTimeout` | Int (SeekBar 1–60) | 10 | Probe timeout in seconds. It is an **Int**: read it with `getInt` (`readApiTimeoutSeconds()`) |
| `keepScreenOn` | Boolean | true | `FLAG_KEEP_SCREEN_ON` |
| `wifiOnly` | Boolean | true | Bind the process to Wi-Fi even when it has no internet |
| `appSwitchButton` | Boolean | false | Show the floating app-switch button (needs "Display over other apps") |
| `appSwitchTarget` | String (package) | — (auto: first `*easyvfr*`) | App the button opens, e.g. EasyVFR4 |
| `appSwitchButtonX` / `appSwitchButtonY` | Int (px) | right edge, middle | Saved button position (not in the settings screen) |
| `settingsTimeout` | Int (SeekBar 0–10) | 5 | Seconds before the settings button fades out |
| `last_accepted_ssl_error_url` | String | — | URL whose cert error the user already accepted |

When you add a preference, add its key to `SettingsConst`, add it to `root_preferences.xml`,
and translate it in every `values*/` folder.

### TLS / networking

- The RB unit uses a **self-signed certificate**. The WebView asks once via `showSslDialog`
  and remembers the accepted URL. The OkHttp probe trusts all certs and hostnames. Keep both
  behaviours: the target is a closed, local avionics AP.
- `usesCleartextTraffic="true"` lets plain `http://` URLs work too.
- Permissions: `INTERNET`, `ACCESS_NETWORK_STATE` and `CHANGE_NETWORK_STATE`. All three
  are normal permissions, granted without a prompt. The last two are needed for the Wi-Fi binding.
- App-switch button only: `SYSTEM_ALERT_WINDOW` (special permission, the user grants it in
  system settings; Play Console asks for a declaration), `FOREGROUND_SERVICE` and
  `FOREGROUND_SERVICE_SPECIAL_USE` (the `specialUse` type also needs a Play Console
  declaration; the subtype text is in the manifest). A `<queries>` block for
  `MAIN`/`LAUNCHER` intents lets the app list and open other apps on Android 11+ without
  `QUERY_ALL_PACKAGES`. Without `POST_NOTIFICATIONS` (never requested) the service
  notification is hidden on Android 13+; the service runs anyway.

## Localization

Strings live in `values/` (en), `values-it/`, `values-de-rDE/`, `values-fr-rFR/`
(`strings.xml` and `arrays.xml`). Keep all four in sync. Strings marked
`translatable="false"` (URLs, app name) are only in `values/`.

## Known issues / gotchas

- Some phones still ask "This network has no internet, stay connected?" when they join the
  RB Wi-Fi. Answer **Yes**. If the phone disconnects from the Wi-Fi, no app-level binding
  can bring it back.
- `MainActivity` and `SecondActivity` are internal (`exported="false"`). Only
  `SplashScreenActivity` is the launcher.

## Agent skills (`.claude/skills/`)

- `finish-change`: checklist before you report a change as done or commit it (CI gate, stale
  `src/`, preferences and locales, `/radio` contract, docs).
- `device-test`: get an APK, install it with adb, and check each feature on a device.
- `release`: version bump, tag, `release.yml`, and the state of the signing secrets.

## Conventions

- Kotlin. Match the style of the surrounding code: plain Activities, no DI, no Compose, no
  ViewModel. Comments may be in Italian or English.
- Keep the app minimal. It is a kiosk shell, and features belong in the RB-01 web UI
  (`../roastbeef/web/RB-01/`).
- License: GPLv3 (`LICENSE`).
