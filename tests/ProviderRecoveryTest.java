package com.vijay.joyride;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

public final class ProviderRecoveryTest {
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        final String fakeSecret = "sk-test-secret-do-not-leak-9988";

        // 1. Bounded read timeout and byte limit checks
        check(ProviderRecovery.boundedReadTimeoutMs(100_000L, 10_000L) == ProviderRecovery.MAX_READ_TIMEOUT_MS,
            "read timeout clamped to 60s max");
        check(ProviderRecovery.boundedReadTimeoutMs(10_200L, 10_000L) == ProviderRecovery.MIN_READ_TIMEOUT_MS,
            "read timeout floored to 1s min while positive");
        check(ProviderRecovery.boundedReadTimeoutMs(9_000L, 10_000L) == 0,
            "expired deadline returns 0");
        check(ProviderRecovery.withinResponseByteLimit("a".repeat(ProviderRecovery.MAX_ENVELOPE_BYTES)),
            "exact 2MB limit accepted");
        check(!ProviderRecovery.withinResponseByteLimit("a".repeat(ProviderRecovery.MAX_ENVELOPE_BYTES + 1)),
            "2MB + 1 rejected");

        // 2. HTTP classification: 401/403 non-retryable, 429/5xx explicit retry once, no auto-retry
        AtomicInteger calls = new AtomicInteger(0);
        AiTransport t401 = (ep, ah, av, body, dl, c) -> {
            calls.incrementAndGet();
            return new AiTransport.HttpReply(401, "", false);
        };
        CodeOutputFlow.CodeResult r401 = AiClient.askCodeOnlyWithTransport(
            t401, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(!r401.ok && r401.recovery.category == ProviderRecovery.ErrorCategory.AUTH_401
            && !r401.recovery.retryable && r401.recovery.maxExplicitRetries == 0 && calls.get() == 1,
            "HTTP 401 non-retryable and zero auto-retry");

        calls.set(0);
        AiTransport t429 = (ep, ah, av, body, dl, c) -> {
            calls.incrementAndGet();
            return new AiTransport.HttpReply(429, "", false);
        };
        CodeOutputFlow.CodeResult r429 = AiClient.askCodeOnlyWithTransport(
            t429, false, fakeSecret, "gpt-4o-mini", "Write Ohm law", "Java",
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(!r429.ok && r429.recovery.category == ProviderRecovery.ErrorCategory.RATE_LIMIT_429
            && r429.recovery.retryable && r429.recovery.maxExplicitRetries == 1
            && r429.recovery.retryAfterHintMs == 5000L && calls.get() == 1,
            "HTTP 429 explicit single retry only, zero auto-retry");

        calls.set(0);
        AiTransport t503 = (ep, ah, av, body, dl, c) -> {
            calls.incrementAndGet();
            return new AiTransport.HttpReply(503, "", false);
        };
        CodeOutputFlow.CodeResult r503 = AiClient.askCodeOnlyWithTransport(
            t503, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "C++",
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(!r503.ok && r503.recovery.category == ProviderRecovery.ErrorCategory.SERVER_5XX
            && r503.recovery.retryable && calls.get() == 1,
            "HTTP 503 explicit single retry only");

        check(ProviderRecovery.classifyHttp(403, fakeSecret).category == ProviderRecovery.ErrorCategory.AUTH_401,
            "HTTP 403 maps to AUTH_401");
        check(!ProviderRecovery.classifyHttp(400, fakeSecret).retryable,
            "HTTP 400 non-retryable");

        // 3. Oversized body rejected on all three endpoints
        String huge = "x".repeat(ProviderRecovery.MAX_ENVELOPE_BYTES + 10);
        AiTransport tHuge = (ep, ah, av, body, dl, c) -> new AiTransport.HttpReply(200, huge, false);
        CodeOutputFlow.CodeResult rHugeCode = AiClient.askCodeOnlyWithTransport(
            tHuge, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(!rHugeCode.ok && rHugeCode.recovery.category == ProviderRecovery.ErrorCategory.OVERSIZED,
            "oversized body rejected in code endpoint");

        LanguageOutputFlow.EnglishResult rHugeEng = AiClient.askEnglishOnlyWithTransport(
            tHuge, true, fakeSecret, "gemini-3.1-flash-lite", "hello", 1,
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(!rHugeEng.ok && rHugeEng.error.contains("2 MB"), "oversized body rejected in English endpoint");

        AiResponseDecoder.DecodedResponse rHugeChat = AiClient.askWithTransport(
            tHuge, true, fakeSecret, "gemini-3.1-flash-lite", "hello", "English",
            1L, 1L, new HashSet<>(), new AtomicBoolean(false), 5000L);
        check(!rHugeChat.ok && rHugeChat.error.contains("2 MB"), "oversized body rejected in chat endpoint");

        // 4. Mid-flight cancel and delayed timeout
        AtomicBoolean cancelFlag = new AtomicBoolean(false);
        AiTransport tCancelMid = (ep, ah, av, body, dl, c) -> {
            c.set(true);
            return new AiTransport.HttpReply(200, "{}", false);
        };
        CodeOutputFlow.CodeResult rCancel = AiClient.askCodeOnlyWithTransport(
            tCancelMid, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            1L, 1L, cancelFlag, 5000L);
        check(!rCancel.ok && rCancel.recovery.category == ProviderRecovery.ErrorCategory.CANCELLED
            && !rCancel.recovery.retryable, "mid-flight cancel rejected non-retryable");

        AiTransport tTimeout = (ep, ah, av, body, dl, c) -> {
            throw new IOException("Read timed out waiting for server");
        };
        CodeOutputFlow.CodeResult rTimeout = AiClient.askCodeOnlyWithTransport(
            tTimeout, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            1L, 1L, new AtomicBoolean(false), 1500L);
        check(!rTimeout.ok && rTimeout.recovery.category == ProviderRecovery.ErrorCategory.TIMEOUT
            && rTimeout.recovery.retryable && rTimeout.recovery.maxExplicitRetries == 1,
            "timeout classified retryable once");

        // 5. Malformed envelope and echoed secret sanitization
        AiTransport tBadJson = (ep, ah, av, body, dl, c) ->
            new AiTransport.HttpReply(200, "{broken " + fakeSecret, false);
        CodeOutputFlow.CodeResult rBad = AiClient.askCodeOnlyWithTransport(
            tBadJson, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(!rBad.ok && rBad.recovery.category == ProviderRecovery.ErrorCategory.MALFORMED
            && !rBad.error.contains(fakeSecret), "malformed envelope rejected and secret redacted");

        String sanitized = ProviderRecovery.sanitize("Error using " + fakeSecret + "\nline2", fakeSecret);
        check(!sanitized.contains(fakeSecret) && sanitized.contains("[REDACTED]"),
            "sanitize strips secret and newlines");

        // 6. Stale token and duplicate tool call protection
        CodeOutputFlow.CodeResult rStale = AiClient.askCodeOnlyWithTransport(
            t429, true, fakeSecret, "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            2L, 1L, new AtomicBoolean(false), 5000L);
        check(!rStale.ok && rStale.recovery.category == ProviderRecovery.ErrorCategory.STALE
            && !rStale.recovery.retryable, "stale code request rejected");

        Set<String> seenCalls = new HashSet<>();
        String toolPayload = "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"dup_1\",\"tool\":\"LOCAL_WORK\",\"arg\":\"calculate 2 + 2\"}}";
        AiTransport tTool = AiClient.syntheticFixtureTransport(true, toolPayload);
        AiResponseDecoder.DecodedResponse first = AiClient.askWithTransport(
            tTool, true, fakeSecret, "gemini-3.1-flash-lite", "calc", "English",
            1L, 1L, seenCalls, new AtomicBoolean(false), 5000L);
        AiResponseDecoder.DecodedResponse dup = AiClient.askWithTransport(
            tTool, true, fakeSecret, "gemini-3.1-flash-lite", "calc", "English",
            1L, 1L, seenCalls, new AtomicBoolean(false), 5000L);
        check(first.ok && first.toolCall != null && !dup.ok && dup.error.toLowerCase().contains("duplicate"),
            "duplicate tool call ID blocked across retry");

        System.out.println("ProviderRecoveryTest: " + checks + " checks passed (fake transport, NOT live provider)");
    }
}
