# Step 4: Reference colour card

_Built 2026-12-06._

## Goal

Put something with **known colours** in every photo, so the CV service
(Step 5) can measure how this photo's lighting and camera distorted colours,
and undo it before reading the kit.

## What was built

| Piece | File | What it does |
|---|---|---|
| Card design | `cv-service/app/cards/FDL-CARD-1.json` | Size, marker IDs and positions, 24 patch colours, sample zone. **The single source of truth.** |
| Card loader | `cv-service/app/card.py` | Reads the JSON; also draws the card as an image (for tests). |
| Print generator | `cv-service/tools/make_card.py` | Writes the printable A4 sheet. |
| **Printable sheet** | `docs/card/FDL-CARD-1-print.svg` | The card + the demo samples, one A4 page. |
| Demo profiles | `backend/.../V7__demo_profiles.sql` | DEMO-COLOUR and DEMO-STRIP, matching the printed samples. |

## The card (150 x 100 mm)

```
┌──────────────────────────────────────────────┐
│ [ID 0]    title / instructions      [ID 1]   │   ArUco markers, 15 mm
│ ■ ■ ■ ■ ■ ■   neutrals        ┌ ─ ─ ─ ─ ─ ┐  │
│ ■ ■ ■ ■ ■ ■   purples/blues   │  SAMPLE   │  │   24 patches, 12 mm
│ ■ ■ ■ ■ ■ ■   greens/reds     │   ┌  ┐    │  │   sample zone 44 x 54 mm
│ ■ ■ ■ ■ ■ ■   pinks/browns    │   └  ┘    │  │   default read area 12 x 12 mm
│                               └ ─ ─ ─ ─ ─ ┘  │
│ [ID 3]     |---- 50 mm ----|        [ID 2]   │   ruler proves print scale
└──────────────────────────────────────────────┘
```

- **ArUco markers** (dictionary 4x4_50, IDs 0-3) in the corners. Their 16
  corner points give the card's position and tilt. Any **3 of 4** are enough,
  so the kit may cover one.
- **6 neutrals** (95% to 16% grey) pin down white balance and exposure.
  Pure white and black are avoided because cameras clip them.
- **18 colours chosen near the kit colours** (purples, blues, greens, reds,
  pinks, browns). A colour correction is most accurate near the colours it
  was fitted on.
- **Sample zone:** where the kit (or demo sample) goes. Its centre is the
  default read area, marked with corner ticks printed *outside* it, so no ink
  is ever inside the area that's read.

## Why the "designed" colours are the truth (card space)

Printers don't print exact colours, and without a lab instrument we can't
measure the printed card. So every photo is corrected into **card space**:
"as this printed card's colours would look". That's consistent as long as
the same printed card batch is used, and the kit reference colours get
measured in the same card space later (PROJECT_CONTEXT section 10). This is
also why each analysis reports `card_id` + `card_version`, which Step 6
stores with the record.

## The demo sheet

The card and the demo samples are on **one page on purpose**. Printed
together, they share the printer's colour errors, so after calibration a
demo sample matches its DEMO profile colour.

| Sample | Profile | Expected result |
|---|---|---|
| Purple swatch `#5B2A86` | DEMO-COLOUR | POSITIVE (DEMO-PURPLE) |
| Pale swatch `#EFE6C4` | DEMO-COLOUR | NEGATIVE |
| In-between swatch `#A77FA0` | DEMO-COLOUR | INCONCLUSIVE (NO_CLEAR_MATCH) |
| Strip A | DEMO-STRIP | POSITIVE for MOR (THC, AMP negative) |
| Strip B (MOR has no C line) | DEMO-STRIP | INCONCLUSIVE (INVALID_CONTROL) |

Both DEMO profiles have `"demo": true`, so the UI must label results as
DEMO. They are not drug tests.

## How to print

1. Open `docs/card/FDL-CARD-1-print.svg` in a browser and print it.
2. Set scale to **100% / Actual size**, never "Fit to page".
3. Use **matte** paper, because gloss reflects glare into the camera.
4. Measure the ruler on the card: it must be **50 mm**. If it isn't, the scale
   was wrong. Print again.
5. Cut out the card and the demo samples. Keep the card flat and clean.

**Checked:** the SVG was rendered with headless Edge and run through the real
detector. It found all 4 markers, and the patches matched the design exactly
(residual 0.00), so the printed layout and the detector agree.

## Regenerating

After changing the JSON, run:

```powershell
cd cv-service; .\.venv\Scripts\python.exe -m tools.make_card
```

Never edit a card that has already been printed and used. Make
`FDL-CARD-2.json` instead, because old records name the card they used.
