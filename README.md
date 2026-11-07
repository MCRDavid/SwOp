# SwOp

**Switch or Swap Operator.** A small open source Android app for multi-network SIMs.

SwOp is not affiliated with, endorsed by or connected to any mobile network, SIM provider or phone maker. Network names are used only to identify networks.

## What it does

Some multi-network SIMs (for example Flexifone in the UK) can roam on several networks but have no preferred network list. The phone sticks to whatever network it registered on first, even when the signal is weak or congested. The usual fix is a slow trip through Settings: turn off "Select automatically", wait for a network scan, pick a network, then turn automatic back on.

SwOp aims to make that one tap. It selects a network directly by its code (MCC+MNC, for example `23410` for O2 UK), waits for the phone to register, then hands control back to automatic selection so the phone can still fall back if coverage drops.

## Status

Early development. Milestone 1 is a single test screen used to confirm the approach works on Samsung One UI. See [PROGRESS.md](PROGRESS.md).

## Why Shizuku is needed

Changing network selection needs the `MODIFY_PHONE_STATE` permission, which normal apps cannot hold. The ADB shell user does have it. [Shizuku](https://shizuku.rikka.app/) lets an app make system calls as the shell user, started over wireless debugging, with no root needed.

SwOp uses Shizuku only to call the phone service's network selection methods. It does not need internet access and contains no analytics or tracking.

Note: these are hidden Android APIs. They can change between Android versions and phone makers, so SwOp may stop working after a system update.

## Requirements

- Android 11 or later (wireless debugging arrived in Android 11).
- Shizuku installed and running.

## Building

```
./gradlew assembleDebug
```

Every push to GitHub builds a debug APK in GitHub Actions. Open the workflow run and download the `swop-debug-apk` artifact.

## Licence

GPL-3.0-only. See [LICENSE](LICENSE).
