# SwOp branding

SwOp stands for **switch or swap operator**, and is said like "swap". The tagline is **Swap mobile networks in one tap**.

## Wordmark

![SwOp wordmark](wordmark-light.svg)

"Sw", then "itch" over a line over "ap", then "Operator". "Sw" and "Op" are the strong colour, so the name SwOp stands out. The stacked part and "erator" are a softer colour, and the line is an amber accent.

| File | Use |
| --- | --- |
| `wordmark-light.svg` | Light backgrounds (README) |
| `wordmark-dark.svg` | Dark backgrounds (README in dark mode) |
| `app/src/main/res/drawable/swop_wordmark.xml` | About SwOp dialog in the app, coloured from the app theme |
| `fastlane/metadata/android/en-GB/images/featureGraphic.png` | F-Droid feature graphic, 1024 by 500 |

All three wordmark files come from `tools/gen_wordmark.py` (needs `pip install fonttools`). Change the script and run it again rather than editing the files. The lettering is Inter (SIL Open Font License 1.1), turned into outlines so no font needs to be installed.

## Where to use what

- The stacked wordmark is for large branding only: the README header, the About dialog and the F-Droid feature graphic.
- Everywhere small (top bar, Quick Settings tile, launcher label, widget) uses plain **SwOp**, because the stacked letters become unreadable at small sizes.
- Anything showing the wordmark as an image needs the spoken label "SwOp, switch or swap operator" for screen readers.

## Ideas kept for later

These were considered and can be picked up if the branding changes:

- Other taglines: "Hop between mobile networks in one tap" and "Your SIM, your network".
- Dropping "Switch" and keeping only "Swap", which makes the name obvious when said aloud.
- Different colours. The first mockup used yellow lettering with a green line on black.
