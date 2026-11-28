# Releasing SwOp

How to make a tagged release and get SwOp onto F-Droid. Steps marked **(maintainer)** need the maintainer's own computer or GitHub account and cannot be done by an automated session.

## Version numbers

- `versionName` in `app/build.gradle.kts` follows `MAJOR.MINOR.PATCH`. The tag is the same with a `v` in front, for example `v1.0.0`. The release workflow refuses a tag that does not match.
- `versionCode` goes up by one for every release (1.0.0 is versionCode 2; versionCode 1 was the unreleased first test build).
- Each release needs `fastlane/metadata/android/en-GB/changelogs/<versionCode>.txt`, 500 characters at most. F-Droid shows it as "What's new".

## One-off setup

### 1. Create the release key (maintainer)

The release key signs every release forever. If it is lost, existing installs can never be updated, so keep two offline backups (for example a password manager and an encrypted USB stick). Never commit it.

On your own computer, with a JDK installed:

```
keytool -genkeypair -v -keystore swop-release.jks -alias swop \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=SwOp"
```

Use a strong password. `CN=SwOp` keeps your name out of the certificate, which anyone can read from the APK.

Then print its SHA-256 fingerprint (needed for F-Droid and Google developer verification):

```
keytool -list -v -keystore swop-release.jks -alias swop | grep SHA256
```

### 2. Add the signing secrets (maintainer)

GitHub, repository Settings, Secrets and variables, Actions, New repository secret:

| Secret | Value |
| --- | --- |
| `RELEASE_KEYSTORE_BASE64` | output of `base64 -w0 swop-release.jks` (on macOS `base64 -i swop-release.jks`) |
| `RELEASE_KEYSTORE_PASSWORD` | keystore password |
| `RELEASE_KEY_ALIAS` | `swop` |
| `RELEASE_KEY_PASSWORD` | key password (the same as the keystore password unless you chose otherwise) |

### 3. Make the repository public (maintainer)

F-Droid builds from source, so it must be able to clone the repository without logging in. Settings, General, Danger Zone, Change visibility. Before doing it, check that nothing private is in the git history (the repo audit thread covers this). Once public, the README badges, the issue form link and the `latest-debug` download work without a GitHub login.

## Each release

1. Make sure `main` is green, including the "Reproducible build check" workflow (run it from the Actions tab if it has not run on the latest commit).
2. Bump `versionCode` and `versionName`, add the changelog file, merge to `main`.
3. Tag the merge commit and push the tag **(maintainer approves; a tag push publishes a release)**:
   ```
   git tag -a v1.0.0 -m "SwOp 1.0.0"
   git push origin v1.0.0
   ```
4. The "Release" workflow builds `assembleRelease`, checks for bundled framework classes, aligns and signs with build-tools 34.0.0 `apksigner` (v2 and v3 signatures; F-Droid's docs say apksigner from build-tools 35 or later makes APKs its signature copy cannot verify), and attaches `swop-v1.0.0.apk` and its SHA-256 to a GitHub Release.
5. Install the release APK on the phone and check a hop. A release APK has a different signature from the test builds, so the test build must be uninstalled first (this clears SwOp's settings).

## F-Droid submission (maintainer, after the first release)

The draft metadata is [docs/fdroid/uk.daviduk.swop.yml](fdroid/uk.daviduk.swop.yml).

1. Create a GitLab account and fork https://gitlab.com/fdroid/fdroiddata.
2. In the fork, create a branch named `uk.daviduk.swop` and add the draft as `metadata/uk.daviduk.swop.yml`, filling in the commit hash of the tag and the release key fingerprint (lower case, no colons).
3. Open a merge request using the "App inclusion" template. Mention that SwOp needs Shizuku, uses hidden telephony APIs through it, and has the internet permission only for optional network tests and an opt-in update check that is off by default (docs/UPDATES.md). Ask whether they want the updater left in or a `-Pswop.updater=false` build.
4. Answer reviewer questions. Reviews can take weeks.

### Reproducible builds

The draft uses `Binaries:` and `AllowedAPKSigningKeys:`. F-Droid then builds SwOp from source, checks that its build is identical to `swop-vX.Y.Z.apk` apart from the signature, and publishes our signed APK. Benefits: one signature everywhere, so users can move between GitHub and F-Droid builds, and only one key to register for Google developer verification. If F-Droid's build does not match, that version is not published until the difference is fixed.

The "Reproducible build check" workflow builds the release APK twice in different directories and fails if they differ. It also reports (without failing) whether a JDK 21 build matches. `scripts/compare-apks.py` lists the zip entries that differ.

Things that commonly break reproducibility, and their state in SwOp:

| Risk | State |
| --- | --- |
| Dependency metadata blob signed by Google | Off (`dependenciesInfo` in `app/build.gradle.kts`) |
| Different JDK on F-Droid's server | JDK 17 and JDK 21 builds were identical on 26 November 2026 (first run of the check). If a future build differs, pin JDK 17 with `sudo:` lines in the F-Droid metadata |
| `baseline.prof` from AndroidX profileinstaller | Covered by the two-build comparison |
| VCS info file (`META-INF/version-control-info.textproto`) | Holds the commit hash; F-Droid builds the same tagged commit, so it should match. Unverified until the first F-Droid build |
| Uncommitted or ignored files at build time | Release workflow builds from a clean checkout of the tag |
| apksigner version | Pinned to build-tools 34.0.0 |

### Unverified

- Whether F-Droid's build server already supports Gradle 9.9, AGP 9.5 and compileSdk 37. F-Droid usually catches up within weeks of a release, but check before submitting.
- Shizuku itself does not appear to be in the main F-Droid repository (its F-Droid package page returned 404 in November 2026), so the store text points users to Shizuku's own download page.
