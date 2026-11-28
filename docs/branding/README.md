# SwOp branding

SwOp is short for **Swap Operators**, and is said like "swap". The tagline is **Swap mobile networks in one tap**.

## Wordmark

![SwOp wordmark](wordmark-light.svg)

"Swap Operators", with **Sw** and **Op** in a heavy weight and the strong colour, and the rest in a light weight and a pale colour, so the name SwOp jumps out of the two words.

| File | Use |
| --- | --- |
| `wordmark-light.svg` | Light backgrounds (README) |
| `wordmark-dark.svg` | Dark backgrounds (README in dark mode) |
| `app/src/main/res/drawable/swop_wordmark.xml` | About SwOp dialog in the app, coloured from the app theme |
| `fastlane/metadata/android/en-GB/images/featureGraphic.png` | F-Droid feature graphic, 1024 by 500 |

All three wordmark files come from `tools/gen_wordmark.py` (needs `pip install fonttools`). Change the script and run it again rather than editing the files. The lettering is Inter (SIL Open Font License 1.1), turned into outlines so no font needs to be installed.

## Where to use what

- The full wordmark is for large branding only: the README header, the About dialog and the F-Droid feature graphic.
- Everywhere small (top bar, Quick Settings tile, launcher label, widget) uses plain **SwOp**.
- Anything showing the wordmark as an image needs the spoken label "SwOp, swap operators" for screen readers.

## Ideas tried or kept for later

- A stacked "Sw" + "itch" over "ap" + "Operator" wordmark (switch or swap operator) was tried first and dropped: the maintainer preferred plain "Swap" and a stronger colour contrast.
- Other taglines: "Hop between mobile networks in one tap" and "Your SIM, your network".
- Different colours. The first mockup used yellow lettering with a green line on black.
