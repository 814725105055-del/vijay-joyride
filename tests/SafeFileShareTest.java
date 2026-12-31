package com.vijay.joyride;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

public final class SafeFileShareTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) {
        Set<String> seen = new HashSet<>();

        // 1. Valid text/code content:// URI share with preview & SHA-256
        byte[] py = "# தமிழ்\nprint(24)\n".getBytes(StandardCharsets.UTF_8);
        SafeFileShare.Review ok = SafeFileShare.inspectStream(
            "content://com.android.providers.downloads.documents/document/42",
            "ohm.py", "text/x-python", new ByteArrayInputStream(py),
            10L, 10L, seen, "r1");
        check(ok.ok && ok.displayNameKnown && ok.displayName.equals("ohm.py")
            && ok.byteCount == py.length && ok.sha256.length() == 64
            && ok.preview.contains("print(24)"), "valid python share");

        // Truthful Sharesheet status (never claims delivered/sent)
        String status = SafeFileShare.chooserOpenedStatus(ok);
        check(status.contains("NOT sent or delivered") && status.contains("ohm.py"), "truthful status");

        // 2. Unknown display name reported honestly
        SafeFileShare.Review unk = SafeFileShare.inspectStream(
            "content://provider/doc/9", null, "text/plain",
            new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8)),
            10L, 10L, seen, "r2");
        check(unk.ok && !unk.displayNameKnown && unk.displayName.equals("unknown"), "unknown name preserved");
        check(SafeFileShare.chooserOpenedStatus(unk).contains("unknown"), "status shows unknown");

        // 3. Valid MP4 media share (no text preview)
        byte[] mp4 = new byte[]{0, 0, 0, 24, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};
        SafeFileShare.Review vid = SafeFileShare.inspectStream(
            "content://provider/doc/10", "clip.mp4", "video/mp4",
            new ByteArrayInputStream(mp4), 10L, 10L, seen, "r3");
        check(vid.ok && vid.preview.isEmpty() && vid.mimeType.equals("video/mp4"), "valid mp4 share");

        // 4. Reject file://, https://, null URI
        for (String badUri : new String[]{"file:///sdcard/a.py", "https://example.com/a.py", null, ""}) {
            SafeFileShare.Review r = SafeFileShare.inspectStream(
                badUri, "a.py", "text/plain", new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)),
                10L, 10L, seen, "uri_" + checks);
            check(!r.ok, "reject uri: " + badUri);
        }

        // 5. Reject unsafe / unknown MIME types
        for (String badMime : new String[]{"application/vnd.android.package-archive", "application/x-msdownload", "application/octet-stream", "", null}) {
            SafeFileShare.Review r = SafeFileShare.inspectStream(
                "content://provider/doc/1", "x.bin", badMime,
                new ByteArrayInputStream(new byte[]{1, 2}), 10L, 10L, seen, "mime_" + checks);
            check(!r.ok, "reject mime: " + badMime);
        }

        // 6. Reject empty, oversized text, and secret/private-key text
        check(!SafeFileShare.inspectStream("content://p/1", "empty.txt", "text/plain",
            new ByteArrayInputStream(new byte[0]), 10L, 10L, seen, "e1").ok, "reject empty");
        check(!SafeFileShare.inspectStream("content://p/2", "big.txt", "text/plain",
            new ByteArrayInputStream(new byte[(int) SafeFileShare.MAX_TEXT_BYTES + 1]), 10L, 10L, seen, "b1").ok,
            "reject oversized text");
        check(!SafeFileShare.inspectStream("content://p/3", "sec.py", "text/x-python",
            new ByteArrayInputStream("api_key = 'sk-synthetic1234567890'".getBytes(StandardCharsets.UTF_8)),
            10L, 10L, seen, "s1").ok, "reject secret in text share");
        check(!SafeFileShare.inspectStream("content://p/4", "key.txt", "text/plain",
            new ByteArrayInputStream("-----BEGIN PRIVATE KEY-----\nabc".getBytes(StandardCharsets.UTF_8)),
            10L, 10L, seen, "s2").ok, "reject PEM private key");

        // 7. Reject stale token, duplicate requestId, and null stream
        check(!SafeFileShare.inspectStream("content://p/5", "a.txt", "text/plain",
            new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)), 11L, 10L, seen, "st1").ok,
            "reject stale token");
        check(!SafeFileShare.inspectStream("content://p/6", "a.txt", "text/plain",
            new ByteArrayInputStream("hi".getBytes(StandardCharsets.UTF_8)), 10L, 10L, seen, "r1").ok,
            "reject duplicate requestId");
        check(!SafeFileShare.inspectStream("content://p/7", "a.txt", "text/plain",
            null, 10L, 10L, seen, "n1").ok, "reject null stream");

        // 8. Confirm-time re-verification: unchanged passes; modified/truncated/MIME-changed/secret/stale/null fail closed
        SafeFileShare.Review reOk = SafeFileShare.verifyUnchangedOnConfirm(
            ok, "content://com.android.providers.downloads.documents/document/42",
            "text/x-python", new ByteArrayInputStream(py), 10L, 10L);
        check(reOk.ok && reOk.sha256.equals(ok.sha256), "re-verify unchanged passes");

        byte[] pyModified = "# தமிழ்\nprint(25)\n".getBytes(StandardCharsets.UTF_8);
        SafeFileShare.Review reMod = SafeFileShare.verifyUnchangedOnConfirm(
            ok, "content://com.android.providers.downloads.documents/document/42",
            "text/x-python", new ByteArrayInputStream(pyModified), 10L, 10L);
        check(!reMod.ok && reMod.reason.toLowerCase().contains("reselect"), "re-verify refuses 1-byte change");

        byte[] pyShort = "# தமிழ்\n".getBytes(StandardCharsets.UTF_8);
        check(!SafeFileShare.verifyUnchangedOnConfirm(
            ok, "content://com.android.providers.downloads.documents/document/42",
            "text/x-python", new ByteArrayInputStream(pyShort), 10L, 10L).ok, "re-verify refuses truncation");

        check(!SafeFileShare.verifyUnchangedOnConfirm(
            ok, "content://com.android.providers.downloads.documents/document/42",
            "text/plain", new ByteArrayInputStream(py), 10L, 10L).ok, "re-verify refuses MIME change");

        check(!SafeFileShare.verifyUnchangedOnConfirm(
            ok, "content://com.android.providers.downloads.documents/document/42",
            "text/x-python", null, 10L, 10L).ok, "re-verify refuses null stream");

        check(!SafeFileShare.verifyUnchangedOnConfirm(
            ok, "content://com.android.providers.downloads.documents/document/42",
            "text/x-python", new ByteArrayInputStream(py), 11L, 10L).ok, "re-verify refuses stale token");

        check(!SafeFileShare.verifyUnchangedOnConfirm(
            ok, "file:///sdcard/ohm.py",
            "text/x-python", new ByteArrayInputStream(py), 10L, 10L).ok, "re-verify refuses file:// URI");

        System.out.println("SafeFileShareTest: " + checks + " checks passed");
    }
}
