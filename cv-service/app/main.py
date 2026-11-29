"""CV service: stateless image analysis, called only by the Spring Boot backend.

Step 0 has only a health check. Card detection, calibration and classification
arrive in Step 5. This service has no database and no user logins: it receives
an image, returns numbers, and forgets everything (decision 3).
"""

import platform

import cv2
import numpy as np
from fastapi import FastAPI

app = FastAPI(title="Field Drug Logger CV service", version="0.0.1")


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
