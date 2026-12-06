"""Synthetic "photos" of the card for tests: no real kits or camera needed.

Draw the card perfectly, put a known colour (or strip) in the sample zone,
then damage it the way a real photo would: coloured light, a tilt, blur and
sensor noise. If the pipeline recovers the known colour, the maths works.
"""

from dataclasses import dataclass, field

import cv2
import numpy as np

from app.card import Rect, load_card, render_card_bgr
from app.colour import hex_to_srgb, linear_to_srgb, srgb_to_linear

PX_PER_MM = 8.0

# Warm indoor light (like a yellowish tube light), as a linear-RGB matrix:
# boosts red, cuts blue, with a little cross-talk between channels.
WARM_LIGHT = np.array([[1.10, 0.04, 0.00],
                       [0.05, 0.92, 0.03],
                       [0.00, 0.06, 0.62]])


@dataclass
class Scene:
    sample_hex: str | None = None                 # fills the sample zone
    strips: list[tuple[bool, float]] | None = None  # per panel: (control line?, test line strength 0..1)
    strip_rect: Rect = field(default_factory=lambda: Rect(109, 35, 22, 30))
    light: np.ndarray = field(default_factory=lambda: WARM_LIGHT)
    exposure: float = 0.9
    tilt: float = 0.12                            # how strongly the perspective is skewed
    noise: float = 2.0                            # pixel noise, in 0..255 units
    hide_markers: tuple[int, ...] = ()
    scramble_patches: bool = False                # simulates a wrong / badly printed card
    seed: int = 1


def draw_strips(img: np.ndarray, rect: Rect, strips, line_hex="#B0306A"):
    """Panels side by side in rect; C line at 1/4 height, T at 3/4."""
    line = hex_to_srgb(line_hex)[::-1] * 255
    col_w = rect.w / len(strips)
    for i, (control, test_strength) in enumerate(strips):
        x0 = round((rect.x + i * col_w + 1) * PX_PER_MM)
        x1 = round((rect.x + (i + 1) * col_w - 1) * PX_PER_MM)
        for y_frac, strength in ((0.25, 1.0 if control else 0.0), (0.75, test_strength)):
            if strength <= 0:
                continue
            yc = (rect.y + y_frac * rect.h) * PX_PER_MM
            y0, y1 = round(yc - 0.6 * PX_PER_MM), round(yc + 0.6 * PX_PER_MM)
            region = img[y0:y1, x0:x1].astype(float)
            img[y0:y1, x0:x1] = np.round(region * (1 - strength) + line * strength).astype(np.uint8)


def make_photo(scene: Scene) -> tuple[np.ndarray, np.ndarray]:
    """Returns (photo BGR, 3x3 homography from card pixels to photo pixels)."""
    card = load_card()
    rng = np.random.default_rng(scene.seed)
    img = render_card_bgr(card, PX_PER_MM, scene.sample_hex)
    if scene.strips:
        draw_strips(img, scene.strip_rect, scene.strips)
    if scene.scramble_patches:
        colours = [p.hex for p in card.patches]
        rng.shuffle(colours)
        for p, hex_colour in zip(card.patches, colours):
            x0, y0 = round(p.rect.x * PX_PER_MM), round(p.rect.y * PX_PER_MM)
            s = round(p.rect.w * PX_PER_MM)
            img[y0:y0 + s, x0:x0 + s] = np.round(hex_to_srgb(hex_colour)[::-1] * 255)
    for m in card.markers:
        if m.id in scene.hide_markers:   # e.g. covered by the kit or a finger
            x0, y0 = round(m.x * PX_PER_MM), round(m.y * PX_PER_MM)
            s = round(m.size * PX_PER_MM)
            img[y0:y0 + s, x0:x0 + s] = 180

    # Coloured light + exposure, applied in linear RGB as real light is.
    lin = srgb_to_linear(img[..., ::-1] / 255.0) @ scene.light.T * scene.exposure
    img = np.round(linear_to_srgb(lin)[..., ::-1] * 255).astype(np.uint8)

    # Place the card in a bigger grey scene, tilted (perspective).
    h, w = img.shape[:2]
    out_w, out_h = int(w * 1.5), int(h * 1.6)
    src = np.float32([[0, 0], [w, 0], [w, h], [0, h]])
    j = scene.tilt * np.array([[0.1, 0.3], [-0.2, 0.0], [-0.3, -0.2], [0.2, -0.1]]) * [w, h]
    dst = np.float32(src + [w * 0.25, h * 0.3] + j)
    H = cv2.getPerspectiveTransform(src, dst)
    photo = cv2.warpPerspective(img, H, (out_w, out_h), borderValue=(90, 95, 100))

    photo = cv2.GaussianBlur(photo, (3, 3), 0.8)
    photo = np.clip(photo + rng.normal(0, scene.noise, photo.shape), 0, 255).astype(np.uint8)
    return photo, H


def card_mm_to_photo_hint(rect: Rect, H: np.ndarray, photo: np.ndarray) -> dict:
    """A card rectangle (mm) as the photo-fraction ROI hint the app would send."""
    pts = np.float32([[[rect.x, rect.y]], [[rect.x + rect.w, rect.y]],
                      [[rect.x + rect.w, rect.y + rect.h]], [[rect.x, rect.y + rect.h]]]) * PX_PER_MM
    p = cv2.perspectiveTransform(pts, H).reshape(4, 2)
    h, w = photo.shape[:2]
    (x0, y0), (x1, y1) = p.min(axis=0), p.max(axis=0)
    return {"x": x0 / w, "y": y0 / h, "w": (x1 - x0) / w, "h": (y1 - y0) / h}


def encode_jpeg_b64(photo: np.ndarray, quality: int = 92) -> str:
    import base64
    ok, buf = cv2.imencode(".jpg", photo, [cv2.IMWRITE_JPEG_QUALITY, quality])
    assert ok
    return base64.b64encode(buf.tobytes()).decode("ascii")
