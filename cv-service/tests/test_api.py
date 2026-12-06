"""The HTTP endpoint, as the backend will call it."""

import base64

from fastapi.testclient import TestClient

from app.main import app
from tests.synth import Scene, encode_jpeg_b64, make_photo
from tests.test_pipeline import DEMO_COLOUR, PURPLE

client = TestClient(app)


def body(**overrides):
    photo, _ = make_photo(Scene(sample_hex=PURPLE))
    b = {"profile": {"profileId": "DEMO-COLOUR", "version": 1, "mode": "COLOUR", "definition": DEMO_COLOUR},
         "image_b64": encode_jpeg_b64(photo), "elapsed_s": 30}
    b.update(overrides)
    return b


def test_analyze_a_jpeg_photo():
    r = client.post("/analyze", json=body())
    assert r.status_code == 200
    data = r.json()
    assert data["result"] == "POSITIVE" and data["class"] == "DEMO-PURPLE"
    assert data["card_id"] == "FDL-CARD-1" and data["card_version"] == 1
    assert len(data["correction_matrix"]) == 3
    assert data["corrected_hex"].startswith("#")


def test_bad_images_are_rejected():
    assert client.post("/analyze", json=body(image_b64="not base64!!")).status_code == 422
    not_an_image = base64.b64encode(b"hello, I am text").decode()
    assert client.post("/analyze", json=body(image_b64=not_an_image)).status_code == 422


def test_card_id_cant_reach_other_files():
    assert client.post("/analyze", json=body(card_id="../../requirements")).status_code == 422
    assert client.post("/analyze", json=body(card_id="NO-SUCH-CARD")).status_code == 422


def test_instrument_profiles_and_broken_definitions_are_422():
    instrument = {"mode": "INSTRUMENT", "definition": {"fields": ["result"]}}
    assert client.post("/analyze", json=body(profile=instrument)).status_code == 422
    broken = {"mode": "COLOUR", "definition": {"read_window_s": {"min": 0, "max": 60}}}
    r = client.post("/analyze", json=body(profile=broken))
    assert r.status_code == 422 and "definition" in r.json()["detail"]


def test_roi_hint_must_be_fractions():
    r = client.post("/analyze", json=body(roi_hint={"x": 0.5, "y": 0.5, "w": 2.0, "h": 0.1}))
    assert r.status_code == 422


def test_card_layout_endpoint():
    data = client.get("/card").json()
    assert data["card_id"] == "FDL-CARD-1"
    assert data["sample_zone"] == {"x": 98, "y": 23, "w": 44, "h": 54}
