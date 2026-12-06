"""CV service: stateless image analysis, called only by the Spring Boot backend.

It has no database and no user logins: it receives a photo and a profile,
returns numbers, and forgets everything (decision 3). It's never exposed to
the internet; only the backend can reach it (Step 8: internal Docker network).
"""

import base64
import binascii
import platform
from typing import Literal

import cv2
import numpy as np
from fastapi import FastAPI, HTTPException
from pydantic import BaseModel, ConfigDict, Field

from app.analyze import AnalysisError, analyze
from app.card import DEFAULT_CARD_ID, Rect, load_card

app = FastAPI(title="Field Drug Logger CV service", version="0.1.0")

# A phone photo is usually 2-6 MB; base64 adds a third.
MAX_IMAGE_BYTES = 15 * 1024 * 1024


@app.get("/health")
def health() -> dict:
    # Reporting the library versions proves OpenCV and numpy really load,
    # not only that the web server starts.
    return {
        "status": "UP",
        "service": "cv-service",
        "python": platform.python_version(),
        "opencv": cv2.__version__,
        "numpy": np.__version__,
    }


class ProfileIn(BaseModel):
    # The backend sends the whole stored profile; only these two are needed.
    model_config = ConfigDict(extra="allow")
    mode: Literal["COLOUR", "STRIP", "INSTRUMENT"]
    definition: dict


class RoiHint(BaseModel):
    """A rectangle on the photo, as fractions (0..1) of its width and height."""
    x: float = Field(ge=0, le=1)
    y: float = Field(ge=0, le=1)
    w: float = Field(gt=0, le=1)
    h: float = Field(gt=0, le=1)


class AnalyzeRequest(BaseModel):
    profile: ProfileIn
    image_b64: str
    elapsed_s: float | None = None     # seconds from "reagent added" to the photo
    roi_hint: RoiHint | None = None
    # Becomes part of a file name, so only safe characters (no "../" tricks).
    card_id: str = Field(default=DEFAULT_CARD_ID, pattern=r"^[A-Z0-9-]{1,40}$")


def decode_image(image_b64: str) -> np.ndarray:
    if len(image_b64) > MAX_IMAGE_BYTES * 4 // 3 + 4:
        raise HTTPException(413, "Image is too large")
    try:
        raw = base64.b64decode(image_b64, validate=True)
    except (binascii.Error, ValueError):
        raise HTTPException(422, "image_b64 is not valid base64")
    img = cv2.imdecode(np.frombuffer(raw, dtype=np.uint8), cv2.IMREAD_COLOR)
    if img is None:
        raise HTTPException(422, "image_b64 is not a JPEG/PNG image")
    return img


@app.post("/analyze")
def analyze_photo(req: AnalyzeRequest) -> dict:
    try:
        card = load_card(req.card_id)
    except FileNotFoundError:
        raise HTTPException(422, f"Unknown card {req.card_id}")
    photo = decode_image(req.image_b64)
    hint = Rect(req.roi_hint.x, req.roi_hint.y, req.roi_hint.w, req.roi_hint.h) if req.roi_hint else None
    try:
        return analyze(photo, card, req.profile.mode, req.profile.definition, req.elapsed_s, hint)
    except AnalysisError as e:
        raise HTTPException(422, str(e))
    except (KeyError, TypeError) as e:
        # The backend checks definitions before saving them (Step 3), so this
        # means a definition the CV service can't use; say which field.
        raise HTTPException(422, f"Profile definition is missing or has a bad field: {e}")


@app.get("/card")
def card_spec() -> dict:
    """The card's layout, for the frontend (e.g. to show where the sample zone is)."""
    card = load_card()
    return {"card_id": card.card_id, "version": card.version,
            "size_mm": [card.width_mm, card.height_mm],
            "sample_zone": vars(card.sample_zone), "default_roi": vars(card.default_roi)}
