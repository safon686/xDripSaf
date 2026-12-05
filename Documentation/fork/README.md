# About this fork

xDripSaf is a fork of [NightscoutFoundation/xDrip](https://github.com/NightscoutFoundation/xDrip)
(xDrip+). It follows upstream and adds changes in a few areas. Like upstream, it is licensed under
GPL-3.0.

## Focus

- The Wear OS watch app: watch faces and complications on current watches.
- Current Android versions, on the phone and on the watch.
- A friendlier design.
- One-minute readings, for data sources that deliver them.

## Starting point

Upstream at `c42cf55c6` (2026-10-23):

| Item | Value | Where |
|---|---|---|
| App compileSdk / minSdk / targetSdk | 36 / 26 / 26 | `app/build.gradle` |
| Watch app compileSdk / minSdk / targetSdk | 36 / 21 / 23 | `wear/build.gradle` |
| Android Gradle Plugin / Kotlin / Gradle | 8.13.2 / 2.2.0 / 8.14.3 | `build.gradle`, `gradle/wrapper/gradle-wrapper.properties` |
| Java | toolchain 17, source and target 1.8 | `app/build.gradle` |
| Watch libraries | `com.google.android.support:wearable:2.5.0`, `play-services-wearable:10.2.1`; no AndroidX | `wear/build.gradle` |

Platform changes that matter here:

- **Target SDK 24.** Android 15 and later refuse to install an app that targets an SDK below 24.
  An app installed before the OS upgrade keeps working. Wear OS 6, for example One UI 8 Watch, is
  built on Android 16. On a Wear OS 6.0 emulator, the watch app with target SDK 23 is refused with
  `INSTALL_FAILED_DEPRECATED_SDK_VERSION`; this fork's watch app targets 24 and installs.
- **Target SDK 28.** Android 16 shows a warning that the app was built for an older version of
  Android to any app that targets an SDK below 28. This fork's watch app targets 28; see below.
- **Watch faces.** The watch faces in the wear module are built on the Wearable Support Library.
  Since 2026-01-14 Google Play no longer installs watch faces of this kind, and newer watches do not
  accept them. They need the Watch Face Format. Complications are not affected.

## Application id and upstream services

- The application id is set in one place, `xdripApplicationId` in `gradle.properties`, and is
  shared by the phone and watch apps. This fork builds as `com.xdripsaf.app`, so it installs next
  to xDrip+. A build with upstream's id (`-PxdripApplicationId=com.eveningoutpost.dexdrip`) behaves
  as upstream.
- Upstream's online services are registered to upstream's id, so a build with any other id turns
  them off (`BuildConfig.UPSTREAM_SERVICES` is false):

| Service | Where it is turned off |
|---|---|
| Firebase messaging: sync between phones over Google, its relays (including the opt-in cloud sync), messages pushed by the upstream project; the `google-services` plugin is not applied | `GcmActivity`, `PlusSyncService`, `Pusher.enabled()`, `app/build.gradle` |
| Crash reports (Sentry) | `SentryCrashReporting.start()` |
| Update check | `UpdateActivity.checkForAnUpdate()` |
| Feedback and log upload | `SendFeedBack` |
| Settings exchange through the server (the "all settings" QR code, backfill for followers) | `DisplayQRCode.uploadBytes()`, `Preferences`, `GcmListenerSvc` |
| Automatic Google Drive backup; backup to a file the user picks still works | `BackupActivity.selectAutomaticFile()`, `DriveManager.getInstance()` |

- Nothing is removed. Each service is checked where it starts, so upstream changes merge as before.
- Broadcasts stay the same in both builds: the `com.eveningoutpost.dexdrip.*` actions other apps
  use. A sender that sets the package `com.eveningoutpost.dexdrip` reaches only a build with
  upstream's id.
- Android names an app's settings file after its id, and an export or a backup keeps that name.
  Loading settings from storage, the restore offered when an export is found, and restoring a
  backup therefore also accept the file xDrip+ writes, `com.eveningoutpost.dexdrip_preferences.xml`,
  and load it as the build's own settings; the build's own file wins when both are there
  (`PreferencesFileName`). The "all settings" QR code still needs the server (see the table).
- On the watch a build with another id shows its own names and a blue drop icon in the app list,
  the watch face picker and the complication list ("xDripSaf Circle", "xDripSaf Complication"), so
  it can be told apart from xDrip+'s watch app on the same watch. The names are set in one map,
  `watchNames` in `wear/build.gradle`; a build with upstream's id keeps upstream's names and icon.

## Watch app at target SDK 28

What changed for Android 8 and 9 behaviour, and where:

| Rule (since target) | What the watch app does | Where |
|---|---|---|
| A notification shows only on a channel, and the channel sets sound and vibration (26) | Three channels with the settings the notifications asked for before: glucose alerts (alert vibration, no sound), other alerts (alert vibration and the default sound), general (vibration, no sound) | `NotificationChannels`, `AlertPlayer`, `Notifications`, `JoH.showNotification` |
| A service start from the background throws (26) | Every start goes through `JoH.startService`, which logs a refusal instead of crashing; starts from the Data Layer, the watch faces and the complication run while the system is bound to the app | `JoH` |
| An alarm that starts a service directly is refused while the app is in the background (26) | Alarms wake services through `WakeLockTrampoline`, a broadcast receiver that starts the service, as in the phone app: heart rate, missed readings, the alert timer and the collectors on the watch | `HeartRateService`, `MissedReadingService`, `Notifications`, `G5CollectionService`, `DexShareCollectionService` |
| A change notification for an authority without a provider throws (26) | ActiveAndroid's provider is declared, as in the phone app | `wear/src/main/AndroidManifest.xml` |
| Implicit broadcasts no longer reach receivers declared in the manifest (26) | `NSEmulatorReceiver` on the watch receives only broadcasts addressed to the app | — |
| An activity started outside an activity needs `FLAG_ACTIVITY_NEW_TASK` (28) | Every such start already sets it | — |

The notification permission (Android 13 and later): the main screen creates the channels when it
gets focus, which makes Android ask on the first opening; the screen stays open while the permission
is missing, because the question closes when the screen under it finishes.

## Installing the watch app from the phone

Settings → Smart Watch Features → Android Wear Integration → Install the watch app
(`WatchInstallActivity`, `WatchInstaller`).

- The phone app pairs with the watch's wireless debugging once, using the code the watch shows
  (Wear OS 3 and later). It then connects to the watch's adb, streams the watch app the release
  build carries (`GetWearApk`) to `cmd package install`, and opens the watch app the way a
  launcher does. Wear OS 2 watches use adb over Wi-Fi on port 5555 instead, with no pairing code.
- The phone keeps its adb key in the app's private files (`files/watch_adb`), so a paired watch
  accepts it again. The watch lists it under Paired devices, where it can be removed.
- A watch can accept the pairing while the phone is still waiting for its answer, and
  libadb-android gives pairing no time limit. The installer waits 15 seconds, then says the watch
  may already be paired and to tap Install; the abandoned pairing call ends on its own thread.
- Libraries: [libadb-android](https://github.com/MuntashirAkon/libadb-android) (GPL-3.0-or-later or
  Apache-2.0) for the adb protocol and pairing, and
  [Conscrypt](https://github.com/google/conscrypt) (Apache-2.0), because pairing and the connection
  need TLS 1.3, which Android has only from 10 on. Conscrypt's native libraries add about 5 MB to
  the phone APK; native libraries are stored compressed.
- Updates after the first install come from the phone as before (the watch's update path), so
  wireless debugging can be turned off once the app is on the watch.
- Opening the watch app makes Android 13 and later ask for the notification permission at once
  (see "Watch app at target SDK 28").

## One-minute readings

- **Setting.** "Libre sample interval" (`libre_sample_interval`: `auto`, the default, `60` or `300`,
  Advanced settings) replaces upstream's "Libre 1-minute" checkbox for "Libre (patched App)" and
  Li3, and takes effect at once, without a restart. A ticked old box becomes `60` at the first start
  after the update (`LibreSamplePeriod`).
- **Automatic.** For "Libre (patched App)" the app watches the live readings, those that reach the
  phone within two minutes of their own time (`LibreSamplePeriodDetector`). It takes one minute when
  the last three changes of value are at most 3 minutes apart, and five minutes when readings come
  every five minutes or the last five changes of value are 4.5 to 5.5 minutes apart: a sensor that
  measures every five minutes but sends every minute repeats each value five times. It keeps what it
  had through flat stretches. Five changes are asked for, not three, because real data rounded to
  0.1 mmol/L or to whole mg/dL changes about every five minutes on a slow trend. The first switch to
  one minute takes about 10 minutes; a switch back takes about 27 minutes for repeated values and
  about 50 for readings five minutes apart. A new sensor serial puts the period back to five minutes
  at once. Switches are at least 10 minutes apart, are kept across restarts, and appear in the
  source's status page and the event log. The thresholds are first estimates, checked on simulated
  data, to tune with captures from real sources. Li3 has no detection: Automatic means 5 minutes there.

Code written around the 5-minute period, and what it does now:

| Area | Behaviour | Where |
|---|---|---|
| Duplicate check on insert | follows the live period, read at use | `DexCollectionType.getCollectorSamplePeriod`, `BgReading.readingProximityMarginMs()` |
| Rise and fall alerts | use readings at least 250 s apart, so 1-minute data gives the window of 5-minute data | `BgReading.getXRecentPoints` |
| Delta, slope and arrow | measured to the newest reading at least 250 s older, per 5 minutes; screen, widget, notification, broadcasts and uploads | `BgReading.latestForSlope`, `BestGlucose.java` |
| History backfill | interpolated and stored at 5 minutes whatever the live period | `LibreAlarmReceiver.insertFromHistory` |
| Statistics | capture, GVI/PGS and the missing count of the readings table use readings at least 250 s apart | `StatsResult.java`, `FiveMinuteSamples.java`, `BgReadingTable.java` |
| Calibration rewrite | readings recalculated after a calibration are chosen by time (2.5 hours for "rewrite history") | `Calibration.adjustRecentBgReadings` |
| Watch rows | a synced reading is the stored one if it has the same id or a time within 20 s (it was any time within 3 minutes) | `ListenerService.syncBgData`, watch `BgReading.getForSyncedReading` |
| Watch faces resend | the last 5 hours, at most the newest 240 readings (about 68 KB in one Data Layer item) | `WatchUpdaterService.resendData`, watch `BgSendQueue` |
| Readings sent to the watch database | at most the newest 90 in one item (about 70 KB) | `WatchUpdaterService.sendWearBgData` |
| Watch delta and capture | as on the phone | watch `BgReading.latestForSlope`, `StatsResult` |
| Noise | needs more than 5 points in 20 minutes, so it starts to run with 1-minute data; not changed | `BgGraphBuilder.java` |
| Uploads | every reading is uploaded, five times as many records; not changed | uploaders |

## Ideas from other forks

[xdripJH](https://github.com/jakobheyman/xdripJH) by Jakob Heyman adds display and statistics
features. These are candidates for this fork:

- a raw data plot, and the last raw value on the home screen;
- the calibration graph in one unit;
- statistics for a custom date range;
- vertical zoom in the preview graph;
- an option to hide the noise line;
- a custom vibration pattern per alert.

Each one comes over as a change of its own, with credit to the original commit.
