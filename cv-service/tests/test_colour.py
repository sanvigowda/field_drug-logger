"""Checks the hand-written colour maths against published reference values."""

import numpy as np
import pytest

from app.colour import (delta_e_2000, hex_to_lab, hex_to_srgb, linear_to_srgb,
                        srgb_to_hex, srgb_to_lab, srgb_to_linear)

# Sharma, Wu & Dalal (2005), Table 1: the 34 official CIEDE2000 test pairs.
# Columns: L1, a1, b1, L2, a2, b2, expected dE00. They deliberately include
# tricky cases (hue angles wrapping around 0/360, neutral colours).
SHARMA_PAIRS = [
    (50.0000, 2.6772, -79.7751, 50.0000, 0.0000, -82.7485, 2.0425),
    (50.0000, 3.1571, -77.2803, 50.0000, 0.0000, -82.7485, 2.8615),
    (50.0000, 2.8361, -74.0200, 50.0000, 0.0000, -82.7485, 3.4412),
    (50.0000, -1.3802, -84.2814, 50.0000, 0.0000, -82.7485, 1.0000),
    (50.0000, -1.1848, -84.8006, 50.0000, 0.0000, -82.7485, 1.0000),
    (50.0000, -0.9009, -85.5211, 50.0000, 0.0000, -82.7485, 1.0000),
    (50.0000, 0.0000, 0.0000, 50.0000, -1.0000, 2.0000, 2.3669),
    (50.0000, -1.0000, 2.0000, 50.0000, 0.0000, 0.0000, 2.3669),
    (50.0000, 2.4900, -0.0010, 50.0000, -2.4900, 0.0009, 7.1792),
    (50.0000, 2.4900, -0.0010, 50.0000, -2.4900, 0.0010, 7.1792),
    (50.0000, 2.4900, -0.0010, 50.0000, -2.4900, 0.0011, 7.2195),
    (50.0000, 2.4900, -0.0010, 50.0000, -2.4900, 0.0012, 7.2195),
    (50.0000, -0.0010, 2.4900, 50.0000, 0.0009, -2.4900, 4.8045),
    (50.0000, -0.0010, 2.4900, 50.0000, 0.0010, -2.4900, 4.8045),
    (50.0000, -0.0010, 2.4900, 50.0000, 0.0011, -2.4900, 4.7461),
    (50.0000, 2.5000, 0.0000, 50.0000, 0.0000, -2.5000, 4.3065),
    (50.0000, 2.5000, 0.0000, 73.0000, 25.0000, -18.0000, 27.1492),
    (50.0000, 2.5000, 0.0000, 61.0000, -5.0000, 29.0000, 22.8977),
    (50.0000, 2.5000, 0.0000, 56.0000, -27.0000, -3.0000, 31.9030),
    (50.0000, 2.5000, 0.0000, 58.0000, 24.0000, 15.0000, 19.4535),
    (50.0000, 2.5000, 0.0000, 50.0000, 3.1736, 0.5854, 1.0000),
    (50.0000, 2.5000, 0.0000, 50.0000, 3.2972, 0.0000, 1.0000),
    (50.0000, 2.5000, 0.0000, 50.0000, 1.8634, 0.5757, 1.0000),
    (50.0000, 2.5000, 0.0000, 50.0000, 3.2592, 0.3350, 1.0000),
    (60.2574, -34.0099, 36.2677, 60.4626, -34.1751, 39.4387, 1.2644),
    (63.0109, -31.0961, -5.8663, 62.8187, -29.7946, -4.0864, 1.2630),
    (61.2901, 3.7196, -5.3901, 61.4292, 2.2480, -4.9620, 1.8731),
    (35.0831, -44.1164, 3.7933, 35.0232, -40.0716, 1.5901, 1.8645),
    (22.7233, 20.0904, -46.6940, 23.0331, 14.9730, -42.5619, 2.0373),
    (36.4612, 47.8580, 18.3852, 36.2715, 50.5065, 21.2231, 1.4146),
    (90.8027, -2.0831, 1.4410, 91.1528, -1.6435, 0.0447, 1.4441),
    (90.9257, -0.5406, -0.9208, 88.6381, -0.8985, -0.7239, 1.5381),
    (6.7747, -0.2908, -2.4247, 5.8714, -0.0985, -2.2286, 0.6377),
    (2.0776, 0.0795, -1.1350, 0.9033, -0.0636, -0.5514, 0.9082),
]


@pytest.mark.parametrize("pair", SHARMA_PAIRS, ids=[f"pair{i + 1}" for i in range(34)])
def test_ciede2000_matches_sharma_table(pair):
    *labs, expected = pair
    assert delta_e_2000(labs[:3], labs[3:]) == pytest.approx(expected, abs=1e-4)


def test_ciede2000_is_symmetric_and_zero_for_identical_colours():
    a, b = np.array([60.0, 20.0, -30.0]), np.array([55.0, -10.0, 15.0])
    assert delta_e_2000(a, b) == pytest.approx(delta_e_2000(b, a))
    assert delta_e_2000(a, a) == pytest.approx(0.0)


def test_ciede2000_works_on_many_pairs_at_once():
    labs1 = np.array([p[:3] for p in SHARMA_PAIRS])
    labs2 = np.array([p[3:6] for p in SHARMA_PAIRS])
    expected = np.array([p[6] for p in SHARMA_PAIRS])
    np.testing.assert_allclose(delta_e_2000(labs1, labs2), expected, atol=1e-4)


def test_srgb_to_lab_reference_values():
    # Widely published values for the sRGB primaries and white (D65).
    np.testing.assert_allclose(srgb_to_lab([1, 1, 1]), [100, 0, 0], atol=0.01)
    np.testing.assert_allclose(srgb_to_lab([1, 0, 0]), [53.24, 80.09, 67.20], atol=0.02)
    np.testing.assert_allclose(srgb_to_lab([0, 1, 0]), [87.73, -86.18, 83.18], atol=0.02)
    np.testing.assert_allclose(srgb_to_lab([0, 0, 1]), [32.30, 79.19, -107.86], atol=0.02)
    np.testing.assert_allclose(srgb_to_lab([0, 0, 0]), [0, 0, 0], atol=0.01)


def test_gamma_round_trip_and_hex():
    x = np.linspace(0, 1, 101)
    np.testing.assert_allclose(linear_to_srgb(srgb_to_linear(x)), x, atol=1e-12)
    assert srgb_to_hex(hex_to_srgb("#6A1B9A")) == "#6A1B9A"
    assert hex_to_lab("#FFFFFF")[0] == pytest.approx(100, abs=0.01)
