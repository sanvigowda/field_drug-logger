"""The whole pipeline for one photo: find card -> calibrate -> read ROI -> classify.

Every check that fails gives INCONCLUSIVE with a reason, and the response
still includes whatever was measured, so a reviewer can see why.
"""

import numpy as np

from app import calibration, classify
from app.card import Card, Rect
from app.colour import linear_to_lab, linear_to_srgb, srgb_to_hex, srgb_to_linear
from app.detect import PX_PER_MM, find_card, photo_hint_to_card_rect, rect_px, sample_srgb


class AnalysisError(ValueError):
    """The request can't be analysed at all (as opposed to an INCONCLUSIVE result)."""


def analyze(photo_bgr: np.ndarray, card: Card, mode: str, definition: dict,
            elapsed_s: float | None, roi_hint: Rect | None) -> dict:
    if mode not in ("COLOUR", "STRIP"):
        raise AnalysisError(f"Mode {mode} is not read by the CV service (results are entered by hand)")
    if mode == "STRIP" and roi_hint is None:
        raise AnalysisError("STRIP mode needs roi_hint: the rectangle around the strip's result window")

    out: dict = {"card_id": card.card_id, "card_version": card.version,
                 "card_detected": False, "markers_found": [],
                 "calibration_residual_dE": None, "calibration_max_dE": None, "correction_matrix": None,
                 "roi_mm": None, "roi_lab": None, "corrected_hex": None,
                 "distances": None, "panels": None,
                 "result": classify.INCONCLUSIVE, "class": None, "confidence": None, "reason_code": None}

    timing_ok = classify.timing_ok(definition, elapsed_s)

    found, markers = find_card(photo_bgr, card)
    out["markers_found"] = markers
    if found is None:
        out["reason_code"] = "TIMING" if not timing_ok else "CALIBRATION"
        return out
    out["card_detected"] = True

    measured = srgb_to_linear(np.array([sample_srgb(found.flat_bgr, p.rect) for p in card.patches]))
    cal = calibration.fit(measured, card.patch_targets_linear())
    out["calibration_residual_dE"] = round(cal.residual_mean_dE, 2)
    out["calibration_max_dE"] = round(cal.residual_max_dE, 2)
    out["correction_matrix"] = np.round(cal.matrix, 5).tolist()

    roi = photo_hint_to_card_rect(found, card, roi_hint) if roi_hint else card.default_roi
    if roi.w * PX_PER_MM < 4 or roi.h * PX_PER_MM < 4:
        raise AnalysisError("roi_hint is too small or not on the card")
    out["roi_mm"] = {k: round(v, 1) for k, v in vars(roi).items()}

    if mode == "COLOUR":
        corrected = cal.correct(srgb_to_linear(sample_srgb(found.flat_bgr, roi)))
        lab = linear_to_lab(corrected)
        out["roi_lab"] = [round(float(v), 2) for v in lab]
        out["corrected_hex"] = srgb_to_hex(linear_to_srgb(corrected))
        verdict = classify.classify_colour(definition, lab)
        out["distances"] = verdict["distances"]
    else:
        x0, y0, x1, y1 = rect_px(roi)
        window = found.flat_bgr[y0:y1, x0:x1, ::-1].astype(float) / 255.0     # BGR -> RGB
        lightness = linear_to_lab(cal.correct(srgb_to_linear(window)))[..., 0]
        verdict = classify.classify_strip(definition, lightness)
        out["panels"] = verdict["panels"]

    # The checks, in the order of PROJECT_CONTEXT section 7. Measurements stay
    # in the response even when a check fails.
    if not timing_ok:
        out.update(result=classify.INCONCLUSIVE, reason_code="TIMING")
    elif not classify.calibration_ok(definition, True, cal.residual_mean_dE):
        out.update(result=classify.INCONCLUSIVE, reason_code="CALIBRATION")
    else:
        out.update(result=verdict["result"], reason_code=verdict["reason_code"],
                   confidence=verdict["confidence"])
        out["class"] = verdict["class"]
    return out
