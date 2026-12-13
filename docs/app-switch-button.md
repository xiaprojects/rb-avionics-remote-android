# Floating app-switch button

Switch between RB-Avionics and another app, for example **EasyVFR4**, with one tap on a
button that stays on screen over every app.

Android already offers ways to switch apps: double-tap Recents, swipe along the gesture bar, or
split screen. In flight, though, turbulence makes edge swipes and drags hard to do precisely.
This button is a large target that switches with a single tap, even an unsteady one.

## How it works

| Action | Result |
|---|---|
| **Tap** while RB-Avionics is in front | Opens the target app (e.g. EasyVFR4) |
| **Tap** while any other app is in front | Brings RB-Avionics back, as you left it (the page is not reloaded) |
| **Hold 0.8 s** until the tablet vibrates, then **drag** | Moves the button. The position is remembered |
| Two taps less than 1 s apart | The second is ignored, so a double-hit doesn't switch twice |

- A tap never moves the button, even if your finger slides. Only a long press followed by a
  drag moves it.
- The button is round, 72dp, dark and semi-transparent. It starts on the middle of the right
  edge. After a rotation it is kept inside the screen.
- The button stays available after you close RB-Avionics with Back: a tap opens it again.
- It is **off by default**. When it is off, the app behaves exactly as before.

## Setup

1. Open RB-Avionics **Settings** (the gear button, bottom right, before it fades out).
2. In the **App switch** section, turn on **Floating app-switch button**.
3. Android opens the **Display over other apps** screen. Allow it for **RB-Avionics**, then
   press Back to return to Settings.
4. The button appears. Check **Target app**: EasyVFR4 is selected automatically when it is
   installed. Otherwise, choose the app from the list.
5. Go back to the RB-01 page. The button is ready.

To remove the button, turn the switch off. To revoke the permission, use Android Settings →
Apps → RB-Avionics → Display over other apps.

### Notes

- On Android 13 and later, the app doesn't ask for permission to show notifications, so the
  "button is active" notification is hidden. The button works anyway.
- Some tablets (Xiaomi, Huawei, some Samsung models) have aggressive battery savers. If the
  button disappears after a while, set RB-Avionics to **Unrestricted** battery use in Android
  Settings → Apps → RB-Avionics → Battery. The button comes back the next time RB-Avionics
  opens.
- Split screen works too: the button opens the target app when RB-Avionics is visible.

## Test tutorial

Do this on the ground before you rely on it in flight. Expect about 10 minutes.

### What you need

- The tablet, with EasyVFR4 installed.
- A build of RB-Avionics that includes this feature (version after 1.5.0), installed over the
  existing one.
- Optional: a PC with `adb` and USB debugging enabled on the tablet, for the logs.

### Install the build

From the GitHub Actions run of the commit, download the debug APK artifact
(`RB-Avionics-debug-<commit>`), then:

```bash
adb install -r app-debug.apk
```

If Android refuses because of a different signature (a Play Store install), uninstall first:
`adb uninstall com.xiaprojects.rb`. **This deletes the saved RB URL**, so enter it again
afterwards.

### Test steps

Tick each one.

| # | Do | Expect |
|---|---|---|
| 1 | Open RB-Avionics, then Settings | The **App switch** section is there. The switch is off and **Target app** is greyed out |
| 2 | Turn the switch on | Android's *Display over other apps* screen opens, with a short hint message |
| 3 | Allow it, press Back | You are back in Settings, and the round button is on screen |
| 4 | Look at **Target app** | EasyVFR4 is selected. If not, pick it |
| 5 | Return to the RB-01 page and tap the button | EasyVFR4 comes to the front |
| 6 | Tap the button again | RB-Avionics comes back **without reloading** (no splash, page state kept) |
| 7 | Repeat 5–6 a few times quickly, with deliberately shaky taps | Each tap switches once. A double-hit within 1 s switches only once. The button never moves |
| 8 | Hold the button until it vibrates, then drag it to a corner | The button follows your finger and stays there |
| 9 | Close and reopen RB-Avionics | The button is still in the corner you chose |
| 10 | Rotate the tablet both ways | The button stays fully on screen |
| 11 | In EasyVFR4, check the button doesn't cover controls you need | If it does, move it (step 8) |
| 12 | Press Back in RB-Avionics until it closes, then tap the button | RB-Avionics opens again |
| 13 | Press the Home button, then tap the button | RB-Avionics comes to the front |
| 14 | Turn the switch off in Settings | The button disappears at once |
| 15 | Turn it on again | It reappears in the same place, with no permission prompt this time |
| 16 | Optional: a real RB unit connected with **Use Wi-Fi only** on | Switching doesn't break the RB connection. EasyVFR4 is a separate app, so it uses the tablet's normal networking |

### If something fails

Collect the log while you repeat the failing step:

```bash
adb logcat -s AppSwitchService:* AndroidRuntime:E
```

| Symptom | Likely cause |
|---|---|
| No button after step 3 | Permission not granted. Check Android Settings → Apps → RB-Avionics → Display over other apps |
| "No target app set" message | Choose the app in **Target app** |
| "Cannot open the target app" | The chosen app was uninstalled, or it has no launcher icon |
| Button disappears after a long time in EasyVFR4 | Battery saver stopped the app: see *Notes* above, then open RB-Avionics once |
| A tap does nothing | Probably the 1 s debounce. Wait one second and tap again. If it persists, send the log |

Report the tablet model, Android version, the build (commit or CI run), and which steps passed.

## For developers

The implementation is in `app/src/main/java/com/xiaprojects/rb/AppSwitchService.kt`. The
design, preferences and permissions are described in [AGENTS.md](../AGENTS.md).
