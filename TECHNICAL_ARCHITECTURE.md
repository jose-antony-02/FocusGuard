# FocusGuard architecture

## How it works

Think of FocusGuard as a doorkeeper for your phone.

1. You give it a list of apps and say when they should stay closed.
2. It writes down when each lock ends, so a restart does not make it forget.
3. Android tells it when an app opens on screen (through the accessibility service).
4. If that app is on the list and a lock is running, FocusGuard sends you to the home screen and shows a "blocked" message.
5. At night, Night Lock turns this round: only the important things, like calls and alarms, are let through.

The rest of this page is for developers.

## Overview

```
UI (activities, widget) ─┐
Accessibility service ───┼──> FocusState ──> SharedPreferences
Alarm receivers ─────────┘        │
                                  └──> FocusLog (AppDatabase: block list, statistics)
```

There is no server and no database library. Everything is stored in SharedPreferences.

## State (`focus/`)

`FocusState` is the only source of truth for locks. A lock is an end time or a recurring window (`LockReason`), so it is correct after a restart without any service having to run.

| File | Job |
|---|---|
| `FocusState` | Focus, session, emergency override, Night Lock and protection settings; clock correction |
| `NightLock` | The daily window |
| `NightRules` | Pure decision: allow, show the Night screen or lock; fail-safe limits |
| `TamperRules` | Pure decision: does this screen switch FocusGuard off |
| `Blocker` | Which packages are blocked and how the block screen is shown |
| `DeviceSignals` | Calls, alarms, clock apps, device admin |
| `SystemLookups` | Keyboards, launcher and dialers, cached briefly |
| `FocusAlarms` | Alarms for the next state change and the two reminders |
| `FocusController` | Brings alarms, the monitor service and the widget in line with the state |

`AppDatabase.setBlockedApps` is the single writer of the block list and refuses removals while anything is locked.

## Enforcement

`FocusGuardAccessibilityService` handles window changes and also checks the active window once a second while something is locked.

Asking for the active window (`getRootInActiveWindow`) waits up to 5 seconds for a reply from the front app's UI thread ([client](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/accessibility/AccessibilityInteractionClient.java), [controller](https://android.googlesource.com/platform/frameworks/base/+/refs/heads/main/core/java/android/view/AccessibilityInteractionController.java)), which is slow while an app is starting. So:

- A fresh event (under 1 s old, newer than the last one) whose class is an activity of its package is acted on at once.
- Dialogs, popups, overlays and late events are checked against the active window, on a background thread.
- A window answer is dropped if another activity has opened since it was asked for.
- Keyboard, launcher and dialer lookups are cached for 5 seconds.

Order of checks:

1. Night Lock: only the phone, keyboard, system dialogs and ringing alarm apps are allowed.
2. Protection: go Home from a page that would disable FocusGuard.
3. Block list: go Home, then show `BlockActivity`.

Never blocked, whatever the list says (`Blocker.neverBlocked`): FocusGuard, the launcher, keyboards, dialers, contacts, camera, system UI, emergency apps and Settings. The Settings exception keeps Wi-Fi, accessibility and emergency settings reachable. The Google app can be blocked. A clock app is let through while an alarm rings.

`AppMonitorService` is a fallback using usage access, active only while the accessibility service is not connected.

Night Lock limits its own screen locking and suspends itself after repeated failures, so a fault cannot leave the phone unusable.

## Design decisions

**Clock changes.** When a lock is set up while nothing else is locked, the difference between the phone clock and Android's network time is stored. If the clock later runs further ahead of network time than that (more than 5 minutes), the extra is subtracted. Corrections towards network time, time zone travel and restarts change nothing, so a lock is never extended past its true end. Without network time the phone clock is trusted. Android documents that [`currentNetworkTimeClock`](https://developer.android.com/reference/android/os/SystemClock) is not suitable for security, so this only deters. `elapsedRealtime` alone was rejected because it cannot span a restart.

**Protection.** Matching is deliberately narrow and allows when unsure: FocusGuard's own accessibility or admin text; its name together with a force stop, uninstall or clear data button (labels read from the Settings app, so they follow the phone's language); or an uninstall screen naming it. Lists and other apps' pages are not matched. It is off unless chosen.

**Device admin.** Only `force-lock` is declared. The documentation does not say what happens to an already active admin when an update drops the other policies; check on a phone (see the checklist).

**Upgrading from 1.1.** An active restriction becomes a Focus Mode ending at the next reset time; old attempts are counted in daily statistics. Protection is asked about at the next lock start.

## Tests

Robolectric and JUnit in `app/src/test`. Journeys (`JourneyTest`) drive the real service, activities and receivers. Real Settings screens, OEM behaviour, restarts and alarms need a phone.
