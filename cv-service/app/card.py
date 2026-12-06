"""The reference colour card: its design, loaded from one JSON file.

The SAME file drives the printable card (tools/make_card.py) and the
detector (detect.py), so the printed card and the code can't drift apart.
Positions are in millimetres from the card's top-left corner.
"""

import json
from dataclasses import dataclass
from functools import lru_cache
from pathlib import Path

import cv2
import numpy as np

from app.colour import hex_to_srgb, srgb_to_linear

CARDS_DIR = Path(__file__).parent / "cards"
DEFAULT_CARD_ID = "FDL-CARD-1"


@dataclass(frozen=True)
class Rect:
    x: float
    y: float
    w: float
    h: float


@dataclass(frozen=True)
class Patch:
    name: str
    hex: str
    rect: Rect


@dataclass(frozen=True)
class Marker:
    id: int
    x: float
    y: float
    size: float

    def corners_mm(self) -> np.ndarray:
        """The marker's 4 corners in the order OpenCV reports them:
        top-left, top-right, bottom-right, bottom-left."""
        x, y, s = self.x, self.y, self.size
        return np.array([[x, y], [x + s, y], [x + s, y + s], [x, y + s]], dtype=np.float32)


@dataclass(frozen=True)
class Card:
    card_id: str
    version: int
    width_mm: float
    height_mm: float
    aruco_dictionary: int
    markers: tuple[Marker, ...]
    patches: tuple[Patch, ...]
    sample_zone: Rect
    default_roi: Rect

    def aruco_dict(self):
        return cv2.aruco.getPredefinedDictionary(self.aruco_dictionary)

    def patch_targets_linear(self) -> np.ndarray:
        """What each patch SHOULD look like (its designed colour), linear RGB, shape (N, 3)."""
        return srgb_to_linear(np.array([hex_to_srgb(p.hex) for p in self.patches]))


@lru_cache
def load_card(card_id: str = DEFAULT_CARD_ID) -> Card:
    spec = json.loads((CARDS_DIR / f"{card_id}.json").read_text(encoding="utf-8"))
    grid = spec["patch_grid"]
    step = grid["size"] + grid["gap"]
    patches = tuple(
        Patch(p["name"], p["hex"],
              Rect(grid["x"] + (i % grid["cols"]) * step,
                   grid["y"] + (i // grid["cols"]) * step,
                   grid["size"], grid["size"]))
        for i, p in enumerate(spec["patches"]))
    return Card(
        card_id=spec["card_id"],
        version=spec["version"],
        width_mm=spec["size_mm"][0],
        height_mm=spec["size_mm"][1],
        aruco_dictionary=getattr(cv2.aruco, spec["aruco_dictionary"]),
        markers=tuple(Marker(m["id"], m["x"], m["y"], m["size"]) for m in spec["markers"]),
        patches=patches,
        sample_zone=Rect(**spec["sample_zone"]),
        default_roi=Rect(**spec["default_roi"]),
    )


def marker_cells(card: Card, marker_id: int) -> np.ndarray:
    """The marker's black/white grid (True = black), border included: 6x6 for 4x4 markers."""
    dictionary = card.aruco_dict()
    cells = dictionary.markerSize + 2
    img = cv2.aruco.generateImageMarker(dictionary, marker_id, cells, borderBits=1)
    return img == 0


def render_card_bgr(card: Card, px_per_mm: float, sample_colour_hex: str | None = None) -> np.ndarray:
    """Draws the card as a picture (BGR, like OpenCV images), as if printed perfectly.
    Used by the tests to make synthetic photos, and for the preview image.
    If sample_colour_hex is given, the whole sample zone is filled with it
    (a stand-in for a kit placed on the card)."""
    w, h = round(card.width_mm * px_per_mm), round(card.height_mm * px_per_mm)
    img = np.full((h, w, 3), 255, dtype=np.uint8)

    def fill(rect: Rect, hex_colour: str):
        rgb = np.round(hex_to_srgb(hex_colour) * 255).astype(np.uint8)
        x0, y0 = round(rect.x * px_per_mm), round(rect.y * px_per_mm)
        x1, y1 = round((rect.x + rect.w) * px_per_mm), round((rect.y + rect.h) * px_per_mm)
        img[y0:y1, x0:x1] = rgb[::-1]   # RGB -> BGR

    for p in card.patches:
        fill(p.rect, p.hex)
    for m in card.markers:
        cells = marker_cells(card, m.id)
        size_px = round(m.size * px_per_mm)
        big = cv2.resize(np.where(cells, 0, 255).astype(np.uint8), (size_px, size_px),
                         interpolation=cv2.INTER_NEAREST)
        x0, y0 = round(m.x * px_per_mm), round(m.y * px_per_mm)
        img[y0:y0 + size_px, x0:x0 + size_px] = big[..., None]
    if sample_colour_hex:
        fill(card.sample_zone, sample_colour_hex)
    return img
