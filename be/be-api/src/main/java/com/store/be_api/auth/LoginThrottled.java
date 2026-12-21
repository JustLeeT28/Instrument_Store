package com.store.be_api.auth;

public final class LoginThrottled extends RuntimeException {
    private final long retryAfter;

    public LoginThrottled(long retryAfter) {
        this.retryAfter = retryAfter;
    }

    public long retryAfter() {
        return retryAfter;
    }
}
