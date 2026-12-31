package com.vijay.joyride;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Pure-Java helpers for local MP4 trim/mute staging, safe cancellation-aware copy,
 * independent SHA-256/length read-back verification, and truthful display-name handling.
 * Zero Android dependencies so every check runs on the host JVM.
 */
final class MediaExportHelper {
    static final String UNKNOWN_DISPLAY_NAME = "unknown";
    static final long MAX_COPY_BYTES = 256L * 1024L * 1024L;
    static final int MIN_DIMENSION = 16;
    static final int MAX_DIMENSION = 4096;
    static final int MIN_FPS = 1;
    static final int MAX_FPS = 120;

    private static final Set<String> SUPPORTED_VIDEO_MIMES = Set.of(
        "video/avc",
        "video/hevc",
        "video/x-vnd.on2.vp8",
        "video/x-vnd.on2.vp9"
    );

    static final class CopyResult {
        final boolean ok;
        final long bytesWritten;
        final String sha256;
        final String reason;
        CopyResult(boolean ok, long bytesWritten, String sha256, String reason) {
            this.ok = ok;
            this.bytesWritten = bytesWritten;
            this.sha256 = sha256 == null ? "" : sha256;
            this.reason = reason == null ? "" : reason;
        }
    }

    static final class StreamVerification {
        final boolean ok;
        final String displayName;
        final boolean displayNameKnown;
        final long byteCount;
        final String sha256;
        final String reason;
        StreamVerification(boolean ok, String displayName, boolean displayNameKnown, long byteCount, String sha256, String reason) {
            this.ok = ok;
            boolean known = displayNameKnown && displayName != null && !displayName.trim().isEmpty();
            this.displayNameKnown = known;
            this.displayName = known ? displayName.trim() : UNKNOWN_DISPLAY_NAME;
            this.byteCount = byteCount;
            this.sha256 = sha256 == null ? "" : sha256;
            this.reason = reason == null ? "" : reason;
        }
    }

    private MediaExportHelper() {}

    /** Read-only bounded fingerprint; never closes or opens any writable destination. */
    static String inputFingerprint(InputStream stream,AtomicBoolean cancelled,long deadlineMs)throws IOException{
        if(stream==null||cancelled==null)throw new IOException("Input stream unavailable.");
        try(InputStream in=stream){
            MessageDigest digest;
            try{digest=MessageDigest.getInstance("SHA-256");}
            catch(NoSuchAlgorithmException e){throw new IOException("SHA-256 unavailable.",e);}
            byte[] buf=new byte[65536];long count=0;int n;
            while((n=in.read(buf))>=0){
                if(cancelled.get()||Thread.currentThread().isInterrupted()||System.currentTimeMillis()>deadlineMs)
                    throw new IOException("Input verification cancelled or timed out.");
                if(n==0)throw new IOException("Input stream stalled.");
                count+=n;if(count>MAX_COPY_BYTES)throw new IOException("Original input exceeds 256 MB verification limit.");
                digest.update(buf,0,n);
            }
            if(count==0||cancelled.get()||System.currentTimeMillis()>deadlineMs)throw new IOException("Empty, cancelled or timed-out input.");
            StringBuilder hex=new StringBuilder(64);
            for(byte b:digest.digest())hex.append(String.format(Locale.ROOT,"%02x",b&255));
            return hex.toString();
        }
    }

    static boolean isDisplayNameKnown(String actual) {
        return actual != null && !actual.trim().isEmpty();
    }

    static String safeDisplayName(String actual) {
        return isDisplayNameKnown(actual) ? actual.trim() : UNKNOWN_DISPLAY_NAME;
    }

    static boolean isSupportedCodecAndDimensions(String mime, int width, int height, int fps) {
        if (mime == null || !SUPPORTED_VIDEO_MIMES.contains(mime.toLowerCase(Locale.ROOT))) return false;
        if (width < MIN_DIMENSION || height < MIN_DIMENSION || width > MAX_DIMENSION || height > MAX_DIMENSION) return false;
        if ((width % 2) != 0 || (height % 2) != 0) return false;
        return fps >= MIN_FPS && fps <= MAX_FPS;
    }

    static String suggestOutputName(String inputDisplayName, long startMs, long endMs) {
        String base = "buddy_clip";
        if (isDisplayNameKnown(inputDisplayName)) {
            String trimmed = inputDisplayName.trim();
            int dot = trimmed.lastIndexOf('.');
            String stem = dot > 0 ? trimmed.substring(0, dot) : trimmed;
            String cleaned = stem.replaceAll("[^A-Za-z0-9_-]+", "_").replaceAll("^_+|_+$", "");
            if (!cleaned.isEmpty()) {
                base = cleaned.length() > 40 ? cleaned.substring(0, 40) : cleaned;
            }
        }
        String candidate = base + "_" + (startMs / 1000L) + "s-" + (endMs / 1000L) + "s_muted.mp4";
        if (inputDisplayName != null && candidate.equalsIgnoreCase(inputDisplayName.trim())) {
            candidate = base + "_trimmed_muted.mp4";
        }
        return candidate;
    }

    static CopyResult copyWithCancel(
        InputStream src,
        OutputStream dst,
        long expectedBytes,
        AtomicBoolean cancelled,
        long deadlineMillis
    ) {
        if (src == null || dst == null) return new CopyResult(false, 0, "", "Stream unavailable.");
        if (expectedBytes <= 0 || expectedBytes > MAX_COPY_BYTES) {
            return new CopyResult(false, 0, "", "Staged file size is invalid or exceeds limit.");
        }
        try {
            MessageDigest md = newSha256();
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = src.read(buf)) != -1) {
                if (cancelled != null && cancelled.get()) {
                    return new CopyResult(false, total, "", "Export cancelled by user.");
                }
                if (deadlineMillis > 0 && System.currentTimeMillis() > deadlineMillis) {
                    return new CopyResult(false, total, "", "Export copy timed out.");
                }
                if (total + n > expectedBytes) {
                    return new CopyResult(false, total + n, "", "Staged file grew unexpectedly during copy.");
                }
                dst.write(buf, 0, n);
                md.update(buf, 0, n);
                total += n;
            }
            dst.flush();
            if (total != expectedBytes) {
                return new CopyResult(false, total, "", "Incomplete copy (wrote " + total + " of " + expectedBytes + " bytes).");
            }
            return new CopyResult(true, total, toHex(md.digest()), "Copied.");
        } catch (IOException e) {
            return new CopyResult(false, 0, "", "Copy failed: " + e.getMessage());
        }
    }

    static StreamVerification verifyCopiedStream(
        InputStream readBack,
        long expectedBytes,
        String expectedSha256,
        String actualDisplayName,
        AtomicBoolean cancelled
    ) {
        boolean known = isDisplayNameKnown(actualDisplayName);
        String name = safeDisplayName(actualDisplayName);
        if (readBack == null) {
            return new StreamVerification(false, name, known, 0, "", "Could not reopen destination URI.");
        }
        if (expectedBytes <= 0 || expectedSha256 == null || expectedSha256.length() != 64) {
            return new StreamVerification(false, name, known, 0, "", "Missing expected digest or byte count.");
        }
        try (InputStream in = readBack) {
            MessageDigest md = newSha256();
            byte[] buf = new byte[16 * 1024];
            long total = 0;
            int n;
            while ((n = in.read(buf)) != -1) {
                if (cancelled != null && cancelled.get()) {
                    return new StreamVerification(false, name, known, total, "", "Verification cancelled by user.");
                }
                total += n;
                if (total > expectedBytes + 1) {
                    return new StreamVerification(false, name, known, total, "", "Destination file exceeds expected size.");
                }
                md.update(buf, 0, n);
            }
            String digest = toHex(md.digest());
            if (total != expectedBytes) {
                return new StreamVerification(false, name, known, total, digest,
                    "Byte length mismatch (expected " + expectedBytes + ", read " + total + ").");
            }
            if (!digest.equalsIgnoreCase(expectedSha256)) {
                return new StreamVerification(false, name, known, total, digest, "SHA-256 mismatch on independent read-back.");
            }
            return new StreamVerification(true, name, known, total, digest, "Verified by independent read-back.");
        } catch (IOException e) {
            return new StreamVerification(false, name, known, 0, "", "Read-back failed: " + e.getMessage());
        }
    }

    static StreamVerification verifyCopiedFile(
        Path path,
        long expectedBytes,
        String expectedSha256,
        String actualDisplayName,
        AtomicBoolean cancelled
    ) {
        try {
            return verifyCopiedStream(Files.newInputStream(path), expectedBytes, expectedSha256, actualDisplayName, cancelled);
        } catch (IOException e) {
            return new StreamVerification(false, actualDisplayName, isDisplayNameKnown(actualDisplayName), 0, "",
                "Could not reopen file: " + e.getMessage());
        }
    }

    static String sha256File(Path path) throws IOException {
        MessageDigest md = newSha256();
        try (InputStream in = Files.newInputStream(path)) {
            byte[] buf = new byte[16 * 1024];
            int n;
            while ((n = in.read(buf)) != -1) md.update(buf, 0, n);
        }
        return toHex(md.digest());
    }

    static String trimStatusMessage(
        boolean ok,
        String displayName,
        boolean displayNameKnown,
        long durationUs,
        int frames,
        int audioTracks,
        long byteCount,
        String sha256,
        String reason
    ) {
        String namePart = displayNameKnown && isDisplayNameKnown(displayName)
            ? displayName.trim() : "unknown (provider did not report name)";
        if (!ok) {
            return "Video export NOT verified (name: " + namePart + "): " + (reason == null ? "unknown error" : reason);
        }
        double sec = durationUs / 1_000_000.0;
        String shortSha = (sha256 != null && sha256.length() > 12) ? sha256.substring(0, 12) : (sha256 == null ? "" : sha256);
        return String.format(Locale.ROOT,
            "Saved & verified MP4\nName: %s\nDuration: %.2f s (%d frames, %d audio tracks)\nSize: %d bytes\nSHA-256: %s…\n(Original input unchanged)",
            namePart, sec, frames, audioTracks, byteCount, shortSha);
    }

    private static MessageDigest newSha256() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    private static String toHex(byte[] bytes) {
        StringBuilder sb = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) sb.append(String.format(Locale.ROOT, "%02x", b));
        return sb.toString();
    }
}
