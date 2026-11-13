# Play Protect: why SwOp builds get flagged

Status: fixed, November 2026 (confirmed on the phone with build 36). Two triggers:

1. AGP 9 API modeling stubs (below). Fixed in PR #31 with
   `android.enableApiModelingAndGlobalSynthetics=false`.
2. A debuggable build that also has `READ_PHONE_STATE` and a Quick Settings tile or home
   screen widget. Any two of the three pass; all three are blocked, even with an empty
   tile or widget. Fixed in PR #31 by making debug builds non-debuggable
   (`isDebuggable = false` in `app/build.gradle.kts`). Release builds are never debuggable.

## First trigger: AGP 9 API modeling stubs

The Android Gradle Plugin 9 upgrade (PR #13) turned on D8 "API modeling" stubs in
debug builds. They add an extra `classes.dex` with about 460 empty, synthetic copies
of Android framework classes (`android.adservices.*`, `android.telephony.*`,
`android.app.admin.*` and more). Nothing in SwOp uses them. An app that defines its
own `android.*` classes looks like it is shadowing the system, which is a likely
reason for the "Harmful app" verdict.

How we got there, all builds signed with the same fixed debug key and installed on
the S23 Ultra:

| Build | Play Protect |
| --- | --- |
| Milestone 1 code (3fbb5f6) | "App scan recommended", then "This app looks safe" |
| After PR #12 (AGP 8.13) | Passed |
| After PR #13 (AGP 9.5.1, Kotlin 2.4.21, compileSdk 37, hiddenapibypass 6.2) | Harmful app blocked |
| main with hiddenapibypass back at 6.1 | Harmful app blocked |
| main after removing the invisible activity (#29) and the logcat call (#28) | Harmful app blocked |

Comparing the PR #12 and PR #13 APKs, the only meaningful difference is the stub
dex (plus the expected Kotlin standard library changes). The stubs come from AGP's
`generateDebugGlobalSynthetics` task.

Fix: `android.enableApiModelingAndGlobalSynthetics=false` in `gradle.properties`.

Since builds are shrunk with R8 (November 2026), a second switch is needed: R8 adds
stubs for a few framework interfaces on its own, and
`-Dcom.android.tools.r8.disableApiModeling=true` in `org.gradle.jvmargs` turns that
off. Not tested: whether three stubs alone would upset Play Protect. They are
removed anyway.
A local build with it has no `android.*` classes. CI now fails if any `android.*`
class is defined in the APK again. Cost: possibly slower class verification on old
Android versions, with no change in behaviour.

The signing key is not the cause: the old code with today's key passed.

## Result

- Build of PR #31 with the stubs removed: still "Harmful app blocked". The stubs are
  gone (CI checks this) but they were not the trigger, or not the only one.
- Remaining PR #13 suspects: compileSdk 37, the Kotlin 2.4 standard library, other
  Kotlin 2.4 or AGP 9 code generation. Local test builds: 13 (compileSdk 36),
  14 (Kotlin stdlib 2.2.21), 15 (both). All three blocked.
- Older app versions rebuilt with the stubs removed: 16 (PR #13 code) passed, 17 (adds
  the widget and the tile, PR #15 and #16) blocked. So the stubs were a real trigger,
  and a second one came in with the widget or the tile.
- 20 (widget only) and 21 (tile and HopService only): both blocked. Controls 22 (same as
  16) and 23 (PR #12 code) passed the next day, so verdicts are repeatable and the cause
  is in the code. The one thing the widget and tile share is opening Samsung's Mobile
  networks screen by explicit component name when Shizuku is off. Testing 24 (no
  settings launch at all) and 25 (no Samsung component, standard Settings intents only).
  Both blocked.
- On top of the passing PR #13 code: 26 (widget, no settings launch), 27 (tile, no
  settings launch), 28 (an empty tile) and 29 (an empty widget). All blocked. Even an
  empty tile or widget fails, so the cause may not be any particular feature. Testing
  30 (one unused string) and 31 (one unused class): if those fail too, Play Protect is
  blocking any new code from this unknown key, and the fix is a key or an appeal.
- 30 and 31 passed. Ordinary new code is fine, so a tile or widget combines badly
  with something already in the app. Testing the empty-tile build (28) minus one thing
  each: 32 no HiddenApiBypass, 33 no ShizukuProvider, 34 no READ_PHONE_STATE,
  35 not debuggable.
- 32 and 33 blocked at once, 34 and 35 passed after a cloud scan. So the bypass and
  Shizuku are not involved; the permission and the debuggable flag are.
- 36: today's full app with `isDebuggable = false`: passed after a cloud scan. Fixed.

## Web research (November 2026)

No report links Shizuku, HiddenApiBypass, AGP 9, Kotlin 2.4 or compileSdk 37 to this
warning. Many open source projects hit "Harmful app blocked" in 2026, usually blamed on
sensitive permissions (install packages) or an unknown signing key, and some blocks
persisted after the suspected permission was removed (mihon-nooir issue 33). One forum
report says a new signing key turned "harmful" into an "unknown developer" warning. The
sanctioned route is Google's Play Protect appeal for developers.

## Earlier notes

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

1. Remove the invisible trampoline. Done: `core/MobileNetworks` picks the screen with the
   package manager, and the tile (with a toast) or widget opens it directly.
2. Drop the `logcat` shell call from diagnostics. Done in PR #28: `core/AppLog` keeps
   SwOp's own recent log lines in memory instead.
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
