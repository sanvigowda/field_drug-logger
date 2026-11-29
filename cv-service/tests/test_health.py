from fastapi.testclient import TestClient

from app.main import app

client = TestClient(app)


def test_health_reports_up():
    response = client.get("/health")
    assert response.status_code == 200
    body = response.json()
    assert body["status"] == "UP"
    assert body["service"] == "cv-service"
    assert body["opencv"]
