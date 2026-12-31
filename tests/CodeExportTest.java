package com.vijay.joyride;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;

public final class CodeExportTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }
    private static void rejects(String name, String source, String label) {
        try {
            CodeExport.prepare(name, source);
            throw new AssertionError("Expected rejection for: " + label);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    public static void main(String[] args) throws IOException {
        Path outDir = args.length > 0 ? Path.of(args[0]) : Files.createTempDirectory("buddy-code-export-test");
        Files.createDirectories(outDir);

        // 1. Multi-language valid examples including Tamil comments
        String[][] samples = {
            {"hello.py", "# தமிழ் கருத்து\nprint('hello')\n", "Python"},
            {"Main.java", "public class Main { public static void main(String[] a) {} }\n", "Java"},
            {"App.kt", "fun main() = println(\"Buddy\")\n", "Kotlin"},
            {"index.js", "console.log('buddy');\n", "JavaScript"},
            {"util.ts", "export const add = (a: number, b: number) => a + b;\n", "TypeScript"},
            {"main.c", "#include <stdio.h>\nint main(){return 0;}\n", "C"},
            {"main.cpp", "#include <iostream>\nint main(){std::cout<<1;}\n", "C++"},
            {"main.go", "package main\nfunc main(){}\n", "Go"},
            {"main.rs", "fn main() { println!(\"ok\"); }\n", "Rust"},
            {"run.sh", "#!/usr/bin/env bash\necho ok\n", "Shell"},
            {"page.html", "<!doctype html><title>Buddy</title>\n", "HTML"},
            {"style.css", "body { color: #17312c; }\n", "CSS"},
            {"data.json", "{\"ok\":true}\n", "JSON"},
            {"layout.xml", "<root/>\n", "XML"},
            {"config.yaml", "name: buddy\n", "YAML"},
            {"query.sql", "SELECT 1;\n", "SQL"},
            {"notes.md", "# Notes\nவணக்கம்\n", "Markdown"},
            {"sample.test.txt", "contact test@example.invalid phone 9876543210\n", "Plain text"}
        };
        for (String[] s : samples) {
            CodeExport.Plan plan = CodeExport.prepare(s[0], s[1]);
            check(plan.language().equals(s[2]), "lang " + s[0]);
            check(plan.fileName().equals(s[0]), "name " + s[0]);
            check(plan.sha256().length() == 64, "sha256 len " + s[0]);
        }

        // 2. Reject unsafe filenames, invalid extensions, secrets, blank, oversized, bad Unicode
        rejects(null, "print(1)", "null name");
        rejects("", "print(1)", "empty name");
        rejects("   ", "print(1)", "blank name");
        rejects("../evil.py", "print(1)", "traversal ..");
        rejects("sub/evil.py", "print(1)", "slash path");
        rejects("sub\\evil.py", "print(1)", "backslash path");
        rejects(".env", "FOO=BAR", "dotfile");
        rejects("bad.py.", "print(1)", "trailing dot");
        rejects("bad?.py", "print(1)", "illegal char ?");
        rejects("bad\n.py", "print(1)", "control char");
        rejects("a".repeat(78) + ".py", "print(1)", "too long name");
        rejects("noext", "print(1)", "no extension");
        rejects("app.apk", "bytes", "disallowed apk");
        rejects("run.exe", "bytes", "disallowed exe");
        rejects("lib.so", "bytes", "disallowed so");
        rejects("classes.dex", "bytes", "disallowed dex");
        rejects("empty.py", "", "empty source");
        rejects("blank.py", "   \n\t ", "whitespace source");
        rejects("secret1.py", "key = 'sk-synthetic1234567890'", "sk secret");
        rejects("secret2.py", "password = 'demo'", "password word");
        rejects("secret3.txt", "-----BEGIN RSA PRIVATE KEY-----\nabc", "private key header");
        rejects("badutf.py", "x = '\uD800'", "lone surrogate");
        rejects("huge.txt", "x".repeat(CodeExport.MAX_BYTES + 1), "oversized");

        // 3. Defensive copy check
        CodeExport.Plan ohmPlan = CodeExport.prepare("ohm_law_example.py", CodeExport.sampleOhmLawPython());
        byte[] copy1 = ohmPlan.copyBytes();
        copy1[0] = (byte) 'X';
        check(ohmPlan.copyBytes()[0] == (byte) '#', "defensive copy protected internal bytes");

        // 4. Write, independently re-read, and verify exported Ohm's law Python file
        Path ohmFile = outDir.resolve(ohmPlan.fileName());
        Files.write(ohmFile, ohmPlan.copyBytes());
        CodeExport.Verification ok = CodeExport.verifyFile(ohmPlan, ohmFile);
        check(ok.ok(), "ohm export verified");
        check(ok.displayName().equals("ohm_law_example.py"), "actual display name");
        check(ok.byteCount() == ohmPlan.byteLength(), "exact byte count");
        check(ok.sha256().equals(ohmPlan.sha256()), "exact sha256");

        // 5. Modified file fails verification
        byte[] tampered = ohmPlan.copyBytes();
        tampered[tampered.length - 1] ^= 0x01;
        Path tamperedFile = outDir.resolve("tampered.py");
        Files.write(tamperedFile, tampered);
        CodeExport.Verification badHash = CodeExport.verifyFile(ohmPlan, tamperedFile);
        check(!badHash.ok(), "tampered rejected");
        check(badHash.displayName().equals("tampered.py"), "reports actual renamed display name");

        // 6. Truncated file fails verification
        Path truncFile = outDir.resolve("truncated.py");
        Files.write(truncFile, Arrays.copyOf(ohmPlan.copyBytes(), ohmPlan.byteLength() - 5));
        check(!CodeExport.verifyFile(ohmPlan, truncFile).ok(), "truncated rejected");

        // 7. Missing file / null stream / oversized stream fail cleanly
        check(!CodeExport.verifyFile(ohmPlan, outDir.resolve("does_not_exist.py")).ok(), "missing rejected");
        check(!CodeExport.verifyStream(ohmPlan, null, "x.py").ok(), "null stream rejected");
        byte[] big = new byte[CodeExport.MAX_BYTES + 10];
        Arrays.fill(big, (byte) 'a');
        check(!CodeExport.verifyStream(ohmPlan, new ByteArrayInputStream(big), "big.py").ok(), "oversized stream rejected");

        // 8. Provider renaming still verifies actual content & reports actual name
        CodeExport.Verification renamed = CodeExport.verifyStream(
            ohmPlan,
            new ByteArrayInputStream(ohmPlan.copyBytes()),
            "ohm_law_example (1).py"
        );
        check(renamed.ok() && renamed.displayNameKnown() && renamed.displayName().equals("ohm_law_example (1).py"),
            "renamed provider display name");

        // 8b. Missing/blank provider display name reports "unknown", never requested plan.fileName()
        for (String missing : new String[]{null, "", "   "}) {
            CodeExport.Verification unk = CodeExport.verifyStream(
                ohmPlan,
                new ByteArrayInputStream(ohmPlan.copyBytes()),
                missing
            );
            check(unk.ok(), "content still verifies when name unknown");
            check(!unk.displayNameKnown(), "displayNameKnown=false when provider omitted name");
            check(unk.displayName().equals(CodeExport.Verification.UNKNOWN_DISPLAY_NAME),
                "displayName must be unknown, not requested name");
            check(!unk.displayName().equals(ohmPlan.fileName()), "never spoof requested filename");
        }

        // 9. Exact UTF-8 preservation for Tamil comments
        String tamilSrc = "# ஓம் விதி: V = I * R\nprint('வணக்கம்')\n";
        CodeExport.Plan tamilPlan = CodeExport.prepare("tamil_ohm.py", tamilSrc);
        Path tamilFile = outDir.resolve("tamil_ohm.py");
        Files.write(tamilFile, tamilPlan.copyBytes());
        CodeExport.Verification tv = CodeExport.verifyFile(tamilPlan, tamilFile);
        check(tv.ok() && Files.readString(tamilFile, StandardCharsets.UTF_8).equals(tamilSrc), "Tamil UTF-8 roundtrip");

        System.out.println("CodeExportTest: " + checks + " checks passed");
    }
}
