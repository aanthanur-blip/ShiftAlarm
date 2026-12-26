# Shift Alarm – Android app

A small app for the Redmi with:
- a **transparent home screen widget**: the time large, weekday and date, and at the bottom a thin line
  with the next change (THD, Pause, Meeting, THD Ende) and the shift's blocks;
- **quiet alarms** (default): the screen turns on, the widget blinks in the colour of the moment for a
  minute, a short rumble, a silent note on the lock screen; on time plus optional warnings 15, 10 or 5
  minutes before, per type. "Laut" in the app adds sound and a full-screen alarm;
- the plan from `plan.json` in this repository, loaded every 6 hours and kept on the phone.

No libraries: only what Android itself provides. minSdk 26, targetSdk 34.

## Build and install (Windows PC, phone on USB with debugging on)
1. Install **Android Studio** (developer.android.com/studio), start it once and let it download the SDK.
2. **File → Open** and pick this `android` folder (clone the repository first, or download it as ZIP from GitHub).
3. Wait for "Gradle sync" to finish (the first time it downloads Gradle and the Android plugin, a few minutes).
   If it asks about the Gradle wrapper, choose to use the version from `gradle-wrapper.properties`.
4. Connect the phone, allow USB debugging on it, pick it in the device list at the top, press **Run ▶**.
5. On the phone: open Shift Alarm once, allow notifications, and tap the buttons under
   "Damit die Alarme sicher kommen" (full-screen alarm, battery optimisation).
6. Xiaomi/Redmi (HyperOS): App info → **Autostart on**, Battery saver → **No restrictions**.
   Otherwise the system may stop the alarms.
7. Home screen: long press → Widgets → **Shift Alarm**, drag it where the clock was, resize as you like.

## Each new month
The plan comes from `plan.json` in the repository root. When Claude updates it, the app picks it up
within 6 hours, or at once with "Plan neu laden" in the app.
