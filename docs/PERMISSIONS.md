# Permissions

This page lists everything SwOp asks for and why. It is written from the app's `AndroidManifest.xml` and source code on `main` as of Milestone 2 (test screen, Quick Settings tile and home screen widget). If a later version needs more, this page will be updated in the same change.

## Summary

| What | Type | Asked when | Why |
| --- | --- | --- | --- |
| Phone (`READ_PHONE_STATE`) | Android runtime permission | You tap "Allow SwOp to see your SIMs" | To list your active SIMs and check whether a call is in progress |
| Shizuku | Permission inside the Shizuku app | You tap "Grant Shizuku permission" | To change network selection, which normal apps are not allowed to do |
| Foreground service (`FOREGROUND_SERVICE`) | Granted automatically at install | Never asked | So a hop started from the tile or widget can finish (a few seconds) without Android stopping it |
| Internet (`INTERNET`), network state (`ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE`) | Granted automatically at install | Never asked | For the optional ping and speed tests (main screen, "Check this network" and "Find and switch to the best network"), to the test server you choose, and for the optional update check (off by default, see "Updates" below) |

SwOp does **not** ask for location (see "Discover networks" below for how the network search relates to Location), contacts, SMS, storage, notifications or anything else. It only connects to the internet when you set your own test server and tap a ping or speed test (see "Network tests" below), or when you have turned on update checks (see "Updates" below). It does not ask for "Install unknown apps" (`REQUEST_INSTALL_PACKAGES`).

## Phone (`READ_PHONE_STATE`)

Android shows this as "Make and manage phone calls" or "Phone". The wording sounds broad, but SwOp only uses it to read:

- the list of active SIMs (name, slot and subscription ID), so you can pick the one to control,
- whether a call is in progress, so SwOp never changes network during a call.

SwOp cannot make, answer or end calls, and it does not read your phone number, call log or contacts.

The network name, signal strength and selection mode shown on screen come from standard Android calls and the Shizuku calls below.

## Shizuku

Changing which network a SIM uses needs `MODIFY_PHONE_STATE`, a system permission that ordinary apps can never be granted. The ADB shell user has it. [Shizuku](https://shizuku.rikka.app/) is a separate app that, once you start it with wireless debugging, lets apps you approve make calls as the shell user.

When you grant SwOp access in Shizuku, SwOp uses it for only these calls to Android's phone service (`ITelephony`), all for the SIM you picked:

| Call | What it does |
| --- | --- |
| `setNetworkSelectionModeManual` | Asks the SIM to register on a given network code, for example `23410` for O2. SwOp passes `persistSelection = false`, so the choice is not saved as a permanent setting. |
| `setNetworkSelectionModeAutomatic` | Turns automatic network selection back on. |
| `getNetworkSelectionMode` | Reads whether the SIM is in automatic or manual mode. |
| `getCellNetworkScanResults` | Only when you tap "Discover networks": asks the modem to list the networks it can see (name, network code, and whether each is current, available or forbidden). SwOp passes `com.android.shell` as the calling package, because Android checks that the caller holds the location permission and the shell user does. Location must be switched on in Quick Settings for the search to work. SwOp itself still has no location permission and never reads your position. |
| `requestNetworkScan`, `stopNetworkScan` | Only when you tap "Discover networks": the same search, but reporting networks every few seconds so SwOp can show progress. Same calling package and Location rules as above. If the phone refuses it, SwOp uses `getCellNetworkScanResults` instead. |

Please be aware that Shizuku access is powerful. While it is granted, an app could in principle do anything the ADB shell can do, such as installing apps or changing settings. SwOp only makes the calls above, and its source code is public so you can check. You can revoke SwOp's access at any time in the Shizuku app, and Shizuku stops completely when you restart your phone.

## Discover networks and country presets

- "Discover networks" uses the search calls above. The results stay on the phone; only the networks you tick are saved to your list.
- "Add networks by country" reads a list built into the app (`assets/country_networks.tsv`, from the Android Open Source Project under Apache 2.0, see [DATA_SOURCES.md](DATA_SOURCES.md)). It needs no permission. To suggest a country it reads the country of the network your chosen SIM is on (`TelephonyManager.getNetworkCountryIso`), which needs no extra permission either.

## Updates (`INTERNET`, `ACCESS_NETWORK_STATE`)

Off by default. In Settings > Updates you can choose Never (default), On Wi-Fi only, or On Wi-Fi and mobile data, and SwOp asks you to confirm before turning it on. When on, opening SwOp's main screen asks `api.github.com` for SwOp's own releases (at most every 12 hours for stable releases, every 15 minutes for test builds). `ACCESS_NETWORK_STATE` is used to tell Wi-Fi from mobile data. Nothing is sent except an ordinary anonymous request; GitHub sees your IP address.

An update is downloaded only after you tap Install and confirm in a dialog that shows its size. It is installed through Shizuku as the shell user (Android's package installer service, the same path as `adb install`), which is why SwOp needs no "Install unknown apps" permission. If Shizuku is not running, SwOp opens the download link in your browser instead. Full details: [UPDATES.md](UPDATES.md).

## Network tests (`INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE`)

The network test buttons on the main screen can measure the chosen SIM's network:

- **Signal only** (the default) uses no data and no internet. It reads signal strength from Android (`TelephonyManager.getSignalStrength`).
- **Ping and speed** connect to a test server **you** enter. SwOp has no built-in or default server and sends nothing until you set one and tap a test. Ping times a few TCP connections to that server; the speed test downloads from your link, stopping at 0.5 MB or 2 MB (your choice) or after a few seconds, whichever comes first.
- `CHANGE_NETWORK_STATE` lets SwOp ask Android for the SIM's mobile data network (`ConnectivityManager.requestNetwork` for that SIM), so tests go over mobile data and never over Wi-Fi. `ACCESS_NETWORK_STATE` reads that network's details, including the phone's own speed estimate.
- SwOp checks which SIM is the mobile data SIM (`SubscriptionManager.getDefaultDataSubscriptionId`). If it is not the SIM you are testing, SwOp only measures signal and says why. It never changes your data SIM.
- The test server sees your IP address and which network you came from. Results stay on your phone. The screen shows how much data these checks have used this month. There is no limit, so choose Signal only if you are short of data.
- "Compare networks" switches the SIM between your ticked networks with the same Shizuku calls as a normal hop.

## Foreground service (`FOREGROUND_SERVICE`)

When you hop from the Quick Settings tile or the widget, SwOp runs the hop in a short foreground service (`HopService`, type `shortService`) so Android does not stop it half way. Android may show a small notification while it runs. The `shortService` type needs no extra permission and Android limits it to a few minutes; a hop normally takes well under a minute.

## Shizuku provider

The manifest also contains a `ShizukuProvider` component. This is part of the Shizuku library and is how Shizuku hands its connection to SwOp. It is protected by `INTERACT_ACROSS_USERS_FULL`, a system only permission, so other apps cannot use it. It is not a permission SwOp asks you for.

## Other entries in the manifest

These are not permissions, but they are listed for completeness.

- **Package visibility (`<queries>`)**: lets SwOp check whether Samsung's Mobile networks screen (`com.samsung.android.app.telephonyui`) or Android's network operator settings screen exists before opening it from the "Mobile networks" button on the main screen, and whether the Shizuku app (`moe.shizuku.privileged.api`) is installed so the "Open Shizuku" button can open it. The same entry lets SwOp ask Android whether Shizuku is exempt from battery optimisation (`PowerManager.isIgnoringBatteryOptimizations`, no permission needed), so it can warn that the phone may close Shizuku. SwOp cannot see any other installed apps.
- **Quick Settings tile (`HopTileService`)**: protected by `BIND_QUICK_SETTINGS_TILE`, so only the system can bind it.
- **Home screen widget (`HopWidget`)**: exported so your launcher can show it. Hop and refresh taps arrive only through SwOp's own pending intents.
- **`HopReceiver` and `HopService`**: not exported, so other apps cannot start them.
- **`uk.daviduk.swop.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`**: added automatically by the AndroidX core library (pulled in by Material Components for the main screen). It is a signature permission that only SwOp itself holds, used to keep AndroidX's internal broadcast receivers private. It grants nothing to SwOp or other apps.
- **`allowBackup="false"`**: SwOp's settings and hop log are not included in Android or Google backups.

## Report a problem

The "Report a problem" button builds a plain text report on your phone: app and Android versions, Shizuku state, SIM slots and network codes, recent hops, the last crash and SwOp's own log lines. It uses no extra permission (an app can always read its own logs) and removes long numbers such as phone numbers, IMEI and ICCID. Nothing is sent automatically. You see the full report first, then choose to copy it or open a GitHub issue in your browser.

## Problem reports

"Report a problem" needs no extra permission. When you tap it, SwOp:

- reads the same SIM and network details it already shows on screen, plus each SIM's selection mode through Shizuku (`getNetworkSelectionMode`, read only);
- includes SwOp's own recent log lines, which it keeps in memory while it runs (it does not run the `logcat` command or any other shell command);
- reads the One UI version from the system property `ro.build.version.oneui` (Samsung only, read only);
- includes the last 20 hops and the last crash, which it keeps in its own private storage for this purpose.

It shows you the report, and only copies it or opens GitHub in your browser when you tap a button. SwOp itself still has no internet access; the browser opens the GitHub page and you choose whether to submit it. Phone numbers, IMEI, IMSI and ICCID are never read, and anything shaped like one is removed before the report is shown.

## Not yet verified

Libraries can add their own entries to the final merged manifest. The Shizuku libraries are not expected to add any permissions, but the merged manifest of a built APK has not yet been checked. This will be confirmed before the first release, for example with `aapt2 dump permissions` on the APK.
