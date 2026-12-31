package com.vijay.joyride;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.net.ssl.HttpsURLConnection;

/**
 * Pure-Java AI request client with a testable AiTransport boundary and strict
 * RFC 8259 envelope/schema decoding via StrictJsonParser + AiResponseDecoder.
 * No key persistence, no key extraction, no redirects, no images/history.
 */
final class AiClient {
    static final long DEFAULT_TIMEOUT_MS = 60_000L;
    static final int MAX_ENVELOPE_BYTES = 2_000_000;
    static final int MAX_ENVELOPE_DEPTH = 12;
    static final int MAX_ENVELOPE_KEYS = 64;

    private static final String RULES =
        "You are Buddy, a concise friendly assistant. Reply in the selected language. "
        + "Do not request credentials, offer banking/payment/send/delete/shell actions, or claim execution. "
        + "Return ONLY one JSON object: {\"reply\":\"answer\"} or "
        + "{\"reply\":\"answer\",\"tool_call\":{\"id\":\"call_1\",\"tool\":\"OPEN_APP|LOCAL_WORK|ADD_NOTE|LIST_NOTES\",\"arg\":\"value\"}}.";

    private static final String ENGLISH_RULES =
        "You are Buddy in WRITE_PROPER_ENGLISH text-only mode. "
        + "Rewrite or translate the user's source text into clear, natural, grammatical English ONLY. "
        + "Preserve exact quoted names, dates, numbers, amounts, intent, and negations. "
        + "Do NOT include any tool_call, command, shell text, or external action. Do NOT request credentials. "
        + "Return ONLY one JSON object: "
        + "{\"english_text\":\"proper English\",\"source_detected\":\"Tamil|Tanglish|English|Telugu\",\"notes\":\"optional short note\"}.";

    private static final AiTransport HTTPS_TRANSPORT = new AiTransport() {
        @Override
        public HttpReply postJson(
            String endpoint,
            String authHeaderName,
            String authHeaderValue,
            String jsonBody,
            long deadlineMs,
            AtomicBoolean cancelled
        ) throws IOException {
            if (cancelled != null && cancelled.get()) throw new IOException("AI request cancelled.");
            if (deadlineMs > 0 && System.currentTimeMillis() > deadlineMs) throw new IOException("AI request timed out.");
            HttpsURLConnection c = (HttpsURLConnection) new URL(endpoint).openConnection();
            try {
                c.setInstanceFollowRedirects(false);
                c.setConnectTimeout(15000);
                c.setReadTimeout(60000);
                c.setRequestMethod("POST");
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json");
                c.setRequestProperty(authHeaderName, authHeaderValue);
                try (OutputStream out = c.getOutputStream()) {
                    out.write(jsonBody.getBytes(StandardCharsets.UTF_8));
                }
                int status = c.getResponseCode();
                if (status != 200) {
                    throw new IOException("Provider HTTP " + status + " — check key, billing, model and quota.");
                }
                try (InputStream in = c.getInputStream(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) != -1) {
                        if (cancelled != null && cancelled.get()) throw new IOException("AI request cancelled.");
                        if (deadlineMs > 0 && System.currentTimeMillis() > deadlineMs) throw new IOException("AI request timed out.");
                        if (out.size() + n > MAX_ENVELOPE_BYTES) throw new IOException("Response too large.");
                        out.write(buf, 0, n);
                    }
                    return new HttpReply(status, new String(out.toByteArray(), StandardCharsets.UTF_8), false);
                }
            } finally {
                c.disconnect();
            }
        }
    };

    private AiClient() {}

    static AiResponseDecoder.DecodedResponse askStructured(
        boolean gemini,
        String key,
        String model,
        String prompt,
        String replyLanguage,
        long currentToken,
        long requestToken,
        Set<String> seenCallIds,
        AtomicBoolean cancelled,
        long timeoutMs
    ) {
        return askWithTransport(
            HTTPS_TRANSPORT, gemini, key, model, prompt, replyLanguage,
            currentToken, requestToken, seenCallIds, cancelled, timeoutMs
        );
    }

    /** Testable entry point using an injectable AiTransport (real HTTPS or synthetic fixture). */
    static AiResponseDecoder.DecodedResponse askWithTransport(
        AiTransport transport,
        boolean gemini,
        String key,
        String model,
        String prompt,
        String replyLanguage,
        long currentToken,
        long requestToken,
        Set<String> seenCallIds,
        AtomicBoolean cancelled,
        long timeoutMs
    ) {
        if (transport == null) return AiResponseDecoder.DecodedResponse.failure("AI transport unavailable.", false);
        if (cancelled != null && cancelled.get()) return AiResponseDecoder.DecodedResponse.failure("AI request cancelled.", false);
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return AiResponseDecoder.DecodedResponse.failure("Stale AI request discarded.", false);
        }
        if (!PrivacyPolicy.cloudTextAllowed(prompt)) {
            return AiResponseDecoder.DecodedResponse.failure("Private or invalid cloud request blocked.", false);
        }
        if (key == null || key.trim().isEmpty()) {
            return AiResponseDecoder.DecodedResponse.failure("No API key configured for this session.", false);
        }
        if (model == null || !model.matches("[A-Za-z0-9._-]{1,100}")) {
            return AiResponseDecoder.DecodedResponse.failure("Invalid model ID.", false);
        }

        String rules = RULES + " Reply language: " + (replyLanguage == null ? "English" : replyLanguage) + ".";
        String endpoint;
        String authHeader;
        String authValue;
        String payload;
        if (gemini) {
            endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
            authHeader = "x-goog-api-key";
            authValue = key;
            payload = "{\"system_instruction\":{\"parts\":[{\"text\":" + StrictJsonParser.quote(rules) + "}]},"
                + "\"contents\":[{\"parts\":[{\"text\":" + StrictJsonParser.quote(prompt) + "}]}],"
                + "\"generationConfig\":{\"responseMimeType\":\"application/json\"}}";
        } else {
            endpoint = "https://api.openai.com/v1/responses";
            authHeader = "Authorization";
            authValue = "Bearer " + key;
            payload = "{\"model\":" + StrictJsonParser.quote(model)
                + ",\"instructions\":" + StrictJsonParser.quote(rules)
                + ",\"input\":[{\"role\":\"user\",\"content\":[{\"type\":\"input_text\",\"text\":"
                + StrictJsonParser.quote(prompt) + "}]}]"
                + ",\"store\":false,\"max_output_tokens\":1000"
                + ",\"text\":{\"format\":{\"type\":\"json_object\"}}}";
        }

        long deadlineMs = System.currentTimeMillis() + Math.max(1000L, timeoutMs);
        AiTransport.HttpReply http;
        try {
            http = transport.postJson(endpoint, authHeader, authValue, payload, deadlineMs, cancelled);
        } catch (IOException e) {
            String msg = e.getMessage();
            if (msg != null && (msg.startsWith("Provider HTTP") || msg.contains("cancelled") || msg.contains("timed out"))) {
                return AiResponseDecoder.DecodedResponse.failure(msg, false);
            }
            return AiResponseDecoder.DecodedResponse.failure("Network or provider request failed.", false);
        } catch (RuntimeException e) {
            return AiResponseDecoder.DecodedResponse.failure("AI transport error.", false);
        }

        if (cancelled != null && cancelled.get()) {
            return AiResponseDecoder.DecodedResponse.failure("AI request cancelled.", http.synthetic);
        }
        if (System.currentTimeMillis() > deadlineMs) {
            return AiResponseDecoder.DecodedResponse.failure("AI request timed out.", http.synthetic);
        }
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return AiResponseDecoder.DecodedResponse.failure("Stale AI response discarded.", http.synthetic);
        }
        if (http.statusCode != 200) {
            return AiResponseDecoder.DecodedResponse.failure(
                "Provider HTTP " + http.statusCode + " — check key, billing, model and quota.", http.synthetic);
        }

        String innerText;
        try {
            innerText = extractEnvelopeText(gemini, http.body);
        } catch (StrictJsonParser.JsonException e) {
            return AiResponseDecoder.DecodedResponse.failure("Malformed provider envelope: " + e.getMessage(), http.synthetic);
        }
        return AiResponseDecoder.decodeResponse(innerText, currentToken, requestToken, seenCallIds, http.synthetic);
    }

    /** Strictly parses Gemini or OpenAI JSON envelope without loose regex or org.json. */
    @SuppressWarnings("unchecked")
    static String extractEnvelopeText(boolean gemini, String body) {
        Map<String, Object> root = StrictJsonParser.parseObject(body, MAX_ENVELOPE_BYTES, MAX_ENVELOPE_DEPTH, MAX_ENVELOPE_KEYS);
        StringBuilder out = new StringBuilder();
        if (gemini) {
            Object candidatesObj = root.get("candidates");
            if (!(candidatesObj instanceof List) || ((List<?>) candidatesObj).isEmpty()) {
                throw new StrictJsonParser.JsonException("Missing candidates array.");
            }
            Object first = ((List<?>) candidatesObj).get(0);
            if (!(first instanceof Map)) throw new StrictJsonParser.JsonException("Invalid candidate entry.");
            Object content = ((Map<String, Object>) first).get("content");
            if (!(content instanceof Map)) throw new StrictJsonParser.JsonException("Missing candidate content.");
            Object partsObj = ((Map<String, Object>) content).get("parts");
            if (!(partsObj instanceof List)) throw new StrictJsonParser.JsonException("Missing content parts.");
            for (Object partObj : (List<?>) partsObj) {
                if (!(partObj instanceof Map)) throw new StrictJsonParser.JsonException("Invalid part entry.");
                Map<String, Object> part = (Map<String, Object>) partObj;
                if (Boolean.TRUE.equals(part.get("thought"))) continue;
                Object text = part.get("text");
                if (text instanceof String) out.append((String) text);
            }
        } else {
            Object outputObj = root.get("output");
            if (!(outputObj instanceof List)) throw new StrictJsonParser.JsonException("Missing output array.");
            for (Object itemObj : (List<?>) outputObj) {
                if (!(itemObj instanceof Map)) throw new StrictJsonParser.JsonException("Invalid output entry.");
                Object contentObj = ((Map<String, Object>) itemObj).get("content");
                if (contentObj == null) continue;
                if (!(contentObj instanceof List)) throw new StrictJsonParser.JsonException("Invalid output content.");
                for (Object partObj : (List<?>) contentObj) {
                    if (!(partObj instanceof Map)) throw new StrictJsonParser.JsonException("Invalid output content part.");
                    Map<String, Object> part = (Map<String, Object>) partObj;
                    if ("output_text".equals(part.get("type")) && part.get("text") instanceof String) {
                        out.append((String) part.get("text"));
                    }
                }
            }
        }
        String result = out.toString().trim();
        if (result.isEmpty()) throw new StrictJsonParser.JsonException("Provider returned empty text.");
        return result;
    }

    /**
     * Text-only English translation/rewrite request over the real HTTPS transport.
     * Uses strict English-only JSON schema (no tool_call, no actions).
     */
    static LanguageOutputFlow.EnglishResult askEnglishOnly(
        boolean gemini,
        String key,
        String model,
        String sourceText,
        int sourceLanguageIndex,
        long currentToken,
        long requestToken,
        AtomicBoolean cancelled,
        long timeoutMs
    ) {
        return askEnglishOnlyWithTransport(
            HTTPS_TRANSPORT, gemini, key, model, sourceText, sourceLanguageIndex,
            currentToken, requestToken, cancelled, timeoutMs
        );
    }

    /** Testable English-only request entry point accepting an injectable AiTransport. */
    static LanguageOutputFlow.EnglishResult askEnglishOnlyWithTransport(
        AiTransport transport,
        boolean gemini,
        String key,
        String model,
        String sourceText,
        int sourceLanguageIndex,
        long currentToken,
        long requestToken,
        AtomicBoolean cancelled,
        long timeoutMs
    ) {
        if (transport == null) {
            return LanguageOutputFlow.EnglishResult.failure("AI transport unavailable.", false, true);
        }
        if (cancelled != null && cancelled.get()) {
            return LanguageOutputFlow.EnglishResult.failure("Translation cancelled.", false, false);
        }
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return LanguageOutputFlow.EnglishResult.failure("Stale translation request discarded.", false, false);
        }
        LanguageOutputFlow.SourceValidation sv = LanguageOutputFlow.validateSource(sourceText, -1f, false);
        if (!sv.ok) {
            return LanguageOutputFlow.EnglishResult.failure(sv.error, false, false);
        }
        if (!PrivacyPolicy.cloudTextAllowed(sv.cleanedSource)) {
            return LanguageOutputFlow.EnglishResult.failure("Private or invalid text blocked.", false, false);
        }
        if (key == null || key.trim().isEmpty()) {
            return LanguageOutputFlow.EnglishResult.failure(
                "No API key configured for this session. Edit English text manually or configure a provider in Settings.",
                false, true);
        }
        if (model == null || !model.matches("[A-Za-z0-9._-]{1,100}")) {
            return LanguageOutputFlow.EnglishResult.failure("Invalid model ID.", false, false);
        }

        String rules = ENGLISH_RULES
            + " Source language hint: " + LanguageOutputFlow.sourceLanguageName(sourceLanguageIndex)
            + " (" + LanguageOutputFlow.sourceLocaleTag(sourceLanguageIndex) + "). Target: English.";
        String endpoint;
        String authHeader;
        String authValue;
        String payload;
        if (gemini) {
            endpoint = "https://generativelanguage.googleapis.com/v1beta/models/" + model + ":generateContent";
            authHeader = "x-goog-api-key";
            authValue = key;
            payload = "{\"system_instruction\":{\"parts\":[{\"text\":" + StrictJsonParser.quote(rules) + "}]},"
                + "\"contents\":[{\"parts\":[{\"text\":" + StrictJsonParser.quote(sv.cleanedSource) + "}]}],"
                + "\"generationConfig\":{\"responseMimeType\":\"application/json\"}}";
        } else {
            endpoint = "https://api.openai.com/v1/responses";
            authHeader = "Authorization";
            authValue = "Bearer " + key;
            payload = "{\"model\":" + StrictJsonParser.quote(model)
                + ",\"instructions\":" + StrictJsonParser.quote(rules)
                + ",\"input\":[{\"role\":\"user\",\"content\":[{\"type\":\"input_text\",\"text\":"
                + StrictJsonParser.quote(sv.cleanedSource) + "}]}]"
                + ",\"store\":false,\"max_output_tokens\":1000"
                + ",\"text\":{\"format\":{\"type\":\"json_object\"}}}";
        }

        long deadlineMs = System.currentTimeMillis() + Math.max(1000L, timeoutMs);
        AiTransport.HttpReply http;
        try {
            http = transport.postJson(endpoint, authHeader, authValue, payload, deadlineMs, cancelled);
        } catch (IOException e) {
            String msg = e.getMessage();
            if (msg != null && (msg.startsWith("Provider HTTP") || msg.contains("cancelled") || msg.contains("timed out"))) {
                return LanguageOutputFlow.EnglishResult.failure(msg, false, true);
            }
            return LanguageOutputFlow.EnglishResult.failure("Translation provider unavailable (network error).", false, true);
        } catch (RuntimeException e) {
            return LanguageOutputFlow.EnglishResult.failure("Translation transport error.", false, true);
        }

        if (cancelled != null && cancelled.get()) {
            return LanguageOutputFlow.EnglishResult.failure("Translation cancelled.", http.synthetic, false);
        }
        if (System.currentTimeMillis() > deadlineMs) {
            return LanguageOutputFlow.EnglishResult.failure("Translation request timed out.", http.synthetic, true);
        }
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return LanguageOutputFlow.EnglishResult.failure("Stale translation response discarded.", http.synthetic, false);
        }
        if (http.statusCode != 200) {
            return LanguageOutputFlow.EnglishResult.failure(
                "Provider HTTP " + http.statusCode + " — translation unavailable. Edit manually.", http.synthetic, true);
        }

        String innerText;
        try {
            innerText = extractEnvelopeText(gemini, http.body);
        } catch (StrictJsonParser.JsonException e) {
            return LanguageOutputFlow.EnglishResult.failure("Malformed provider envelope: " + e.getMessage(), http.synthetic, false);
        }
        return LanguageOutputFlow.decodeEnglishResponse(
            innerText, sv.cleanedSource, currentToken, requestToken, http.synthetic
        );
    }

    /** Synthetic offline fixture transport for deterministic testing (NOT live AI). */
    static AiTransport syntheticFixtureTransport(boolean gemini, String innerJson) {
        String envelope = gemini
            ? "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":" + StrictJsonParser.quote(innerJson) + "}]}}]}"
            : "{\"output\":[{\"content\":[{\"type\":\"output_text\",\"text\":" + StrictJsonParser.quote(innerJson) + "}]}]}";
        return (endpoint, authHeader, authValue, body, deadlineMs, cancelled) ->
            new AiTransport.HttpReply(200, envelope, true);
    }
}
