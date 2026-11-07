# SwOp progress log

SwOp: Switch or Swap Operator. App ID `uk.daviduk.swop`, GPL-3.0.

This file is the hand-over note between sessions. Update it after every working step.

## Done

- Repo created with GPL-3.0 LICENSE, README, .gitignore and this log.
- README expanded (planned features, starting Shizuku, privacy) and fastlane en-GB metadata added (title, short and full description, changelog for versionCode 1). The changelog file name must match the real versionCode in the app build.
- Added AI-generated, no warranty and no support notices to README and store description, and SECURITY.md (private reporting via GitHub). Private vulnerability reporting must be switched on in the repo settings by the maintainer.
- Rule: keep the maintainer's personal name out of all files, commits and PRs.

## In progress

- Milestone 1: Gradle project, hidden API stubs module, one test screen, CI debug APK.

## Next

- Milestone 1 on-device test by the maintainer (see "Test plan" below once written).
- Milestone 2 only after Milestone 1 is confirmed working on One UI.

## Learned from testing on the phone

- (nothing yet)

## Notes and decisions

- Hidden API signatures checked against AOSP `ITelephony.aidl` on android11, 12, 13, 14 release branches and `main` (November 2026). `setNetworkSelectionModeManual(int subId, in OperatorInfo, boolean persistSelection)` and `setNetworkSelectionModeAutomatic(int subId)` are unchanged across all of them. Samsung could still change these in One UI; untested until the maintainer reports back.
