# Keeping Shizuku running

SwOp needs Shizuku to change network. On a phone without root, Shizuku is started with wireless debugging, and that start does not last forever. This page explains why it stops, how to make it last longer, and how to start it again when there is no Wi-Fi.

Items marked **(unverified)** come from other people's reports or from reading Android's source, not from testing on our phone. Please tell us what works for you.

## Why Shizuku stops

- **Restarting the phone always stops it.** This is an Android limit. Shizuku's own guide says the start steps must be repeated after each reboot.
- **Wireless debugging turning off.** Wireless debugging only works while the phone is on Wi-Fi. When Wi-Fi drops, or the phone moves to another network, Android turns wireless debugging off. On our test phone (Samsung Galaxy S23 Ultra, One UI, Android 17) Shizuku usually stops at the same time. Shizuku's own guide does not say this happens on every phone **(unverified on other phones)**.
- **The phone closing apps in the background.** One UI puts unused apps to sleep and limits battery use. The Shizuku server runs as the shell user rather than as the Shizuku app, so app sleeping should not kill it directly, but Shizuku's guide still asks you to let it run in the background **(unverified how much this matters on One UI)**.
- **Developer options or USB debugging being switched off.** Shizuku's guide says not to turn these off. On some phones a security scan offers to turn Developer options off; say no.

## Make it last longer

1. **Battery: Unrestricted.** Settings, Apps, Shizuku, Battery, choose Unrestricted. SwOp checks this and shows a "Shizuku battery" button if it is not set.
2. **Never sleeping apps.** Settings, Battery, Background usage limits, Never sleeping apps, add Shizuku. The menu names vary between One UI versions **(unverified on One UI 8 and later)**.
3. **Disable adb authorization timeout.** Developer options, turn this on. Shizuku's guide recommends it on Android 11 and later. Without it, Android revokes a debugging authorisation that has not been used for a while (7 days by default).
4. **Default USB configuration: No data transfer.** Developer options. Shizuku's guide recommends this in its "randomly stops" advice.
5. **Leave Developer options, USB debugging and Wi-Fi on.**

## Starting it again

### With Wi-Fi (the usual way)

1. Connect to any Wi-Fi network. A hotspot shared from another phone works as Wi-Fi too.
2. Open Shizuku and tap Start. You only need to pair again if you reset Developer options or reinstalled Shizuku.
3. Open SwOp. It notices Shizuku within a second or two.

SwOp's Shizuku card has buttons for Open Shizuku, Wireless debugging (opens Developer options) and Keep it running (a short version of this page).

### Without Wi-Fi

There is no reliable way to start the official Shizuku on an unrooted phone with no Wi-Fi at all, because wireless debugging needs a Wi-Fi network. The options are:

- **A computer and a USB cable.** Install Android's platform tools on the computer, turn on USB debugging, connect, and run the command the Shizuku app shows under "Start by connecting to a computer". At the time of writing it is:

  ```
  adb shell sh /sdcard/Android/data/moe.shizuku.privileged.api/start.sh
  ```

  A start from a computer is not tied to wireless debugging, so Wi-Fi changes should not stop it. It still stops when the phone restarts **(widely reported, unverified on our phone)**. Shizuku's guide describes this method for Android 10 and earlier, but it is commonly used on newer versions too.

- **Wi-Fi from somewhere.** Another phone's hotspot, a friend's router or a public network is enough for the start. Once started, Shizuku runs until wireless debugging turns off.

- **A Shizuku fork with "TCP mode" and a watchdog (unverified).** The community fork at https://github.com/thedjchi/Shizuku (Apache-2.0) says that once it has started over Wi-Fi after a reboot, its TCP mode lets you "stop/restart Shizuku without a Wi-Fi connection", and its watchdog "automatically restarts Shizuku if it stops unexpectedly". It needs `WRITE_SECURE_SETTINGS`, granted once with adb from a computer. Its release notes say you must uninstall the official Shizuku first, and its maintainer has paused work on it (last release v13.7.0, with Android 17 support). We have not tested it with SwOp. SwOp should work with it if it keeps Shizuku's usual app package and API, but we have not confirmed that.

## While Shizuku is stopped

- The SwOp tile shows "Shizuku off" and a tap opens SwOp.
- The widget says Shizuku is not running and a tap opens SwOp.
- SwOp's main screen shows when Shizuku was last seen running, how many times it has stopped in the last day, and whether its battery setting is Unrestricted.
- You can still change network by hand: tap Mobile networks in SwOp, then Network operators.
- If Shizuku stopped in the middle of a swap, the SIM may be left on manual network selection. SwOp says so in its message. Open Mobile networks, Network operators and turn Select automatically back on.

## What SwOp records

SwOp keeps the last 20 Shizuku starts and stops on the phone, with times only. It notes them when SwOp, its tile or its widget is in use, so a stop is either "seen as it happened" or "found stopped" later. The list appears in Report a problem, which helps tell whether stops line up with Wi-Fi changes or reboots. Nothing leaves the phone unless you send a report yourself.

## Alternatives to Shizuku

- **Root (Sui or Shizuku in root mode).** Survives Wi-Fi changes and starts on boot, but needs an unlocked bootloader, which the UK S23 Ultra does not allow.
- **Device owner apps such as Dhizuku.** These give device admin powers, not the shell user's `MODIFY_PHONE_STATE`, so they cannot change network selection **(our reading of Android's APIs, unverified)**.
- **Carrier privileges.** Only apps signed with a key listed on the SIM get these. Not possible for SwOp.

## Sources

- Shizuku user manual: https://shizuku.rikka.app/guide/setup/
- thedjchi Shizuku fork README and releases: https://github.com/thedjchi/Shizuku
