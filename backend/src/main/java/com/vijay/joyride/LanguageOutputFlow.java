package com.vijay.joyride;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pure-Java controller for mutually exclusive Buddy input/output modes:
 * COMMAND, DICTATE_SOURCE, and WRITE_PROPER_ENGLISH.
 *
 * Dictated and translated text is plain data ONLY and is NEVER passed to the
 * app-action or tool router. English-output mode uses a strict JSON schema
 * containing English text only (no tool_call, no shell, no external action).
 */
final class LanguageOutputFlow {
    enum Mode {
        COMMAND("Command"),
        DICTATE_SOURCE("Dictate source"),
        WRITE_PROPER_ENGLISH("Write proper English"),
        CODE_WORK("Code work");

        final String label;
        Mode(String label) { this.label = label; }
    }

    static final int MAX_SOURCE_CHARS = 4_000;
    static final int MAX_ENGLISH_CHARS = 4_000;
    static final int MAX_RESPONSE_CHARS = 12_288;
    static final float MIN_CONFIDENCE = 0.35f;

    private static final Set<String> ALLOWED_KEYS = Set.of("english_text", "source_detected", "notes");
    private static final Pattern QUOTED_PHRASE = Pattern.compile("[\"“'‘]([^\"”'’]{2,60})[\"”'’]");
    private static final Pattern NUMBER_TOKEN = Pattern.compile("\\b\\d+(?:[.,:/-]\\d+)*\\b");
    private static final Pattern ENGLISH_NEGATION = Pattern.compile(
        "\\b(?:no|not|never|none|nothing|neither|nor|without|cannot|can't|won't|don't|doesn't|didn't|isn't|aren't|wasn't|weren't|shouldn't|wouldn't|couldn't|unable|refuse|declined?|cancel(?:led|ed)?)\\b",
        Pattern.CASE_INSENSITIVE
    );
    private static final Pattern TANGLISH_NEGATION = Pattern.compile(
        "\\b(?:vendam|venam|venaam|illa|illai|ille|koodathu|koodadhu|mudiyathu|mudiyadhu|poga\\s*maatten|vara\\s*maatten|seiyya\\s*maatten)\\b",
        Pattern.CASE_INSENSITIVE
    );
    private static final String[] TAMIL_NEGATIONS = {
        "வேண்டாம்", "வேணாம்", "இல்லை", "இல்ல", "கூடாது", "முடியாது", "மாட்டேன்", "மாட்டோம்", "தவிர"
    };
    private static final String[] TELUGU_NEGATIONS = {
        "వద్దు", "కాదు", "లేదు", "లేరు", "కూడదు", "రాను", "చేయను"
    };

    static final class SourceValidation {
        final boolean ok;
        final String cleanedSource;
        final String error;

        private SourceValidation(boolean ok, String cleanedSource, String error) {
            this.ok = ok;
            this.cleanedSource = cleanedSource == null ? "" : cleanedSource;
            this.error = error == null ? "" : error;
        }

        static SourceValidation accept(String cleaned) { return new SourceValidation(true, cleaned, ""); }
        static SourceValidation reject(String error) { return new SourceValidation(false, "", error); }
    }

    static final class EnglishResult {
        final boolean ok;
        final String englishText;
        final String sourceDetected;
        final String notes;
        final String error;
        final boolean synthetic;
        final boolean unavailable;

        private EnglishResult(
            boolean ok,
            String englishText,
            String sourceDetected,
            String notes,
            String error,
            boolean synthetic,
            boolean unavailable
        ) {
            this.ok = ok;
            this.englishText = englishText == null ? "" : englishText;
            this.sourceDetected = sourceDetected == null ? "" : sourceDetected;
            this.notes = notes == null ? "" : notes;
            this.error = error == null ? "" : error;
            this.synthetic = synthetic;
            this.unavailable = unavailable;
        }

        static EnglishResult success(String englishText, String sourceDetected, String notes, boolean synthetic) {
            return new EnglishResult(true, englishText, sourceDetected, notes, "", synthetic, false);
        }

        static EnglishResult failure(String error, boolean synthetic, boolean unavailable) {
            return new EnglishResult(false, "", "", "", error, synthetic, unavailable);
        }
    }

    private LanguageOutputFlow() {}

    /** Tool/app dispatch is strictly restricted to COMMAND mode only. */
    static boolean allowsToolDispatch(Mode mode) {
        return mode == Mode.COMMAND;
    }

    static String sourceLocaleTag(int languageIndex) {
        return BuddyLanguage.recognize(languageIndex);
    }

    static String sourceLanguageName(int languageIndex) {
        return switch (BuddyLanguage.safe(languageIndex)) {
            case 1 -> "English";
            case 2 -> "Telugu (te-IN)";
            case 3 -> "Tanglish (mixed Tamil/English)";
            default -> "Tamil (ta-IN)";
        };
    }

    /**
     * Validate recognized/typed plain-data source text before display or
     * provider review. Rejects empty, oversized, low-confidence, cancelled,
     * and credential/private-key text.
     */
    static SourceValidation validateSource(String rawText, float confidence, boolean cancelled) {
        if (cancelled) {
            return SourceValidation.reject("Input cancelled. Nothing processed.");
        }
        if (confidence >= 0f && (Float.isNaN(confidence) || confidence < MIN_CONFIDENCE)) {
            return SourceValidation.reject("Low recognition confidence (" + confidence + "). Please repeat or type manually.");
        }
        String cleaned = rawText == null ? "" : rawText.trim();
        if (cleaned.isEmpty()) {
            return SourceValidation.reject("Source transcript is empty. Speak clearly or type manually.");
        }
        if (cleaned.length() > MAX_SOURCE_CHARS) {
            return SourceValidation.reject("Source text exceeds " + MAX_SOURCE_CHARS + " characters.");
        }
        if (PrivacyPolicy.credentials(cleaned) || cleaned.contains("PRIVATE KEY-----")) {
            return SourceValidation.reject("Source text appears to contain credentials or private keys. Blocked.");
        }
        if (AppSafety.sensitiveText(cleaned) || PaymentDraft.looksLikePayment(cleaned)) {
            return SourceValidation.reject("Financial, OTP, or credential text is excluded from language processing.");
        }
        return SourceValidation.accept(cleaned);
    }

    /** Raw dictation preserves exact provider bytes/characters; validation is not rewriting. */
    static SourceValidation validateRawTranscript(String raw,float confidence,boolean cancelled){
        if(!Float.isFinite(confidence))return SourceValidation.reject("Invalid recognition confidence. Try again.");
        if(raw!=null&&raw.length()>MAX_SOURCE_CHARS)return SourceValidation.reject("Source text exceeds "+MAX_SOURCE_CHARS+" characters.");
        SourceValidation checked=validateSource(raw,confidence,cancelled);
        return checked.ok?SourceValidation.accept(raw):checked;
    }

    /** Returns true when text contains Tamil or Telugu Unicode letters. */
    static boolean containsIndicScript(String text) {
        if (text == null) return false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if ((c >= '\u0B80' && c <= '\u0BFF') || (c >= '\u0C00' && c <= '\u0C7F')) {
                return true;
            }
        }
        return false;
    }

    static boolean containsNegation(String text) {
        if (text == null || text.isEmpty()) return false;
        if (ENGLISH_NEGATION.matcher(text).find()) return true;
        if (TANGLISH_NEGATION.matcher(text).find()) return true;
        for (String token : TAMIL_NEGATIONS) {
            if (text.contains(token)) return true;
        }
        for (String token : TELUGU_NEGATIONS) {
            if (text.contains(token)) return true;
        }
        return false;
    }

    private static List<String> extractQuoted(String text) {
        List<String> quoted = new ArrayList<>();
        Matcher m = QUOTED_PHRASE.matcher(text);
        while (m.find()) {
            String item = m.group(1).trim();
            if (!item.isEmpty()) quoted.add(item);
        }
        return quoted;
    }

    private static List<String> extractNumbers(String text) {
        List<String> nums = new ArrayList<>();
        Matcher m = NUMBER_TOKEN.matcher(text);
        while (m.find()) nums.add(m.group());
        return nums;
    }

    private static String stripQuoted(String text, List<String> quoted) {
        String out = text;
        for (String q : quoted) out = out.replace(q, "");
        return out;
    }

    /**
     * Strictly decode English-only provider response JSON:
     * {"english_text":"...","source_detected":"...","notes":"..."}
     * Rejects tool_call, unknown/extra/duplicate keys, multiple payloads,
     * untranslated Indic output, dropped quoted names, dropped numbers/dates,
     * and dropped negation.
     */
    static EnglishResult decodeEnglishResponse(
        String rawJson,
        String sourceText,
        long currentToken,
        long requestToken,
        boolean synthetic
    ) {
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return EnglishResult.failure("Stale translation response discarded.", synthetic, false);
        }
        Map<String, Object> root;
        try {
            root = StrictJsonParser.parseObject(rawJson, MAX_RESPONSE_CHARS, 2, ALLOWED_KEYS.size());
        } catch (StrictJsonParser.JsonException e) {
            return EnglishResult.failure("Malformed English-output JSON: " + e.getMessage(), synthetic, false);
        }
        for (String key : root.keySet()) {
            if (!ALLOWED_KEYS.contains(key)) {
                return EnglishResult.failure("Rejected disallowed field in English-output response: " + key, synthetic, false);
            }
        }
        Object engObj = root.get("english_text");
        if (!(engObj instanceof String)) {
            return EnglishResult.failure("Missing string 'english_text' field.", synthetic, false);
        }
        String english = ((String) engObj).trim();
        Object detectedObj = root.get("source_detected");
        String detected = detectedObj instanceof String ? ((String) detectedObj).trim() : "";
        Object notesObj = root.get("notes");
        String notes = notesObj instanceof String ? ((String) notesObj).trim() : "";
        if ((detectedObj != null && !(detectedObj instanceof String))
            || (notesObj != null && !(notesObj instanceof String))) {
            return EnglishResult.failure("Optional fields 'source_detected' and 'notes' must be strings.", synthetic, false);
        }
        return validateEnglishOutput(sourceText, english, detected, notes, synthetic);
    }

    /** Verify quality/preservation invariants on decoded English output. */
    static EnglishResult validateEnglishOutput(
        String sourceText,
        String englishText,
        String sourceDetected,
        String notes,
        boolean synthetic
    ) {
        String source = sourceText == null ? "" : sourceText.trim();
        String english = englishText == null ? "" : englishText.trim();
        if (english.isEmpty() || english.length() > MAX_ENGLISH_CHARS) {
            return EnglishResult.failure("English output is empty or exceeds " + MAX_ENGLISH_CHARS + " characters.", synthetic, true);
        }
        if (PrivacyPolicy.credentials(english) || english.contains("PRIVATE KEY-----")) {
            return EnglishResult.failure("Translated output appears to contain credentials. Blocked.", synthetic, false);
        }
        List<String> quoted = extractQuoted(source);
        // Reject untranslated Indic text outside explicitly quoted phrases.
        if (containsIndicScript(stripQuoted(english, quoted))) {
            return EnglishResult.failure("Translation unavailable or untranslated (source script remained). Edit manually.", synthetic, true);
        }
        if (containsIndicScript(source) && english.equalsIgnoreCase(source)) {
            return EnglishResult.failure("Output echoed source unchanged. Edit manually.", synthetic, true);
        }
        // Preserve explicitly quoted recipient/proper names verbatim.
        for (String q : quoted) {
            if (!english.contains(q)) {
                return EnglishResult.failure("Translation dropped quoted name \"" + q + "\". Edit manually.", synthetic, false);
            }
        }
        // Preserve exact numeric amounts/times/dates from source.
        for (String num : extractNumbers(source)) {
            if (!english.contains(num)) {
                return EnglishResult.failure("Translation dropped numeric value/date \"" + num + "\". Edit manually.", synthetic, false);
            }
        }
        // Preserve negation polarity between source and English output.
        if (containsNegation(source) && !ENGLISH_NEGATION.matcher(english).find()) {
            return EnglishResult.failure("Translation dropped negation from source. Edit manually.", synthetic, false);
        }
        return EnglishResult.success(english, sourceDetected, notes, synthetic);
    }

    /**
     * Exact prompt review text shown to the user before sending to a configured
     * online provider in WRITE_PROPER_ENGLISH mode.
     */
    static String reviewMessage(String providerLabel, String modelId, int sourceLanguageIndex, String sourceText) {
        return "Provider: " + providerLabel + " (" + modelId + ")\n"
            + "Source language: " + sourceLanguageName(sourceLanguageIndex) + "\n"
            + "Target: Proper grammatical English (text only — NO tool_call, NO app action, NO sending)\n\n"
            + "Source text to send:\n" + sourceText
            + "\n\nOnly this exact text is sent. Idle audio, screenshots, contacts, and prior history are never attached.";
    }

    /**
     * Deterministic offline fixture ONLY for explicit synthetic testing.
     * Returns unavailable=true for any text outside the documented fixtures so
     * a fixed snippet is never misrepresented as live AI translation.
     */
    static EnglishResult syntheticFixture(String rawSource) {
        SourceValidation v = validateSource(rawSource, 1.0f, false);
        if (!v.ok) {
            return EnglishResult.failure(v.error, true, false);
        }
        String src = v.cleanedSource;
        String norm = src.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim();
        if (src.equals("எனக்கு நாளைக்கு விடுப்பு வேண்டும்")) {
            return EnglishResult.success(
                "I need leave tomorrow.",
                "Tamil",
                "SYNTHETIC FIXTURE (not live AI)",
                true
            );
        }
        if (norm.equals("meetingக்கு 10 மணிக்கு வருவேன்")) {
            return EnglishResult.success(
                "I will attend the meeting at 10 o'clock.",
                "Tanglish",
                "SYNTHETIC FIXTURE (not live AI)",
                true
            );
        }
        if (norm.equals("i am coming from veppur")) {
            return EnglishResult.success(
                "I am from Veppur.",
                "English",
                "SYNTHETIC FIXTURE (not live AI)",
                true
            );
        }
        return EnglishResult.failure(
            "Translation unavailable offline (no live provider configured). Enter a session-only provider in Settings or edit the English text manually.",
            true,
            true
        );
    }

    /** Wraps synthetic fixture output in a strict English-only JSON payload. */
    static String toJsonPayload(String englishText, String sourceDetected, String notes) {
        return "{\"english_text\":" + StrictJsonParser.quote(englishText)
            + ",\"source_detected\":" + StrictJsonParser.quote(sourceDetected == null ? "" : sourceDetected)
            + ",\"notes\":" + StrictJsonParser.quote(notes == null ? "" : notes) + "}";
    }
}
