package com.fielddruglogger.health;

import java.time.Instant;
import java.util.Map;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Step 0 smoke-test endpoint. It proves the backend starts and answers HTTP.
 * It also returns the server's clock, because the server timestamp is the
 * authoritative one for test records (decision 4).
 */
@RestController
@RequestMapping("/api")
public class HealthController {

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "service", "backend",
                "serverTime", Instant.now().toString());
    }
}
