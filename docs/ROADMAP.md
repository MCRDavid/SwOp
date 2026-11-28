# SwOp roadmap: UI polish and a low-data network comparison

Status: design only. Milestones 1 and 2 are done and Milestone 1 is confirmed on a real phone (see `PROGRESS.md`). Some Part A items were delivered early by the Material 3 redesign (PR #36): system light and dark theme, wallpaper colours on Android 12 and later, and strings in resource files. Part B has started (26 November 2026): network tests (main screen buttons plus a "Network test settings" screen) with signal, ping (TCP connect time) and capped speed tests, a data SIM check and a comparison across ticked networks. See "Network tests" in `PROGRESS.md` for what is built and what is still open.

Items marked **Unverified** are educated guesses that need checking on a device or against current documentation before any code depends on them.

## Goals

1. Make the main screen and tile clearer once the core hop works.
2. Let the user compare the networks their SIM can use (signal, latency, throughput) and pick the best one, without using much of their data allowance.

## Part A: UI improvements (Milestone 4)

### Main screen

- One card per ticked operator showing: network name, last known signal (bars plus RSRP in dBm), radio type (4G or 5G), last latency and speed result, and when it was measured. A clear "current" badge on the network the SIM is on now.
- A single "Compare networks" button that runs the test described in Part B, with a live progress row per operator.
- Results ranked with a short plain-English verdict, for example "O2 was fastest here, Three had the lowest latency".
- Keep drag to reorder and per-operator test buttons from Milestone 2.

### Look and feel

- Follow the system light and dark theme. Use the Material You system colours on Android 12 and later (framework `android.R.color.system_accent1_*` resources exist from API 31, so no extra library is needed).
- Large touch targets, content descriptions on every icon, and text that survives 200% font scale.
- Move all strings into `res/values/strings.xml` (en-GB) so the app can be translated.

### Views or Compose (decided)

The app currently uses plain framework views and no AndroidX. Jetpack Compose would make the card list and charts much easier but adds AndroidX dependencies (Apache-2.0, from Google's Maven, which F-Droid accepts). Decided (November 2026): views with AndroidX AppCompat and Google's Material Components, not Compose. Charts, if added, would still use the framework `Canvas`.

### History

- A local hop and test log (already planned as a "nice to have"): time, SIM, before and after network, signal, latency, speed, and data used.
- A simple chart per operator drawn with the framework `Canvas`, so no chart library is needed.
- Export as CSV through the system share sheet. Nothing leaves the phone otherwise.

## Part B: low-data network comparison (Milestone 5)

### What it measures

For each ticked operator, in the user's order:

1. Hop to it (existing hop logic, including the active call check).
2. Wait for registration **and** for mobile data to come up on that network.
3. Read signal: RSRP, RSRQ and SINR (or the 5G equivalents), radio type, and band if available.
4. Measure latency.
5. Measure throughput, within a strict data budget.
6. Record the result and move on.

At the end, return to the network the user started on, or to automatic mode (following the existing "return to automatic" setting).

### Zero-data signals first

Some useful numbers cost no data at all:

- Signal strength from `TelephonyManager.createForSubscriptionId(subId).getSignalStrength()` (API 28 and later).
- The modem's own bandwidth estimate from `NetworkCapabilities.getLinkDownstreamBandwidthKbps()` and `getLinkUpstreamBandwidthKbps()`. **Unverified** how meaningful these are on Samsung; on many devices they are coarse values per radio type rather than real measurements.
- Passive throughput: if the user is already using data, `TrafficStats` byte counters over time give a rough real-world speed for free.

The UI should offer a "Signal only" comparison that uses just these and costs nothing except the hops themselves.

### Data budget

The user chooses a level. Figures are per network tested and are design targets, not measurements. Real use will be slightly higher because of TLS handshakes and HTTP headers.

| Level | Latency probe | Download | Upload | Target per network | Three networks |
|---|---|---|---|---|---|
| Signal only | none | none | none | 0 KB | 0 KB |
| Ping | 5 small requests | none | none | about 10 to 20 KB | about 60 KB |
| Light (default) | 5 small requests | up to 500 KB or 3 s | off | about 0.5 MB | about 1.5 MB |
| Standard | 5 small requests | up to 2 MB or 5 s | up to 256 KB | about 2.3 MB | about 7 MB |

Rules that keep the budget honest:

- Every transfer has both a byte cap and a time cap; whichever is hit first ends it. This is what makes the cost predictable on a fast 5G cell.
- A running total is shown during the test, and a monthly total in settings. No monthly cap (the maintainer chose to show the total only).
- Upload is off by default, because it is the least useful number for most people.
- Bytes are counted from the socket, not guessed.

### Accuracy limits (be honest in the UI)

- Small downloads underestimate fast connections. A TCP connection starts slowly and speeds up, so a 500 KB transfer on a fast cell may end before it reaches full speed. To reduce this, the speed is calculated from the second half of the transfer only, and the UI labels the result as "quick estimate". **Unverified** how close this gets to a full speed test; it needs comparing against a normal speed test on the phone.
- Cell load changes minute to minute. One run is a snapshot, so the history view matters more than any single result.
- A network that has only just registered may not have full speed yet. Wait a few seconds after data comes up before testing (configurable, default 3 s).

### Latency method

Ordinary apps cannot send raw ICMP pings. Options, in order of preference:

1. **HTTP round trip**: time several tiny HTTPS requests over one kept-alive connection to the test endpoint, and report the median. Cost is a few KB.
2. **TCP connect time** to port 443: very cheap but measures only the handshake.
3. The system `ping` binary: **Unverified** whether it is present and usable by apps on One UI. Not relied on.

### Making sure traffic goes over the right SIM

This is the hardest part and is **Unverified** on One UI.

- Tests must bypass Wi-Fi. The plan is `ConnectivityManager.requestNetwork()` with `TRANSPORT_CELLULAR` and a `TelephonyNetworkSpecifier` for the chosen subscription ID (API 30 and later), then binding the test sockets to that `Network`.
- Android normally only carries mobile data on the **default data SIM**. On the reference phone the Flexifone SIM is the secondary SIM, so its data is probably not active. Likely options:
  - Ask the user to make the tested SIM the mobile data SIM before comparing, or
  - Temporarily switch the default data SIM through Shizuku (the approach used by Mygod/DataSimTile), then switch back afterwards. This needs its own on-device test because it affects the user's main SIM.
- If neither works reliably, Part B falls back to "Signal only" for that SIM and explains why.

### Test endpoints (open source and F-Droid friendly)

No proprietary SDKs. The app only makes plain HTTPS requests to an endpoint the user can see and change.

| Option | Licence and hosting | Pros | Cons |
|---|---|---|---|
| **LibreSpeed** backend, self-hosted or a community server | LGPL-3.0, anyone can host | Fully open source; download size set per request; easy to self-host | Public servers are run by volunteers, availability varies |
| **User-supplied URL** (any file or endpoint that returns N bytes) | Whatever the user runs | Total control, works with a home server | Needs some technical knowledge |
| **M-Lab ndt7** | Open source client and server (Apache-2.0), run by Measurement Lab | Well known, many servers, open data | Each test is designed to run about 10 s per direction, which could use tens of MB on a fast connection, so it does not fit the budget unless stopped early. M-Lab publishes test results including the client IP address as open data. **Unverified** whether early stopping is acceptable to M-Lab |
| Commercial speed test services | Proprietary | Fast, global | **Unverified** but likely to earn the F-Droid "NonFreeNet" anti-feature if used by default. Not a default |

Recommendation: ship with **no default third-party endpoint**. On first use, offer a short list (LibreSpeed instructions, a custom URL field) and make the user choose. This avoids sending anyone's traffic to a third party without consent and keeps the F-Droid listing clean. Revisit once there are real results from testing.

### Privacy

- Tests only run when the user taps a button. No background or scheduled tests unless the user turns that on later.
- The chosen endpoint sees the phone's IP address and the network it came from. The UI says so next to the endpoint setting.
- Results stay on the phone. No analytics, no upload, no account.
- Location is not recorded. If a future version adds it (for example "best network at home"), it would be opt-in and stored only on the device.
- The CSV export is the only way data leaves the app, and only when the user shares it.

### Safety rules carried over from hop logic

- Refuse to start if a call is active on either SIM, and abort a running comparison if a call starts.
- Ignore repeated taps while a comparison is running.
- Always restore the starting network or automatic mode at the end, including after an error or if the app is closed mid-test (use a foreground service so the restore step is not killed).
- Each hop is roughly 30 seconds or more, so comparing three networks may take two minutes or longer. Show a time estimate before starting.

## Part C: wider operator support

SwOp is only tested on one phone with one multi-network SIM. Other UK multi-network or roaming SIMs may behave similarly, but none have been tested. A later milestone should:

- Add a "Tested with" table in the README, filled in from user reports (SIM, phone, Android and One UI version, result).
- Add a short in-app "Report a result" screen that copies a ready-made summary to the clipboard for pasting into a GitHub issue. Nothing is sent automatically.

## Part D: hopping without Shizuku (future scope, not planned yet)

Shizuku on an unrooted phone has to be started over Wi-Fi or from a computer, and it stops when the phone restarts (see [Keeping Shizuku running](SHIZUKU.md)). If that proves too unreliable away from Wi-Fi, an optional fallback could hop without Shizuku:

- An opt-in accessibility service that does the manual steps for the user: open Network operators for the chosen SIM, turn off Select automatically, wait for the scan, tap the target network, then turn automatic back on.
- Works with no Wi-Fi, computer or Shizuku.
- Downsides: much slower than a direct hop (it waits for a full network scan), may break whenever Samsung or Google change the menu wording or layout (needs per-language and per-One UI text matching), and accessibility apps draw extra scrutiny from Play Protect and Google Play. F-Droid allows them, but the listing must explain why it is needed.
- It must stay off by default, only act on Settings screens, never read other apps, and say all this in `docs/PERMISSIONS.md`.

Decide after the maintainer has lived with a computer (USB adb) start for a while and the Shizuku start and stop history in Report a problem shows how often it still drops out.

## Open questions to settle by testing

1. Can SwOp bring up mobile data on a non-default SIM on One UI, either via `requestNetwork` or a Shizuku data SIM switch?
2. Are `getLinkDownstreamBandwidthKbps()` values useful on the S23 Ultra, or just fixed per radio type?
3. How close is a 500 KB "quick estimate" to a full speed test on each network?
4. How long after registration does data become usable on each network?
5. Is there a suitable public LibreSpeed server in the UK, or should the docs explain self-hosting only?
