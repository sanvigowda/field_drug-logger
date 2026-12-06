# Step 5: CV service

_Built 2026-12-06._

## Goal

Given a photo and a test profile, return an objective result: POSITIVE,
NEGATIVE or INCONCLUSIVE with a reason, plus every measurement behind it.

## What was built (all in `cv-service/`)

| File | What it does |
|---|---|
| `app/colour.py` | sRGB / linear RGB / Lab conversions and **CIEDE2000**, written by hand |
| `app/detect.py` | Finds the markers, computes the homography, flattens the card, samples areas |
| `app/calibration.py` | Fits the 3x3 colour-correction matrix and measures the residual |
| `app/classify.py` | The decision rules for COLOUR and STRIP profiles |
| `app/analyze.py` | The pipeline, start to finish |
| `app/main.py` | `POST /analyze`, `GET /card`, `GET /health` |
| `tests/synth.py` | Makes synthetic "photos" (coloured light, tilt, blur, noise) |
| `tests/test_*.py` | 75 tests |

## The pipeline

```
photo ─► shrink to ≤2000 px ─► find ArUco markers (need ≥3 of 4)
      ─► homography ─► flat card image, 6 px/mm
      ─► median colour of each of the 24 patches
      ─► fit 3x3 matrix M (linear RGB):  designed ≈ measured @ M
      ─► residual = mean dE2000 of corrected patches vs designed
      ─► read the ROI (default area, or the operator's rectangle) and correct it
      ─► COLOUR: Lab, dE2000 to each outcome ─► rules
         STRIP:  lightness per panel, C and T line contrast ─► rules
```

### The rules (PROJECT_CONTEXT section 7), checked in this order

1. Photo outside the read window, or no elapsed time given: **INCONCLUSIVE (TIMING)**.
2. Fewer than 3 markers, or residual > `max_calibration_residual_dE`: **INCONCLUSIVE (CALIBRATION)**.
3. COLOUR: nearest outcome dE ≤ `max_dE` **and** at least `min_gap_dE` closer
   than the next one gives that outcome. Otherwise **INCONCLUSIVE (NO_CLEAR_MATCH)**.
4. STRIP, per panel (C line in the top half, T in the bottom half):
   - no C line: INVALID
   - T/C ≥ 0.10: NEGATIVE (a visible T line means no drug)
   - T/C < 0.05: POSITIVE
   - in between: INCONCLUSIVE.

   Overall: any INVALID panel gives INCONCLUSIVE (INVALID_CONTROL); else any
   POSITIVE panel gives POSITIVE (class = those drugs); else any unclear panel
   gives INCONCLUSIVE; else NEGATIVE.

When a check fails, the measurements are still returned, so a reviewer can
see why.

## The API (internal: only the backend calls it)

```json
POST /analyze
{ "profile": { "mode": "COLOUR", "definition": { ... } },
  "image_b64": "<JPEG or PNG, base64>",
  "elapsed_s": 42,
  "roi_hint": { "x": 0.4, "y": 0.5, "w": 0.1, "h": 0.1 },
  "card_id": "FDL-CARD-1" }
```

- `profile`: the backend sends the whole stored profile; extra fields are fine.
- `roi_hint`: optional for COLOUR (default = the card's read area). It's a
  rectangle on the **photo**, as fractions of its width and height.
- `card_id`: optional.

The response is the section 7 contract plus extras:

| Field | Meaning |
|---|---|
| `result`, `class`, `confidence`, `reason_code` | The verdict. `confidence` only when every check passed. |
| `distances` | dE2000 to each outcome (COLOUR) |
| `panels` | Per strip panel: `drug, c_contrast, t_ratio, result` (STRIP) |
| `card_id`, `card_version`, `card_detected`, `markers_found` | Which card, and how well it was found |
| `calibration_residual_dE`, `calibration_max_dE`, `correction_matrix` | How good the colour correction was, and the correction itself |
| `roi_mm`, `roi_lab`, `corrected_hex` | What was read: where, its Lab value, and its corrected colour (for the UI) |

A **422** means the request can't be analysed: a bad image, an INSTRUMENT
profile (entered by hand), STRIP without `roi_hint`, an unusable
definition, or an unknown card. That's different from an INCONCLUSIVE result.

## Why these choices

- **Correct in linear RGB.** Pixel values are "gamma-encoded" (brightened
  for display). Light adds up linearly only after undoing that, and a
  coloured light is then (close to) a 3x3 matrix.
- **3x3 matrix, least squares.** 24 patches x 3 channels = 72 equations for 9
  unknowns. A polynomial would fit the patches even better but can bend
  wildly between them, which is overfitting.
- **Lab + CIEDE2000.** RGB distances don't match human vision. dE2000 is the
  international standard for "how different do two colours look". Roughly:
  under 2 is hard to see; over 10 is clearly different.
- **Written by hand, checked against the paper.** `colour.py` matches all 34
  official test pairs of Sharma et al. (2005) to 4 decimal places.
- **Median of the middle of each area.** It ignores blurred edges and specks
  of glare. Fully white pixels (glare) are left out.
- **Residual check.** If even the card's own patches can't be corrected
  well, nothing else in the photo can be trusted either. That covers very
  odd lighting, heavy glare, or a wrong or misprinted card.

## What the tests prove

| Test | Shows |
|---|---|
| Sharma table (34 pairs), sRGB primaries | The colour maths is right |
| Demo swatches under warm light | Colours come back within dE 2; POSITIVE / NEGATIVE / INCONCLUSIVE as designed |
| Strong orange light | Uncorrected purple is > 15 off (it would fail); corrected, < 3 |
| One marker covered, steep tilt | Still works with 3 markers |
| Two markers covered, no card | CALIBRATION |
| Scrambled patches (wrong card) | Residual > 6, so CALIBRATION |
| Outside read window | TIMING, measurements still returned |
| Strips | Negative / positive / invalid / faint panels |
| API | Bad base64, non-images, `../` in card_id, INSTRUMENT: all 422 |

## Honest limits

- **Synthetic photos aren't real photos.** Real phone cameras apply
  non-linear tone curves and local contrast that a 3x3 matrix can't fully
  undo. Expect residuals around 2-4 on real photos rather than 0.5. The
  residual check catches the bad cases.
- **The kit sits on top of the card**, slightly above the paper, so its
  position is very slightly off in the flattened image. The read area is
  small and central, so this doesn't matter in practice.
- **Strip reading assumes** vertical strips, C at the top, and an operator
  rectangle drawn tightly around the result window.
- **Confidence is a heuristic** (how decisively the nearest colour wins), not
  a probability.

## How to test it

```powershell
cd cv-service; .\.venv\Scripts\python.exe -m pytest      # 75 tests
```

By hand: start it (README), open http://localhost:8000/docs, and try
`POST /analyze`.

## Next: Step 6 (Backend core)

The create-test flow: the backend receives the photo, hashes it (SHA-256),
calls `/analyze`, then saves a signed, hash-chained record.
