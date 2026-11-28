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

Multi-network SIMs (for example Flexifone in the UK) can use several networks, such as EE, O2 and Three. In practice the phone is "sticky": it stays on whichever network it registered on first, and usually only moves when the signal is lost completely. It will not move just because another network nearby has a better signal or faster data. Changing network by hand means a slow trip through Settings: turn off "Select automatically", wait for a network scan, pick a network, then turn automatic back on.

**Switch quickly.** At its simplest, SwOp moves your SIM to another network you choose in one tap, from the app, a Quick Settings tile or a home screen widget, without going through the phone's network settings. It selects the network directly by its code (MCC+MNC, for example `23410` for O2 UK), so no network scan is needed. Once the phone has registered, SwOp hands control back to automatic selection, so the phone can still fall back if coverage drops. A "Back to automatic" button is always one tap away.

**Find the best network.** SwOp can also test the networks your SIM can use and tell you which is best where you are. It checks the current network, or hops through each of your chosen networks in turn and compares signal strength, ping and download speed, then moves to the best one. Signal only is the default and uses no data. Ping and speed tests are optional, small and capped, go to a test server you choose, and only work on the SIM that carries your mobile data. (Network tests are in testing, see pull request #48.)

### Planned features

- Pick which SIM to control on a dual SIM phone. SwOp suggests a SIM whose name contains "Flexi", and you can override it.
- An operator list with tick boxes and drag to reorder. UK defaults: EE (`23430`), O2 (`23410`) and Three (`23420`) ticked, Vodafone (`23415`) listed but unticked. You can add your own codes with a name, which is useful abroad.
- "Discover networks": asks the phone to search for every network it can see, so you can add the ones you want. This needs Location switched on (see [docs/PERMISSIONS.md](docs/PERMISSIONS.md)).
- "Add networks by country": pick a country (the UK by default) and tick its networks to add. The UK list is SwOp's own; other countries come from Android's open source carrier list (see [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md)).
- A Quick Settings tile that shows the current network and hops to the next ticked operator when tapped.
- Safety checks: no hop while a call is active on either SIM, a configurable registration timeout (30 seconds by default), and a return to automatic selection if registration fails.
- Network tests (in testing): from the main screen, "Check this network" checks whether the network you are on is good enough, and "Find and switch to the best network" compares every ticked network and moves to the best. What to measure, and whether to favour speed or signal when picking, is set in Settings. Each network shows a score for signal, ping and speed plus a final score, coloured green or red against the other networks. Signal only by default, which uses no data. Optional ping and small capped speed tests to a test server you choose; SwOp has no default server. Ping and speed only work on the SIM that carries mobile data, whichever provider that is.
- Later: launcher shortcuts such as "Hop to O2", a widget and a hop log.

## Status

Early development. Milestone 1 is a single test screen used to confirm the approach works on Samsung One UI. See [PROGRESS.md](PROGRESS.md).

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

Play Protect may show a warning such as "Harmful app blocked" or "Unsafe app blocked" when you install SwOp. We do not know exactly why it flags SwOp. It may be because SwOp is a sideloaded debug build that is not on Google Play, uses Shizuku and calls hidden Android telephony APIs, and those things can look suspicious to automated checks.

If you want to go ahead:

1. On the warning, tap **More details** (or the small arrow) to see what Play Protect says.
2. Tap **Install anyway**.

Only do this if you trust the APK. It is built in public by GitHub Actions from the source code in this repository, which you can read before you install. If you would rather not trust a prebuilt APK, build it yourself (see below). See [docs/PERMISSIONS.md](docs/PERMISSIONS.md) for exactly what SwOp can do.

Play Protect may also offer to send the app to Google for scanning. That is your choice and is not needed for SwOp to work.

## Privacy

SwOp has no analytics, no ads and no tracking. Settings and test results stay on your phone. It has the internet permission only for the optional ping and speed tests: these go to a test server you enter yourself (there is no default), only when you tap a test, and that server sees your IP address and network. The default test level, Signal only, uses no data at all. If you turn on update checks (Settings > Updates, off by default), SwOp asks GitHub for its own releases when you open it, on Wi-Fi only if you choose, and installs an update only after you confirm. See [docs/UPDATES.md](docs/UPDATES.md).

SwOp keeps a short history of recent hops and the last crash on the phone, only so they can go into a problem report if you choose to make one. Nothing is sent automatically.

## Building

```
./gradlew assembleDebug
```

Every push to GitHub builds a debug APK in GitHub Actions. Open the workflow run and download the `swop-debug-apk` artifact.

SwOp is written in Kotlin. Its libraries are the Shizuku API and HiddenApiBypass from Maven Central, and AndroidX AppCompat and Material Components (Apache-2.0) from Google's Maven. It has no proprietary libraries, so it can be published on F-Droid. Release steps are in [docs/RELEASING.md](docs/RELEASING.md). Store listing text lives in [`fastlane/metadata/android/en-GB`](fastlane/metadata/android/en-GB).

## Contributing

Bug reports are welcome, especially from phones other than Samsung. As above, there is no support and replies may take a long time or never come.

To report a problem, open SwOp and tap **Report a problem**. SwOp shows you the full report first. It contains the app version, phone model, Android and One UI build, Shizuku state, your SIMs' slots, subscription IDs, carrier names and network codes, SwOp's settings, recent hops, the last crash and SwOp's own recent log lines. It never contains phone numbers, IMEI, IMSI or SIM serial (ICCID) numbers, and anything shaped like one is removed as a safety net. Tap **Open GitHub issue** to open a new issue in your browser with the report filled in, or **Copy** to paste it yourself. You need a GitHub account to post it, and you decide whether to submit it. If SwOp will not open, please give your phone model, Android version and what happened instead.

## Security

Please do not report security problems in public issues. See [SECURITY.md](SECURITY.md) for how to report them privately.

## Licence

GPL-3.0-only. See [LICENSE](LICENSE).

The country network list is generated from Android Open Source Project data under the Apache License 2.0. See [docs/DATA_SOURCES.md](docs/DATA_SOURCES.md).
