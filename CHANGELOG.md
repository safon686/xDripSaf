# Changelog

All notable changes to this fork are listed here. The format follows
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow
[Semantic Versioning](https://semver.org/). Below 1.0.0, a minor version (`0.x.0`) adds or changes
behaviour and a patch version (`0.x.y`) only fixes.

Changes merged from upstream xDrip+ are not repeated here. Each release names the upstream commit it
is based on.

## [Unreleased]

Based on upstream `bc85cfc41` (2026-11-30).

### Added

- The fork has its own application id, `com.xdripsaf.app`, for the phone and watch apps, so it
  installs next to xDrip+. The id is set in one place, `xdripApplicationId` in `gradle.properties`.
- The watch app updates itself from the phone: when the phone app is newer, the watch asks for the
  watch app the phone carries, and the update is confirmed with one tap on the watch, through the
  platform installer.
- On Android 13 and later the watch app asks for the notification permission the first time it is
  opened. Without it, every notification of the watch app, alerts included, was suppressed.
- The phone app installs the watch app on the watch: Settings → Smart Watch Features → Android Wear
  Integration → Install the watch app. It pairs once with the watch's wireless debugging (Wear OS 3
  and later) or uses adb over Wi-Fi (Wear OS 2), sends the watch app the phone app carries, and
  opens it on the watch. If the pairing gets no answer within 15 seconds, it says the watch may
  already be paired and to tap Install. Its screen is also in Russian.
- Settings come over from xDrip+: loading settings from storage, the restore offered when an export
  is found, and restoring a backup accept the settings file xDrip+ writes
  (`com.eveningoutpost.dexdrip_preferences.xml`). Before, the import failed, and a backup from
  xDrip+ restored the data but skipped the settings without a message.
- The watch app carries the fork's name and a blue drop icon in the watch's app list, watch face
  picker and complication list ("xDripSaf Circle", "xDripSaf Large" and so on), so it can be told
  apart from xDrip+'s watch app on the same watch. A build with upstream's id keeps upstream's
  names and icon.

- A "Libre sample interval" setting replaces the "Libre 1-minute" checkbox for the "Libre (patched
  App)" source and Li3. Automatic, the default, follows what the source delivers: one-minute readings
  when the source sends a value of its own every minute, five-minute readings when readings come every
  five minutes or each value repeats for five minutes. It needs about ten minutes of live readings to
  switch to one minute and about half an hour of repeated values to go back, goes back to five
  minutes at once when a new sensor starts, keeps its choice across restarts, and shows it in the
  source's status page and the event log. "Always 1 minute" and "Always 5 minutes" force a period. A
  ticked "Libre 1-minute" becomes "Always 1 minute". The setting takes effect at once, without a
  restart. Li3 stays at five minutes unless set to "Always 1 minute".

### Changed

- A build with another application id turns off upstream's online services: sync over Firebase
  messaging and its relays, crash reports, the update check, feedback and log upload, the settings
  exchange through the server, and automatic Google Drive backup. See
  [Documentation/fork/README.md](Documentation/fork/README.md).
- The watch app targets SDK 28, so it installs on Android 15 and later, Wear OS 6 included, and
  Android no longer warns that it was built for an older version. Its notifications use channels:
  glucose alerts, other alerts and general. See [Documentation/fork/README.md](Documentation/fork/README.md).
- "Force update" on the watch no longer needs adb.
- The watch's app list shows two entries of the watch app instead of four: its settings and the
  quick snooze. Keypad Treatment and Spoken Treatment open from a new section at the top of the
  watch settings; Keypad Treatment also opens from the watch face's menu, as before. The watch's
  notification channels have Russian names.
- The phone APK is about 5 MB larger: it carries Conscrypt, which the watch installer needs on
  Android 8 and 9.
- Code written for readings five minutes apart now also works with one-minute readings, and gives
  the same results as before for five-minute readings: rise and fall alerts, the delta, slope and
  trend arrow (measured against the reading about five minutes older), statistics (capture, GVI and
  the missing count use readings at least 250 seconds apart), the history a Libre sensor sends
  (still stored every five minutes) and the readings recalculated after a calibration (chosen by
  time). See [Documentation/fork/README.md](Documentation/fork/README.md).
- Watch: resending readings to the watch faces reaches back 5 hours (at most 240 readings) instead of
  the newest 60 readings; the watch's delta, arrow and capture work as on the phone.

### Fixed

- The initial calibration no longer ends with an invalid slope and a discarded result when both of
  its calibrations are saved within the same millisecond.
- The watch app keeps every reading when the phone sends one every minute. A reading within 3
  minutes of one already on the watch replaced that one's values and kept its older time.
- The readings table no longer adds up its counts again each time the screen is opened.
