package com.vijay.joyride;

import java.nio.charset.StandardCharsets;

/**
 * Pure-Java provider transport hardening and recovery policy.
 * Bounds connect/read timeouts and response bytes, sanitizes any echoed
 * secrets from error text, and enforces explicit-only bounded retry with
 * zero automatic replay and zero duplicate tool dispatch.
 */
final class ProviderRecovery {
    static final int CONNECT_TIMEOUT_MS = 15_000;
    static final int MAX_READ_TIMEOUT_MS = 60_000;
    static final int MIN_READ_TIMEOUT_MS = 1_000;
    static final int MAX_ENVELOPE_BYTES = 2_000_000;
    static final int MAX_EXPLICIT_RETRIES = 1;
    static final int MAX_ERROR_CHARS = 240;

    enum ErrorCategory {
        NONE,
        AUTH_401,
        RATE_LIMIT_429,
        SERVER_5XX,
        NETWORK,
        TIMEOUT,
        CANCELLED,
        STALE,
        OVERSIZED,
        MALFORMED,
        SAFETY_BLOCKED,
        UNAVAILABLE
    }

    static final class RecoveryDecision {
        final ErrorCategory category;
        final String userMessage;
        final boolean retryable;
        final int maxExplicitRetries;
        final long retryAfterHintMs;

        RecoveryDecision(
            ErrorCategory category,
            String userMessage,
            boolean retryable,
            int maxExplicitRetries,
            long retryAfterHintMs
        ) {
            this.category = category;
            this.userMessage = userMessage == null ? "" : userMessage;
            this.retryable = retryable;
            this.maxExplicitRetries = retryable ? Math.min(MAX_EXPLICIT_RETRIES, Math.max(0, maxExplicitRetries)) : 0;
            this.retryAfterHintMs = Math.max(0L, Math.min(60_000L, retryAfterHintMs));
        }
    }

    private ProviderRecovery() {}

    static int boundedReadTimeoutMs(long deadlineMs, long nowMs) {
        if (deadlineMs <= 0L) return MAX_READ_TIMEOUT_MS;
        long remaining = deadlineMs - nowMs;
        if (remaining <= 0L) return 0;
        return (int) Math.min(MAX_READ_TIMEOUT_MS, Math.max(MIN_READ_TIMEOUT_MS, remaining));
    }

    static boolean withinResponseByteLimit(String body) {
        if (body == null) return true;
        return body.getBytes(StandardCharsets.UTF_8).length <= MAX_ENVELOPE_BYTES;
    }

    /** Strip any accidental occurrence of the session secret and bound length. */
    static String sanitize(String message, String secretKey) {
        String out = message == null ? "" : message;
        if (secretKey != null && secretKey.trim().length() >= 4) {
            out = out.replace(secretKey.trim(), "[REDACTED]");
        }
        out = out.replaceAll("[\\r\\n\\t]+", " ").trim();
        return out.length() > MAX_ERROR_CHARS ? out.substring(0, MAX_ERROR_CHARS) + "…" : out;
    }

    static RecoveryDecision classifyHttp(int statusCode, String secretKey) {
        if (statusCode == 200) {
            return new RecoveryDecision(ErrorCategory.NONE, "OK", false, 0, 0L);
        }
        if (statusCode == 401 || statusCode == 403) {
            return new RecoveryDecision(
                ErrorCategory.AUTH_401,
                sanitize("Provider HTTP " + statusCode + " — check session API key and permissions. No retry scheduled.", secretKey),
                false, 0, 0L
            );
        }
        if (statusCode == 429) {
            return new RecoveryDecision(
                ErrorCategory.RATE_LIMIT_429,
                sanitize("Provider HTTP 429 — rate limit or quota reached. Wait briefly before an explicit retry.", secretKey),
                true, MAX_EXPLICIT_RETRIES, 5_000L
            );
        }
        if (statusCode >= 500 && statusCode <= 599) {
            return new RecoveryDecision(
                ErrorCategory.SERVER_5XX,
                sanitize("Provider HTTP " + statusCode + " — temporary server error. You may explicitly retry once.", secretKey),
                true, MAX_EXPLICIT_RETRIES, 2_000L
            );
        }
        return new RecoveryDecision(
            ErrorCategory.UNAVAILABLE,
            sanitize("Provider HTTP " + statusCode + " — request rejected. Review model and request before trying again.", secretKey),
            false, 0, 0L
        );
    }

    static RecoveryDecision classifyException(Throwable e, String secretKey) {
        String msg = e == null || e.getMessage() == null ? "" : e.getMessage();
        String lower = msg.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("cancel")) {
            return new RecoveryDecision(ErrorCategory.CANCELLED, "Request cancelled. No action executed.", false, 0, 0L);
        }
        if (lower.contains("timed out") || lower.contains("timeout")) {
            return new RecoveryDecision(ErrorCategory.TIMEOUT, "Provider request timed out. You may explicitly retry once.", true, MAX_EXPLICIT_RETRIES, 2_000L);
        }
        if (lower.contains("too large") || lower.contains("oversized") || lower.contains("exceeds")) {
            return new RecoveryDecision(ErrorCategory.OVERSIZED, "Provider response exceeded the 2 MB safety limit.", false, 0, 0L);
        }
        if (msg.startsWith("Provider HTTP ")) {
            String digits = msg.replaceAll("^Provider HTTP\\s+(\\d{3}).*$", "$1");
            if (digits.matches("\\d{3}")) {
                return classifyHttp(Integer.parseInt(digits), secretKey);
            }
        }
        return new RecoveryDecision(ErrorCategory.NETWORK, "Network or provider connection failed. Check connectivity before an explicit retry.", true, MAX_EXPLICIT_RETRIES, 2_000L);
    }

    static RecoveryDecision nonRetryable(ErrorCategory category, String message, String secretKey) {
        return new RecoveryDecision(category, sanitize(message, secretKey), false, 0, 0L);
    }
}
