package com.vijay.joyride;

import java.io.IOException;
import java.util.concurrent.atomic.AtomicBoolean;

public final class LanguageOutputFlowTest {
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        for(String raw:new String[]{"  தமிழ் உரை  ","meetingக்கு 10 மணிக்கு வருவேன்","I am coming from Veppur.  ","நாளை 10:30க்கு வர வேண்டாம்!","தமிழ் / English 🌱?"}){
            LanguageOutputFlow.SourceValidation r=LanguageOutputFlow.validateRawTranscript(raw,0.9f,false);
            check(r.ok&&raw.equals(r.cleanedSource),"raw final remains exact");
        }
        check(!LanguageOutputFlow.validateRawTranscript("OTP 123456",1f,false).ok,"credential rejected");
        check(!LanguageOutputFlow.validateRawTranscript("hello",Float.NaN,false).ok,"invalid confidence rejected");
        check(!LanguageOutputFlow.validateRawTranscript("hello",0.1f,false).ok,"low confidence rejected");
        check(!LanguageOutputFlow.validateRawTranscript("hello",1f,true).ok,"cancel rejected");
        check(!LanguageOutputFlow.validateRawTranscript(" ".repeat(4001),1f,false).ok,"raw limit enforced");

        // 1. Mutually exclusive modes & strict tool-dispatch barrier
        check(LanguageOutputFlow.allowsToolDispatch(LanguageOutputFlow.Mode.COMMAND), "COMMAND allows dispatch");
        check(!LanguageOutputFlow.allowsToolDispatch(LanguageOutputFlow.Mode.DICTATE_SOURCE), "DICTATE_SOURCE blocks dispatch");
        check(!LanguageOutputFlow.allowsToolDispatch(LanguageOutputFlow.Mode.WRITE_PROPER_ENGLISH), "WRITE_PROPER_ENGLISH blocks dispatch");

        // Even command-like or bank-like dictated text is validated only as plain data, never dispatched
        LanguageOutputFlow.SourceValidation cmdLike = LanguageOutputFlow.validateSource("Hey Buddy, open YouTube", 0.92f, false);
        check(cmdLike.ok && cmdLike.cleanedSource.equals("Hey Buddy, open YouTube"), "dictated command phrase stays plain text");
        check(!LanguageOutputFlow.allowsToolDispatch(LanguageOutputFlow.Mode.DICTATE_SOURCE), "no tool dispatch on dictated YouTube");

        // 2. Exact synthetic fixture examples (strictly marked synthetic, NOT live AI)
        LanguageOutputFlow.EnglishResult ta = LanguageOutputFlow.syntheticFixture("எனக்கு நாளைக்கு விடுப்பு வேண்டும்");
        check(ta.ok && ta.synthetic && ta.englishText.equals("I need leave tomorrow.") && ta.sourceDetected.equals("Tamil"),
            "Tamil fixture exact translation");

        LanguageOutputFlow.EnglishResult mix = LanguageOutputFlow.syntheticFixture("meetingக்கு 10 மணிக்கு வருவேன்");
        check(mix.ok && mix.synthetic && mix.englishText.equals("I will attend the meeting at 10 o'clock.") && mix.sourceDetected.equals("Tanglish"),
            "Tanglish fixture exact translation");

        LanguageOutputFlow.EnglishResult en = LanguageOutputFlow.syntheticFixture("I am coming from Veppur");
        check(en.ok && en.synthetic && en.englishText.equals("I am from Veppur.") && en.sourceDetected.equals("English"),
            "English fixture rewrite preserves Veppur");

        // Non-fixture arbitrary text must return unavailable (never pretend fixed text is live AI)
        LanguageOutputFlow.EnglishResult unknown = LanguageOutputFlow.syntheticFixture("நாளை மழை பெய்யுமா?");
        check(!unknown.ok && unknown.unavailable && unknown.synthetic && unknown.error.toLowerCase().contains("unavailable"),
            "non-fixture returns honest unavailable");

        // 3. Round-trip through AiClient.askEnglishOnlyWithTransport (synthetic transport, NOT live AI)
        String fxJson = LanguageOutputFlow.toJsonPayload(ta.englishText, ta.sourceDetected, ta.notes);
        AiTransport okTransport = AiClient.syntheticFixtureTransport(true, fxJson);
        LanguageOutputFlow.EnglishResult viaTransport = AiClient.askEnglishOnlyWithTransport(
            okTransport, true, "session-key-test", "gemini-3.1-flash-lite",
            "எனக்கு நாளைக்கு விடுப்பு வேண்டும்", 0, 1L, 1L, new AtomicBoolean(false), 5000L);
        check(viaTransport.ok && viaTransport.synthetic && viaTransport.englishText.equals("I need leave tomorrow."),
            "Gemini synthetic transport English-only round-trip");

        AiTransport openaiTransport = AiClient.syntheticFixtureTransport(false,
            LanguageOutputFlow.toJsonPayload("I will attend the meeting at 10 o'clock.", "Tanglish", "fixture"));
        LanguageOutputFlow.EnglishResult viaOpenai = AiClient.askEnglishOnlyWithTransport(
            openaiTransport, false, "session-key-test", "gpt-4o-mini",
            "meetingக்கு 10 மணிக்கு வருவேன்", 3, 2L, 2L, new AtomicBoolean(false), 5000L);
        check(viaOpenai.ok && viaOpenai.synthetic && viaOpenai.englishText.contains("10 o'clock"),
            "OpenAI synthetic transport English-only round-trip");

        // 4. Preservation checks: quoted recipient names, amounts, dates, negations
        LanguageOutputFlow.EnglishResult keptAll = LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Please tell \\\"Sudarsan\\\" I cannot pay 250 on 2026-12-31.\",\"source_detected\":\"Tamil\"}",
            "\"Sudarsan\" 250 2026-12-31 வேண்டாம்", 5L, 5L, true);
        check(keptAll.ok && keptAll.englishText.contains("Sudarsan") && keptAll.englishText.contains("250")
            && keptAll.englishText.contains("2026-12-31"), "preserves quoted name, amount, date, and negation");

        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Please tell him I cannot pay 250 on 2026-12-31.\"}",
            "\"Sudarsan\" 250 2026-12-31 வேண்டாம்", 5L, 5L, true).ok, "rejects dropped quoted recipient name");

        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Please tell \\\"Sudarsan\\\" I cannot pay on 2026-12-31.\"}",
            "\"Sudarsan\" 250 2026-12-31 வேண்டாம்", 5L, 5L, true).ok, "rejects dropped numeric amount");

        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Please tell \\\"Sudarsan\\\" I can attend on 2026-12-31.\"}",
            "\"Sudarsan\" 2026-12-31 வேண்டாம்", 5L, 5L, true).ok, "rejects dropped negation");

        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"I will go tomorrow.\"}",
            "நாளைக்கு போக மாட்டேன்", 5L, 5L, true).ok, "rejects dropped Tamil negation");

        // 5. Reject tool_call, extra/unknown/duplicate keys, malformed JSON, untranslated Tamil echo
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Opening YouTube.\",\"tool_call\":{\"id\":\"c1\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\"}}",
            "எனக்கு நாளைக்கு விடுப்பு வேண்டும்", 5L, 5L, true).ok, "rejects tool_call inside English-only schema");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Hello\",\"extra\":\"nope\"}", "hi", 5L, 5L, true).ok, "rejects extra key");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"a\",\"english_text\":\"b\"}", "hi", 5L, 5L, true).ok, "rejects duplicate key");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"Hello\"}{}", "hi", 5L, 5L, true).ok, "rejects multiple payloads");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "not json", "hi", 5L, 5L, true).ok, "rejects malformed JSON");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"எனக்கு நாளைக்கு விடுப்பு வேண்டும்\"}",
            "எனக்கு நாளைக்கு விடுப்பு வேண்டும்", 5L, 5L, true).ok, "rejects untranslated Tamil echo");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"I need விடுப்பு tomorrow.\"}",
            "எனக்கு நாளைக்கு விடுப்பு வேண்டும்", 5L, 5L, true).ok, "rejects leftover Tamil script");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"   \"}", "hi", 5L, 5L, true).ok, "rejects blank english_text");
        check(!LanguageOutputFlow.decodeEnglishResponse(
            "{\"english_text\":\"I need leave tomorrow.\"}",
            "எனக்கு நாளைக்கு விடுப்பு வேண்டும்", 6L, 5L, true).ok, "rejects stale token");

        // 6. Source validation: cancelled, low-confidence, empty, oversized, credential/OTP/banking
        check(!LanguageOutputFlow.validateSource("hello", 0.9f, true).ok, "rejects cancelled input");
        check(!LanguageOutputFlow.validateSource("hello", 0.2f, false).ok, "rejects low-confidence input");
        check(LanguageOutputFlow.validateSource("hello", -1f, false).ok, "accepts omitted confidence (-1)");
        check(!LanguageOutputFlow.validateSource("   ", 0.9f, false).ok, "rejects empty/blank source");
        check(!LanguageOutputFlow.validateSource("a".repeat(LanguageOutputFlow.MAX_SOURCE_CHARS + 1), 0.9f, false).ok,
            "rejects oversized source");
        check(!LanguageOutputFlow.validateSource("my api_key = 'sk-synthetic1234567890'", 0.9f, false).ok,
            "rejects API key in source");
        check(!LanguageOutputFlow.validateSource("-----BEGIN PRIVATE KEY-----\nabc", 0.9f, false).ok,
            "rejects PEM key in source");
        check(!LanguageOutputFlow.validateSource("my OTP is 482910 for HDFC Bank", 0.9f, false).ok,
            "rejects OTP/banking text in source");

        // 7. Provider failure / HTTP 401 / 429 / cancel / missing key / review text
        AiTransport err401 = (ep, ah, av, body, dl, c) -> { throw new IOException("Provider HTTP 401 — check key."); };
        LanguageOutputFlow.EnglishResult r401 = AiClient.askEnglishOnlyWithTransport(
            err401, true, "k", "gemini-3.1-flash-lite", "I am coming from Veppur", 1, 3L, 3L, new AtomicBoolean(false), 5000L);
        check(!r401.ok && r401.unavailable && r401.error.contains("401"), "HTTP 401 returns unavailable");

        AiTransport err429 = (ep, ah, av, body, dl, c) -> new AiTransport.HttpReply(429, "", false);
        LanguageOutputFlow.EnglishResult r429 = AiClient.askEnglishOnlyWithTransport(
            err429, false, "k", "gpt-4o-mini", "I am coming from Veppur", 1, 4L, 4L, new AtomicBoolean(false), 5000L);
        check(!r429.ok && r429.unavailable && r429.error.contains("429"), "HTTP 429 returns unavailable");

        LanguageOutputFlow.EnglishResult rCancel = AiClient.askEnglishOnlyWithTransport(
            okTransport, true, "k", "gemini-3.1-flash-lite", "I am coming from Veppur", 1, 5L, 5L, new AtomicBoolean(true), 5000L);
        check(!rCancel.ok && rCancel.error.toLowerCase().contains("cancel"), "cancelled request rejected");

        LanguageOutputFlow.EnglishResult rNoKey = AiClient.askEnglishOnlyWithTransport(
            okTransport, true, "", "gemini-3.1-flash-lite", "I am coming from Veppur", 1, 5L, 5L, new AtomicBoolean(false), 5000L);
        check(!rNoKey.ok && rNoKey.unavailable, "missing session key returns unavailable");

        String rev = LanguageOutputFlow.reviewMessage("Gemini API", "gemini-3.1-flash-lite", 0, "எனக்கு நாளைக்கு விடுப்பு வேண்டும்");
        check(rev.contains("Gemini API") && rev.contains("Tamil (ta-IN)") && rev.contains("NO tool_call") && rev.contains("எனக்கு நாளைக்கு விடுப்பு வேண்டும்"),
            "review dialog displays exact source, provider, and NO tool_call note");

        System.out.println("LanguageOutputFlowTest: " + checks + " checks passed (synthetic transport, NOT live AI)");
    }
}
