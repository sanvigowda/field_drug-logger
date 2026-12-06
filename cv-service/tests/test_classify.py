"""The decision rules on their own, with hand-made inputs (no images)."""

import numpy as np
import pytest

from app.classify import calibration_ok, classify_colour, classify_strip, read_strip_column, timing_ok
from app.colour import hex_to_lab
from tests.test_pipeline import DEMO_COLOUR, DEMO_STRIP

# Marquis v1 seed (backend V5): three positive classes and a negative.
MARQUIS = {
    "read_window_s": {"min": 5, "max": 60},
    "outcomes": [
        {"result": "POSITIVE", "class": "OPIATE", "label": "purple", "ref_hex": "#6A1B9A"},
        {"result": "POSITIVE", "class": "AMPHETAMINE", "label": "orange-brown", "ref_hex": "#C1440E"},
        {"result": "POSITIVE", "class": "MDMA", "label": "dark purple", "ref_hex": "#2B1B3D"},
        {"result": "NEGATIVE", "label": "no change", "ref_hex": "#F4F1E8"}],
    "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
}


@pytest.mark.parametrize("hex_colour, result, cls", [
    ("#6A1B9A", "POSITIVE", "OPIATE"),
    ("#C1440E", "POSITIVE", "AMPHETAMINE"),
    ("#2B1B3D", "POSITIVE", "MDMA"),
    ("#F4F1E8", "NEGATIVE", None),
    ("#3CB043", "INCONCLUSIVE", None),     # green: nothing like any Marquis outcome
])
def test_marquis_reference_colours_classify_as_themselves(hex_colour, result, cls):
    v = classify_colour(MARQUIS, hex_to_lab(hex_colour))
    assert (v["result"], v["class"]) == (result, cls)
    assert len(v["distances"]) == 4


def test_close_to_two_outcomes_is_no_clear_match():
    # Halfway (in Lab) between the two positive purples: near both, decisive for neither.
    mid = (hex_to_lab("#6A1B9A") + hex_to_lab("#2B1B3D")) / 2
    v = classify_colour(MARQUIS, mid)
    ranked = sorted(d["dE"] for d in v["distances"])
    assert ranked[1] - ranked[0] < 5
    assert (v["result"], v["reason_code"]) == ("INCONCLUSIVE", "NO_CLEAR_MATCH")


def test_read_window_edges_count_as_inside():
    assert timing_ok(DEMO_COLOUR, 10) and timing_ok(DEMO_COLOUR, 120)
    assert not timing_ok(DEMO_COLOUR, 9.9) and not timing_ok(DEMO_COLOUR, None)


def test_calibration_limit_comes_from_the_profile():
    assert calibration_ok(DEMO_COLOUR, True, 6.0)
    assert not calibration_ok(DEMO_COLOUR, True, 6.01)
    assert not calibration_ok(DEMO_COLOUR, False, 1.0)


def column(c_dark: float, t_dark: float, height=120, width=20, background=95.0) -> np.ndarray:
    """A fake L* image of one strip: lines darken the background by c_dark / t_dark."""
    img = np.full((height, width), background)
    img[28:33] -= c_dark      # control line, top half
    img[88:93] -= t_dark      # test line, bottom half
    return img


@pytest.mark.parametrize("c, t, expected", [
    (50, 50, "NEGATIVE"),        # both lines: drug not present
    (50, 0, "POSITIVE"),         # control only: drug present
    (50, 3.5, "INCONCLUSIVE"),   # T at 7% of C: the faint band
    (5, 50, "INVALID"),          # no real control line: the strip failed
])
def test_strip_column_rules(c, t, expected):
    assert read_strip_column(column(c, t), DEMO_STRIP)["result"] == expected


def test_strip_columns_are_read_in_panel_order():
    roi = np.hstack([column(50, 50), column(50, 0), column(50, 50)])
    v = classify_strip(DEMO_STRIP, roi)
    assert [p["drug"] for p in v["panels"]] == ["THC", "MOR", "AMP"]
    assert (v["result"], v["class"]) == ("POSITIVE", "MOR")
