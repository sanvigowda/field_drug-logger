package com.fielddruglogger.health;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;

import org.junit.jupiter.api.Test;

class HealthControllerTests {

    @Test
    void healthReportsUp() {
        Map<String, Object> body = new HealthController().health();
        assertThat(body).containsEntry("status", "UP").containsEntry("service", "backend");
        assertThat(body).containsKey("serverTime");
    }
}
