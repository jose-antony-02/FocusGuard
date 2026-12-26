# FocusGuard for developers

The plain guide for users is the [README](../README.md). Design notes are in [TECHNICAL_ARCHITECTURE.md](../TECHNICAL_ARCHITECTURE.md). The on-phone test list is in [PHONE_TEST_CHECKLIST.md](PHONE_TEST_CHECKLIST.md).

- Kotlin 1.9.22, Android 8.0 (API 26) or newer, compiled and targeted at API 35
- [MIT licence](../LICENSE)
- No account and no internet permission; data is stored on the phone. `allowBackup` is on, so Android backup may copy it off the phone

## Behaviour in detail

- **Focus Mode** blocks chosen apps until the next daily reset time (default 22:00). The app has no stop button for it.
- **Timed sessions** offer 15, 25 and 60 minutes or 5 to 180 minutes, can be extended, and can be ended early from their screen.
- **Night Lock** (default 22:00 to 10:00) allows the phone app, calls, emergency calls, the keyboard, system dialogs, ringing alarms and emergency access.
- **Emergency access** is a 60 second wait, then 30 minutes. It is in the main menu during Focus Mode or Night Lock, and on the Night Lock screen.
- **App list** shows every app with a launcher icon, plus anything already blocked. FocusGuard, phone, contacts, camera, Settings, the home screen, keyboards and emergency apps cannot be blocked. A clock app opens while its alarm rings. The Google app can be blocked.
- **Block list** entries can be added but not removed while any lock is on, including an emergency pause.

## Permissions

| Permission | Needed | Why |
|---|---|---|
| Accessibility service | Yes | Sees which app is in front, to block it. With protection on, also reads the text of Settings and uninstall screens during a lock. |
| Device admin (lock screen only) | Yes | Locks the screen for Night Lock on Android 8, and stops casual uninstalling. |
| Notifications | Optional | Reminders. Asked when you first start a lock (Android 13+). |
| Usage access | Optional | Backup blocking if the accessibility service stops. |

## Build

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

## Make a signed release

`assembleRelease` makes an unsigned APK, which phones will not install. These Windows scripts sign it:

1. `scripts\create-key.bat` creates the signing key, once. The key goes in `FocusGuard-key` in your user folder, outside the project. It never replaces an existing key.
2. `scripts\build-release.bat` runs the tests, builds the app, signs it and checks the signature. The result is `app/build/outputs/apk/release/FocusGuard.apk`. It needs SDK Build-Tools 35.0.0.

Both ask for the password and never save it. To keep the key somewhere else, set `FOCUSGUARD_KEY` to its full path.

Back up the key and its password. Phones accept an update only if it is signed with the same key, so a lost key means everyone must uninstall first. Never commit the key. Raise `versionCode` for every release.

If you build your own copy, use your own key. It cannot update a copy signed with a different one.

## Test

```bash
./gradlew testDebugUnitTest lintDebug assembleDebug
```

## Limitations

- Safe mode, `adb`, a factory reset or a second user profile get past it.
- Without protection, Settings can switch off the accessibility service, stop the app or uninstall it.
- Protection is best effort. It recognises pages by their text and class names. Phone makers change these, so some pages or languages may be missed, as may other routes such as accessibility shortcuts or battery restrictions.
- A forward clock change is detected only on Android 13+, once the phone has obtained network time since its last restart. Otherwise (including all of Android 8 to 12) the phone clock is trusted and moving it forward ends locks early.
- Night Lock follows the phone's local time, so changing the time zone moves it.
- A timed session can be ended early, which also frees the block list if nothing else is locked.
- Some phones stop background services; blocking stops with them.

## Publishing on Google Play

Not prepared for Play. It would need an in-app accessibility disclosure with consent and a declaration form ([policy](https://support.google.com/googleplay/android-developer/answer/10964491)), justification for `QUERY_ALL_PACKAGES`, and probably the removal of `USE_EXACT_ALARM`. Protection also needs checking against the [device and network abuse policy](https://support.google.com/googleplay/android-developer/answer/16273414).
