"""Colour correction from the card's patches.

The camera and the lighting distort colours. Each patch has a known
(designed) colour, and we measure what it came out as. We then find the 3x3
matrix M that best turns measured colours into designed ones:

    designed  ≈  measured @ M        (both in LINEAR RGB, one row per patch)

Least squares picks M: 24 patches x 3 channels = 72 equations, 9 unknowns.
Linear RGB is used because light mixes linearly there; a colour cast is
(close to) a matrix in that space, and not in gamma-encoded pixel values.

How well it worked is the RESIDUAL: after correcting the patches, how far
(in dE2000) are they from their designed colours? A large residual means
the photo can't be trusted (very odd lighting, glare, wrong card, ...).
"""

from dataclasses import dataclass

import numpy as np

from app.colour import delta_e_2000, linear_to_lab


@dataclass
class Calibration:
    matrix: np.ndarray           # 3x3, measured linear RGB -> corrected linear RGB
    residual_mean_dE: float      # average patch error after correction
    residual_max_dE: float       # worst patch

    def correct(self, measured_linear):
        return np.clip(np.asarray(measured_linear, dtype=float) @ self.matrix, 0.0, 1.0)


def fit(measured_linear: np.ndarray, target_linear: np.ndarray) -> Calibration:
    M, *_ = np.linalg.lstsq(measured_linear, target_linear, rcond=None)
    corrected = np.clip(measured_linear @ M, 0.0, 1.0)
    errors = delta_e_2000(linear_to_lab(corrected), linear_to_lab(target_linear))
    return Calibration(M, float(errors.mean()), float(errors.max()))
