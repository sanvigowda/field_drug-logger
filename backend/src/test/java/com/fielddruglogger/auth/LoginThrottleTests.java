package com.fielddruglogger.auth;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;

/** The throttle on its own, with a clock we move by hand (no waiting). */
class LoginThrottleTests {

    /** A clock that only moves when the test says so. */
    private static final class ManualClock extends Clock {
        private Instant now = Instant.parse("2026-12-02T10:00:00Z");

        void advance(Duration d) { now = now.plus(d); }
        @Override public Instant instant() { return now; }
        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
    }

    @Test
    void blocksAfterFiveFailuresAndReleasesWhenTheyAge() {
        ManualClock clock = new ManualClock();
        LoginThrottle throttle = new LoginThrottle(clock);

        for (int i = 0; i < 4; i++) {
            throttle.recordFailure("sanvi");
            clock.advance(Duration.ofSeconds(10));
        }
        assertThat(throttle.blockedFor("sanvi")).isEmpty();      // 4 failures: still allowed

        throttle.recordFailure("sanvi");                           // 5th
        assertThat(throttle.blockedFor("sanvi")).isPresent();
        assertThat(throttle.blockedFor("someone-else")).isEmpty(); // per username

        // The first failure was 40 s ago; it ages out after 5 min in total.
        clock.advance(Duration.ofMinutes(5).minusSeconds(40));
        assertThat(throttle.blockedFor("sanvi")).isEmpty();
    }

    @Test
    void successClearsTheCount() {
        LoginThrottle throttle = new LoginThrottle(new ManualClock());
        for (int i = 0; i < 4; i++) {
            throttle.recordFailure("sanvi");
        }
        throttle.recordSuccess("sanvi");
        throttle.recordFailure("sanvi");
        assertThat(throttle.blockedFor("sanvi")).isEmpty();
    }
}
