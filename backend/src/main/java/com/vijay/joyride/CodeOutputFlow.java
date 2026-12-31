package com.vijay.joyride;

import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure-Java controller for Buddy's explicit CODE_WORK mode.
 * Validates user requests as plain data (never routed to Android tools),
 * strictly decodes {"filename","language","source","explanation"} JSON with NO
 * tool_call, rejects traversal/unsupported extensions/mismatched language/
 * secrets/oversized outputs, and delegates file validation to CodeExport.
 */
final class CodeOutputFlow {
    static final int MAX_REQUEST_CHARS = 4_000;
    static final int MAX_RESPONSE_CHARS = 160_000;
    static final int MAX_EXPLANATION_CHARS = 2_000;
    private static final Set<String> ALLOWED_KEYS = Set.of("filename", "language", "source", "explanation");

    static final class CodeResult {
        final boolean ok;
        final CodeExport.Plan plan;
        final String filename;
        final String language;
        final String source;
        final String explanation;
        final String error;
        final ProviderRecovery.RecoveryDecision recovery;
        final boolean synthetic;
        final boolean unavailable;

        private CodeResult(
            boolean ok,
            CodeExport.Plan plan,
            String filename,
            String language,
            String source,
            String explanation,
            String error,
            ProviderRecovery.RecoveryDecision recovery,
            boolean synthetic,
            boolean unavailable
        ) {
            this.ok = ok;
            this.plan = plan;
            this.filename = filename == null ? "" : filename;
            this.language = language == null ? "" : language;
            this.source = source == null ? "" : source;
            this.explanation = explanation == null ? "" : explanation;
            this.error = error == null ? "" : error;
            this.recovery = recovery == null
                ? new ProviderRecovery.RecoveryDecision(ok ? ProviderRecovery.ErrorCategory.NONE : ProviderRecovery.ErrorCategory.UNAVAILABLE, this.error, false, 0, 0L)
                : recovery;
            this.synthetic = synthetic;
            this.unavailable = unavailable;
        }

        static CodeResult success(CodeExport.Plan plan, String explanation, boolean synthetic) {
            return new CodeResult(
                true, plan, plan.fileName(), plan.language(), plan.sourceText(),
                explanation, "",
                new ProviderRecovery.RecoveryDecision(ProviderRecovery.ErrorCategory.NONE, "OK", false, 0, 0L),
                synthetic, false
            );
        }

        static CodeResult failure(String error, ProviderRecovery.RecoveryDecision recovery, boolean synthetic, boolean unavailable) {
            return new CodeResult(false, null, "", "", "", "", error, recovery, synthetic, unavailable);
        }
    }

    private CodeOutputFlow() {}

    static LanguageOutputFlow.SourceValidation validateRequest(String rawRequest, float confidence, boolean cancelled) {
        return LanguageOutputFlow.validateSource(rawRequest, confidence, cancelled);
    }

    /** Normalize common user/model language labels to CodeExport's canonical labels. */
    static String canonicalLanguage(String raw) {
        if (raw == null) return "";
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        return switch (norm) {
            case "py", "python", "python3" -> "Python";
            case "java" -> "Java";
            case "kt", "kotlin" -> "Kotlin";
            case "js", "javascript", "node", "nodejs", "mjs" -> "JavaScript";
            case "javascript (esm)" -> "JavaScript (ESM)";
            case "jsx", "javascript (jsx)" -> "JavaScript (JSX)";
            case "ts", "typescript" -> "TypeScript";
            case "tsx", "typescript (tsx)" -> "TypeScript (TSX)";
            case "c" -> "C";
            case "h", "c/c++ header" -> "C/C++ Header";
            case "cpp", "c++", "cc", "cxx" -> "C++";
            case "hpp", "c++ header" -> "C++ Header";
            case "cs", "c#", "csharp", "dotnet" -> "C#";
            case "go", "golang" -> "Go";
            case "rs", "rust" -> "Rust";
            case "sh", "bash", "shell" -> "Shell";
            case "html", "htm" -> "HTML";
            case "css" -> "CSS";
            case "json" -> "JSON";
            case "xml" -> "XML";
            case "yaml", "yml" -> "YAML";
            case "sql" -> "SQL";
            case "md", "markdown" -> "Markdown";
            case "txt", "text", "plain text" -> "Plain text";
            default -> "";
        };
    }

    static boolean languageMatchesExtension(String canonicalLang, String ext) {
        if (canonicalLang == null || canonicalLang.isEmpty() || ext == null) return false;
        String extLang = CodeExport.languageLabelForExtension(ext);
        if (extLang == null) return false;
        if (extLang.equalsIgnoreCase(canonicalLang)) return true;
        // Allow JavaScript/TypeScript family aliases cleanly.
        if (canonicalLang.equals("JavaScript") && (ext.equalsIgnoreCase("js") || ext.equalsIgnoreCase("mjs") || ext.equalsIgnoreCase("jsx"))) return true;
        if (canonicalLang.equals("TypeScript") && (ext.equalsIgnoreCase("ts") || ext.equalsIgnoreCase("tsx"))) return true;
        return false;
    }

    static String reviewMessage(String providerLabel, String modelId, String targetLanguage, String requestText) {
        return "Provider: " + providerLabel + " (" + modelId + ")\n"
            + "Mode: CODE_WORK • Target language: " + targetLanguage + "\n"
            + "Schema: filename, language, source, explanation ONLY\n"
            + "(NO tool_call, NO shell, NO auto-execution, NO repo writes)\n\n"
            + "Request to send:\n" + requestText
            + "\n\nOnly this exact request is sent. Screenshots, files, contacts, and prior history are never attached.";
    }

    /**
     * Strictly decode {"filename","language","source","explanation"} JSON.
     * Rejects tool_call, unknown/extra/duplicate fields, multiple payloads,
     * traversal/unsupported extension, language mismatch, secrets, and oversized inputs.
     */
    static CodeResult decodeCodeResponse(
        String rawJson,
        long currentToken,
        long requestToken,
        boolean synthetic,
        String secretKey
    ) {
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return CodeResult.failure(
                "Stale code response discarded.",
                ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.STALE, "Stale code response discarded.", secretKey),
                synthetic, false
            );
        }
        Map<String, Object> root;
        try {
            root = StrictJsonParser.parseObject(rawJson, MAX_RESPONSE_CHARS, 2, ALLOWED_KEYS.size());
        } catch (StrictJsonParser.JsonException e) {
            String msg = ProviderRecovery.sanitize("Malformed code-output JSON: " + e.getMessage(), secretKey);
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.MALFORMED, msg, secretKey),
                synthetic, false
            );
        }
        if (root.size() != ALLOWED_KEYS.size() || !root.keySet().equals(ALLOWED_KEYS)) {
            String msg = "Code response must contain exact keys: filename, language, source, explanation (no tool_call or extra fields).";
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.MALFORMED, msg, secretKey),
                synthetic, false
            );
        }
        Object fnObj = root.get("filename");
        Object langObj = root.get("language");
        Object srcObj = root.get("source");
        Object expObj = root.get("explanation");
        if (!(fnObj instanceof String) || !(langObj instanceof String)
            || !(srcObj instanceof String) || !(expObj instanceof String)) {
            String msg = "Code response fields filename, language, source, explanation must be strings.";
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.MALFORMED, msg, secretKey),
                synthetic, false
            );
        }

        String filename = ((String) fnObj).trim();
        String declaredLang = canonicalLanguage((String) langObj);
        String source = (String) srcObj;
        String explanation = ((String) expObj).trim();

        if (declaredLang.isEmpty()) {
            String msg = "Unsupported or unrecognized language: " + ((String) langObj).trim();
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.MALFORMED, msg, secretKey),
                synthetic, false
            );
        }
        if (explanation.length() > MAX_EXPLANATION_CHARS) {
            String msg = "Code explanation exceeds " + MAX_EXPLANATION_CHARS + " characters.";
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.OVERSIZED, msg, secretKey),
                synthetic, false
            );
        }
        if (PrivacyPolicy.credentials(explanation) || explanation.contains("PRIVATE KEY-----")) {
            String msg = "Explanation appears to contain credentials. Blocked.";
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.SAFETY_BLOCKED, msg, secretKey),
                synthetic, false
            );
        }

        CodeExport.Plan plan;
        try {
            plan = CodeExport.prepare(filename, source);
        } catch (IllegalArgumentException e) {
            String msg = ProviderRecovery.sanitize("Rejected code export payload: " + e.getMessage(), secretKey);
            ProviderRecovery.ErrorCategory cat = msg.toLowerCase(Locale.ROOT).contains("credential")
                || msg.toLowerCase(Locale.ROOT).contains("private key")
                ? ProviderRecovery.ErrorCategory.SAFETY_BLOCKED
                : ProviderRecovery.ErrorCategory.MALFORMED;
            return CodeResult.failure(msg, ProviderRecovery.nonRetryable(cat, msg, secretKey), synthetic, false);
        }
        if (!languageMatchesExtension(declaredLang, plan.extension())) {
            String msg = "Language/extension mismatch: declared " + declaredLang + " but filename is ." + plan.extension();
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.MALFORMED, msg, secretKey),
                synthetic, false
            );
        }
        return CodeResult.success(plan, explanation, synthetic);
    }

    static String toJsonPayload(String filename, String language, String source, String explanation) {
        return "{\"filename\":" + StrictJsonParser.quote(filename)
            + ",\"language\":" + StrictJsonParser.quote(language)
            + ",\"source\":" + StrictJsonParser.quote(source)
            + ",\"explanation\":" + StrictJsonParser.quote(explanation == null ? "" : explanation) + "}";
    }

    /**
     * Independent authored multi-language Ohm's law synthetic fixtures (V = I * R).
     * Strictly labeled synthetic; returns honest unavailable for non-fixture prompts.
     */
    static CodeResult syntheticFixture(String rawRequest, String targetLanguage) {
        LanguageOutputFlow.SourceValidation sv = validateRequest(rawRequest, 1.0f, false);
        if (!sv.ok) {
            return CodeResult.failure(
                sv.error, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.SAFETY_BLOCKED, sv.error, null),
                true, false
            );
        }
        String low = sv.cleanedSource.toLowerCase(Locale.ROOT);
        if (!low.contains("ohm")) {
            String msg = "Live code-generation provider not configured. Enter a session-only provider in Settings, or write/edit code manually.";
            return CodeResult.failure(
                msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.UNAVAILABLE, msg, null),
                true, true
            );
        }
        String lang = canonicalLanguage(targetLanguage);
        if (lang.isEmpty()) lang = "Python";
        String fn;
        String src;
        String exp = "SYNTHETIC FIXTURE (not live AI): Ohm's law V = I * R for (2 A, 12 ohm -> 24 V) and (0 A, 12 ohm -> 0 V).";
        switch (lang) {
            case "Python" -> {
                fn = "ohm_law.py";
                src = CodeExport.sampleOhmLawPython();
            }
            case "Java" -> {
                fn = "OhmLaw.java";
                src = "// Built-in Buddy example (Ohm's law) - ஓம் விதி\n"
                    + "public class OhmLaw {\n"
                    + "    public static int voltage(int currentAmp, int resistanceOhm) {\n"
                    + "        if (resistanceOhm < 0) throw new IllegalArgumentException(\"Resistance cannot be negative\");\n"
                    + "        return currentAmp * resistanceOhm;\n"
                    + "    }\n"
                    + "    public static void main(String[] args) {\n"
                    + "        System.out.println(\"2 A x 12 ohm = \" + voltage(2, 12) + \" V\");\n"
                    + "        System.out.println(\"0 A x 12 ohm = \" + voltage(0, 12) + \" V\");\n"
                    + "    }\n"
                    + "}\n";
            }
            case "JavaScript" -> {
                fn = "ohm_law.js";
                src = "// Built-in Buddy example (Ohm's law) - ஓம் விதி\n"
                    + "function voltage(currentAmp, resistanceOhm) {\n"
                    + "  if (resistanceOhm < 0) throw new Error('Resistance cannot be negative');\n"
                    + "  return currentAmp * resistanceOhm;\n"
                    + "}\n"
                    + "console.log(`2 A x 12 ohm = ${voltage(2, 12)} V`);\n"
                    + "console.log(`0 A x 12 ohm = ${voltage(0, 12)} V`);\n";
            }
            case "C" -> {
                fn = "ohm_law.c";
                src = "/* Built-in Buddy example (Ohm's law) */\n"
                    + "#include <stdio.h>\n"
                    + "int voltage(int current_amp, int resistance_ohm) {\n"
                    + "    return resistance_ohm < 0 ? -1 : current_amp * resistance_ohm;\n"
                    + "}\n"
                    + "int main(void) {\n"
                    + "    printf(\"2 A x 12 ohm = %d V\\n\", voltage(2, 12));\n"
                    + "    printf(\"0 A x 12 ohm = %d V\\n\", voltage(0, 12));\n"
                    + "    return 0;\n"
                    + "}\n";
            }
            case "C++" -> {
                fn = "ohm_law.cpp";
                src = "// Built-in Buddy example (Ohm's law)\n"
                    + "#include <iostream>\n"
                    + "#include <stdexcept>\n"
                    + "int voltage(int current_amp, int resistance_ohm) {\n"
                    + "    if (resistance_ohm < 0) throw std::invalid_argument(\"Resistance cannot be negative\");\n"
                    + "    return current_amp * resistance_ohm;\n"
                    + "}\n"
                    + "int main() {\n"
                    + "    std::cout << \"2 A x 12 ohm = \" << voltage(2, 12) << \" V\\n\";\n"
                    + "    std::cout << \"0 A x 12 ohm = \" << voltage(0, 12) << \" V\\n\";\n"
                    + "    return 0;\n"
                    + "}\n";
            }
            case "Go" -> {
                fn = "ohm_law.go";
                src = "// Built-in Buddy example (Ohm's law)\n"
                    + "package main\n"
                    + "import \"fmt\"\n"
                    + "func voltage(currentAmp, resistanceOhm int) int {\n"
                    + "    return currentAmp * resistanceOhm\n"
                    + "}\n"
                    + "func main() {\n"
                    + "    fmt.Printf(\"2 A x 12 ohm = %d V\\n\", voltage(2, 12))\n"
                    + "    fmt.Printf(\"0 A x 12 ohm = %d V\\n\", voltage(0, 12))\n"
                    + "}\n";
            }
            case "Rust" -> {
                fn = "ohm_law.rs";
                src = "// Built-in Buddy example (Ohm's law)\n"
                    + "fn voltage(current_amp: i32, resistance_ohm: i32) -> i32 {\n"
                    + "    assert!(resistance_ohm >= 0);\n"
                    + "    current_amp * resistance_ohm\n"
                    + "}\n"
                    + "fn main() {\n"
                    + "    println!(\"2 A x 12 ohm = {} V\", voltage(2, 12));\n"
                    + "    println!(\"0 A x 12 ohm = {} V\", voltage(0, 12));\n"
                    + "}\n";
            }
            case "C#" -> {
                fn = "OhmLaw.cs";
                src = "// Built-in Buddy example (Ohm's law)\n"
                    + "using System;\n"
                    + "class OhmLaw {\n"
                    + "    static int Voltage(int currentAmp, int resistanceOhm) => currentAmp * resistanceOhm;\n"
                    + "    static void Main() {\n"
                    + "        Console.WriteLine($\"2 A x 12 ohm = {Voltage(2, 12)} V\");\n"
                    + "        Console.WriteLine($\"0 A x 12 ohm = {Voltage(0, 12)} V\");\n"
                    + "    }\n"
                    + "}\n";
            }
            case "Kotlin" -> {
                fn = "OhmLaw.kt";
                src = "// Built-in Buddy example (Ohm's law)\n"
                    + "fun voltage(currentAmp: Int, resistanceOhm: Int): Int = currentAmp * resistanceOhm\n"
                    + "fun main() {\n"
                    + "    println(\"2 A x 12 ohm = ${voltage(2, 12)} V\")\n"
                    + "    println(\"0 A x 12 ohm = ${voltage(0, 12)} V\")\n"
                    + "}\n";
            }
            case "SQL" -> {
                fn = "ohm_law.sql";
                src = "-- Built-in Buddy example (Ohm's law)\n"
                    + "SELECT 2 AS current_amp, 12 AS resistance_ohm, 2 * 12 AS voltage_v\n"
                    + "UNION ALL\n"
                    + "SELECT 0, 12, 0 * 12;\n";
            }
            case "Shell" -> {
                fn = "ohm_law.sh";
                src = "#!/usr/bin/env bash\n"
                    + "# Built-in Buddy example (Ohm's law)\n"
                    + "echo \"2 A x 12 ohm = $((2 * 12)) V\"\n"
                    + "echo \"0 A x 12 ohm = $((0 * 12)) V\"\n";
            }
            case "HTML" -> {
                fn = "ohm_law.html";
                src = "<!doctype html>\n<html lang=\"en\"><meta charset=\"utf-8\"><title>Ohm's Law</title>\n"
                    + "<body><p>2 A x 12 ohm = 24 V</p><p>0 A x 12 ohm = 0 V</p></body></html>\n";
            }
            case "CSS" -> {
                fn = "ohm_law.css";
                src = "/* Built-in Buddy example stylesheet */\n"
                    + "body { font-family: sans-serif; color: #17312c; background: #f3f7f5; }\n";
            }
            default -> {
                String msg = "No built-in synthetic fixture for " + lang + ". Configure a session-only provider or edit manually.";
                return CodeResult.failure(
                    msg, ProviderRecovery.nonRetryable(ProviderRecovery.ErrorCategory.UNAVAILABLE, msg, null),
                    true, true
                );
            }
        }
        String json = toJsonPayload(fn, lang, src, exp);
        return decodeCodeResponse(json, 1L, 1L, true, null);
    }
}
