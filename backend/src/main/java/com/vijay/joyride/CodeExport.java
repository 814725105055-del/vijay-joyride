package com.vijay.joyride;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Deterministic multi-language code export helper with strict filename/content
 * validation, defensive byte-array copying, and independent read-back verification.
 * Does not execute code, call networks, or request broad storage permissions.
 */
final class CodeExport {
    static final int MAX_BYTES = 256 * 1024;
    static final int MAX_FILENAME_LENGTH = 80;

    private static final Pattern ILLEGAL_CHARS = Pattern.compile("[\\p{Cntrl}:*?\"<>|]");
    private static final Pattern PRIVATE_KEY_HEADER = Pattern.compile("-----BEGIN [A-Z0-9 ]*PRIVATE KEY-----");

    private static final class LangInfo {
        final String mimeType;
        final String label;
        LangInfo(String mimeType, String label) {
            this.mimeType = mimeType;
            this.label = label;
        }
    }

    private static final Map<String, LangInfo> EXTENSIONS;
    static {
        Map<String, LangInfo> m = new LinkedHashMap<>();
        m.put("py", new LangInfo("text/x-python", "Python"));
        m.put("java", new LangInfo("text/x-java-source", "Java"));
        m.put("kt", new LangInfo("text/plain", "Kotlin"));
        m.put("js", new LangInfo("text/javascript", "JavaScript"));
        m.put("mjs", new LangInfo("text/javascript", "JavaScript (ESM)"));
        m.put("jsx", new LangInfo("text/plain", "JavaScript (JSX)"));
        m.put("ts", new LangInfo("text/plain", "TypeScript"));
        m.put("tsx", new LangInfo("text/plain", "TypeScript (TSX)"));
        m.put("c", new LangInfo("text/x-csrc", "C"));
        m.put("h", new LangInfo("text/x-chdr", "C/C++ Header"));
        m.put("cpp", new LangInfo("text/x-c++src", "C++"));
        m.put("hpp", new LangInfo("text/x-c++hdr", "C++ Header"));
        m.put("cs", new LangInfo("text/plain", "C#"));
        m.put("go", new LangInfo("text/plain", "Go"));
        m.put("rs", new LangInfo("text/plain", "Rust"));
        m.put("sh", new LangInfo("text/x-sh", "Shell"));
        m.put("html", new LangInfo("text/html", "HTML"));
        m.put("css", new LangInfo("text/css", "CSS"));
        m.put("json", new LangInfo("application/json", "JSON"));
        m.put("xml", new LangInfo("application/xml", "XML"));
        m.put("yaml", new LangInfo("text/plain", "YAML"));
        m.put("yml", new LangInfo("text/plain", "YAML"));
        m.put("sql", new LangInfo("text/plain", "SQL"));
        m.put("md", new LangInfo("text/markdown", "Markdown"));
        m.put("txt", new LangInfo("text/plain", "Plain text"));
        EXTENSIONS = Collections.unmodifiableMap(m);
    }

    /** Immutable export plan. Internal UTF-8 buffer is defensively copied on access. */
    static final class Plan {
        private final String fileName;
        private final String extension;
        private final String language;
        private final String mimeType;
        private final byte[] utf8Bytes;
        private final String sha256;

        private Plan(String fileName, String extension, String language, String mimeType, byte[] bytes, String sha256) {
            this.fileName = fileName;
            this.extension = extension;
            this.language = language;
            this.mimeType = mimeType;
            this.utf8Bytes = bytes.clone();
            this.sha256 = sha256;
        }

        String fileName() { return fileName; }
        String extension() { return extension; }
        String language() { return language; }
        String mimeType() { return mimeType; }
        int byteLength() { return utf8Bytes.length; }
        String sha256() { return sha256; }
        byte[] copyBytes() { return utf8Bytes.clone(); }
        String sourceText() { return new String(utf8Bytes, StandardCharsets.UTF_8); }
    }

    /** Immutable result of independently re-reading and verifying an exported file. */
    static final class Verification {
        static final String UNKNOWN_DISPLAY_NAME = "unknown";
        private final boolean ok;
        private final String displayName;
        private final boolean displayNameKnown;
        private final int byteCount;
        private final String sha256;
        private final String reason;

        Verification(boolean ok, String displayName, int byteCount, String sha256, String reason) {
            this(ok, displayName, displayName != null && !displayName.trim().isEmpty(), byteCount, sha256, reason);
        }

        Verification(boolean ok, String displayName, boolean displayNameKnown, int byteCount, String sha256, String reason) {
            this.ok = ok;
            boolean known = displayNameKnown && displayName != null && !displayName.trim().isEmpty();
            this.displayNameKnown = known;
            this.displayName = known ? displayName.trim() : UNKNOWN_DISPLAY_NAME;
            this.byteCount = byteCount;
            this.sha256 = sha256 == null ? "" : sha256;
            this.reason = reason == null ? "" : reason;
        }

        boolean ok() { return ok; }
        String displayName() { return displayName; }
        boolean displayNameKnown() { return displayNameKnown; }
        int byteCount() { return byteCount; }
        String sha256() { return sha256; }
        String reason() { return reason; }
    }

    private CodeExport() {}

    static boolean isSupportedExtension(String ext) {
        return ext != null && EXTENSIONS.containsKey(ext.toLowerCase(Locale.ROOT));
    }

    static String[] supportedExtensions() {
        return EXTENSIONS.keySet().toArray(new String[0]);
    }

    static String languageLabelForExtension(String ext) {
        if (ext == null) return null;
        LangInfo info = EXTENSIONS.get(ext.toLowerCase(Locale.ROOT).trim());
        return info == null ? null : info.label;
    }

    static String[] supportedLanguageLabels() {
        java.util.LinkedHashSet<String> labels = new java.util.LinkedHashSet<>();
        for (LangInfo info : EXTENSIONS.values()) labels.add(info.label);
        return labels.toArray(new String[0]);
    }

    static String defaultExtensionForLanguage(String label) {
        if (label == null) return "txt";
        for (Map.Entry<String, LangInfo> e : EXTENSIONS.entrySet()) {
            if (e.getValue().label.equalsIgnoreCase(label.trim())) return e.getKey();
        }
        return "txt";
    }

    /** Validate filename and source without writing anything to disk. */
    static Plan prepare(String rawName, String source) {
        if (rawName == null || rawName.trim().isEmpty()) {
            throw new IllegalArgumentException("Enter a filename with a supported extension.");
        }
        if (source == null || source.trim().isEmpty()) {
            throw new IllegalArgumentException("Source content cannot be blank.");
        }
        String name = rawName.trim();
        if (name.length() > MAX_FILENAME_LENGTH) {
            throw new IllegalArgumentException("Filename must be 80 characters or fewer.");
        }
        if (name.contains("/") || name.contains("\\") || name.contains("..")
            || name.startsWith(".") || name.endsWith(".") || ILLEGAL_CHARS.matcher(name).find()) {
            throw new IllegalArgumentException("Use a simple filename without paths, dots at start/end, or special characters.");
        }
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot >= name.length() - 1) {
            throw new IllegalArgumentException("Include a supported file extension (for example, .py or .java).");
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.ROOT);
        LangInfo info = EXTENSIONS.get(ext);
        if (info == null) {
            throw new IllegalArgumentException("Unsupported extension: ." + ext);
        }
        if (PrivacyPolicy.credentials(source) || PRIVATE_KEY_HEADER.matcher(source).find()) {
            throw new IllegalArgumentException("Source appears to contain credentials or a private key. Remove secrets before exporting.");
        }
        byte[] bytes = encodeStrictUtf8(source);
        if (bytes.length > MAX_BYTES) {
            throw new IllegalArgumentException("File exceeds the 256 KB export limit.");
        }
        return new Plan(name, ext, info.label, info.mimeType, bytes, sha256(bytes));
    }

    /** Independently re-reads the provided stream and compares length, UTF-8 validity, exact bytes, and SHA-256. */
    static Verification verifyStream(Plan plan, InputStream readBack, String actualDisplayName) {
        boolean known = actualDisplayName != null && !actualDisplayName.trim().isEmpty();
        String label = known ? actualDisplayName.trim() : Verification.UNKNOWN_DISPLAY_NAME;
        if (plan == null) return new Verification(false, label, known, 0, "", "No export plan.");
        if (readBack == null) return new Verification(false, label, known, 0, "", "Could not reopen exported file.");
        try (InputStream in = readBack; ByteArrayOutputStream buf = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[4096];
            int n;
            while ((n = in.read(chunk)) != -1) {
                if (buf.size() + n > MAX_BYTES + 1) {
                    return new Verification(false, label, known, buf.size() + n, "", "Read-back exceeded size limit.");
                }
                buf.write(chunk, 0, n);
            }
            byte[] actual = buf.toByteArray();
            String digest = sha256(actual);
            byte[] expected = plan.utf8Bytes;
            if (actual.length != expected.length) {
                return new Verification(false, label, known, actual.length, digest,
                    "Byte length mismatch (expected " + expected.length + ", read " + actual.length + ").");
            }
            if (!Arrays.equals(actual, expected) || !digest.equals(plan.sha256)) {
                return new Verification(false, label, known, actual.length, digest, "Content/SHA-256 mismatch on read-back.");
            }
            decodeStrictUtf8(actual);
            return new Verification(true, label, known, actual.length, digest, "Verified by independent read-back.");
        } catch (CharacterCodingException e) {
            return new Verification(false, label, known, 0, "", "Read-back is not valid UTF-8.");
        } catch (IOException e) {
            return new Verification(false, label, known, 0, "", "Read-back failed: " + e.getMessage());
        }
    }

    static Verification verifyFile(Plan plan, Path path) {
        if (path == null) return new Verification(false, "", 0, "", "No file path.");
        String display = path.getFileName() == null ? "" : path.getFileName().toString();
        try {
            return verifyStream(plan, Files.newInputStream(path), display);
        } catch (IOException e) {
            return new Verification(false, display, 0, "", "Could not reopen file: " + e.getMessage());
        }
    }

    /** Built-in deterministic example (NOT live model generation and NOT executed on Android). */
    static String sampleOhmLawPython() {
        return "# Built-in Buddy example (Ohm's law) - ஓம் விதி\n"
            + "def voltage(current_amp, resistance_ohm):\n"
            + "    if resistance_ohm < 0:\n"
            + "        raise ValueError('Resistance cannot be negative')\n"
            + "    return current_amp * resistance_ohm\n\n"
            + "if __name__ == '__main__':\n"
            + "    print('2 A x 12 ohm =', voltage(2, 12), 'V')\n"
            + "    print('0 A x 12 ohm =', voltage(0, 12), 'V')\n";
    }

    private static byte[] encodeStrictUtf8(String text) {
        try {
            ByteBuffer bb = StandardCharsets.UTF_8.newEncoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .encode(CharBuffer.wrap(text));
            byte[] out = new byte[bb.remaining()];
            bb.get(out);
            return out;
        } catch (CharacterCodingException e) {
            throw new IllegalArgumentException("Source contains invalid Unicode sequences.");
        }
    }

    private static void decodeStrictUtf8(byte[] data) throws CharacterCodingException {
        StandardCharsets.UTF_8.newDecoder()
            .onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT)
            .decode(ByteBuffer.wrap(data));
    }

    static String sha256(byte[] data) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(data);
            StringBuilder hex = new StringBuilder(64);
            for (byte b : digest) hex.append(String.format(Locale.ROOT, "%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }
}
