package com.fielddruglogger.auth;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Component;

/**
 * Slows down password guessing: after 5 wrong passwords for one username
 * within 5 minutes, that username is blocked until the oldest of those
 * failures is 5 minutes old. A successful login clears the count.
 *
 * Kept in memory, so a restart resets it. That's acceptable for one server.
 *
 * Trade-off: someone who knows an officer's username can deliberately lock
 * them out for 5 minutes. Short lockouts keep that annoyance small.
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration WINDOW = Duration.ofMinutes(5);
    /** Above this many tracked usernames, forget the expired ones (bounds memory). */
    private static final int CLEANUP_THRESHOLD = 10_000;

    private final Map<String, Deque<Instant>> failures = new ConcurrentHashMap<>();
    private final Clock clock;

    public LoginThrottle() {
        this(Clock.systemUTC());
    }
    
    LoginThrottle(Clock clock) {
        this.clock = clock;
    }

    /** If the username is blocked right now, how long until it may try again. */
    public Optional<Duration> blockedFor(String username) {
        Deque<Instant> times = failures.get(username);
        if (times == null) {
            return Optional.empty();
        }
        synchronized (times) {
            Instant now = clock.instant();
            dropExpired(times, now);
            if (times.size() < MAX_FAILURES) {
                return Optional.empty();
            }
            return Optional.of(Duration.between(now, times.peekFirst().plus(WINDOW)));
        }
    }

    public void recordFailure(String username) {
        if (failures.size() > CLEANUP_THRESHOLD) {
            Instant now = clock.instant();
            failures.values().removeIf(t -> {
                synchronized (t) {
                    dropExpired(t, now);
                    return t.isEmpty();
                }
            });
        }
        Deque<Instant> times = failures.computeIfAbsent(username, k -> new ArrayDeque<>());
        synchronized (times) {
            times.addLast(clock.instant());
        }
    }

    public void recordSuccess(String username) {
        failures.remove(username);
    }

    private static void dropExpired(Deque<Instant> times, Instant now) {
        while (!times.isEmpty() && !times.peekFirst().plus(WINDOW).isAfter(now)) {
            times.removeFirst();
        }
    }
}
