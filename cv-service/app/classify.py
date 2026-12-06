"""Turning measurements into a result, following the profile's rules
(PROJECT_CONTEXT section 7). INCONCLUSIVE, with a reason, is always allowed:
the system never forces a guess (decision 7).

reason_code: TIMING | CALIBRATION | NO_CLEAR_MATCH | INVALID_CONTROL | None
"""

import numpy as np

from app.colour import delta_e_2000, hex_to_lab

POSITIVE, NEGATIVE, INCONCLUSIVE, INVALID = "POSITIVE", "NEGATIVE", "INCONCLUSIVE", "INVALID"


def timing_ok(definition: dict, elapsed_s: float | None) -> bool:
    """Was the photo taken inside the kit's read window? Too early, the colour
    hasn't developed; too late, it may have changed."""
    window = definition.get("read_window_s")
    if not window:
        return True
    return elapsed_s is not None and window["min"] <= elapsed_s <= window["max"]


def calibration_ok(definition: dict, card_found: bool, residual_dE: float | None) -> bool:
    limit = definition.get("thresholds", {}).get("max_calibration_residual_dE", 6)
    return card_found and residual_dE is not None and residual_dE <= limit


def classify_colour(definition: dict, roi_lab) -> dict:
    """Nearest reference colour, but only if it's close (<= max_dE) AND
    clearly closer than the next one (gap >= min_gap_dE)."""
    thresholds = definition["thresholds"]
    roi_lab = np.asarray(roi_lab, dtype=float)
    distances = []
    for o in definition["outcomes"]:
        d = {"result": o["result"], "dE": round(float(delta_e_2000(roi_lab, hex_to_lab(o["ref_hex"]))), 2)}
        if o.get("class"):
            d["class"] = o["class"]
        distances.append(d)
    ranked = sorted(distances, key=lambda d: d["dE"])
    nearest, second = ranked[0], ranked[1]
    gap = second["dE"] - nearest["dE"]

    # Not a probability: how decisively the nearest colour wins (0..1).
    confidence = round(gap / (gap + nearest["dE"]), 2) if gap + nearest["dE"] > 0 else 0.0

    if nearest["dE"] <= thresholds["max_dE"] and gap >= thresholds["min_gap_dE"]:
        return {"result": nearest["result"], "class": nearest.get("class"),
                "confidence": confidence, "reason_code": None, "distances": distances}
    return {"result": INCONCLUSIVE, "class": None, "confidence": confidence,
            "reason_code": "NO_CLEAR_MATCH", "distances": distances}


# A control line must darken the strip by at least this much (L*, 0..100).
DEFAULT_MIN_CONTROL_CONTRAST_L = 10.0


def read_strip_column(lightness: np.ndarray, definition: dict) -> dict:
    """One panel of a strip, given its L* (lightness) image, top to bottom.

    Convention: the control line (C) is in the TOP half of the window, the
    test line (T) in the BOTTOM half. A line is a dark band, so we measure
    how much darker than the background each half's darkest row is.

    Drug strips are "competitive": a visible T line means NEGATIVE, and T
    missing means POSITIVE. No C line means the strip didn't work: INVALID.
    """
    h, w = lightness.shape
    middle = lightness[:, w // 4: w - w // 4]          # ignore the column's edges
    profile = np.convolve(middle.mean(axis=1), np.ones(3) / 3, mode="same")
    profile[0], profile[-1] = profile[1], profile[-2]   # 'same' padding artefacts
    background = float(np.median(profile))
    c_contrast = background - float(profile[: h // 2].min())
    t_contrast = background - float(profile[h // 2:].min())

    rules = definition["rules"]
    min_c = definition.get("min_control_contrast_L", DEFAULT_MIN_CONTROL_CONTRAST_L)
    if c_contrast < min_c:
        return {"c_contrast": round(c_contrast, 1), "t_ratio": None, "result": rules["no_control_line"]}

    t_ratio = max(t_contrast, 0.0) / c_contrast
    faint = rules["faint_test_ratio"]
    if t_ratio < faint["min"]:
        result = rules["control_only"]
    elif t_ratio < faint["max"]:
        result = faint["result"]
    else:
        result = rules["control_and_test"]
    return {"c_contrast": round(c_contrast, 1), "t_ratio": round(t_ratio, 3), "result": result}


def classify_strip(definition: dict, roi_lightness: np.ndarray) -> dict:
    """The ROI holds the panels side by side, left to right, in the order of
    definition["panels"]. Each gets an equal-width column.

    Overall: any INVALID panel -> INCONCLUSIVE (INVALID_CONTROL); else any
    POSITIVE -> POSITIVE (class = those panels); else any unclear panel ->
    INCONCLUSIVE (NO_CLEAR_MATCH); else NEGATIVE.
    """
    names = definition["panels"]
    columns = np.array_split(roi_lightness, len(names), axis=1)
    panels = [{"drug": name, **read_strip_column(col, definition)} for name, col in zip(names, columns)]

    results = [p["result"] for p in panels]
    positives = [p["drug"] for p in panels if p["result"] == POSITIVE]
    if INVALID in results:
        overall = (INCONCLUSIVE, None, "INVALID_CONTROL")
    elif positives:
        overall = (POSITIVE, ",".join(positives), None)
    elif any(r != NEGATIVE for r in results):
        overall = (INCONCLUSIVE, None, "NO_CLEAR_MATCH")
    else:
        overall = (NEGATIVE, None, None)
    return {"result": overall[0], "class": overall[1], "confidence": None,
            "reason_code": overall[2], "panels": panels}
