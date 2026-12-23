package com.sakthi.mis.security;

import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Slows down password guessing: after {@value #MAX_FAILURES} failed logins for a username, further attempts
 * for that username are refused for {@link #LOCK} (counted in memory; resets on success or restart).
 */
@Component
public class LoginThrottle {

    static final int MAX_FAILURES = 5;
    static final Duration LOCK = Duration.ofMinutes(5);

    private record State(int failures, Instant lockedUntil) {}

    private final ConcurrentHashMap<String, State> states = new ConcurrentHashMap<>();

    public boolean isLocked(String username) {
        State s = states.get(username);
        return s != null && s.lockedUntil() != null && Instant.now().isBefore(s.lockedUntil());
    }

    public void failed(String username) {
        states.compute(username, (k, s) -> {
            int n = (s == null || (s.lockedUntil() != null && Instant.now().isAfter(s.lockedUntil()))) ? 1 : s.failures() + 1;
            return new State(n, n >= MAX_FAILURES ? Instant.now().plus(LOCK) : null);
        });
    }

    public void succeeded(String username) {
        states.remove(username);
    }
}
