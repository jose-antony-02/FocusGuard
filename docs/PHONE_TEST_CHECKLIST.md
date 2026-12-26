# Phone test checklist (version 1.2)

FocusGuard has been tried on an Android 16 virtual phone (a pretend phone on a computer). It has **not** been tried on a real phone. This list is for that.

Do the steps in order. Keep another phone or a clock nearby. If you get stuck, restart in safe mode, turn off FocusGuard's device admin permission, then uninstall it. Write down your phone model, Android version and language.

## A. Install

1. Download the APK on the phone and tap it. If the phone says it cannot install from this source, turn on **Allow from this source**. If Play Protect offers a scan, let it scan. The app installs and opens.
2. On Android 13 or newer: switch on FocusGuard's accessibility service. If you see **App was denied access** (or cannot switch it on): open **App info** for FocusGuard, tap the three dots, choose **Allow restricted settings**, and try again. It works the second time.
3. Open FocusGuard. It offers usage access once, with **Skip**. It does not offer it again.
4. Menu > **Settings** shows the reset time, Night Lock, protection and four permission lines. A release version has no **Debug Info** in the menu.

## B. Update over the old version

5. With the old version installed, block two apps and start its Focus Mode.
6. Install the new APK over it. Do not uninstall first. (If the phone refuses because the app was signed with a different key, write that down; then you must uninstall first.)
7. Focus Mode is still on and shows an end time. Your blocked list is still there.
8. Device admin and accessibility are still on. The Night Lock test can lock the screen. If not, turn device admin off and on once, and write that down.

## C. Blocking

9. Block two apps. Set the reset time a few minutes ahead.
10. Tap **Start Focus Mode**. The first time, it asks about protection: tap **Protect**. On Android 13 or newer it then asks about notifications: allow them.
11. Open a blocked app five times: from its icon, from recent apps and from a notification. Each time you end up on the blocked message or home screen. The "Blocked" count goes up each time.
12. In **Manage Apps**, try to untick a blocked app, use **Unblock All**, and search then untick. The apps stay blocked. Ticking a new app works.
13. Use **Emergency Override** and wait 60 seconds. Blocked apps open. You still cannot take apps off the list.
14. Restart the phone during Focus Mode. Blocking carries on without opening FocusGuard.
15. At the reset time, blocking stops by itself.
16. The app list shows built-in apps such as YouTube, Messages, Calendar and Google. It does not show Settings, Phone, Camera or WebView. After **Block All**, Settings, Phone, Camera and emergency information still open.
17. Open a blocked app from closed, ten times. It should disappear almost at once. Write down how long it takes.
18. Switch quickly between blocked and allowed apps. An allowed app is never closed. Pulling down notifications, typing, or a pop-up over an allowed app does nothing.
19. Block the Clock app, start Focus Mode and let an alarm ring. You can stop it.
20. With FocusGuard open in split screen, switch accessibility on. The status on screen changes by itself.

## D. Widget

21. With nothing locked, the widget's **Start** button starts Focus Mode. Then it says **Open** and cannot stop it.
22. With nothing locked, switch accessibility off. The widget says **Open**, not **Start**. Switch it back on.
23. The widget shows a session, Night Lock and an emergency pause.

## E. Protection (start a 10 minute session)

24. Each of these sends you to the home screen: FocusGuard's accessibility page, its device admin page, its App info page, long-press the icon then uninstall, and uninstall from the Play Store if the app is listed there.
25. Each of these still works: Wi-Fi, display, the accessibility list, another accessibility service's page (such as TalkBack), another app's App info, the app list and emergency information.
26. Use emergency access if a Focus Mode or Night Lock is on, and repeat one item from step 24. It is still blocked.
27. The protection switch cannot be turned off during a lock. It can afterwards.
28. Write down any page that behaved differently. If you use a second language, repeat step 24 in it.

## F. Night Lock

29. Tap **Test for 5 minutes**. Only **Call**, **Emergency access** and **Lock phone** are offered. Other apps and Settings are blocked.
30. During the test: take a phone call, open the emergency call screen (do not dial), type with the keyboard, and let an alarm ring and stop it.
31. Set Night Lock to start in 15 minutes. A reminder comes 10 minutes before. Change the start time and check that the reminder moves.
32. Leave it on overnight and restart once. It still locks, and it ends on time. The next evening it reminds you and locks again.

## G. Time and statistics

33. On Android 13 or newer, with internet: start a 10 minute session and set the clock two hours ahead. The session stays. Set the clock back to automatic. It still ends on time.
34. Change the time zone during a session. The time left stays the same.
35. Keep Focus Mode running past midnight. Statistics puts the time on both days.
36. Turn notifications off. Locks still work, and Settings shows notifications "not allowed".

## H. Uninstall

37. With no lock running, turn off device admin, then uninstall. It removes normally.
