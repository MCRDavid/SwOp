# In-app updates

SwOp can check its own GitHub releases for a newer version and install it. This page
explains how it works, which builds can update to which, and how it fits F-Droid and a
possible future Google Play build.

## For users

- **Off by default.** Settings > Updates > "Check GitHub for new versions" offers
  Never (default), On Wi-Fi only, and On Wi-Fi and mobile data. Choosing either "On"
  option shows what will be sent and asks you to confirm first.
- **When it checks.** Only when you open SwOp's main screen, and at most every 12 hours
  for stable releases or every 15 minutes for test builds. "On Wi-Fi only" skips the
  check on any network Android treats as metered. "Check now" in Settings always checks,
  because you asked. A check is one request of a few tens of kilobytes.
- **Never silent.** When an update is found a card appears on the main screen with
  Install and Not now. Install opens a dialog showing what the update is, its size, and
  a mobile data warning if you are not on Wi-Fi. Nothing is downloaded until you tap
  "Download and install".
- **How it installs.** Through Shizuku, the same way `adb install` does, so SwOp needs no
  "Install unknown apps" permission. SwOp closes while it updates; open it again
  afterwards. If Shizuku is not running, SwOp offers to open the download in your
  browser instead, and you install the file from there as usual.
- **Safety checks before installing.** The APK must come from
  `https://github.com/MCRDavid/SwOp/releases/download/`, over HTTPS, match the SHA-256
  that GitHub publishes for it (when GitHub provides one), be the same app
  (`uk.daviduk.swop`), be signed with the same key as the installed app, and not be an
  older version. Otherwise SwOp explains why and installs nothing.

## Channels and signing keys

Android only installs an update signed with the same key as the installed app. SwOp has
two keys, so there are two families of builds:

| Installed build | Signed with | Can update from |
| --- | --- | --- |
| Stable release (`v*` tag, `swop-vX.Y.Z.apk`), and F-Droid if it ships our signature | Release key | Stable releases only |
| Test build of main (`latest-debug`, `swop-debug.apk`) | Debug key (`DEBUG_KEYSTORE_BASE64`) | Main test builds, or any open pull request's test build |
| Test build of a pull request (`pr-N`, `swop-pr-N.apk`) | Debug key | That pull request (default), main, or another pull request |

Switching between a test build and a stable release needs an uninstall first. If F-Droid
ever signs SwOp with its own key instead of ours, F-Droid installs could not take
GitHub updates at all; the signature check catches that and says so.

Test builds all share one version number, so the updater compares commits: each build
records the commit it was built from (`BuildConfig.BUILD_SHA`, set by CI from
`SWOP_BUILD_SHA`) and the test release records the same commit as its target. Different
commit means "newer". A pull request build that is older than main's current version
code cannot be installed (Android refuses downgrades); the updater checks the version
code after downloading and says so instead of failing. A pull request's test build is
deleted when the pull request closes, and the updater then asks you to choose another
source.

Release builds leave `BUILD_SHA` empty and compare version numbers (`v1.0.10` is newer
than `v1.0.9`), so they stay reproducible.

## The only network use

The updater talks to two places, both GitHub:

- `https://api.github.com/repos/MCRDavid/SwOp/releases` (unauthenticated, no token).
- The release download link, which GitHub redirects to its file host.

It sends a User-Agent of `SwOp-updater/<version>` and nothing else: no account, no
device identifier, no usage data. GitHub sees your IP address, as with any website.
GitHub allows 60 unauthenticated API requests per hour per IP address, far above what
SwOp uses.

## F-Droid

F-Droid's Inclusion Policy says apps "must not download additional executable binary
files (e.g. add-ons, auto-updates, etc.) without explicit user consent", that consent
"needs to be opt-in", must not be harder to decline than to accept, and must explain
that it bypasses F-Droid's checks. Its Anti-Features page lists "checking for updates
without your knowledge or permission" under Tracking, and does not apply it when the
feature is opt-in and off by default. Checked 28 November 2026 (f-droid.org/docs
Inclusion_Policy and Anti-Features).

SwOp's updater is off by default, the consent dialog says it bypasses F-Droid's checks,
and "Not now" is as easy as "Turn on". So the same APK can go to F-Droid, which keeps
upstream-signed reproducible builds possible (F-Droid rebuilds our source and must get
the exact APK we publish).

Uncertain: F-Droid reviewers may still ask for the updater to be removed from their
build, or add an Anti-Feature anyway; the policy pages do not say how they treat an
opt-in updater in practice. If they do, build with `-Pswop.updater=false` (below) and
publish that APK for F-Droid. We would say so in the fdroiddata merge request.

## Builds without the updater (future Google Play, or F-Droid if asked)

`./gradlew assembleRelease -Pswop.updater=false` sets `BuildConfig.UPDATER = false`,
which hides the Updates card and banner and never contacts GitHub. The `INTERNET`
permission stays because network tests need it too. A Google Play build would add a
`play` product flavour that passes this flag (Play's policy does not allow apps to
update themselves outside Play). Not set up yet, since there is no Play plan.

## Play Protect

The earlier "Harmful app blocked" investigation (docs/PLAY_PROTECT.md) found that
sensitive permissions matter. Many open source apps report blocks blamed on
`REQUEST_INSTALL_PACKAGES`, so SwOp deliberately does not use it: installs go through
Shizuku as the shell user. The updater adds no new permission beyond `INTERNET` and
`ACCESS_NETWORK_STATE`, which the network tests already add. Unknown: whether Play
Protect reacts to an app that both has internet access and can install packages through
Shizuku. Check the pull request's test build installs without a warning.

## Tested on the phone

28 November 2026, S23 Ultra, One UI 9 (Android 17): a PR #52 test build (9ed035b) found
the newer pr-52 build (2190533), downloaded it and installed it through Shizuku after the
confirm dialog. SwOp closed, reopened on the new build, and the next check said up to
date. Android records the installer as `com.android.shell`. The install result
receiver runs in the new version, which logs "Update installed".

## Still unverified

- The browser fallback when Shizuku is not running.
- The Stable channel (no release key or `v*` release exists yet).
- Whether Samsung's Auto Blocker affects installs started through Shizuku. Auto Blocker
  must already be off for wireless debugging and Shizuku to work, so probably not.
- Whether an F-Droid install (Android 14+ "update ownership") would let a shell install
  replace it without a prompt.

## Code

- `update/GitHubClient.kt`: the API call and the download (HTTPS only, size cap,
  SHA-256 check).
- `update/Releases.kt`, `update/Channels.kt`: parsing and the "is it newer" decision
  (unit tested in `UpdateDecisionTest`).
- `update/ApkCheck.kt`: package, signature and version checks on the downloaded file.
- `update/ShizukuInstaller.kt`, `update/InstallResultReceiver.kt`: the install.
- `update/UpdateManager.kt`: state shared by the main screen banner
  (`ui/UpdateBanner.kt`) and the Settings card (`ui/UpdateSettings.kt`), with the
  confirm dialog in `ui/UpdatePrompt.kt`.
