package com.vijay.joyride;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pure-Java transport boundary separating provider HTTP calls from strict
 * envelope/schema decoding so host tests run against synthetic mock fixtures
 * with zero network access or API keys.
 */
interface AiTransport {
    final class HttpReply {
        final int statusCode;
        final String body;
        final boolean synthetic;

        HttpReply(int statusCode, String body, boolean synthetic) {
            this.statusCode = statusCode;
            this.body = body == null ? "" : body;
            this.synthetic = synthetic;
        }
    }

    HttpReply postJson(
        String endpoint,
        String authHeaderName,
        String authHeaderValue,
        String jsonBody,
        long deadlineMs,
        AtomicBoolean cancelled
    ) throws IOException;
}
