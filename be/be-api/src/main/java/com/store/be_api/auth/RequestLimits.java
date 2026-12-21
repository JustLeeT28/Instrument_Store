package com.store.be_api.auth;

import java.time.Clock;
import java.util.HashMap;
import java.util.Map;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RequestLimits {
    private static final int MAX_KEYS = 20000;
    private final Clock clock;
    private final int api;
    private final int login;
    private final int register;
    private final int account;
    private final Map<String, Window> windows = new HashMap<>();
    private long nextSweep;

    private record Window(int attempts, long until) {}

    @Autowired
    public RequestLimits(@Value("${store.limits.api:600}") int api,
                         @Value("${store.limits.login:30}") int login,
                         @Value("${store.limits.register:10}") int register,
                         @Value("${store.limits.account:8}") int account) {
        this(Clock.systemUTC(), api, login, register, account);
    }

    RequestLimits(Clock clock, int api, int login, int register, int account) {
        if (Math.min(Math.min(api, login), Math.min(register, account)) < 1)
            throw new IllegalArgumentException("Request limits must be positive");
        this.clock = clock;
        this.api = api;
        this.login = login;
        this.register = register;
        this.account = account;
    }

    public long request(String address, String path) {
        long wait = take("api:" + address, api, 60);
        if (wait > 0) return wait;
        return switch (path) {
            case "/auth/login" -> take("login:" + address, login, 60);
            case "/auth/register" -> take("register:" + address, register, 600);
            default -> 0;
        };
    }

    public long loginAttempt(String email) {
        return take("account:" + email, account, 300);
    }

    public synchronized void successfulLogin(String email) {
        windows.remove("account:" + email);
    }

    // Fixed windows, local to this process. A denied request never extends the wait.
    private synchronized long take(String key, int limit, int seconds) {
        long now = clock.instant().getEpochSecond();
        if (now >= nextSweep) {
            windows.values().removeIf(window -> window.until() <= now);
            nextSweep = now + 30;
        }
        Window current = windows.get(key);
        if (current == null && windows.size() >= MAX_KEYS) return nextSweep - now;
        if (current == null || current.until() <= now) current = new Window(0, now + seconds);
        if (current.attempts() >= limit) return current.until() - now;
        windows.put(key, new Window(current.attempts() + 1, current.until()));
        return 0;
    }
}
