package com.vijay.joyride;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Positive and adversarial host tests for StrictJsonParser, AiResponseDecoder,
 * and AiClient.askWithTransport (SYNTHETIC MOCKS ONLY — NO LIVE AI).
 */
public final class AiStructuredClientTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }
    private static void rejectJson(String raw, String label) {
        try {
            StrictJsonParser.parseObject(raw, 1024, 4, 8);
            throw new AssertionError("Expected StrictJsonParser rejection: " + label);
        } catch (StrictJsonParser.JsonException expected) {
            checks++;
        }
    }

    public static void main(String[] args) {
        // 1. StrictJsonParser valid cases
        check(StrictJsonParser.parseObject("{\"a\":1,\"b\":\"வணக்கம்\\nok\",\"c\":true,\"d\":null}", 1024, 4, 8).size() == 4,
            "valid object with escapes & Tamil");
        check(StrictJsonParser.parseObject("{\"e\":\"\\uD83D\\uDE00\"}", 1024, 4, 8).get("e").equals("\uD83D\uDE00"),
            "valid surrogate pair");

        // 2. StrictJsonParser adversarial rejections
        rejectJson("", "empty");
        rejectJson("[]", "non-object array");
        rejectJson("{\"a\":1}{\"b\":2}", "multiple payloads");
        rejectJson("{\"a\":1} trailing", "trailing garbage");
        rejectJson("{\"a\":1,\"a\":2}", "duplicate key");
        rejectJson("{/*comment*/\"a\":1}", "block comment");
        rejectJson("{\"a\":1} // line", "line comment");
        rejectJson("{'a':1}", "single quotes");
        rejectJson("{a:1}", "unquoted key");
        rejectJson("{\"a\":01}", "leading zero");
        rejectJson("{\"a\":\"\u0007\"}", "unescaped control char");
        rejectJson("{\"a\":\"\\uD800\"}", "lone high surrogate");
        rejectJson("{\"a\":\"\\uDC00\"}", "lone low surrogate");
        rejectJson("{\"a\":{\"b\":{\"c\":{\"d\":{\"e\":1}}}}}", "excessive nesting depth");
        rejectJson("{\"a\":1,\"b\":2,\"c\":3,\"d\":4,\"e\":5,\"f\":6,\"g\":7,\"h\":8,\"i\":9}", "too many keys");
        rejectJson("{\"a\":\"" + "x".repeat(1100) + "\"}", "oversized");

        // 3. AiResponseDecoder valid responses
        Set<String> seen = new HashSet<>();
        AiResponseDecoder.DecodedResponse rOnly = AiResponseDecoder.decodeResponse(
            "{\"reply\":\"Ohm's law: V = I * R\"}", 10L, 10L, seen, true);
        check(rOnly.ok && rOnly.toolCall == null && rOnly.synthetic, "reply-only valid");

        AiResponseDecoder.DecodedResponse rNullTool = AiResponseDecoder.decodeResponse(
            "{\"reply\":\"No tool needed.\",\"tool_call\":null}", 10L, 10L, seen, true);
        check(rNullTool.ok && rNullTool.toolCall == null, "null tool_call valid");

        for (String[] pair : new String[][]{
            {"c1", "OPEN_APP", "YouTube"},
            {"c2", "LOCAL_WORK", "calculate 12 * 3"},
            {"c3", "ADD_NOTE", "Buy solar cells"},
            {"c4", "LIST_NOTES", ""}
        }) {
            String json = "{\"reply\":\"Proposal ready.\",\"tool_call\":{\"id\":\"" + pair[0]
                + "\",\"tool\":\"" + pair[1] + "\",\"arg\":\"" + pair[2] + "\"}}";
            AiResponseDecoder.DecodedResponse res = AiResponseDecoder.decodeResponse(json, 10L, 10L, seen, true);
            check(res.ok && res.toolCall != null && res.toolCall.requiresConfirmation
                && res.toolCall.callId.equals(pair[0]), "valid tool proposal requires confirmation: " + pair[1]);
        }

        // 4. AiResponseDecoder adversarial rejections (duplicate ID, stale, extra fields, non-allowlisted tools, unsafe args)
        String[] badResponses = {
            "{\"reply\":\"ok\",\"extra\":1}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x1\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\",\"extra\":true}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x2\",\"tool\":\"OPEN_APP\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x3\",\"tool\":\"OPEN_APP\",\"arg\":123}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"c1\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\"}}", // duplicate id
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x4\",\"tool\":\"SHELL\",\"arg\":\"ls\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x5\",\"tool\":\"RUN_CODE\",\"arg\":\"print(1)\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x6\",\"tool\":\"ACCESSIBILITY\",\"arg\":\"click\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x7\",\"tool\":\"SEND_MESSAGE\",\"arg\":\"hi\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x8\",\"tool\":\"SEND_EMAIL\",\"arg\":\"hi\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x9\",\"tool\":\"DELETE_NOTE\",\"arg\":\"n1\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x10\",\"tool\":\"CLICK\",\"arg\":\"Send\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x11\",\"tool\":\"TYPE\",\"arg\":\"hi\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x12\",\"tool\":\"PAY\",\"arg\":\"100\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x13\",\"tool\":\"OPEN_APP\",\"arg\":\"GPay\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x14\",\"tool\":\"OPEN_APP\",\"arg\":\"HDFC Bank\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x15\",\"tool\":\"OPEN_APP\",\"arg\":\"Chrome\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x16\",\"tool\":\"OPEN_APP\",\"arg\":\"Buddy Beta\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x17\",\"tool\":\"ADD_NOTE\",\"arg\":\"my OTP is 1234\"}}",
            "{\"reply\":\"ok\",\"tool_call\":{\"id\":\"x18\",\"tool\":\"LOCAL_WORK\",\"arg\":\"run rm -rf /\"}}",
            "{\"reply\":\"ok\",\"reply\":\"dup\"}",
            "{\"reply\":\"ok\"}{\"reply\":\"second\"}",
            "{\"reply\":\"   \"}",
            "{\"reply\":42}"
        };
        for (int i = 0; i < badResponses.length; i++) {
            AiResponseDecoder.DecodedResponse res = AiResponseDecoder.decodeResponse(
                badResponses[i], 10L, 10L, seen, true);
            check(!res.ok && res.reply.isEmpty() && res.toolCall == null,
                "rejected bad response #" + i + ": " + badResponses[i]);
        }

        // Stale token rejected
        check(!AiResponseDecoder.decodeResponse("{\"reply\":\"hi\"}", 11L, 10L, seen, true).ok, "stale response rejected");

        // 5. AiClient.askWithTransport synthetic Gemini & OpenAI envelopes (ignores thought:true)
        String gemEnvelope = "{\"candidates\":[{\"content\":{\"parts\":["
            + "{\"thought\":true,\"text\":\"internal reasoning\"},"
            + "{\"text\":\"{\\\"reply\\\":\\\"Gemini fixture ok\\\",\\\"tool_call\\\":{\\\"id\\\":\\\"g1\\\",\\\"tool\\\":\\\"LOCAL_WORK\\\",\\\"arg\\\":\\\"time\\\"}}\"}"
            + "]}}]}";
        AiTransport gemMock = (ep, hdr, val, body, dl, cancel) -> new AiTransport.HttpReply(200, gemEnvelope, true);
        AiResponseDecoder.DecodedResponse gemRes = AiClient.askWithTransport(
            gemMock, true, "dummy-no-key", "gemini-3.1-flash-lite", "What time is it?", "English",
            1L, 1L, new HashSet<>(), new AtomicBoolean(false), 5000L);
        check(gemRes.ok && gemRes.synthetic && gemRes.reply.equals("Gemini fixture ok")
            && gemRes.toolCall != null && gemRes.toolCall.callId.equals("g1"), "Gemini envelope + thought skipped");

        String oaiInner = "{\"reply\":\"OpenAI fixture ok\"}";
        AiTransport oaiMock = AiClient.syntheticFixtureTransport(false, oaiInner);
        AiResponseDecoder.DecodedResponse oaiRes = AiClient.askWithTransport(
            oaiMock, false, "dummy-no-key", "gpt-4o-mini", "Explain loops", "English",
            2L, 2L, new HashSet<>(), new AtomicBoolean(false), 5000L);
        check(oaiRes.ok && oaiRes.synthetic && oaiRes.reply.equals("OpenAI fixture ok"), "OpenAI envelope");

        // 6. Transport failure modes clear reply and toolCall (never stale)
        AiTransport http429 = (ep, h, v, b, dl, c) -> new AiTransport.HttpReply(429, "", true);
        check(!AiClient.askWithTransport(http429, true, "k", "m", "Explain Java", "English", 1, 1, new HashSet<>(), new AtomicBoolean(false), 5000).ok,
            "HTTP 429 cleared");

        AiTransport netErr = (ep, h, v, b, dl, c) -> { throw new IOException("connection reset"); };
        check(!AiClient.askWithTransport(netErr, true, "k", "m", "Explain Java", "English", 1, 1, new HashSet<>(), new AtomicBoolean(false), 5000).ok,
            "network error cleared");

        AiTransport timeoutMock = (ep, h, v, b, dl, c) -> { throw new IOException("AI request timed out."); };
        check(!AiClient.askWithTransport(timeoutMock, true, "k", "m", "Explain Java", "English", 1, 1, new HashSet<>(), new AtomicBoolean(false), 5000).ok,
            "timeout cleared");

        AtomicBoolean cancelled = new AtomicBoolean(true);
        AtomicBoolean called = new AtomicBoolean(false);
        AiTransport spy = (ep, h, v, b, dl, c) -> { called.set(true); return new AiTransport.HttpReply(200, "{}", true); };
        check(!AiClient.askWithTransport(spy, true, "k", "m", "Explain Java", "English", 1, 1, new HashSet<>(), cancelled, 5000).ok && !called.get(),
            "cancelled skips transport");

        // Privacy / credential prompt blocked BEFORE transport
        called.set(false);
        check(!AiClient.askWithTransport(spy, true, "k", "m", "my password is secret", "English", 1, 1, new HashSet<>(), new AtomicBoolean(false), 5000).ok && !called.get(),
            "credential prompt blocked before transport");

        // Invalid model ID / blank key blocked BEFORE transport
        check(!AiClient.askWithTransport(spy, true, "k", "../bad", "Explain Java", "English", 1, 1, new HashSet<>(), new AtomicBoolean(false), 5000).ok && !called.get(),
            "invalid model blocked before transport");
        check(!AiClient.askWithTransport(spy, true, "  ", "gpt-4o-mini", "Explain Java", "English", 1, 1, new HashSet<>(), new AtomicBoolean(false), 5000).ok && !called.get(),
            "blank key blocked before transport");

        System.out.println("AiStructuredClientTest: " + checks + " checks passed (synthetic transport, NOT live AI)");
    }
}
