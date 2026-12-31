package com.vijay.joyride;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;

public final class CodeOutputFlowTest {
    private static int checks;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) throws IOException {
        Path outDir = args.length > 0 ? Path.of(args[0]) : Files.createTempDirectory("buddy-code-output-v7");
        Files.createDirectories(outDir);

        // 1. Mode separation: CODE_WORK never dispatches Android tools
        check(!LanguageOutputFlow.allowsToolDispatch(LanguageOutputFlow.Mode.CODE_WORK), "CODE_WORK blocks tool dispatch");
        check(LanguageOutputFlow.allowsToolDispatch(LanguageOutputFlow.Mode.COMMAND), "COMMAND alone allows dispatch");
        check(CodeExport.isSupportedExtension("cs") && "C#".equals(CodeExport.languageLabelForExtension("cs")),
            "C# extension supported in CodeExport");

        // 2. Multi-language independent synthetic fixtures exported & verified by read-back
        String[][] fixtures = {
            {"Python", "ohm_law.py"},
            {"Java", "OhmLaw.java"},
            {"JavaScript", "ohm_law.js"},
            {"C", "ohm_law.c"},
            {"C++", "ohm_law.cpp"},
            {"Go", "ohm_law.go"},
            {"Rust", "ohm_law.rs"},
            {"C#", "OhmLaw.cs"},
            {"Kotlin", "OhmLaw.kt"},
            {"SQL", "ohm_law.sql"},
            {"Shell", "ohm_law.sh"},
            {"HTML", "ohm_law.html"},
            {"CSS", "ohm_law.css"}
        };
        for (String[] f : fixtures) {
            CodeOutputFlow.CodeResult r = CodeOutputFlow.syntheticFixture("Write Ohm law calculator", f[0]);
            check(r.ok && r.synthetic && r.filename.equals(f[1]) && r.language.equals(f[0]),
                "fixture ok: " + f[0]);
            Path file = outDir.resolve(r.plan.fileName());
            Files.write(file, r.plan.copyBytes());
            CodeExport.Verification v = CodeExport.verifyFile(r.plan, file);
            check(v.ok() && v.displayName().equals(f[1]) && v.byteCount() == r.plan.byteLength()
                && v.sha256().equals(r.plan.sha256()), "read-back verified: " + f[1]);
        }

        // 3. Unknown prompt returns honest unavailable (never fakes live generation)
        CodeOutputFlow.CodeResult unk = CodeOutputFlow.syntheticFixture("Write a distributed Raft consensus engine", "Rust");
        check(!unk.ok && unk.unavailable && unk.synthetic && unk.error.toLowerCase().contains("not configured"),
            "non-fixture returns honest unavailable");

        // 4. Round-trip through AiClient.askCodeOnlyWithTransport (Gemini + OpenAI synthetic envelopes)
        CodeOutputFlow.CodeResult pyFx = CodeOutputFlow.syntheticFixture("Write Ohm law", "Python");
        String pyJson = CodeOutputFlow.toJsonPayload(pyFx.filename, pyFx.language, pyFx.source, pyFx.explanation);
        CodeOutputFlow.CodeResult gemRes = AiClient.askCodeOnlyWithTransport(
            AiClient.syntheticFixtureTransport(true, pyJson), true,
            "session-key-test", "gemini-3.1-flash-lite", "Write Ohm law", "Python",
            1L, 1L, new AtomicBoolean(false), 5000L);
        check(gemRes.ok && gemRes.synthetic && gemRes.filename.equals("ohm_law.py"),
            "Gemini synthetic transport code round-trip");

        CodeOutputFlow.CodeResult cppFx = CodeOutputFlow.syntheticFixture("Write Ohm law", "C++");
        String cppJson = CodeOutputFlow.toJsonPayload(cppFx.filename, cppFx.language, cppFx.source, cppFx.explanation);
        CodeOutputFlow.CodeResult oaiRes = AiClient.askCodeOnlyWithTransport(
            AiClient.syntheticFixtureTransport(false, cppJson), false,
            "session-key-test", "gpt-4o-mini", "Write Ohm law", "C++",
            2L, 2L, new AtomicBoolean(false), 5000L);
        check(oaiRes.ok && oaiRes.synthetic && oaiRes.filename.equals("ohm_law.cpp"),
            "OpenAI synthetic transport code round-trip");

        // 5. Reject tool_call, extra/duplicate keys, multiple payloads, malformed JSON, non-string fields
        check(!CodeOutputFlow.decodeCodeResponse(
            "{\"filename\":\"a.py\",\"language\":\"Python\",\"source\":\"print(1)\",\"explanation\":\"ok\",\"tool_call\":{\"id\":\"c1\",\"tool\":\"OPEN_APP\",\"arg\":\"YouTube\"}}",
            1L, 1L, true, null).ok, "rejects tool_call in code schema");
        check(!CodeOutputFlow.decodeCodeResponse(
            "{\"filename\":\"a.py\",\"language\":\"Python\",\"source\":\"print(1)\",\"explanation\":\"ok\",\"extra\":\"bad\"}",
            1L, 1L, true, null).ok, "rejects extra field");
        check(!CodeOutputFlow.decodeCodeResponse(
            "{\"filename\":\"a.py\",\"filename\":\"b.py\",\"language\":\"Python\",\"source\":\"print(1)\",\"explanation\":\"ok\"}",
            1L, 1L, true, null).ok, "rejects duplicate key");
        check(!CodeOutputFlow.decodeCodeResponse(
            "{\"filename\":\"a.py\",\"language\":\"Python\",\"source\":\"print(1)\",\"explanation\":\"ok\"}{}",
            1L, 1L, true, null).ok, "rejects multiple payloads");
        check(!CodeOutputFlow.decodeCodeResponse("not json", 1L, 1L, true, null).ok, "rejects malformed JSON");
        check(!CodeOutputFlow.decodeCodeResponse(
            "{\"filename\":\"a.py\",\"language\":\"Python\",\"source\":123,\"explanation\":\"ok\"}",
            1L, 1L, true, null).ok, "rejects non-string source");

        // 6. Reject traversal, unsupported extensions, language/ext mismatch, secrets, oversized explanation
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("../evil.py", "Python", "print(1)", "ok"), 1L, 1L, true, null).ok,
            "rejects path traversal");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("sub/evil.py", "Python", "print(1)", "ok"), 1L, 1L, true, null).ok,
            "rejects slash path");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("app.apk", "Python", "print(1)", "ok"), 1L, 1L, true, null).ok,
            "rejects .apk");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("run.exe", "C", "int main(){return 0;}", "ok"), 1L, 1L, true, null).ok,
            "rejects .exe");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("Main.java", "Python", "print(1)", "ok"), 1L, 1L, true, null).ok,
            "rejects Python/.java mismatch");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("ohm.py", "Java", "class A{}", "ok"), 1L, 1L, true, null).ok,
            "rejects Java/.py mismatch");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("sec.py", "Python", "api_key = 'sk-synthetic1234567890'", "ok"), 1L, 1L, true, null).ok,
            "rejects secret in source");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("key.txt", "Plain text", "-----BEGIN PRIVATE KEY-----\nabc", "ok"), 1L, 1L, true, null).ok,
            "rejects PEM private key in source");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("ok.py", "Python", "print(1)", "api_key = 'sk-synthetic1234567890'"), 1L, 1L, true, null).ok,
            "rejects secret in explanation");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("ok.py", "Python", "print(1)", "x".repeat(CodeOutputFlow.MAX_EXPLANATION_CHARS + 1)), 1L, 1L, true, null).ok,
            "rejects oversized explanation");
        check(!CodeOutputFlow.decodeCodeResponse(
            CodeOutputFlow.toJsonPayload("ok.py", "Python", "print(1)", "ok"), 2L, 1L, true, null).ok,
            "rejects stale token");

        // 7. Request validation & review dialog
        check(!CodeOutputFlow.validateRequest("hello", 0.9f, true).ok, "rejects cancelled request");
        check(!CodeOutputFlow.validateRequest("hello", 0.2f, false).ok, "rejects low-confidence request");
        check(!CodeOutputFlow.validateRequest("my OTP is 123456 HDFC Bank", 0.9f, false).ok, "rejects banking/OTP request");
        String rev = CodeOutputFlow.reviewMessage("Gemini API", "gemini-3.1-flash-lite", "Java", "Write Ohm law");
        check(rev.contains("CODE_WORK") && rev.contains("Java") && rev.contains("NO tool_call") && rev.contains("Write Ohm law"),
            "review dialog displays exact request, language, and NO tool_call note");

        System.out.println("CodeOutputFlowTest: " + checks + " checks passed (synthetic transport, NOT live AI)");
    }
}
