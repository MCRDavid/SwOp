# Google Android developer verification

Google now requires Android apps to be registered to a verified developer before they can be installed on certified Android phones (almost all phones with Google Play). This guide covers what the maintainer has to do for SwOp. It needs the maintainer's own Google account and identity documents, so an automated session cannot do it.

Checked against Google's pages in November 2026 ([developer verification](https://developer.android.com/developer-verification), [open source app registration](https://developer.android.com/developer-verification/guides/open-source-app-registration), [FAQ](https://developer.android.com/developer-verification/guides/faq)). Google has changed the dates and details several times, so check those pages again before acting.

## Does SwOp need it yet?

- Since 30 September 2026, registration is enforced for installs from participating stores in Brazil, Indonesia, Singapore and Thailand only.
- Google says enforcement goes global in 2027 and beyond, with no exact date yet.
- So in the UK today, SwOp installs without registration. Doing it before the global rollout avoids a surprise.
- Unregistered apps can still be installed with `adb`, or through Google's "advanced flow": a one-time setup in Developer options with a one-day wait, after which the user can allow unverified apps. That works for testing but is a lot to ask of other users.

## Account types

| | Limited distribution | Full distribution |
| --- | --- | --- |
| Cost | Free | One-off US$25 |
| Identity | Google account with 2-Step Verification, payments profile, contact email. No government ID | Government ID (individuals), D-U-N-S number only for organisations |
| Reach | A small number of named devices (Google's pages say 20 in one place and 50 in another) | Anyone |
| Fits SwOp? | Only for private testing | Yes, for a public release |

A limited account can be upgraded to full later, but not the other way round.

**Privacy note (unverified):** Google's pages do not say clearly which account details are shown to people installing the app. Assume the developer name on the account may become visible somewhere and choose the account name with that in mind.

## Steps (maintainer)

1. Create the release key first (see [RELEASING.md](RELEASING.md)), because registration ties the package name to the key's SHA-256 fingerprint.
2. Go to the Android Developer Console (linked from https://developer.android.com/developer-verification) and create a full distribution account. If you already have a verified Google Play Console account, you are registered already.
3. Complete identity verification with your ID and pay the fee.
4. Register the package name `uk.daviduk.swop`.
5. Choose "Add key" and enter the release key's SHA-256 certificate fingerprint.
6. If Google asks for proof of key ownership, it gives a snippet to put in `app/src/main/assets/adi-registration.properties`. Build and sign an APK containing it and upload it. Send the snippet to a SwOp thread and it will be added to the app.

## What about F-Droid and test builds?

- **F-Droid with reproducible builds (the plan in RELEASING.md):** F-Droid ships SwOp's own signature, so the one registered key covers both GitHub and F-Droid installs.
- **If F-Droid signs with its own key instead:** its key must be registered too. Google's guide says to download the F-Droid-signed APK, add its fingerprint, and, once the app has 50 or more installs from the store, prove ownership with an `adi-registration.properties` file in a new release. Reproducible builds avoid this.
- **Test builds:** the `latest-debug` and `pr-N` APKs are signed with a separate debug key. Once enforcement reaches the UK they will need that key registered as well (Google lets you add more than one key, unverified for debug keys), or they can be installed with `adb` or the advanced flow.
