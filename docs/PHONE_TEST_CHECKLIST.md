# Phone test checklist (version 1.2)

Nothing here has been run on a phone or emulator yet. Do the steps in order. Keep another phone or a clock nearby. If something traps you, restart into safe mode and uninstall.

## A. Install or upgrade
1. If 1.1 is installed: start its Focus Mode, then install 1.2 over it (`adb install -r`). Focus Mode should still be on, with an end time.
2. Check that device admin is still active (Settings > Device admin apps) and that Night Lock or the screen-lock test can lock the screen. If admin shows problems, turn it off and on once.
3. Confirm the accessibility service is on. Open FocusGuard: Usage Access is offered once, with Skip; it does not open again.
4. Menu > Settings shows the reset time, Night Lock, protection and four permission lines. The release build has no Debug item.

## B. Blocking and the block list
5. Block two apps. Choose a reset time a few minutes ahead.
6. Start Focus Mode. The first time, the protection question appears; choose **Protect**. Then the notification question appears on Android 13+; allow it.
7. Open a blocked app five times, from the icon, recents and a notification. Each time you land on the block screen or Home. "Blocked today" rises each time.
8. In the app list: unticking, Block none and search then untick must all leave blocked apps blocked. Ticking a new app works.
9. Emergency access: wait 60 s. Blocked apps open; they still cannot be removed from the list.
10. Restart the phone during Focus Mode. Blocking resumes without opening FocusGuard.
11. At the reset time blocking stops by itself.

11a. The app list shows preinstalled apps such as YouTube, Messages, Calendar and the Google app, and does not show Settings, Phone, Camera or WebView. After Block all, Settings, Phone, Camera and emergency information still open.
11b. Time how long a blocked app stays visible, opening it cold ten times. It should leave almost at once.
11c. Open and close blocked and allowed apps quickly in turn. You are never sent Home from an allowed app. A notification shade, keyboard or dialog over an allowed app does nothing.
11d. During Focus Mode with Clock blocked, let an alarm ring: you can stop it.
11e. With FocusGuard's main or Settings screen open in split screen, switch the accessibility service on: the status updates by itself.

## C. Widget
12. With nothing locked, the widget's Start button starts Focus Mode. Afterwards it reads Open and cannot stop it.
13. Turn the accessibility service off (nothing locked): the widget offers Open, not Start. Turn it back on.
14. The widget shows session, Night Lock and paused states.

## D. Protection (with a timed session of 10 minutes)
15. Each of these should send you Home: Accessibility > FocusGuard; the device admin page for FocusGuard; App info for FocusGuard; long-press the icon > Uninstall; uninstall from Play Store.
16. Each of these should stay usable: Wi-Fi, display, the accessibility list, another accessibility service (e.g. TalkBack's page), another app's App info, the app list, emergency information.
17. Start emergency access and repeat one item from 15: still blocked.
18. The protection switch cannot be turned off during a lock, and can afterwards.
19. Note every page that behaved differently, with phone model, Android version and language. Repeat 15 in a second language if you use one.

## E. Night Lock
20. Run the 5 minute test. Only calls, emergency access and lock phone are offered; other apps and Settings are blocked.
21. During the test: receive a call, place an emergency-dialer call screen (do not dial), use the keyboard, let an alarm ring and dismiss it.
22. Set a window starting 15 minutes ahead. A "starts soon" notification arrives 10 minutes before. Change the start time and check the reminder moves.
23. Leave it on overnight, restart once during the night, and check it still locks and ends at the set time. Check the next evening's reminder and lock.

## F. Time and statistics
24. Android 13+, online: start a 10 minute session, set the clock two hours ahead. The session stays. Set the clock back to automatic: it still ends on time.
25. Change the time zone during a session: its remaining time is unchanged.
26. Run Focus Mode across midnight: Statistics splits the time between the two days.
27. Deny notifications (app info): locks still work; Settings shows "not allowed".
