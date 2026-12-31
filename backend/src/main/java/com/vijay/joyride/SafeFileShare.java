package com.vijay.joyride;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;

/**
 * Pure-Java validator for explicit user-selected SAF content:// URI sharing.
 * Rejects file://, broad/unknown/executable MIME types, oversized payloads,
 * secret/credential text in code/text shares, and stale/duplicate requests.
 * Never sends or uploads automatically; reports Sharesheet opened only.
 */
final class SafeFileShare {
    static final String UNKNOWN_DISPLAY_NAME = "unknown";
    static final long MAX_TEXT_BYTES = 256L * 1024L;
    static final long MAX_MEDIA_BYTES = 25L * 1024L * 1024L;
    static final int PREVIEW_MAX_CHARS = 400;

    private static final Set<String> TEXT_MIMES = Set.of(
        "text/plain", "text/x-python", "text/x-java-source", "text/javascript",
        "text/x-csrc", "text/x-c++src", "text/x-chdr", "text/x-sh",
        "text/html", "text/css", "text/markdown", "application/json", "application/xml"
    );
    private static final Set<String> MEDIA_MIMES = Set.of(
        "video/mp4", "image/png", "image/jpeg", "image/webp"
    );

    static final class Review {
        final boolean ok;
        final String displayName;
        final boolean displayNameKnown;
        final String mimeType;
        final long byteCount;
        final String sha256;
        final String preview;
        final String reason;

        Review(boolean ok, String displayName, boolean displayNameKnown, String mimeType,
               long byteCount, String sha256, String preview, String reason) {
            this.ok = ok;
            boolean known = displayNameKnown && displayName != null && !displayName.trim().isEmpty();
            this.displayNameKnown = known;
            this.displayName = known ? displayName.trim() : UNKNOWN_DISPLAY_NAME;
            this.mimeType = mimeType == null ? "" : mimeType;
            this.byteCount = byteCount;
            this.sha256 = sha256 == null ? "" : sha256;
            this.preview = preview == null ? "" : preview;
            this.reason = reason == null ? "" : reason;
        }
    }

    private SafeFileShare() {}

    static boolean isContentScheme(String uriString) {
        return uriString != null && uriString.toLowerCase(Locale.ROOT).startsWith("content://");
    }

    static boolean isTextMime(String mime) {
        return mime != null && TEXT_MIMES.contains(mime.toLowerCase(Locale.ROOT).trim());
    }

    static boolean isAllowedMime(String mime) {
        if (mime == null) return false;
        String m = mime.toLowerCase(Locale.ROOT).trim();
        return TEXT_MIMES.contains(m) || MEDIA_MIMES.contains(m);
    }

    static long maxBytesForMime(String mime) {
        return isTextMime(mime) ? MAX_TEXT_BYTES : MAX_MEDIA_BYTES;
    }

    static Review inspectStream(
        String uriString,
        String rawDisplayName,
        String rawMime,
        InputStream stream,
        long currentToken,
        long requestToken,
        Set<String> seenRequestIds,
        String requestId
    ) {
        boolean known = rawDisplayName != null && !rawDisplayName.trim().isEmpty();
        String name = known ? rawDisplayName.trim() : UNKNOWN_DISPLAY_NAME;
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return new Review(false, name, known, rawMime, 0, "", "", "Stale share request discarded.");
        }
        if (BuddyToolRouter.isDuplicate(requestId, seenRequestIds)) {
            return new Review(false, name, known, rawMime, 0, "", "", "Duplicate share request discarded.");
        }
        if (!isContentScheme(uriString)) {
            return new Review(false, name, known, rawMime, 0, "", "", "Only content:// document URIs may be shared (file:// and network URIs blocked).");
        }
        String mime = rawMime == null ? "" : rawMime.toLowerCase(Locale.ROOT).trim();
        if (!isAllowedMime(mime)) {
            return new Review(false, name, known, mime, 0, "", "", "Unsupported or unsafe MIME type: " + mime);
        }
        if (stream == null) {
            return new Review(false, name, known, mime, 0, "", "", "Could not open selected document.");
        }
        long limit = maxBytesForMime(mime);
        boolean textMode = isTextMime(mime);
        try (InputStream in = stream; ByteArrayOutputStream textBuf = textMode ? new ByteArrayOutputStream() : null) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] chunk = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(chunk)) != -1) {
                total += n;
                if (total > limit) {
                    return new Review(false, name, known, mime, total, "", "", "Selected file exceeds size limit (" + limit + " bytes).");
                }
                md.update(chunk, 0, n);
                if (textBuf != null) textBuf.write(chunk, 0, n);
            }
            if (total == 0) {
                return new Review(false, name, known, mime, 0, "", "", "Selected file is empty.");
            }
            String preview = "";
            if (textBuf != null) {
                String text = new String(textBuf.toByteArray(), StandardCharsets.UTF_8);
                if (PrivacyPolicy.credentials(text) || text.contains("PRIVATE KEY-----")) {
                    return new Review(false, name, known, mime, total, "", "", "File appears to contain credentials or private keys. Share blocked.");
                }
                preview = text.length() > PREVIEW_MAX_CHARS ? text.substring(0, PREVIEW_MAX_CHARS) + "…" : text;
            }
            String sha = toHex(md.digest());
            return new Review(true, name, known, mime, total, sha, preview, "Ready for Android Sharesheet.");
        } catch (IOException | NoSuchAlgorithmException e) {
            return new Review(false, name, known, mime, 0, "", "", "File inspection failed: " + e.getMessage());
        }
    }

    /**
     * Re-read the selected document at the exact moment of confirmation and verify
     * that MIME type, byte count, SHA-256, and privacy checks are unchanged.
     * Refuses sharing if the file changed, became unreadable, or token went stale.
     */
    static Review verifyUnchangedOnConfirm(
        Review approved,
        String uriString,
        String rawMime,
        InputStream freshStream,
        long currentToken,
        long requestToken
    ) {
        if (approved == null || !approved.ok) {
            return new Review(false, null, false, rawMime, 0, "", "",
                "No valid reviewed file. Please reselect the file.");
        }
        if (BuddyToolRouter.isStale(requestToken, currentToken)) {
            return new Review(false, approved.displayName, approved.displayNameKnown, rawMime, 0, "", "",
                "Share session expired. Please reselect the file.");
        }
        if (!isContentScheme(uriString)) {
            return new Review(false, approved.displayName, approved.displayNameKnown, rawMime, 0, "", "",
                "Only content:// document URIs may be shared. Please reselect the file.");
        }
        String mime = rawMime == null ? "" : rawMime.toLowerCase(Locale.ROOT).trim();
        if (!mime.equals(approved.mimeType) || !isAllowedMime(mime)) {
            return new Review(false, approved.displayName, approved.displayNameKnown, mime, 0, "", "",
                "File type changed before confirmation. Share refused; please reselect the file.");
        }
        if (freshStream == null) {
            return new Review(false, approved.displayName, approved.displayNameKnown, mime, 0, "", "",
                "Selected file is no longer readable. Share refused; please reselect the file.");
        }
        long limit = maxBytesForMime(mime);
        boolean textMode = isTextMime(mime);
        try (InputStream in = freshStream; ByteArrayOutputStream textBuf = textMode ? new ByteArrayOutputStream() : null) {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] chunk = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(chunk)) != -1) {
                total += n;
                if (total > limit) {
                    return new Review(false, approved.displayName, approved.displayNameKnown, mime, total, "", "",
                        "File changed and exceeded size limit before confirmation. Share refused; please reselect.");
                }
                md.update(chunk, 0, n);
                if (textBuf != null) textBuf.write(chunk, 0, n);
            }
            String freshSha = toHex(md.digest());
            if (total != approved.byteCount || !freshSha.equals(approved.sha256)) {
                return new Review(false, approved.displayName, approved.displayNameKnown, mime, total, freshSha, "",
                    "File changed after review (size or SHA-256 mismatch). Share refused; please reselect the file.");
            }
            if (textBuf != null) {
                String text = new String(textBuf.toByteArray(), StandardCharsets.UTF_8);
                if (PrivacyPolicy.credentials(text) || text.contains("PRIVATE KEY-----")) {
                    return new Review(false, approved.displayName, approved.displayNameKnown, mime, total, freshSha, "",
                        "File appears to contain credentials or private keys. Share refused; please reselect.");
                }
            }
            return approved;
        } catch (IOException | NoSuchAlgorithmException e) {
            return new Review(false, approved.displayName, approved.displayNameKnown, mime, 0, "", "",
                "Could not re-verify file before confirmation. Share refused; please reselect the file.");
        }
    }

    static String chooserOpenedStatus(Review review) {
        String shown = review.displayNameKnown ? review.displayName : "unknown (provider did not report name)";
        String shortSha = review.sha256.length() > 12 ? review.sha256.substring(0, 12) : review.sha256;
        return "Android Sharesheet opened (NOT sent or delivered).\nFile: " + shown
            + "\nType: " + review.mimeType + "\nSize: " + review.byteCount + " bytes\nSHA-256: " + shortSha + "…\n(Original unchanged.)";
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }
}
