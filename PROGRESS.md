# SwOp progress log

SwOp: Switch or Swap Operator. App ID `uk.daviduk.swop`, GPL-3.0.

This file is the hand-over note between sessions. Update it after every working step.

## Done

- Repo created with GPL-3.0 LICENSE, README, .gitignore and this log.
- CI: `.github/workflows/build-debug.yml` builds a debug APK on every push and pull request (JDK 17, `./gradlew assembleDebug` with plain console output and stack traces, 20 minute job timeout, superseded runs cancelled) and uploads it as the artifact `swop-debug-apk` (kept 30 days). It skips cleanly until the Gradle wrapper exists. It expects the APK under `app/build/outputs/apk/debug/`.
- Dependabot: `.github/dependabot.yml` checks Gradle and GitHub Actions weekly, grouping minor and patch updates. It only runs once the file is on the default branch.

## In progress

- Milestone 1: Gradle project, hidden API stubs module, one test screen, CI debug APK.

## Next

- Milestone 1 on-device test by David (see "Test plan" below once written).
- Milestone 2 only after Milestone 1 is confirmed working on One UI.

## Learned from testing on the phone

- (nothing yet)

## Notes and decisions

- CI debug signing key is kept in the Actions cache so new builds install over old ones. GitHub drops caches unused for 7 days and caches are per branch until one exists on the default branch, so occasionally a build may need the old app uninstalled first.

- Hidden API signatures checked against AOSP `ITelephony.aidl` on android11, 12, 13, 14 release branches and `main` (November 2026). `setNetworkSelectionModeManual(int subId, in OperatorInfo, boolean persistSelection)` and `setNetworkSelectionModeAutomatic(int subId)` are unchanged across all of them. Samsung could still change these in One UI; untested until David reports back.
