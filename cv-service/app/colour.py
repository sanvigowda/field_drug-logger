"""Colour maths: sRGB <-> linear RGB -> CIE Lab, and the CIEDE2000 colour difference.

Written out by hand (no colour library) so every step can be explained.
All functions work on numpy arrays whose LAST axis has 3 values, so they
accept one colour (shape (3,)) or many (shape (..., 3)) alike.

Sources:
  - sRGB transfer curve and matrix: IEC 61966-2-1 (the sRGB standard), D65 white.
  - Lab: CIE 15 (2004).
  - CIEDE2000: Sharma, Wu & Dalal, "The CIEDE2000 Color-Difference Formula:
    Implementation Notes, Supplementary Test Data, and Mathematical
    Observations", Color Research & Application 30(1), 2005. The tests check
    this code against that paper's 34 published test pairs.
"""

import numpy as np

# Linear sRGB -> CIE XYZ, D65 white point (IEC 61966-2-1).
_RGB_TO_XYZ = np.array([
    [0.4124564, 0.3575761, 0.1804375],
    [0.2126729, 0.7151522, 0.0721750],
    [0.0193339, 0.1191920, 0.9503041],
])
# Reference white for D65, Y normalised to 1.
_WHITE_D65 = np.array([0.95047, 1.0, 1.08883])


def hex_to_srgb(hex_colour: str) -> np.ndarray:
    """'#6A1B9A' -> array([0.416, 0.106, 0.604]) (0..1, still gamma-encoded)."""
    h = hex_colour.lstrip("#")
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], dtype=float) / 255.0


def srgb_to_hex(srgb) -> str:
    rgb = np.clip(np.round(np.asarray(srgb, dtype=float) * 255), 0, 255).astype(int)
    return "#{:02X}{:02X}{:02X}".format(*rgb)


def srgb_to_linear(srgb):
    """Undo the sRGB 'gamma' curve. Light adds up linearly only in this space,
    which is why colour correction is done here and not on raw pixel values."""
    c = np.asarray(srgb, dtype=float)
    return np.where(c <= 0.04045, c / 12.92, ((c + 0.055) / 1.055) ** 2.4)


def linear_to_srgb(linear):
    c = np.clip(np.asarray(linear, dtype=float), 0.0, 1.0)
    return np.where(c <= 0.0031308, c * 12.92, 1.055 * c ** (1 / 2.4) - 0.055)


def linear_to_lab(linear):
    """Linear sRGB -> CIE L*a*b*.  L* = lightness 0..100, a* = green(-)..red(+),
    b* = blue(-)..yellow(+). Built so equal distances look roughly equally
    different to a person, which RGB distances do not."""
    xyz = np.asarray(linear, dtype=float) @ _RGB_TO_XYZ.T
    t = xyz / _WHITE_D65
    delta = 6 / 29
    f = np.where(t > delta ** 3, np.cbrt(t), t / (3 * delta ** 2) + 4 / 29)
    L = 116 * f[..., 1] - 16
    a = 500 * (f[..., 0] - f[..., 1])
    b = 200 * (f[..., 1] - f[..., 2])
    return np.stack([L, a, b], axis=-1)


def srgb_to_lab(srgb):
    return linear_to_lab(srgb_to_linear(srgb))


def hex_to_lab(hex_colour: str) -> np.ndarray:
    return srgb_to_lab(hex_to_srgb(hex_colour))


def delta_e_2000(lab1, lab2):
    """CIEDE2000 difference between Lab colours (the international standard
    for 'how different do these look'). Roughly: < 1 invisible, 1-2 barely,
    2-10 noticeable, > 10 clearly different colours.

    Variable names follow Sharma et al. (2005); primes are written as 'p'.
    """
    lab1 = np.asarray(lab1, dtype=float)
    lab2 = np.asarray(lab2, dtype=float)
    L1, a1, b1 = lab1[..., 0], lab1[..., 1], lab1[..., 2]
    L2, a2, b2 = lab2[..., 0], lab2[..., 1], lab2[..., 2]

    # Step 1: adjust a* (stretches near-neutral colours), then C' and h'.
    C1 = np.hypot(a1, b1)
    C2 = np.hypot(a2, b2)
    C_bar = (C1 + C2) / 2
    G = 0.5 * (1 - np.sqrt(C_bar ** 7 / (C_bar ** 7 + 25.0 ** 7)))
    a1p = (1 + G) * a1
    a2p = (1 + G) * a2
    C1p = np.hypot(a1p, b1)
    C2p = np.hypot(a2p, b2)
    # Hue angle in degrees, 0..360. Defined as 0 when the colour is neutral.
    h1p = np.where((a1p == 0) & (b1 == 0), 0.0, np.degrees(np.arctan2(b1, a1p)) % 360)
    h2p = np.where((a2p == 0) & (b2 == 0), 0.0, np.degrees(np.arctan2(b2, a2p)) % 360)

    # Step 2: differences in lightness, chroma and hue.
    dLp = L2 - L1
    dCp = C2p - C1p
    neutral = (C1p * C2p) == 0
    dh = h2p - h1p
    dhp = np.where(neutral, 0.0,
                   np.where(dh > 180, dh - 360, np.where(dh < -180, dh + 360, dh)))
    dHp = 2 * np.sqrt(C1p * C2p) * np.sin(np.radians(dhp) / 2)

    # Step 3: weighting functions, then the final combination.
    Lp_bar = (L1 + L2) / 2
    Cp_bar = (C1p + C2p) / 2
    h_sum = h1p + h2p
    hp_bar = np.where(neutral, h_sum,
                      np.where(np.abs(h1p - h2p) <= 180, h_sum / 2,
                               np.where(h_sum < 360, (h_sum + 360) / 2, (h_sum - 360) / 2)))
    T = (1 - 0.17 * np.cos(np.radians(hp_bar - 30))
         + 0.24 * np.cos(np.radians(2 * hp_bar))
         + 0.32 * np.cos(np.radians(3 * hp_bar + 6))
         - 0.20 * np.cos(np.radians(4 * hp_bar - 63)))
    d_theta = 30 * np.exp(-(((hp_bar - 275) / 25) ** 2))
    R_C = 2 * np.sqrt(Cp_bar ** 7 / (Cp_bar ** 7 + 25.0 ** 7))
    S_L = 1 + (0.015 * (Lp_bar - 50) ** 2) / np.sqrt(20 + (Lp_bar - 50) ** 2)
    S_C = 1 + 0.045 * Cp_bar
    S_H = 1 + 0.015 * Cp_bar * T
    R_T = -np.sin(np.radians(2 * d_theta)) * R_C

    return np.sqrt((dLp / S_L) ** 2 + (dCp / S_C) ** 2 + (dHp / S_H) ** 2
                   + R_T * (dCp / S_C) * (dHp / S_H))
