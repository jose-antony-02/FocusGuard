# FocusGuard

An Android app that blocks the apps you choose during Focus Mode, timed sessions and a nightly Night Lock.

- Android 8.0 (API 26) or newer
- Kotlin, [MIT licence](LICENSE)
- No account, no network use by the app, data stays on the phone

FocusGuard makes distraction harder. It is a normal app, not a device manager, so a determined person can get round it. See [Limitations](#limitations).

## Features

- **Focus Mode**: blocks your chosen apps until a daily reset time (default 22:00). The app has no stop button for it.
- **Timed sessions**: 15, 25, 60 minutes or your own length. A session can be ended early from its screen.
- **Night Lock**: every day in a time window (default 22:00 to 10:00) the phone is limited to calls, emergency calls, the keyboard, ringing alarms and emergency access. Includes a 5 minute test.
- **Emergency access**: wait 60 seconds, get 30 minutes. Each use is counted.
- **App list**: every app with a launcher icon. FocusGuard, phone, contacts, camera, Settings, the home screen, keyboards and emergency apps cannot be blocked, and a clock app opens while its alarm rings.
- **Block list rules**: during any lock, including an emergency pause, apps can be added but not removed.
- **Protect FocusGuard during locks** (optional): sends you Home from the Settings pages that switch FocusGuard off.
- **Reminders**: 10 minutes before Focus Mode ends and 10 minutes before Night Lock starts.
- **Statistics**: blocked attempts, focus time and emergency uses per day.
- **Widget**: shows the current state and can start Focus Mode. It can never stop a lock.

## Permissions

| Permission | Needed | Why |
|---|---|---|
| Accessibility service | Yes | Sees which app is in front, to block it. With protection on, also reads the text of Settings and uninstall screens during a lock. |
| Device admin (lock screen only) | Yes | Locks the screen for Night Lock on Android 8, and stops casual uninstalling. |
| Notifications | Optional | Reminders. Asked when you first start a lock (Android 13+). |
| Usage access | Optional | Backup blocking if the accessibility service stops. |

## Install

There is no published release. Build the app yourself:

1. Install [Android Studio](https://developer.android.com/studio), which includes a suitable JDK (17 or newer) and the Android SDK. Install SDK platform 35.
2. Get the code:

   ```bash
   git clone https://github.com/jose-antony-02/FocusGuard.git
   cd FocusGuard
   ```
3. Tell Gradle where the SDK is, either with the `ANDROID_HOME` environment variable or a `local.properties` file containing `sdk.dir=...` (Android Studio writes it for you).
4. Build. On Windows use `gradlew.bat` instead of `./gradlew`.

   ```bash
   ./gradlew assembleDebug
   ```
5. Turn on USB debugging on the phone, connect it, and install:

   ```bash
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

`assembleRelease` produces an unsigned APK; sign it with your own key before installing it.

### First run

1. Allow device admin and the accessibility service from the main screen. On Android 13+ a sideloaded app may first need **App info > menu > Allow restricted settings**.
2. Choose the apps to block.
3. Exclude FocusGuard from battery optimisation if your phone stops background apps.

## Limitations

- Safe mode, `adb`, a factory reset or a second user profile get past it.
- Without protection, Settings can switch off the accessibility service, stop the app or uninstall it.
- Protection is best effort. It recognises pages by their text and class names. Phone makers change these, so some pages or languages may be missed, as may other routes such as accessibility shortcuts or battery restrictions.
- Moving the clock forward is detected only on Android 13+ after the phone has obtained network time since its last restart. Otherwise it ends locks early.
- Night Lock follows the phone's local time, so changing the time zone moves it.
- On Android 8 to 12 the clock is trusted.
- Some phones stop background services; blocking stops with them.

## Publishing on Google Play

Not prepared for Play. It would need an in-app accessibility disclosure with consent and a declaration form ([policy](https://support.google.com/googleplay/android-developer/answer/10964491)), justification for `QUERY_ALL_PACKAGES`, and probably the removal of `USE_EXACT_ALARM`. Protection also needs checking against the [device and network abuse policy](https://support.google.com/googleplay/android-developer/answer/16273414).

## Development

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

Design notes are in [TECHNICAL_ARCHITECTURE.md](TECHNICAL_ARCHITECTURE.md). The on-phone test list is in [docs/PHONE_TEST_CHECKLIST.md](docs/PHONE_TEST_CHECKLIST.md).
