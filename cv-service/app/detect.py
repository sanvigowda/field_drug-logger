"""Find the reference card in a photo and flatten it.

1. Detect the ArUco markers (black/white corner codes).
2. Each marker's 4 corners have a known position on the card (in mm), so
   matching photo corners to card corners gives a HOMOGRAPHY: the mapping
   that undoes the camera's tilt and distance.
3. Warp the photo with it into a flat, front-on image of the card, at a
   fixed scale, where every patch is at a known pixel position.
"""

from dataclasses import dataclass

import cv2
import numpy as np

from app.card import Card, Rect

# Scale of the flattened card: 6 px per mm -> a 900 x 600 px image for 150 x 100 mm.
PX_PER_MM = 6.0
# Photos are shrunk to at most this many pixels on the long side first:
# plenty for 15 mm markers, and much faster than a full 12 MP photo.
MAX_SIDE_PX = 2000
# At least 3 of the 4 markers (12 corner points), so one may be covered by the kit.
MIN_MARKERS = 3


@dataclass
class FoundCard:
    flat_bgr: np.ndarray          # the card, flattened, PX_PER_MM px per mm
    photo_to_flat: np.ndarray     # 3x3 homography: photo pixels -> flat pixels
    photo_size: tuple[int, int]   # (width, height) of the (shrunk) photo
    markers_found: list[int]


def shrink(photo_bgr: np.ndarray) -> np.ndarray:
    h, w = photo_bgr.shape[:2]
    scale = MAX_SIDE_PX / max(h, w)
    if scale >= 1:
        return photo_bgr
    return cv2.resize(photo_bgr, (round(w * scale), round(h * scale)), interpolation=cv2.INTER_AREA)


def find_card(photo_bgr: np.ndarray, card: Card) -> tuple[FoundCard | None, list[int]]:
    """Returns (found card or None, ids of the card's markers that were seen)."""
    photo = shrink(photo_bgr)
    gray = cv2.cvtColor(photo, cv2.COLOR_BGR2GRAY)
    detector = cv2.aruco.ArucoDetector(card.aruco_dict(), cv2.aruco.DetectorParameters())
    corners, ids, _rejected = detector.detectMarkers(gray)

    by_id = {m.id: m for m in card.markers}
    photo_pts, card_pts, seen = [], [], []
    if ids is not None:
        for marker_corners, marker_id in zip(corners, ids.flatten()):
            marker = by_id.get(int(marker_id))
            if marker is None or int(marker_id) in seen:
                continue                     # not one of our card's markers
            seen.append(int(marker_id))
            photo_pts.append(marker_corners.reshape(4, 2))
            card_pts.append(marker.corners_mm() * PX_PER_MM)
    seen.sort()
    if len(seen) < MIN_MARKERS:
        return None, seen

    H, _inliers = cv2.findHomography(np.concatenate(photo_pts), np.concatenate(card_pts),
                                     cv2.RANSAC, 3.0)
    if H is None:
        return None, seen
    size = (round(card.width_mm * PX_PER_MM), round(card.height_mm * PX_PER_MM))
    flat = cv2.warpPerspective(photo, H, size, flags=cv2.INTER_AREA)
    return FoundCard(flat, H, (photo.shape[1], photo.shape[0]), seen), seen


def rect_px(rect: Rect) -> tuple[int, int, int, int]:
    """mm rectangle -> (x0, y0, x1, y1) pixels in the flat card image."""
    return (round(rect.x * PX_PER_MM), round(rect.y * PX_PER_MM),
            round((rect.x + rect.w) * PX_PER_MM), round((rect.y + rect.h) * PX_PER_MM))


def sample_srgb(flat_bgr: np.ndarray, rect: Rect, inset: float = 0.25) -> np.ndarray:
    """Typical colour of an area, sRGB 0..1.

    Uses only the middle of the area (edges may be blurred or slightly
    misplaced) and the MEDIAN, so a few specks of glare or dirt don't count.
    Fully white-clipped pixels (glare) are left out when possible.
    """
    x0, y0, x1, y1 = rect_px(rect)
    dx, dy = round((x1 - x0) * inset), round((y1 - y0) * inset)
    region = flat_bgr[y0 + dy:y1 - dy, x0 + dx:x1 - dx].reshape(-1, 3)
    not_glare = region[(region < 250).all(axis=1)]
    if len(not_glare) >= max(10, len(region) // 4):
        region = not_glare
    return np.median(region, axis=0)[::-1] / 255.0   # BGR -> RGB


def photo_hint_to_card_rect(found: FoundCard, card: Card, hint: Rect) -> Rect:
    """A rectangle the operator marked on the PHOTO (fractions 0..1 of its
    width/height) -> the matching rectangle on the card, in mm."""
    w, h = found.photo_size
    pts = np.array([[[hint.x * w, hint.y * h]], [[(hint.x + hint.w) * w, hint.y * h]],
                    [[(hint.x + hint.w) * w, (hint.y + hint.h) * h]], [[hint.x * w, (hint.y + hint.h) * h]]],
                   dtype=np.float32)
    flat = cv2.perspectiveTransform(pts, found.photo_to_flat).reshape(4, 2) / PX_PER_MM
    x0, y0 = np.clip(flat.min(axis=0), 0, [card.width_mm, card.height_mm])
    x1, y1 = np.clip(flat.max(axis=0), 0, [card.width_mm, card.height_mm])
    return Rect(float(x0), float(y0), float(max(x1 - x0, 0)), float(max(y1 - y0, 0)))
