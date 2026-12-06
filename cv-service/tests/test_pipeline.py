"""The whole pipeline on synthetic photos: find card -> calibrate -> classify."""

import numpy as np
import pytest

from app.analyze import AnalysisError, analyze
from app.card import Rect, load_card
from app.colour import delta_e_2000, hex_to_lab, srgb_to_lab
from app.detect import find_card, sample_srgb
from tests.synth import Scene, card_mm_to_photo_hint, make_photo

CARD = load_card()

# Same colours as the DEMO-COLOUR profile (backend V7) and the printed demo sheet.
PURPLE, PALE, BETWEEN = "#5B2A86", "#EFE6C4", "#A77FA0"
DEMO_COLOUR = {
    "read_window_s": {"min": 10, "max": 120},
    "outcomes": [
        {"result": "POSITIVE", "class": "DEMO-PURPLE", "label": "purple swatch", "ref_hex": PURPLE},
        {"result": "NEGATIVE", "label": "pale swatch", "ref_hex": PALE}],
    "thresholds": {"max_dE": 15, "min_gap_dE": 5, "max_calibration_residual_dE": 6},
}
DEMO_STRIP = {
    "read_window_s": {"min": 10, "max": 120},
    "panels": ["THC", "MOR", "AMP"],
    "rules": {"no_control_line": "INVALID", "control_and_test": "NEGATIVE", "control_only": "POSITIVE",
              "faint_test_ratio": {"min": 0.05, "max": 0.10, "result": "INCONCLUSIVE"}},
}

# Much stronger than WARM_LIGHT: a deep orange cast, like a sodium street lamp.
STRONG_CAST = np.array([[1.35, 0.12, 0.00],
                        [0.10, 0.75, 0.05],
                        [0.00, 0.10, 0.30]])


def run_colour(scene: Scene, elapsed_s=30.0):
    photo, _ = make_photo(scene)
    return analyze(photo, CARD, "COLOUR", DEMO_COLOUR, elapsed_s, None)


# ------------------------------------------------------------ COLOUR mode

@pytest.mark.parametrize("sample, expected, reason", [
    (PURPLE, "POSITIVE", None),
    (PALE, "NEGATIVE", None),
    (BETWEEN, "INCONCLUSIVE", "NO_CLEAR_MATCH"),
])
def test_demo_swatches_under_warm_light(sample, expected, reason):
    r = run_colour(Scene(sample_hex=sample))
    assert r["card_detected"] and r["markers_found"] == [0, 1, 2, 3]
    assert r["calibration_residual_dE"] < 2
    assert delta_e_2000(r["roi_lab"], hex_to_lab(sample)) < 2      # colour recovered
    assert (r["result"], r["reason_code"]) == (expected, reason)
    if expected == "POSITIVE":
        assert r["class"] == "DEMO-PURPLE" and r["confidence"] > 0.8


def test_correction_is_what_makes_it_work():
    scene = Scene(sample_hex=PURPLE, light=STRONG_CAST)
    photo, _ = make_photo(scene)
    found, _ = find_card(photo, CARD)
    raw_error = delta_e_2000(srgb_to_lab(sample_srgb(found.flat_bgr, CARD.default_roi)), hex_to_lab(PURPLE))
    assert raw_error > 15            # uncorrected, it wouldn't even match its own reference

    r = analyze(photo, CARD, "COLOUR", DEMO_COLOUR, 30, None)
    assert delta_e_2000(r["roi_lab"], hex_to_lab(PURPLE)) < 3
    assert r["result"] == "POSITIVE"


def test_works_with_one_marker_covered_and_a_steep_tilt():
    r = run_colour(Scene(sample_hex=PURPLE, hide_markers=(2,), tilt=0.35, seed=7))
    assert r["markers_found"] == [0, 1, 3]
    assert r["result"] == "POSITIVE"


def test_two_markers_covered_is_calibration_failure():
    r = run_colour(Scene(sample_hex=PURPLE, hide_markers=(1, 2)))
    assert not r["card_detected"]
    assert (r["result"], r["reason_code"]) == ("INCONCLUSIVE", "CALIBRATION")
    assert r["roi_lab"] is None and r["confidence"] is None


def test_photo_without_a_card():
    blank = np.full((800, 1200, 3), 128, dtype=np.uint8)
    r = analyze(blank, CARD, "COLOUR", DEMO_COLOUR, 30, None)
    assert (r["result"], r["reason_code"], r["markers_found"]) == ("INCONCLUSIVE", "CALIBRATION", [])


def test_wrong_or_misprinted_card_fails_the_residual_check():
    r = run_colour(Scene(sample_hex=PURPLE, scramble_patches=True))
    assert r["card_detected"]
    assert r["calibration_residual_dE"] > 6
    assert (r["result"], r["reason_code"]) == ("INCONCLUSIVE", "CALIBRATION")


@pytest.mark.parametrize("elapsed", [5, 121, None])
def test_photo_outside_read_window_is_timing(elapsed):
    r = run_colour(Scene(sample_hex=PURPLE), elapsed_s=elapsed)
    assert (r["result"], r["reason_code"]) == ("INCONCLUSIVE", "TIMING")
    assert r["roi_lab"] is not None        # still measured, for the reviewer


def test_roi_hint_moves_the_sampled_area():
    # Ask for a patch of the card itself (the 'purple' patch), via a photo rectangle.
    photo, H = make_photo(Scene(sample_hex=PALE))
    purple_patch = next(p for p in CARD.patches if p.name == "purple").rect
    inner = Rect(purple_patch.x + 2, purple_patch.y + 2, purple_patch.w - 4, purple_patch.h - 4)
    hint = card_mm_to_photo_hint(inner, H, photo)
    r = analyze(photo, CARD, "COLOUR", DEMO_COLOUR, 30, Rect(**hint))
    assert delta_e_2000(r["roi_lab"], hex_to_lab("#6A1B9A")) < 3
    assert abs(r["roi_mm"]["x"] - inner.x) < 1.5


# ------------------------------------------------------------- STRIP mode

def run_strip(strips, scene_kwargs=None):
    scene = Scene(strips=strips, **(scene_kwargs or {}))
    photo, H = make_photo(scene)
    hint = card_mm_to_photo_hint(scene.strip_rect, H, photo)
    return analyze(photo, CARD, "STRIP", DEMO_STRIP, 30, Rect(**hint))


def test_strip_negative_positive_negative():
    r = run_strip([(True, 1.0), (True, 0.0), (True, 1.0)])
    assert [p["result"] for p in r["panels"]] == ["NEGATIVE", "POSITIVE", "NEGATIVE"]
    assert (r["result"], r["class"]) == ("POSITIVE", "MOR")


def test_strip_all_negative():
    r = run_strip([(True, 1.0)] * 3)
    assert (r["result"], r["reason_code"]) == ("NEGATIVE", None)


def test_strip_missing_control_line_is_invalid():
    r = run_strip([(True, 1.0), (False, 1.0), (True, 0.0)])
    assert r["panels"][1]["result"] == "INVALID"
    assert (r["result"], r["reason_code"]) == ("INCONCLUSIVE", "INVALID_CONTROL")


def test_strip_faint_test_line_is_inconclusive():
    # A test line about 7% as dark as the control line: inside the 5-10% "faint" band.
    r = run_strip([(True, 1.0), (True, 0.07), (True, 1.0)])
    assert r["panels"][1]["result"] == "INCONCLUSIVE"
    assert 0.05 <= r["panels"][1]["t_ratio"] < 0.10
    assert (r["result"], r["reason_code"]) == ("INCONCLUSIVE", "NO_CLEAR_MATCH")


def test_strip_needs_a_roi_and_instruments_arent_analysed():
    photo, _ = make_photo(Scene(strips=[(True, 1.0)] * 3))
    with pytest.raises(AnalysisError, match="roi_hint"):
        analyze(photo, CARD, "STRIP", DEMO_STRIP, 30, None)
    with pytest.raises(AnalysisError, match="by hand"):
        analyze(photo, CARD, "INSTRUMENT", {"fields": ["result"]}, 30, None)
