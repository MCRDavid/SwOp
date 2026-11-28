<h1>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/branding/wordmark-dark.svg">
    <img src="docs/branding/wordmark-light.svg" alt="SwOp, swap operators" width="480">
  </picture>
</h1>

[![Build debug APK](https://github.com/MCRDavid/SwOp/actions/workflows/build-debug.yml/badge.svg)](https://github.com/MCRDavid/SwOp/actions/workflows/build-debug.yml)
[![GitHub release downloads](https://img.shields.io/github/downloads/MCRDavid/SwOp/total?label=GitHub%20downloads)](https://github.com/MCRDavid/SwOp/releases)
[![Licence: GPL-3.0](https://img.shields.io/badge/licence-GPL--3.0-blue)](LICENSE)

**Latest test build:** [swop-debug.apk](https://github.com/MCRDavid/SwOp/releases/download/latest-debug/swop-debug.apk) (debug build of `main`, for testing only).

**Swap mobile networks in one tap.** SwOp (short for Swap Operators, said like "swap") is a small open source Android app for multi-network SIMs. It moves your SIM to the network you choose in one tap, and can test the networks around you to find the best one.

> [!IMPORTANT]
> **Not affiliated with any network.** SwOp is an independent project. It is not affiliated with, endorsed by, sponsored by or connected to any mobile network operator (MNO), mobile virtual network operator (MVNO) or SIM provider, including Flexifone, EE, O2, Three and Vodafone, or to any phone maker such as Samsung. Network and company names are used only to identify networks and are the property of their owners.
>
> **Tested on one phone only.** SwOp has only been tested on a single Samsung Galaxy S23 Ultra with a Flexifone SIM. It has not been tested with other multi-network SIMs, such as Honest Mobile's Smart SIM or Anywhere SIM, or on other phones. It may or may not work with them. Reports from other SIMs and phones are welcome.

> [!WARNING]
> **AI-generated code.** SwOp is largely written with AI coding tools ("vibe coded") and only lightly reviewed by a human. It may contain bugs, security problems or wrong assumptions about Android and phone maker behaviour. Read the code before you trust it, and use it at your own risk.
>
> **No warranty and no support.** SwOp is provided as is, without warranty of any kind, as set out in the [GPL-3.0 licence](LICENSE) (sections 15 and 16). There is no support. Issues and pull requests may not be read or acted on for a long time, or at all.

## What it does

Multi-network SIMs (such as Flexifone in the UK) can use several networks, but the phone sticks to whichever one it joined first, even when another is better. Changing by hand means a slow trip through Settings.

SwOp swaps network in one tap. It picks the network by its code (for example `23410` for O2 UK), so there is no scan, then hands back to automatic selection so the phone can still fall back if coverage drops.

## Features

- **Swap to next** from the app, a Quick Settings tile or a home screen widget.
- **Network list** with tick boxes, drag to reorder and a Swap button per network. UK defaults: EE, O2 and Three ticked, Vodafone unticked. Add your own codes for use abroad.
- **Discover** the networks your SIM can see, or add them **by country** (see [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md)).
- **Find the best network** by signal, ping and speed, then swap to it. Signal only by default, which uses no data. Ping and speed use a test server you choose, on the SIM that carries mobile data.
- **Dual SIM aware.** Suggests your mobile data SIM, which you can change.
- **Safe.** No swap during a call, a 30 second registration timeout you can change, and back to automatic if a swap fails.
- **Swap history** and **Report a problem**, both kept on the phone until you choose to share.

## Status

Working on the maintainer's phone. See [PROGRESS.md](PROGRESS.md).

## Why Shizuku is needed

Changing network selection needs the `MODIFY_PHONE_STATE` permission, which normal apps cannot hold. The ADB shell user does have it. [Shizuku](https://shizuku.rikka.app/) lets an app make system calls as the shell user, started over wireless debugging, with no root needed.

SwOp uses Shizuku only to call the phone service's network selection methods. It contains no analytics or tracking. The only internet use is the optional ping and speed test from the main screen, to a test server you choose, and an optional update check against SwOp's own GitHub releases (off by default, see [docs/UPDATES.md](docs/UPDATES.md)).

See [docs/PERMISSIONS.md](docs/PERMISSIONS.md) for every permission SwOp asks for and why.

Note: these are hidden Android APIs. They can change between Android versions and phone makers, so SwOp may stop working after a system update.

### Starting Shizuku

1. Install Shizuku from its [download page](https://shizuku.rikka.app/download/) (GitHub or Google Play).
2. Turn on Developer options on your phone, then Wireless debugging.
3. Open Shizuku and follow its "Start via Wireless debugging" steps to pair it.
4. Open SwOp and grant it Shizuku permission when asked.

Shizuku stops when the phone restarts, so you need to start it again after each reboot. Shizuku's own guide has the most up to date steps. If Shizuku keeps stopping, or you need to start it without Wi-Fi, see [Keeping Shizuku running](docs/SHIZUKU.md).

## Requirements

- Android 11 or later (wireless debugging arrived in Android 11).
- Shizuku installed and running.
- A SIM that can register on more than one network. On a normal single network SIM, manual selection of another network will usually just fail and SwOp will return to automatic.

## Installing a test build

Download the APK (see "Latest test build" above), open it on your phone and allow your browser or file manager to install apps when Android asks.

### If Google Play Protect blocks it

Play Protect may warn "Harmful app blocked" or "Unsafe app blocked". Sideloaded apps that use Shizuku and hidden telephony APIs can look suspicious to automated checks. To go ahead:

1. On the warning, tap **More details** (or the small arrow) to see what Play Protect says.
2. Tap **Install anyway**.

Only do this if you trust the APK. It is built in public by GitHub Actions from this repository, or you can build it yourself (see below). See [docs/PERMISSIONS.md](docs/PERMISSIONS.md) for what SwOp can do.

## Privacy

SwOp has no analytics, no ads and no tracking. Settings and test results stay on your phone. It has the internet permission only for the optional ping and speed tests: these go to a test server you enter yourself (there is no default), only when you tap a test, and that server sees your IP address and network. The default test level, Signal only, uses no data at all. If you turn on update checks (Settings > Updates, off by default), SwOp asks GitHub for its own releases when you open it, on Wi-Fi only if you choose, and installs an update only after you confirm. See [docs/UPDATES.md](docs/UPDATES.md).

SwOp keeps a short history of recent swaps and the last crash on the phone, only so they can go into a problem report if you choose to make one. Nothing is sent automatically.

## Building

```
./gradlew assembleDebug
```

Every push to GitHub builds a debug APK in GitHub Actions. Open the workflow run and download the `swop-debug-apk` artifact.

SwOp is written in Kotlin. Its libraries are the Shizuku API and HiddenApiBypass from Maven Central, and AndroidX AppCompat and Material Components (Apache-2.0) from Google's Maven. It has no proprietary libraries, so it can be published on F-Droid. Release steps are in [docs/RELEASING.md](docs/RELEASING.md). Store listing text lives in [`fastlane/metadata/android/en-GB`](fastlane/metadata/android/en-GB).

## Contributing

Bug reports are welcome, especially from phones other than Samsung. As above, there is no support and replies may take a long time or never come.

To report a problem, open SwOp and tap **Report a problem**. SwOp shows you the full report first. It contains the app version, phone model, Android and One UI build, Shizuku state, your SIMs' slots, subscription IDs, carrier names and network codes, SwOp's settings, recent swaps, the last crash and SwOp's own recent log lines. It never contains phone numbers, IMEI, IMSI or SIM serial (ICCID) numbers, and anything shaped like one is removed as a safety net. Tap **Open GitHub issue** to open a new issue in your browser with the report filled in, or **Copy** to paste it yourself. You need a GitHub account to post it, and you decide whether to submit it. If SwOp will not open, please give your phone model, Android version and what happened instead.

## Security

Please do not report security problems in public issues. See [SECURITY.md](SECURITY.md) for how to report them privately.

## Licence

GPL-3.0-only. See [LICENSE](LICENSE).

The country network list is generated from Android Open Source Project data under the Apache License 2.0. See [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md).
