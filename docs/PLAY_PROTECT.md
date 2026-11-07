# Play Protect: why SwOp builds get flagged

Status: investigation notes, November 2026. Google does not publish how Play Protect
decides, so everything below is a ranked list of likely causes, not a confirmed answer.

## What we know

- The first Milestone 1 test builds installed without a Play Protect block.
- Later debug builds (from around the Milestone 2 tile and widget work) show
  "Harmful app blocked". The README has install-anyway steps.
- "Unsafe app blocked" is usually about an old target SDK. "Harmful app blocked" usually
  means an on-device or cloud scan judged the app potentially harmful. This distinction is
  from Google's general wording and is not confirmed for our case.

## What changed since the first builds

Compared with the Milestone 1 manifest (commit `7b0a332`, only `READ_PHONE_STATE` and the
Shizuku provider):

| Change | Added in | Why it might matter |
| --- | --- | --- |
| One fixed debug signing key for every CI build (`DEBUG_KEYSTORE_BASE64`), certificate `CN=Android Debug`, created 7 November 2026 | PR #11 | All builds now share one certificate. If Play Protect marks one build, the package name plus certificate can carry that mark to every later build. Earlier builds used different throwaway keys, so each started with no history. |
| Invisible trampoline activity `core.MobileNetworksActivity` (`Theme.NoDisplay`, `excludeFromRecents`, `noHistory`, empty `taskAffinity`) that opens another app's settings screen | PR #15, #20 | Invisible activities hidden from recents that launch system settings are a common pattern in malware. Our likeliest single signal. |
| `ProcessBuilder("logcat", ...)` in `Diagnostics.kt` | PR #18 | Running shell commands from an app is a classic static analysis flag, even for reading our own logs. |
| Reflection into `android.os.SystemProperties` | PR #18 | Mild flag on its own. |
| Hidden network scan through Shizuku (`getCellNetworkScanResults`) | PR #21 | More privileged telephony calls. |
| `FOREGROUND_SERVICE` (shortService), `<queries>` for `com.samsung.android.app.telephonyui`, exported Quick Settings tile, exported widget receiver | PR #15, #16 | Normal for this kind of app. Unlikely on their own. |

Present from day one, so not the new trigger on their own, but they add to any score:
`HiddenApiBypass.addHiddenApiExemptions("L")`, Shizuku, a debuggable debug build, sideloading.

Not present: no `QUERY_ALL_PACKAGES`, no accessibility service, no SMS or notification
listener permissions, no internet permission. That rules out the triggers Google lists for
its sideloading fraud protection pilots.

## Likely fixes, best first

1. Remove the invisible trampoline. Let the tile and widget open `MainActivity` with an
   extra, and have the main screen show the "Shizuku is not running" note and open Mobile
   networks. Loses nothing the user sees.
2. Drop the `logcat` shell call from diagnostics. Keep SwOp's own in-memory log instead
   (HopLog and CrashLog already cover most of it).
3. Optionally drop the `SystemProperties` reflection (the One UI version in reports). Minor.
4. If the block persists, rotate the debug key once (new `DEBUG_KEYSTORE_BASE64`). This
   means one uninstall on the phone. Do it only after 1 and 2, or a clean key just picks
   up the same mark again.
5. Release builds signed with the real release key (not debuggable) may be judged
   differently. Unconfirmed.
6. Use "Send app for scanning" on the warning, or Google's Play Protect appeal form for
   developers, once the code changes are in.

## How to find the real trigger

- On the warning, tap More details and note the exact text.
- Bisect with test APKs: a build with fix 1 only, then fix 2 only. If the block goes away
  with one of them, we know.

## Can the emulator help?

Barely. CI emulators use `google_apis` images with no Play Store, so Play Protect does not
run there. Play Store images have Play Protect but need a signed-in Google account and
their verdicts come from Google's servers, so a CI run would not be reliable or
repeatable. The emulator smoke test is for crashes and UI, not for Play Protect.
