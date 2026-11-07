# SwOp progress log

SwOp: Switch or Swap Operator. App ID `uk.daviduk.swop`, GPL-3.0.

This file is the hand-over note between sessions. Update it after every working step.

## Done

- Repo created with GPL-3.0 LICENSE, README, .gitignore and this log.
- README expanded (planned features, starting Shizuku, privacy) and fastlane en-GB metadata added (title, short and full description, changelog for versionCode 1). The changelog file name must match the real versionCode in the app build.
- Added AI-generated, no warranty and no support notices to README and store description, and SECURITY.md (private reporting via GitHub). Private vulnerability reporting must be switched on in the repo settings by the maintainer.
- Rule: keep the maintainer's personal name out of all files, commits and PRs.
- Gradle project (wrapper 8.14.3, AGP 8.13.2, Kotlin 2.2.21, compileSdk/targetSdk 36, minSdk 30, versionCode 1, versionName 0.1.0). Builds with `./gradlew assembleDebug` on JDK 17 or later.
- `hidden-api` module: compile-only stubs for `com.android.internal.telephony.ITelephony` and `OperatorInfo`. Nothing from it ships in the APK (checked).
- Dependabot alerts (58 on main, November 2026) all came from build tooling recorded by GitHub's automatic dependency submission (libraries pulled in by AGP, the Kotlin plugin and the Unified Test Platform), not from anything in the APK. `gradle/security-floors.settings.gradle.kts` raises Netty, gRPC, protobuf, Commons Compress, JDOM, Bouncy Castle and jose4j to patched versions in the same major line. `assembleDebug` checked after the change. Dependabot does not bump these floors; review them on every AGP upgrade.
- Milestone 1 test screen (`MainActivity`): Shizuku status and permission, SIM picker (suggests a SIM whose name contains "Flexi", choice saved), current network, signal and selection mode, "Hop to O2 (23410)", "Back to automatic", and a copyable log.
- CI: `.github/workflows/build-debug.yml` builds a debug APK on every push and pull request (JDK 17, `./gradlew assembleDebug` with plain console output and stack traces, 20 minute job timeout, superseded runs cancelled) and uploads it as the artifact `swop-debug-apk` (kept 30 days). It skips cleanly until the Gradle wrapper exists. It expects the APK under `app/build/outputs/apk/debug/`.
- Dependabot: `.github/dependabot.yml` checks Gradle and GitHub Actions weekly, grouping minor and patch updates. It only runs once the file is on the default branch.
- Stronger no affiliation notice (MNOs, MVNOs, Flexifone) and a tested on one device only notice in README and store text.
- `docs/PERMISSIONS.md` lists every permission and the exact Shizuku calls, linked from README and summarised in the store text. Update it whenever the manifest or Shizuku calls change. Merged manifest not yet checked with `aapt2 dump permissions`.

## In progress

- Waiting for the Milestone 1 on-device test (see test plan below).

## Next

- Milestone 2 (operator list UI, Quick Settings tile) only after Milestone 1 is confirmed working on One UI.
- Later milestones (design only, see `docs/ROADMAP.md`): Milestone 4 UI polish and history, Milestone 5 low-data network comparison (signal, latency, throughput with a strict data budget), and a "Tested with" table for other multi-network SIMs. Decide views or Compose at the start of Milestone 2.

## Ideas for later milestones

- UI polish once the core hop works.
- In-app permissions explainer (for the app thread): a short screen or dialog before the first Shizuku and Phone requests saying what each is for, matching `docs/PERMISSIONS.md`.
- Lightweight network comparison: measure latency and a small throughput sample on the current network, hop to the next one, measure again, and show the results against signal strength. It must use very little data (for example a capped download of a few hundred KB and a few small pings), run only when the user asks, and show the data used. Needs the internet permission, which SwOp does not have yet, so the privacy notes in README and store text must be updated when it is added.

## Milestone 1 test plan

1. Install the debug APK from the CI artifact.
2. Start Shizuku with wireless debugging. Open SwOp, tap "Grant Shizuku permission" and "Allow SwOp to see your SIMs".
3. Check the Shizuku line says "Running as shell (ADB)".
4. Pick the Flexifone SIM. Note the network and selection mode shown.
5. Tap "Hop to O2 (23410)". Wait up to 30 seconds for the log to say registered or not.
6. Tap "Back to automatic". Check the selection mode returns to automatic.
7. Tap "Copy log" and paste it into the report. Also note whether the Voxi SIM was affected at all.

## Learned from testing on the phone

- (nothing yet)

## Notes and decisions

- Hidden API signatures checked against AOSP `ITelephony.aidl` on android11, 12, 13, 14 release branches and `main` (November 2026). `setNetworkSelectionModeManual(int subId, in OperatorInfo, boolean persistSelection)`, `setNetworkSelectionModeAutomatic(int subId)` and `getNetworkSelectionMode(int subId)` are unchanged across all of them. Samsung could still change these in One UI; untested until checked on a real device.
- `OperatorInfo` is built with the `(String, String, String, String stateString)` constructor, which exists on every version from Android 11 to `main`.
- Hidden API access uses `org.lsposed.hiddenapibypass` (Apache-2.0, Maven Central) so the framework classes can be reached on Android 11 and later.
- The app passes the subscription ID from `SubscriptionManager`, never the slot index, to ITelephony. The log shows both so any One UI mismatch is visible.
- No AndroidX: the screen uses plain framework views to keep dependencies minimal for F-Droid.
- Plain UI strings are in code for now (test screen only); move to resources in Milestone 2.
- CI debug builds are signed with one fixed debug key from the repository secret `DEBUG_KEYSTORE_BASE64` (base64 of a PKCS12 keystore, alias `androiddebugkey`, passwords `android`, the Android Gradle plugin defaults). It is never committed. Without the secret, CI falls back to a cached key per branch, which caused "App not installed" when updating between builds from different branches (found on the phone, 7 November 2026). Uninstall once after switching to the fixed key.
