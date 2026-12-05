# xDripSaf

A fork of [xDrip+](https://github.com/NightscoutFoundation/xDrip), the Android app published by the
Nightscout Foundation that collects, displays and shares data from continuous glucose monitors.

> **Status: in development. No version is available yet.**
> For a working app, use the official xDrip+:
> [download and info page](https://jamorham.github.io/#xdrip-plus) and
> [documentation](https://xdrip.readthedocs.io).

## What this fork works on

- The Wear OS watch app: watch faces and complications on current watches.
- Current Android versions, on the phone and on the watch.
- A friendlier design.
- One-minute readings, for data sources that deliver them.

The starting point and technical notes are in
[Documentation/fork/README.md](Documentation/fork/README.md).

## Status and plans

Done, not yet released (details in [CHANGELOG.md](CHANGELOG.md)):

- Its own application id, `com.xdripsaf.app`, so it installs next to xDrip+; upstream's online
  services are off in it.
- The watch app installs on Wear OS 6 and targets SDK 28.
- The watch app updates itself from the phone, with one confirmation on the watch.
- The watch app asks for the notification permission on Android 13 and later.
- The phone app installs the watch app on the watch over the watch's wireless debugging; tried on
  emulators and on a Wear OS watch.
- One-minute readings: the "Libre sample interval" setting follows what the source delivers;
  tested on simulated data so far.

Next:

- Try the watch installer on Android 8 and 9 phones and on Wear OS 2 watches.
- Tune the one-minute detection with readings from real sources.

Planned:

- Watch faces in the Watch Face Format: the current ones are not offered on Wear OS 6, while the
  xDrip complication shows glucose on any watch face there.
- A friendlier design.
- The first release, 0.1.0, signed with the fork's own key.

## Relationship to xDrip+

- The fork follows upstream `master` and merges its changes regularly.
- Anything the fork notes do not mention works as in xDrip+, and the
  [xDrip+ documentation](https://xdrip.readthedocs.io) and
  [upstream README](https://github.com/NightscoutFoundation/xDrip#readme) apply.
- Ideas taken from other forks are credited in the fork notes and in the commits that bring them.

## Versions and releases

- Versions are annotated git tags `vMAJOR.MINOR.PATCH`. They stay at `0.x` while the fork is in
  development: a minor version adds or changes behaviour, a patch version only fixes.
- Each version is published under [Releases](https://github.com/safon686/xDripSaf/releases). Its
  notes come from [CHANGELOG.md](CHANGELOG.md) and name the upstream version it is based on.
- Pushing a tag runs `.github/workflows/release.yml`: it builds the phone and watch APKs, signs
  them with the fork's release key, checks the signature and publishes the release. A tag
  `vMAJOR.MINOR.PATCH-rc.N` publishes a pre-release from the Unreleased section, to try a version
  before it is released.
- Every APK of this fork is signed with the same key, certificate SHA-256
  `94:24:B4:1A:11:49:8B:F3:88:C7:45:A7:2F:AE:A6:7C:98:89:CF:72:8B:2A:7E:0E:E0:78:F1:D8:19:75:2F:7A`;
  Android installs an update only over an app signed with the same key.
- Upstream's date tags (for example `2026.10.23`) belong to xDrip+ and are not this fork's
  versions.
- No version has been released yet. Pre-releases for trying the next version are published under
  Releases.

## Safety

Neither xDrip+ nor this fork is a medical device or approved by any regulator. Do not base
treatment decisions on them alone; check readings with a blood glucose meter. Use at your own risk:
the software comes with no warranty (GPL-3.0, sections 15 and 16).

## License

GPL-3.0, see [LICENSE](LICENSE). The original code remains copyright of its authors, the xDrip and
xDrip+ contributors.
