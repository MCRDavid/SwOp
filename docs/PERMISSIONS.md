# Permissions

This page lists everything SwOp asks for and why. It is written from the app's `AndroidManifest.xml` and source code on `main` for version 0.1.0 (Milestone 1 test build). If a later version needs more, this page will be updated in the same change.

## Summary

| What | Type | Asked when | Why |
| --- | --- | --- | --- |
| Phone (`READ_PHONE_STATE`) | Android runtime permission | You tap "Allow SwOp to see your SIMs" | To list your active SIMs and check whether a call is in progress |
| Shizuku | Permission inside the Shizuku app | You tap "Grant Shizuku permission" | To change network selection, which normal apps are not allowed to do |

SwOp does **not** ask for internet access, location, contacts, SMS, storage, notifications or anything else. It cannot send any data off your phone.

## Phone (`READ_PHONE_STATE`)

Android shows this as "Make and manage phone calls" or "Phone". The wording sounds broad, but SwOp only uses it to read:

- the list of active SIMs (name, slot and subscription ID), so you can pick the one to control,
- whether a call is in progress, so SwOp never changes network during a call.

SwOp cannot make, answer or end calls, and it does not read your phone number, call log or contacts.

The network name, signal strength and selection mode shown on screen come from standard Android calls and the Shizuku calls below.

## Shizuku

Changing which network a SIM uses needs `MODIFY_PHONE_STATE`, a system permission that ordinary apps can never be granted. The ADB shell user has it. [Shizuku](https://shizuku.rikka.app/) is a separate app that, once you start it with wireless debugging, lets apps you approve make calls as the shell user.

When you grant SwOp access in Shizuku, SwOp uses it for only three calls to Android's phone service (`ITelephony`), all for the SIM you picked:

| Call | What it does |
| --- | --- |
| `setNetworkSelectionModeManual` | Asks the SIM to register on a given network code, for example `23410` for O2. SwOp passes `persistSelection = false`, so the choice is not saved as a permanent setting. |
| `setNetworkSelectionModeAutomatic` | Turns automatic network selection back on. |
| `getNetworkSelectionMode` | Reads whether the SIM is in automatic or manual mode. |

Please be aware that Shizuku access is powerful. While it is granted, an app could in principle do anything the ADB shell can do, such as installing apps or changing settings. SwOp only makes the calls above, and its source code is public so you can check. You can revoke SwOp's access at any time in the Shizuku app, and Shizuku stops completely when you restart your phone.

## Shizuku provider

The manifest also contains a `ShizukuProvider` component. This is part of the Shizuku library and is how Shizuku hands its connection to SwOp. It is protected by `INTERACT_ACROSS_USERS_FULL`, a system only permission, so other apps cannot use it. It is not a permission SwOp asks you for.

## Other settings in the manifest

- `allowBackup="false"`: SwOp's settings (currently only which SIM you picked) are not included in Android or Google backups.

## Not yet verified

Libraries can add their own entries to the final merged manifest. The Shizuku libraries are not expected to add any permissions, but the merged manifest of a built APK has not yet been checked. This will be confirmed before the first release, for example with `aapt2 dump permissions` on the APK.
