# SwOp progress log

SwOp: Switch or Swap Operator. App ID `uk.daviduk.swop`, GPL-3.0.

This file is the hand-over note between sessions. Update it after every working step.

## Done

- Repo created with GPL-3.0 LICENSE, README, .gitignore and this log.
- README expanded (planned features, starting Shizuku, privacy) and fastlane en-GB metadata added (title, short and full description, changelog for versionCode 1). The changelog file name must match the real versionCode in the app build.
- Added AI-generated, no warranty and no support notices to README and store description, and SECURITY.md (private reporting via GitHub). Private vulnerability reporting must be switched on in the repo settings by the maintainer.
- Rule: keep the maintainer's personal name out of all files, commits and PRs.
- Gradle project, minSdk 30, versionCode 1, versionName 0.1.0. Started on Gradle 8.14.3, AGP 8.13.2 and Kotlin 2.2.21; Dependabot keeps them current, so read the live versions from `gradle/libs.versions.toml` and `gradle/wrapper/gradle-wrapper.properties` (26 November 2026: Gradle 9.9.1, AGP 9.5.2, Kotlin 2.4.21). Builds with `./gradlew assembleDebug` on JDK 17 or later.
- `hidden-api` module: compile-only stubs for `com.android.internal.telephony.ITelephony` and `OperatorInfo`. Nothing from it ships in the APK (checked).
- Dependabot alerts (58 on main, November 2026) all came from build tooling recorded by GitHub's automatic dependency submission (libraries pulled in by AGP, the Kotlin plugin and the Unified Test Platform), not from anything in the APK. `gradle/security-floors.settings.gradle.kts` raises Netty, gRPC, protobuf, Commons Compress, JDOM, Bouncy Castle and jose4j to patched versions in the same major line. `assembleDebug` checked after the change. Dependabot does not bump these floors; review them on every AGP upgrade.
- Milestone 1 test screen (`MainActivity`): Shizuku status and permission, SIM picker (suggests a SIM whose name contains "Flexi", choice saved), current network, signal and selection mode, "Hop to O2 (23410)", "Back to automatic", and a copyable log.
- CI: `.github/workflows/build-debug.yml` builds a debug APK on every push and pull request (JDK 17, `./gradlew assembleDebug` with plain console output and stack traces, 20 minute job timeout, superseded runs cancelled) and uploads it as the artifact `swop-debug-apk` (kept 30 days). It skips cleanly until the Gradle wrapper exists. It expects the APK under `app/build/outputs/apk/debug/`.
- Easy test APKs: every push to `main` replaces the `latest-debug` pre-release, so the newest test APK is always at https://github.com/MCRDavid/SwOp/releases/download/latest-debug/swop-debug.apk (a plain APK, not a zip; while the repo is private it needs a GitHub login with access, and once public it needs none). Each pull request gets one bot comment with a direct artifact link, updated on every push (artifact links need a GitHub login). Note the GitHub downloads badge also counts these debug downloads.
- Build speed: `gradle.properties` turns on Gradle's configuration cache and build cache. CI carries the configuration cache between runs using the `GRADLE_ENCRYPTION_KEY` secret (a random base64 key; without it the cache is not restored).
- Release workflow: `.github/workflows/release.yml` runs on a `v*` tag, checks the tag matches `versionName`, builds `assembleRelease`, signs it with `apksigner` using four `RELEASE_*` secrets, and attaches `swop-vX.Y.Z.apk` plus its SHA-256 to a GitHub Release. Not yet used: the release key does not exist yet.
- README badges: CI status, GitHub release downloads (shields.io, counts release APK downloads only), licence. The CI and downloads badges only render once the repo is public. F-Droid has no official per-app download badge; add an F-Droid version badge once listed.
- Dependabot: `.github/dependabot.yml` checks Gradle and GitHub Actions weekly, grouping minor and patch updates. It only runs once the file is on the default branch.
- Stronger no affiliation notice (MNOs, MVNOs, Flexifone) and a tested on one device only notice in README and store text.
- `docs/PERMISSIONS.md` lists every permission and the exact Shizuku calls, linked from README and summarised in the store text. Update it whenever the manifest or Shizuku calls change. Merged manifest not yet checked with `aapt2 dump permissions`. Updated for Milestone 2 (FOREGROUND_SERVICE, package visibility, tile, widget, Report a problem).
- "Report a problem" (button under "Copy log", `ReportProblem.show(activity)` from any screen): builds a plain text diagnostics report (`core/Diagnostics.kt`), shows it in full, then copies it or opens `github.com/MCRDavid/SwOp/issues/new?template=bug_report.yml` with the report in the `diagnostics` field. Contents: app version and build type, installer package, model, Android, build, fingerprint, One UI (from `ro.build.version.oneui`, Samsung only, format assumed to be 80000 for 8.0, unverified), Shizuku state and version, each SIM's slot, subId, names, home and registered network codes, signal and selection mode, settings, last 20 hops (`core/HopLog.kt`, recorded by HopEngine), last crash (`core/CrashLog.kt`, installed in SwOpApp) and SwOp's own log lines for this run (in-memory `AppLog`, no shell command). `core/Redact.kt` strips any number with 9 or more digits (phone numbers, IMEI, IMSI, ICCID) and emails; unit tested in `RedactTest`. Dates in the report must use ISO `T` form, or date plus hour reads as 10 digits.
- GitHub issue form `.github/ISSUE_TEMPLATE/bug_report.yml` (field id `diagnostics` must match `ReportProblem`) and `config.yml` linking private security reports.
- CI now runs `testDebugUnitTest` before `assembleDebug`.
- Unverified: the prefilled issue link only works once the repo is public (private repos give 404 to others). URL length is capped at 7000 characters as a cautious guess; longer reports are copied and the user pastes them. The report no longer reads logcat (see the diagnostics test below).
- README: "Installing a test build" section covering Google Play Protect warnings (seen on the S23 Ultra when installing the debug APK; cause not confirmed).
- Emulator smoke test: `.github/workflows/emulator.yml` runs `scripts/emulator-smoke.sh` on API 30 and 35 emulators (API 36 would not boot on GitHub runners) (google_apis, x86_64, KVM) on pushes to main and pull requests. It installs the APK, opens the main screen, rotates, adds and taps the Quick Settings tile (Shizuku is never running there, so the tap must open a Settings network screen), checks the widget provider is registered, and fails on any SwOp crash. Screenshots, UI dumps and logs go to the `emulator-smoke-apiNN` artifact. It cannot test real hops: no Shizuku and no real network selection on the emulator. Docs-only changes skip it.
- Play Protect "Harmful app blocked": bisected on the phone over 36 builds. Two triggers: the AGP 9 "API modeling" stubs (fixed with `android.enableApiModelingAndGlobalSynthetics=false`, CI now fails on any bundled `android.*` class), and a debuggable build combining `READ_PHONE_STATE` with a tile or widget (fixed by making debug builds non-debuggable). Not the key, compileSdk, Kotlin, hiddenapibypass, Shizuku, the trampoline or logcat. Details in `docs/PLAY_PROTECT.md`.
- "Open Shizuku" button on the main screen, shown when Shizuku is not running or too old. It uses Shizuku's ordinary launcher intent from a tap (`<queries>` lists `moe.shizuku.privileged.api`), or opens https://shizuku.rikka.app/download/ if Shizuku is missing. A tip under it explains that Shizuku stops when wireless debugging turns off (Wi-Fi changes) and suggests Unrestricted battery. Play Protect: a new `<queries>` package entry and a launcher intent were not among the bisected triggers, but check the PR build installs cleanly.
- Pull request builds now publish a plain APK as a pre-release tagged `pr-N` (`swop-pr-N.apk`) and the PR comment links to it directly, with the artifact zip as a backup. `cleanup-pr-apk.yml` deletes the pre-release when the PR closes. While the repo is private, downloads need a GitHub login.

## In progress

- Tile long press network picker (Milestone 3): tried and dropped, 28 November 2026 (PR #45). Android's Choose network list is `com.android.settings/.Settings$NetworkSelectActivity`. On One UI 9 (S23 Ultra, Android 17) it is not exported (exported=false, permission SATELLITE_COMMUNICATION), so even the shell user through Shizuku (`IActivityManager.startActivityAsUser`, calling package `com.android.shell`) gets "Permission Denial ... not exported from uid 1000". A scan of exported screens found no other route: Samsung's telephony app exports 22 screens, none of them the network list (`.netsettings.ui.NetSettingsActivity` is the Mobile networks screen SwOp already opens), and Settings' exported network screens (`Settings$MobileNetworkActivity`, `$MobileNetworkListActivity`, `$SecAllowedNetworksSettingsActivity` and others) are settings pages, not the list. One UI also uses a long press on any Quick Settings tile to edit the panel, so QS_TILE_PREFERENCES never reaches SwOp there. The maintainer chose to drop the feature; the hop tile's long press still opens SwOp on stock Android. Kept from that PR: SIM suggestion is a "Flexi" name first, otherwise the phone's mobile data SIM (`SubscriptionManager.getDefaultDataSubscriptionId`), so other providers get a sensible default, and a saved subId that is no longer active falls through to the suggestion (the Flexifone V3 eSIM is subId 11, was 10).
- v1.0 release preparation (26 November 2026, in review): version is now 1.0.0 (versionCode 2) with changelog `2.txt`; store description lists the real features. `release.yml` signs with build-tools 34.0.0 apksigner (F-Droid says 35+ gives APKs its signature copy cannot verify), turns off v4 signing and checks the release APK for bundled framework classes. New `reproducible.yml` builds the unsigned release APK twice in different directories and fails if they differ (`scripts/compare-apks.py`), plus a JDK 21 report-only build. First run (26 November 2026): all three builds byte-identical, SHA-256 39266a05...8598. `docs/RELEASING.md` (key creation, secrets, tagging, F-Droid steps), `docs/fdroid/uk.daviduk.swop.yml` (draft fdroiddata metadata using upstream-signed reproducible builds) and `docs/DEVELOPER_VERIFICATION.md`. Still needed from the maintainer: release key and secrets, repo made public, tag push, fdroiddata merge request, Google verification. Shizuku is not in the main F-Droid repo (package page 404), so README now points to Shizuku's download page.

- In-app updater (28 November 2026, in review, builds on PR #48's Settings screen so merge #48 first). Asked for so test builds are easy to pick up, whether or not SwOp goes to F-Droid. Settings > Updates: Never (default), Wi-Fi only, or Wi-Fi and mobile data, with a consent dialog. Checks GitHub releases when the main screen opens (12 h stable, 15 min test builds); a main screen card offers Install or Not now; Install shows size and a mobile data warning before downloading. Installs through Shizuku as shell (hidden PackageInstaller constructors), no REQUEST_INSTALL_PACKAGES; falls back to the browser. Checks host, SHA-256, package, signing key and version code first. Channels: stable for release builds; main or a chosen pr-N for test builds (CI passes SWOP_BUILD_SHA and SWOP_BUILD_SOURCE). `-Pswop.updater=false` removes it for a future Play build. F-Droid policy allows opt-in, off-by-default updaters (checked 28 November 2026). Tested on the phone 28 November 2026: a pr-52 build found, downloaded and installed the next pr-52 build through Shizuku after confirming (One UI 9, Android 17). Play Protect: not yet reported either way. Unverified: the browser fallback, and the stable channel (no release yet). Details in `docs/UPDATES.md`.

- Network tests, start of Milestone 5 (26 November 2026, in review). Asked for: an automated ping or throughput test to tell whether a hop is needed and which network is best, for any provider, not only Flexifone. See "Network tests" below.
- Shizuku dropouts (26 November 2026, in review): Shizuku still stops on the phone and can only be restarted on Wi-Fi. `core/ShizukuWatch` (installed in `SwOpApp`) records the last 20 Shizuku starts and stops in its own prefs file (`swop_shizuku_watch`), from Shizuku's binder callbacks and from every state check on the main screen, tile and diagnostics. A "not running" seen within 3 s of the process starting is ignored, because the binder arrives late in a cold process. It also checks whether Shizuku is battery unrestricted (`isIgnoringBatteryOptimizations` on Shizuku's package, assumed to match One UI's "Unrestricted", unverified). Main screen: while Shizuku is stopped, the card shows last seen running, stops in the last 24 hours and a battery warning, plus chips "Keep it running" (guide dialog, `ui/ShizukuHelp`), "Wireless debugging" (Developer options, with the AOSP highlight key `toggle_adb_wireless`, which One UI may ignore) and "Shizuku battery" (Shizuku's App info). The "Shizuku ready" chip opens the same guide. Diagnostics gained the battery state, last seen running and the start and stop list. User guide: `docs/SHIZUKU.md` (causes, settings, USB adb start without Wi-Fi, the thedjchi fork's TCP mode and watchdog, unverified with SwOp). No new permissions. A permanent watcher service and a "Shizuku stopped" notification were left out: the first costs battery and the second needs `POST_NOTIFICATIONS`, a new permission that would need a Play Protect check.

## Merged since Milestone 2 (moved from "In progress" on 26 November 2026)

- Milestone 2 step 1, shared core, merged (PR #12) (see "Shared core" below). The test screen now hops through it and has a "Hop to next ticked network" button that behaves like the tile will.
- Milestone 2, operator list screen (merged, PR #17): the test hop buttons are replaced by the real main screen. Operator list with tick boxes, drag handle to reorder (plus "Move up" and "Move down" actions for TalkBack), a Test button per operator that hops straight to it through `HopEngine.hopTo`, add a custom network (name plus 5 or 6 digit code, validated by `Operators.add`, dialog stays open on an error), remove custom networks (built-in ones can only be unticked), and reset to defaults. The SIM's current network is marked in the list. Hop settings: wait for registration (5 to 120 seconds in 5 second steps, default 30) and return to automatic (default on). "Hop to next", "Back to automatic" and the copyable log stay. The SIM picker marks the Flexi suggestion and only saves a choice the user makes, so `Sims.chosen` keeps following the suggestion until then. The network line refreshes itself on service state and signal changes (a `PhoneStateListener` used only as a trigger, see notes). Code: `MainActivity`, `ui/OperatorListController`, layouts `activity_main`, `item_operator`, `dialog_add_operator`, and `strings_main.xml` (kept apart from `strings.xml` so the tile and widget threads do not clash).
- Home screen widget (package `uk.daviduk.swop.widget`), merged. See "Home screen widget" below.
- Discover networks: live progress (merged, PRs #30, #32, #33). See "Discover networks and country presets" below.
- Main screen redesign (merged, PR #36): Material 3 with Google's Material Components (`androidx.appcompat` 1.7.1, `com.google.android.material` 1.13.0, Apache-2.0, Google Maven; the maintainer chose the library over framework-only styling). `MainActivity` is now an `AppCompatActivity` and the theme is `Theme.Material3.DayNight.NoActionBar` with a green fallback scheme (`colors_main.xml`); `SwOpApp` calls `DynamicColors.applyToActivitiesIfAvailable` for wallpaper colours on Android 12+. Layout: top bar with menu (`menu/main_menu.xml`: Refresh, Reset network list, Copy log, Report a problem), Shizuku chip when ready or warning card (`shizukuActions` row has room for an "Open Shizuku" button), "Now on" card (SIM exposed dropdown `simPicker` with `item_sim_dropdown`, network name, signal icon reusing the widget signal drawables, mode chip, progress bar, Hop to next and Back to automatic), networks card, settings card (Slider, MaterialSwitch), collapsible log. Edge to edge with insets applied in code. All dialogs use `MaterialAlertDialogBuilder`. The APK grew to about 11.8 MB until R8 was turned on in PR #38 (below). AndroidX core adds `android.support.v4` AIDL classes and a signature-only `DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION`; the CI framework class check now allows `android/support/`. Installed on the phone after PR #38, so Play Protect accepted it.
- Review pass and Shizuku workarounds (13 November 2026, merged in PR #37). Asked for because Shizuku keeps stopping on the phone. Changes: (1) the widget and the tile now open SwOp whenever Shizuku is not ready (before, "not running" opened Mobile networks directly); the widget also checks Shizuku on a tap of a stale "Tap to hop" and opens SwOp instead of running a hop that can only fail (unverified on One UI: Android may block an activity start from a widget broadcast, in which case the redrawn widget's next tap opens SwOp). (2) Main screen: a "Mobile networks" button in the Shizuku warning card and "Mobile network settings" in the menu, both through `MobileNetworks.open`, which tries each screen in turn and falls back to Settings. (3) Review fixes: `ShizukuState.current()` no longer throws if Shizuku dies between its calls (the tile and main screen did not catch that); a successful hop that could not return to automatic now says so in its message, since the SIM is left in manual mode; "Back to automatic" now looks disabled when it is disabled; `strings_core.xml` removed (its one string is gone). The emulator smoke test now expects the tile tap to open SwOp. `core/HopReceiver` is still registered but unused (kept for launcher shortcuts).
- APK size (13 November 2026, PR #38 merged): the maintainer found the 11.8 MB APK unreasonably large. Debug and release builds are now shrunk with R8 (`isMinifyEnabled`, `isShrinkResources`, `app/proguard-rules.pro`), which brings the APK to about 2.2 MB. Names are not obfuscated (`-dontobfuscate`), so crash reports stay readable. R8 added stub copies of three framework interfaces (`android.view.OnReceiveContentListener`, `android.window.OnBackInvokedCallback`, `OnBackAnimationCallback`), the same kind of class that set off Play Protect before; `-Dcom.android.tools.r8.disableApiModeling=true` in `org.gradle.jvmargs` removes them (checked with dexdump locally). Checked in the shrunk APK: SwOp's activity, tile, widget, service and receiver classes, `rikka.shizuku.Shizuku`, `ShizukuProvider`, `HiddenApiBypass`, and the `ITelephony.setNetworkSelectionModeManual` call are all present. The maintainer confirmed on the phone that hops work with the shrunk build (installed and ran, so Play Protect accepted it).
- Log card buttons (13 November 2026, PR #39): Copy log and Report a problem are stacked full width, because "Report a problem" wrapped to two lines on the phone and left the two buttons at different heights. The hop result log line prints "no name" when the network name is blank.
- "Current" badge on the operator list now sits on the code line, right after the network code, instead of floating at the right of the name.
- Saved hops in the main screen log (26 November 2026, in review): the log card now opens with "Saved hops", the last 20 hops from `core.HopLog` newest first (kept between launches and including tile and widget hops), followed by "Since SwOp was opened" (the existing session log). Each hop is two lines: time, target, result and duration, then SIM, before and after networks, whether it returned to automatic, and the reason on a failure. Copy log copies both parts. The menu has "Clear saved hops" (asks first). A separate hop history screen was built first, but the maintainer found it repeated the log card, so it was folded in. The phone check of that screen showed hops back to 8 November and "SIM no longer active (id 10)" on older ones: the Flexifone SIM's subscription ID has changed since, so `HopLog` now also saves the SIM name and slot with each hop (old entries show "unknown SIM"). Text logic is in `history/HopHistoryText` with unit tests; strings in `strings_saved_hops.xml`.

- Public repo audit (28 November 2026, repo now public, Actions spending limit 0). Public repos get standard GitHub-hosted runners free, so the old minutes cap no longer bites, but keep CI lean anyway. Workflows: no `pull_request_target` or `workflow_run`, so fork PRs run with a read-only token and no secrets (`DEBUG_KEYSTORE_BASE64`, `GRADLE_ENCRYPTION_KEY`, `RELEASE_*` are never exposed to them). The per-PR pre-release step already tolerates the read-only token (`continue-on-error`). No PR title, body or branch name is interpolated into a shell script, so no script injection. History scan: no keys, keystores, tokens, APKs or real phone identifiers (the IMEI and ICCID in `RedactTest` are fake examples). The maintainer's first name appears in three early commits of PROGRESS.md (58a09f2, 9d1167c, removed in 7b0a332) and in the attribution line of 13 PR bodies; not rewritten, because GitHub keeps `refs/pull/*` copies anyway and the GitHub login already contains it. Settings to check by hand (no tool here can read them): default workflow permissions read-only, fork PR workflows need approval, secret scanning and push protection on, Dependabot alerts and security updates on, private vulnerability reporting on, wiki off, auto-delete head branches on, main protection blocks force pushes and deletion.

## Next

- Test the Quick Settings tile on the phone (plan under "Quick Settings tile").
- Run the operator list test plan on the phone (some of it was covered in test 4).
- Milestone 3 (in progress in other threads): tile long press network picker, polish, F-Droid metadata, and the first tagged release.
- Before the first release: check the merged manifest of a built APK with `aapt2 dump permissions` (see `docs/PERMISSIONS.md`).
- Later milestones (design only, see `docs/ROADMAP.md`): Milestone 4 UI polish and history, Milestone 5 low-data network comparison, and a "Tested with" table for other multi-network SIMs.

## Ideas for later milestones

- UI polish once the core hop works.
- In-app permissions explainer (for the app thread): a short screen or dialog before the first Shizuku and Phone requests saying what each is for, matching `docs/PERMISSIONS.md`.
- Lightweight network comparison: measure latency and a small throughput sample on the current network, hop to the next one, measure again, and show the results against signal strength. It must use very little data (for example a capped download of a few hundred KB and a few small pings), run only when the user asks, and show the data used. Needs the internet permission, which SwOp does not have yet, so the privacy notes in README and store text must be updated when it is added.

## Quick Settings tile (Milestone 2)

- `tile/HopTileService`: label is the chosen SIM's network (`NetworkStatus.current()`), subtitle shows "Tap to hop", "Hopping to O2", "Hopped" or "Hop failed" (result kept for 10 s), "Shizuku off", "Open SwOp" or "No SIM". Failures also show a toast with the engine's message.
- Tap hops to the next ticked network through `service/HopService`. Taps while a hop runs are ignored. On a secure lock screen the tap asks for unlock first.
- Shizuku not running: the tap shows a toast on how to start Shizuku and opens Mobile networks chosen by `core/MobileNetworks` (shared with the widget; it replaced the invisible `MobileNetworksActivity` trampoline) (Samsung `NetSettingsActivity` if present and exported, else `ACTION_NETWORK_OPERATOR_SETTINGS` with the SIM's subId, else wireless settings). Shizuku running without permission: the tap opens SwOp.
- `service/HopService`: runs one hop as a foreground service (type `shortService` on Android 14+, plain before), with a low-importance "Changing network" notification, so the process stays alive until the SIM is back on automatic. The widget can use `HopService.hopNext(context)` and `hopTo(context, numeric)` too. If Android refuses to start it from the background, it falls back to `HopEngine` directly and logs "Foreground service refused".
- Strings are in `res/values/strings_tile.xml`; manifest gained `FOREGROUND_SERVICE`, a `<queries>` block for the settings screens, and the two services.

Tile test plan (tests 1 to 3 passed on the phone, 7 November 2026; the rest still to run):

1. Add "SwOp hop" to Quick Settings. Check the label shows the Flexifone network.
2. Tap it. Expect "Hopping to ..." then the new network and "Hopped", and selection mode back on automatic.
3. Tap twice quickly: only one hop should run.
4. Tap, then close the panel at once. Check the hop still finishes and the SIM is on automatic (the foreground service case). Look for "Foreground service refused" in logcat (tag `SwOpHopService`).
5. Stop Shizuku and tap: Mobile networks should open with a toast.
6. Lock the phone and tap from the lock screen: it should ask to unlock first.
7. During a call, tap: expect "Not hopping during a call."

## Discover networks and country presets

- Two buttons under the operator list: "Discover networks" and "Add networks by country". Both open the same picker (tick boxes, networks already in the list shown ticked and greyed out). "Add ticked" adds them as ticked custom operators through `OperatorStore`, then `OperatorListController.reload()`.
- Scan: `core/NetworkScanner.scan(subId)` calls `PhoneService.scanNetworks`, which is `ITelephony.getCellNetworkScanResults(subId, "com.android.shell", null)` through Shizuku. Signature checked on AOSP android11-release to android16-release and main (November 2026), identical on all. The phone process checks MODIFY_PHONE_STATE and the location permission of the calling package; the shell package holds ACCESS_FINE_LOCATION. AOSP returns null (soft denial) when Location is off, which SwOp reports as "turn on Location". It blocks until the modem finishes, so it runs on its own thread in `ui/DiscoverController` with a progress dialog that can be hidden. New stubs: `CellNetworkScanResult`, and `OperatorInfo` getters for names and state.
- `core/Discovery.kt` (pure, unit tested in `DiscoveryTest`): `cleanNumeric` strips radio suffixes some modems add ("23410+", "23410 7"), `cleanScan` merges one row per radio type into one per code, keeping the best state, sorted current, available, unknown, forbidden. `addAll` adds picked networks, skipping duplicates.
- Country presets: `core/CountryNetworks.kt`. UK is always first and uses `Operators.DEFAULTS` (hand-checked). Other countries come from `assets/country_networks.tsv` (1714 codes, 215 countries), generated by `tools/gen_country_networks.py` from AOSP `carrier_list.textpb` and `MccTable.java`, Apache-2.0, pinned commits and how names are picked in `docs/DATA_SOURCES.md`. Apache licence text ships at `assets/licences/Apache-2.0.txt`. The picker defaults to the UK, unless the chosen SIM's network is in another listed country, in which case it picks that one and says so.
- Confirmed on the phone (test 4 below): the one step scan works on One UI from shell and took 86 s.
- Live progress (asked for after test 4): the search now tries the incremental scan first, `ITelephony.requestNetworkScan` through Shizuku (`core/LiveNetworkScan`), with a `Messenger` for results every 3 s (GERAN, UTRAN, EUTRAN; one shot; modem limit 300 s; SwOp gives up at 180 s). Signature changed in Android 13 (extra `renounceFineLocationAccess`); both forms are stubbed and picked by SDK. The dialog shows seconds elapsed and "Found N so far: ..." and has "Stop and show" (calls `stopNetworkScan`). If the phone refuses it, or it errors before finding anything, SwOp falls back to the one step scan and shows a seconds counter only. The live scan cannot mark forbidden networks. Unverified: whether One UI allows it from shell, and whether a `Messenger` survives the trip through `ShizukuBinderWrapper`.
- Test 5 (7 November 2026, PR #30 build): the closed dropdown fix works, and 23432 now shows as EE. The live scan was accepted (scan id 6) but the modem answered error 2 (`ERROR_INVALID_SCAN`, RadioError INVALID_ARGUMENTS) after 64 ms with GERAN, UTRAN and EUTRAN, the same settings as AOSP Settings. SwOp fell back to the one step scan (66 s). The Stop button was hidden in the dialog's button bar, which left a stray divider next to Hide.
- Follow-up: SwOp now tries several scan settings in turn (`LiveNetworkScan.VARIANTS`: 2G/3G/4G; 4G and 5G; 4G only; 4G only with a 120 s limit) when the modem answers error 2 or 4, and logs each one. Stop moved into the dialog body. If none is accepted, the next idea is to look at how One UI's own network picker scans.
- Test 6 (7 November 2026, PR #32 build): every set with a 300 s limit was rejected with error 2; "4G only, 120 s" was accepted. First results after 5 s, all five networks, scan finished in 30 s (the one step scan took 66 to 86 s). The live scan reports 23432 as available, where the one step scan said forbidden. Shizuku had stopped by itself between tests without a reboot (likely wireless debugging being switched off, unconfirmed).
- Follow-up: variants now use 120 s, with the AOSP 300 s set last, and the accepted set is remembered (`swop_scan` prefs, `lastLiveScanVariant`) so later searches start with it.
- Names the modem leaves blank (for example 23431, 23432) are filled from the built-in data (`CountryNetworks.nameFor`, UK codes included), so they show as EE.
- Dropdowns (SIM picker, country picker) showed blank text when closed on One UI 8 (Android 17). The closed view now uses `layout/spinner_selected.xml` with the theme's text colour; the open list still uses the framework layout. Unverified until tested.
- Known gap: networks added abroad are ticked, and the UK ones stay ticked, so "Hop to next" abroad will try UK networks too. A later idea: skip ticked networks whose country code differs from the current network's.

Discover test plan (on the phone):

1. Pick the Flexifone SIM. Tap "Discover networks" with Location on. Note how long it takes and what it lists (expected O2, EE, Three as available, Vodafone maybe forbidden).
2. Tick one that is not in the list (if any) and add it. It should appear at the bottom of the list, ticked.
3. Repeat with Location off: SwOp should say to turn Location on (or, if it works anyway, note that).
4. Watch whether mobile data on the Flexifone SIM drops during the search, and whether the Voxi SIM is affected.
5. "Add networks by country": UK should be selected with the four UK networks greyed out as already in the list. Pick France and add Orange (20801) to check adding works, then remove it.
6. Copy the log and paste it into the report.

## Shared core (package `uk.daviduk.swop.core`)

For the operator list UI, tile and widget work. Use these rather than calling ITelephony directly.

- `Operator`, `Operators`: pure list logic. `DEFAULTS` (EE, O2, Three ticked, Vodafone unticked, all built in), `next(list, currentNumeric)` for the tile, `add` (validates 5 or 6 digit codes, British English error messages), `remove` (custom only), `setEnabled`, `move`, `normalise`. Unit tested in `OperatorsTest`.
- `OperatorStore`: saves the list (order, ticks, custom codes) as JSON in SharedPreferences `swop`.
- `Prefs`: chosen `subId` (-1 means suggest), `registrationTimeoutSeconds` (default 30, 5 to 120), `returnToAutomatic` (default true).
- `Sims`: active SIMs, the Flexi suggestion, `chosen()`, per-SIM TelephonyManager. Always pass subId to ITelephony, never the slot index.
- `ShizukuState.current()`: NOT_RUNNING, TOO_OLD, NO_PERMISSION or READY.
- `NetworkStatus.current()`: chosen SIM's network code, label (our name if listed), signal level. For the tile label and widget text.
- `HopEngine`: `hopNext()`, `hopTo(operator)`, `returnToAutomatic()`. Refuses during a call (or when it cannot tell), ignores requests while a hop runs, waits for registration up to the timeout, returns to automatic after success (setting) and always after failure. Reports `HopState.Running` and `HopState.Done(HopResult)` to listeners on the main thread. `HopResult` carries before and after networks, times and a `HopFailure` code, ready for a hop log.
- `HopReceiver`: shared trigger for the widget and shortcuts. `HopReceiver.hopNextIntent(context)` and `hopToIntent(context, numeric)` give PendingIntents.

Open questions for the tile and widget threads (unverified, test on the phone):

- A hop from the widget runs in a broadcast receiver with `goAsync`, which covers about 9 seconds. A slow hop could outlive that. If the process is killed mid-hop, the phone could be left in manual mode. A short foreground service would fix it if testing shows a problem.
- The tile is bound while the Quick Settings panel is open. The tile now hops through `HopService` (a short foreground service) to cover the panel closing mid-hop. Untested whether Android lets a tile tap start it (see "Quick Settings tile").

## Operator list test plan (not yet tested on the phone)

1. Drag EE below Three by its handle. Leave and reopen SwOp: the order must stick. "Hop to next" should follow the new order.
2. Untick O2 and tap "Hop to next" a few times: O2 must be skipped.
3. Tap Switch on Three, then on EE. Each should switch and show a toast; the list marks the current network.
4. Add a network with a bad code (for example 123): the dialog should stay open with an error. Add "Test" 23499 and remove it again with the cross.
5. Set the wait to 10 seconds and switch "Return to automatic" off, hop, then check the selection mode says manual. Switch it back on.
6. With TalkBack on (optional), check the drag handle offers "Move up" and "Move down".

## Home screen widget

- `HopWidget` (AppWidgetProvider, 3 by 1 by default, resizable down to 2): SIM name, network label, signal bars (0 to 4, read out as "Signal strength N of 4 bars"), a hint line ("Tap to hop to Three", "Hopping to O2" with a spinner) and the last hop result with its time (red text for a failure). A refresh button redraws it.
- Tap hops to the next ticked network through `HopEngine.hopNext`. Double taps are ignored while a hop runs. When Shizuku is not running the tap opens Mobile networks chosen by `core/MobileNetworks` (shared with the tile), an invisible activity that explains how to start Shizuku and tries Samsung's Mobile networks, then network operator settings for the chosen SIM, then wireless settings. Missing Shizuku permission, phone permission or SIM opens SwOp instead.
- The widget redraws on every hop state change from anywhere in the app (listener installed in `SwOpApp`), when Shizuku's binder arrives or dies, on refresh and every 30 minutes. It does not watch the network in the background, so a change the phone makes on its own appears on the next redraw.
- Taps come to `HopWidget` itself, not the shared `HopReceiver`: in a cold process it waits up to 3 s for Shizuku's binder, then hops through `HopService` (the tile's short foreground service). Android 12 and later allow a foreground service start from a widget tap; unverified on One UI. If refused, HopService hops in process, and `goAsync` (up to 50 s, under the 60 s AOSP limit for background broadcasts) keeps the process alive.

Phone test, 7 November 2026 (S23 Ultra, One UI, Android 17): hops work from the app, tile and widget (the log does not record which started each hop; O2, Three, EE in turn, 2.8 to 5.7 s, one slow hop of 16.9 s). At 2 by 1 the text was cut off ("Signal 4 of", last hop line hidden), and "Signal 4 of 4" read like 4 networks. Fixed: default size is now 3 by 1, signal shows as bars, and the hint and last hop lines keep to one line each. A widget already placed keeps its old size until resized or re-added.

Widget test plan (on the phone):

1. Long press the home screen, Widgets, SwOp, add "SwOp hop".
2. Check it shows the Flexifone SIM and its network. Tap it: the hint should say "Hopping to ..." with a spinner, then the network and "Last hop" line should update.
3. Force stop SwOp in Settings, then tap the widget (cold start). It should still hop, not say Shizuku is not running.
4. Stop Shizuku, tap refresh, then tap the widget: a message should appear and Mobile networks should open.
5. Tap twice quickly: only one hop should run.

## Milestone 1 test plan

1. Install the debug APK from the CI artifact.
2. Start Shizuku with wireless debugging. Open SwOp, tap "Grant Shizuku permission" and "Allow SwOp to see your SIMs".
3. Check the Shizuku line says "Running as shell (ADB)".
4. Pick the Flexifone SIM. Note the network and selection mode shown.
5. Tap "Hop to O2 (23410)". Wait up to 30 seconds for the log to say registered or not.
6. Tap "Back to automatic". Check the selection mode returns to automatic.
7. Tap "Copy log" and paste it into the report. Also note whether the Voxi SIM was affected at all.

## Learned from testing on the phone

Test 1, 7 November 2026, Galaxy S23 Ultra (SM-S918B), Android 17 (SDK 37), build CP2A.260605.016.S918BXXUAGZIF, Shizuku running as shell:

- Shizuku permission, SIM listing and both hidden API calls work with no exceptions, so HiddenApiBypass and the stub signatures are fine on this build.
- SIMs: Voxi is slot 1, subId 6. Flexifone is slot 2, subId 10.
- The SIM was already on O2, so test 1 did not prove a real network change (hence test 2).
- `setNetworkSelectionModeAutomatic` returns in under 40 ms (it does not wait for the modem).
- The hop log said "slot 1" while the SIM list said "slot 2": a display bug (0-based versus 1-based). The correct subId was always used. Fixed in test build 2.
- Android 17 reports SDK 37, newer than our targetSdk 36. No problems seen.

Test 2, 7 November 2026, same phone and build, test build 2 (EE and Three buttons):

- Milestone 1 confirmed. Real switches worked on the Flexifone SIM (subId 10, slot 2): O2 to EE, EE to Three, Three to O2. Each was followed by "Back to automatic".
- `setNetworkSelectionModeManual` blocks until the modem has registered: real switches took 3.1 to 4.8 s, and the network code had already changed when the call returned. A call to the network it is already on returns in about 1 s.
- After "Back to automatic" the phone stayed on the network just chosen (it did not hop straight back), so hop then automatic gives the behaviour we want.
- The carrier name follows the network, for example "FlexiFone (EE)", "FlexiFone (3)". The Voxi SIM carrier name showed as "vodafone UK Backup Calling" in this run.
- "Back to automatic" on the Voxi SIM (subId 6) by mistake was harmless.
- Not yet tested: a hop to a network with no coverage (failure path), and a hop during a call.


Test 3, 7 November 2026, same phone, build from main after PR #16 (tile and widget):

- Tile taps cycled O2, Three, EE, O2 correctly; every hop returned to automatic. Hops took 2.8 to 5.7 s, one took 16.9 s (O2 from EE), well inside the 30 s timeout.
- Long press on the tile opened App info (Android's default when no QS_TILE_PREFERENCES activity exists). Fixed: MainActivity now handles QS_TILE_PREFERENCES.
- Asked for: the tile should say where a tap goes and what it switched to. Fixed: subtitle "Next: Three" and a toast "Now on Three (was O2)" after each tile hop.
- Widget: "Signal 4 of 4" reads like "network 4 of 4", and the label is cut off at the default size (passed to the widget work).

Diagnostics report test, 7 November 2026, same phone, after the tile and widget merged:

- "Report a problem" works. `ro.build.version.oneui` reads 90000, shown as One UI 9.0, so the assumed format holds on this phone.
- The Flexifone SIM is an eSIM. Its home network code is reported as 23458 and it shows roaming true on O2. The Voxi SIM carrier name was "vodafone UK Backup Calling" again.
- Ten hops through the tile, widget and app all succeeded in 2.8 to 5.7 s, apart from one EE to O2 hop that took 16.9 s.
- Reading the app's own logcat works without READ_LOGS on Android 17. Most lines were Android screen and keyboard noise, so the report briefly filtered them (PR #27). It now uses `AppLog`, an in-memory buffer of SwOp's own log lines, and no longer runs `logcat` at all, because starting shell commands is a likely Play Protect trigger. Use `import uk.daviduk.swop.core.AppLog as Log` in new code so its lines reach reports.
- Every Shizuku call logs `W/JavaBinder ... is not a Binder object` and `E/Parcel ... markForBinder is null`. Hops still work with these. The cause is not confirmed (possibly ShizukuBinderWrapper on Android 17). They are system lines, so the report no longer shows them.

Test 4, 7 November 2026, same phone, build from main after PR #21 (discover and country presets):

- Operator list: reorder worked; Test hops to Three, EE, O2 succeeded in 2.7 to 4.8 s.
- Failure path confirmed: a Test hop to Vodafone (blocked in the Flexifone portal) failed as REJECTED after 33.2 s and returned to automatic. Afterwards an O2 hop worked normally.
- Discover networks (one step scan) worked from shell in 86.3 s: O2 23410 (current), EE 23430, Three 23420, Vodafone 23415 (all available, even though Vodafone is blocked in the portal), plus 23431 (available) and 23432 (forbidden) with no names. Both are EE codes in the AOSP data; leave them unticked, as 23430 already reaches EE.
- Asked for: the search should show how many it has found so far and seconds elapsed. Also: closed dropdowns showed no text.

## Notes and decisions

- Repo audit, 26 November 2026: merged Dependabot PRs #41 (actions/setup-java 6) and #42 (AGP 9.5.2); no open Dependabot alerts; CI on `main` green. All 17 remote branches other than `main` belong to merged PRs and can be deleted (or switch on "Automatically delete head branches" in repo settings).

- Hidden API signatures checked against AOSP `ITelephony.aidl` on android11, 12, 13, 14 release branches and `main` (November 2026). `setNetworkSelectionModeManual(int subId, in OperatorInfo, boolean persistSelection)`, `setNetworkSelectionModeAutomatic(int subId)` and `getNetworkSelectionMode(int subId)` are unchanged across all of them. Samsung could still change these in One UI; untested until checked on a real device.
- `OperatorInfo` is built with the `(String, String, String, String stateString)` constructor, which exists on every version from Android 11 to `main`.
- Hidden API access uses `org.lsposed.hiddenapibypass` (Apache-2.0, Maven Central) so the framework classes can be reached on Android 11 and later.
- The app passes the subscription ID from `SubscriptionManager`, never the slot index, to ITelephony. The log shows both so any One UI mismatch is visible.
- No AndroidX at first (plain framework views). Since the redesign in PR #36 the main screen uses AndroidX AppCompat and Material Components (Apache-2.0, Google Maven, F-Droid friendly), chosen by the maintainer. Views, not Compose.
- Main screen strings are now in `res/values/strings_main.xml`. Log lines stay in code on purpose (English diagnostics for bug reports). Unused strings (old Milestone 1 test buttons and a few left over from the redesign) were removed on 26 November 2026.
- Drag to reorder uses plain views: the dragged row follows the finger and neighbours are moved round it, never the dragged row itself, because removing a view mid touch cancels the gesture. No auto scroll while dragging, which is fine for a short list but may need adding if people keep many custom codes.
- The main screen watches the chosen SIM with the deprecated `PhoneStateListener` (works on every version from minSdk 30). It only triggers a refresh and reads the network from `TelephonyManager`, because Android may blank the operator fields in `ServiceState` for apps without location permission (my understanding of AOSP, not checked on the phone).
- CI debug builds are signed with one fixed debug key from the repository secret `DEBUG_KEYSTORE_BASE64` (base64 of a PKCS12 keystore, alias `androiddebugkey`, passwords `android`, the Android Gradle plugin defaults). It is never committed. Without the secret, CI falls back to a cached key per branch, which caused "App not installed" when updating between builds from different branches (found on the phone, 7 November 2026). Uninstall once after switching to the fixed key.


## Network tests (Milestone 5 start)

- New screen `quality/NetworkTestActivity`, now "Network test settings" only, opened from the Network test card and the menu. Work runs in `quality/NetworkTests` (single background thread, listeners on the main thread, like HopEngine).
- Levels (`TestLevel`, saved in prefs file `swop_quality`): Signal only (default, no data), Signal and ping (5 TCP connects, about 3 KB), Quick speed (up to 500 KB or 3 s), Fuller speed (up to 2 MB or 5 s). Monthly total of test data is shown on the screen. No cap (the maintainer asked for none, 27 November 2026).
- Signal: `quality/SignalReader` reads RSRP, RSRQ and SINR from `SignalStrength.getCellSignalStrengths()` (5G NR first, then 4G, 3G, 2G). No data.
- Data SIM check: `quality/DataSim` compares the chosen SIM with `SubscriptionManager.getDefaultDataSubscriptionId()` and reads `isDataEnabled`. Nothing is assumed about the provider, and the subId is always read live (the Flexifone SIM is now a V3 eSIM, so the old subId 10 may have changed). If the chosen SIM is not the data SIM, only signal is measured and the screen says how to switch the data SIM. SwOp never changes the data SIM itself.
- Traffic goes over mobile data only: `quality/CellularLink` uses `requestNetwork` with `TRANSPORT_CELLULAR` and a `TelephonyNetworkSpecifier` for the subId, and probes are bound to that `Network`. Unverified on One UI whether this works while on Wi-Fi.
- Ping is TCP connect time to the test server's host and port (median of 5), because apps cannot send ICMP. Speed reads a capped download (Range header plus byte and time caps) and uses the second half of the transfer, labelled "quick estimate". Body bytes are counted; connect and TLS overhead are estimates (`Probes.CONNECT_COST_BYTES`, `REQUEST_OVERHEAD_BYTES`).
- Server dialog has "Pick a public LibreSpeed server", a list in `quality/LibreSpeedServers` (London UK first, then Amsterdam x2 and Frankfurt, all from librespeed.org/backend-servers/servers.php, all answered on 27 November 2026; Helsinki answered 503 so was left out). Never used unless picked. thinkbroadband was dropped (maintainer agreed): a built-in button for a commercial service could count as promoting a non-free network service on F-Droid. No published terms were found for the Clouvider or Sharktech speed test servers. Precedent: the LibreSpeed app (com.dosse.speedtest) is on F-Droid with public servers and no anti-feature. The list goes stale; refresh it from the public list.
- Layout (asked 27 November 2026): the main screen's network card now has Hop to next, Back to automatic, "Find and switch to the best network" (compare, needs Shizuku) and "Check this network" (no Shizuku). A "Network test" card below shows the level, progress, Stop, the verdict and per-network results (`quality/ResultText`). `NetworkTestActivity` is now "Network test settings" only (level, server, move to best, data used).
- Wording (asked 27 November 2026): the per-network "Test" button is now "Switch", and the settings screen is "Network test settings", so "test" no longer means two things.
- No default server: the user enters any http or https link (a large file, or a LibreSpeed `garbage.php` link). The diagnostics report says only whether a server is set, never the link.
- "Check this network" needs no Shizuku, so it still works when Shizuku has stopped. It rates the network good, fair or poor (worst of signal, ping and speed) and says whether a hop looks worth trying.
- "Compare networks" needs Shizuku: tests the current network, hops to each other ticked network with `HopEngine.hopToNow` (new, blocking, same safety checks) and tests it after a 3 s settle, then moves to the best (score in `Assess.score`, speed counts double) or back to the start (setting). Stops on a call. Each hop returns to automatic (hop setting), so a killed process leaves the SIM on a working network. Screen stays on while it runs. No foreground service yet.
- Thresholds (`quality/Quality.kt`) are guesses, not measured: RSRP good from -95 dBm, fair from -110; ping good under 80 ms, fair under 200; speed good from 10 Mbit/s, fair from 2. Tune from real results. Unit tests in `QualityTest`.
- New permissions: `INTERNET`, `ACCESS_NETWORK_STATE`, `CHANGE_NETWORK_STATE` (all normal, granted at install). README, store text and `docs/PERMISSIONS.md` updated. Check Play Protect still accepts the build.

Network test plan (on the phone):

1. Install the PR build. Check Play Protect accepts it (new internet permission).
2. Open Settings (button in the Network test card, or the menu). The top card should name your mobile data SIM correctly. Note whether it says the chosen SIM is the data SIM.
3. With Signal only, tap Check this network on the main screen. Expect signal in dBm with a rating and a verdict. Repeat with Shizuku stopped: it should still work.
4. Set a test server (a link to a file of 2 MB or more), choose Quick speed, turn Wi-Fi on, and tap Check this network. Ping and speed should appear. Check in Settings, Data usage that the bytes went over mobile data, not Wi-Fi.
5. With Shizuku running, tap Compare networks. Each ticked network should be hopped to and tested, then the SIM should move to the one marked best. Note how long the whole run took.
6. Pick the SIM that is not the data SIM and run Check this network with Quick speed: it should measure signal only and explain why.
7. Copy the log (main screen) and paste it into the report.

Phone test, 28 November 2026 (FlexiFone3 eSIM, now subId 11 and the data SIM; level Fuller speed, LibreSpeed London; runs on and off Wi-Fi):

- Data SIM detection worked: chosen subId 11 is data subId 11. The saved subId is still the old 10, so `Sims.chosen` falls back to the Flexi suggestion, which is correct.
- Compare runs hopped O2 to EE and back in 6.7 to 9 s each. Ping 47 to 80 ms on both, downloads 11 to 21 Mbit/s.
- Wi-Fi worry (maintainer): tests should not go over Wi-Fi. They are designed not to (every probe socket is bound to the `requestNetwork` cellular network), and the one logged socket error shows a source address of 10.87.44.191, a mobile style private address rather than a typical home Wi-Fi one. Not proven for every run, so the log now prints each probe's local address and whether Wi-Fi was the main connection, and the result row says "Measured over mobile data. Wi-Fi was on but not used." when that happens.
- Bug found and fixed: in one run O2's download timed out and one connect failed, yet O2 was picked as best over EE at 21 Mbit/s, because a missing speed was left out of the score. A failed download now counts as 0 Mbit/s (rated poor) and failed connects lower the ping score. Unit test `failedDownloadRanksBelowASlowOne` uses the logged numbers.

Phone test 2, 28 November 2026 (after the Wi-Fi logging): Wi-Fi confirmed bypassed. Runs with "Wi-Fi is main true" used 10.116.x and 10.87.x source addresses, the same range as runs with Wi-Fi off. The maintainer could not follow why O2 won once while EE was faster (41 vs 31 Mbit/s, better ping) and EE won another time: the blended score gave signal a quarter of the weight, so O2's -84 dBm beat EE's -102 dBm. Also "Phone's own estimate: 0.0 Mbit/s" showed when the phone reported a placeholder value.

Change (asked 28 November 2026, "let the user decide"): one Settings screen (`SettingsActivity`, replaces `NetworkTestActivity` and the hop settings card on the main screen) holds every setting: hop wait and return to automatic, the data SIM check, test level, test server, "How to pick the best network" and move to best. Ranking (`RankMode`): Speed first (default, speed counts 4x), Balanced (equal), Signal first (signal 4x). Each part is scored 0 to 100 (`Assess.signalScore`: -125 to -80 dBm; `pingScore`: 500 to 30 ms, times the share of connects that worked; `speedScore`: linear to 50 Mbit/s, a guess; failed download 0) and the final score is their weighted average; the highest final score wins. The main screen shows the four scores per network as they are measured (signal first, then ping, then speed), green when best of the networks so far, red when behind, grey when there is nothing to compare yet. The summary gives both scores and the mode. The phone's speed estimate is hidden below 1 Mbit/s (it showed 0.0).

Phone test 3, 28 November 2026 (Three ticked again): O2 downloaded only 139 KB of 2 MB at 19:15 because its first byte took 2.8 s and the 5 s time cap ran from the start of the request. Fixed: the time cap now runs from the first byte (first byte gets its own 10 s allowance), and a download that fails or takes 2 s or more to start is tried once more, keeping the better try and saying so on the result ("needed a second try"). Unstable networks are not excluded, since they may be the best in the area. "How scores work" (`quality/ScoreHelp`, from the Network test card and Settings) explains every part, with numbers taken from the code.

Open questions: does `requestNetwork` for the data SIM work while on Wi-Fi on One UI (yes, confirmed 28 November 2026); is the phone's own speed estimate meaningful; how close is the 500 KB estimate to a full speed test; how long after a hop does data come back.
