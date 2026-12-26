<p align="center"><img src="docs/logo.svg" width="110" alt="FocusGuard logo"></p>

# FocusGuard

FocusGuard is a free Android app that helps you put your phone down. You pick the apps that distract you, and FocusGuard keeps them closed for a while. It can also make your phone quiet and simple at night.

**This is a test version.** It has not been tried on real phones yet. It has been tried on an Android 16 virtual phone (a pretend phone that runs on a computer). Something may not work on your phone.

It works on Android 8.0 or newer. There is no account, and the app cannot use the internet. What it records is kept on your phone (if your phone backs itself up to Google, the backup may include it).

## Get the app

1. On your phone, open the [download page](https://github.com/jose-antony-02/FocusGuard/releases).
2. Tap the file that ends in `.apk`. That is the app.
3. Open the downloaded file and tap **Install**.

If your phone says no:

- **It says it cannot install apps from this source.** Tap **Settings** on that message, turn on **Allow from this source**, then go back.
- **Play Protect asks to scan the app.** This is Google checking apps from outside the Play Store. You can let it scan.
- **It still says no.** Some phones have an extra guard that stops all apps from outside the Play Store. On Samsung it is called **Auto Blocker**. On some other phones it is **Advanced Protection**. These guards keep you safe, so if this is not your own phone, ask its owner first. If you turn one off to install FocusGuard, turn it back on afterwards.

## First setup

1. Open FocusGuard. It may offer **Usage access (optional)**. This is a backup helper. Tap **Skip** or **Open Settings**.
2. Tap **Enable Admin Permission**, then agree on the next screen.
3. Tap **Enable Accessibility Service**, then **Open Settings**. Choose **FocusGuard** and switch it on.
   - If the phone says **App was denied access** (or will not let you switch it on): open your phone's Settings, find **Apps**, then **FocusGuard** (this page is called **App info**). Tap the three dots at the top and choose **Allow restricted settings**. Then try this step again.
4. Tap **Manage Apps** and tick the apps you want blocked.
5. If your phone often closes apps to save battery, set FocusGuard's battery setting to unrestricted.

The first time you start any lock, FocusGuard asks **Protect FocusGuard during locks?** If you tap **Protect**, it sends you back to the home screen when you try to switch it off while a lock is running. It may also ask to send you notifications (reminders).

## Using it

A **lock** is any time FocusGuard is holding things closed. While a lock runs, you can add apps to your blocked list, but you cannot take any off.

### Focus Mode

Blocks your apps until your **reset time**. That is 10 PM unless you change it with **Change Reset Time**.

Tap **Start Focus Mode**, then **Yes, Start Focus**. **There is no stop button.** If you start after the reset time, it runs until that time tomorrow, so check the time it shows you first.

### Timed sessions

A shorter block, good for homework. Tap **Quick Session**, then choose 15, 25 or 60 minutes, or pick your own length. You can add more time, or end it early with **End Session**.

### Night Lock

Every night from 10 PM to 10 AM, the phone only does the important things: calls, emergency calls, the keyboard and alarms. Its screen shows **Call**, **Emergency access** and **Lock phone**. If you leave it alone, it locks itself.

- **Try it first:** tap **Test for 5 minutes**. It is the real Night Lock, and it ends by itself.
- Tap **Turn on** to use it every night.
- Tap **Change times** to pick other hours. You cannot change them or turn it off while it is running.

### Widget

FocusGuard also has a **widget**, a small box you can add to your phone's home screen. It shows what is locked and can start Focus Mode. It can never stop a lock.

## In an emergency

- **Calls and emergency calls always work** during Night Lock. FocusGuard never blocks your phone app.
- Need something else? Use **Emergency access** on the Night Lock screen, or **Emergency Override** in the three-dot menu. Wait 60 seconds, then you get 30 minutes. FocusGuard counts each time.
- For a timed session, just tap **End Session**.

## Why it asks for permissions

| Permission | Why |
|---|---|
| Accessibility (needed) | To see which app is open, so it can close a blocked one. If you chose **Protect**, it also reads the words on Settings and uninstall screens during a lock. Nothing is saved or sent anywhere. |
| Device admin (needed) | To lock the screen at night, and so the app is not removed by accident. It asks for nothing else. |
| Notifications (your choice) | To remind you 10 minutes before Focus Mode ends or Night Lock starts. |
| Usage access (your choice) | A backup so blocking can carry on if accessibility stops. |

## What it cannot do

FocusGuard makes distraction harder. It cannot make it impossible.

- Someone who knows phones well can get round it, for example by restarting in safe mode (a repair mode that switches added apps off), resetting the phone, using another user profile, or using a computer.
- If you did not choose **Protect**, it can be switched off or removed in Settings.
- **Protect** may miss some screens on some phones or languages.
- Changing the phone's clock or time zone can end or move a lock. Android 13 and newer can often catch a clock change, but not always.
- Some phones stop apps running in the background. Then blocking stops too.

If FocusGuard ever traps you by mistake, restart your phone in safe mode. Turn off its **device admin** permission, then uninstall it. The steps are below.

## Update or remove it

**To update:** wait until no lock is running. Download the new file and install it over the old one. Your list and settings stay.

Later we will change the signing key (the maker's stamp on the app) to a permanent one. That one time, you must remove the old app before installing the new one, and set it up again.

**To uninstall:**

1. Wait until no lock is running.
2. In your phone's Settings, search for **device admin**, choose **FocusGuard** and turn it off.
3. Uninstall FocusGuard like any other app.

## Questions or problems

[Open an issue](https://github.com/jose-antony-02/FocusGuard/issues) on GitHub. Say which phone and Android version you have, and what happened. Do not include private information, because everyone can read it.

## For developers

Building, tests and exact limits are in [docs/FOR_DEVELOPERS.md](docs/FOR_DEVELOPERS.md). FocusGuard is shared under the [MIT licence](LICENSE).
