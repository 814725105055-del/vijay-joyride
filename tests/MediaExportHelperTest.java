package com.vijay.joyride;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.concurrent.atomic.AtomicBoolean;

public final class MediaExportHelperTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }

    public static void main(String[] args) throws IOException {
        Path outDir = args.length > 0 ? Path.of(args[0]) : Files.createTempDirectory("buddy-media-helper-test");
        Files.createDirectories(outDir);

        // 1. Supported codec / even dimensions / fps validation
        check(MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 1280, 720, 30), "h264 720p30");
        check(MediaExportHelper.isSupportedCodecAndDimensions("video/hevc", 1080, 1920, 60), "hevc vertical 60");
        check(MediaExportHelper.isSupportedCodecAndDimensions("video/x-vnd.on2.vp8", 640, 360, 24), "vp8");
        check(MediaExportHelper.isSupportedCodecAndDimensions("video/x-vnd.on2.vp9", 320, 180, 24), "vp9");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/av01", 640, 360, 24), "reject av1");
        check(!MediaExportHelper.isSupportedCodecAndDimensions(null, 640, 360, 24), "reject null mime");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 641, 360, 24), "reject odd width");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 640, 361, 24), "reject odd height");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 8, 8, 24), "reject tiny");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 8192, 4320, 24), "reject 8k");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 640, 360, 0), "reject 0 fps");
        check(!MediaExportHelper.isSupportedCodecAndDimensions("video/avc", 640, 360, 240), "reject 240 fps");

        // 2. Display name handling (never spoof requested name)
        check(MediaExportHelper.safeDisplayName("clip.mp4").equals("clip.mp4"), "known name");
        check(MediaExportHelper.isDisplayNameKnown("clip.mp4"), "known flag");
        for (String missing : new String[]{null, "", "   "}) {
            check(MediaExportHelper.safeDisplayName(missing).equals("unknown"), "unknown name");
            check(!MediaExportHelper.isDisplayNameKnown(missing), "unknown flag");
        }

        // 3. Suggested output filename distinct from input and safe
        String suggested = MediaExportHelper.suggestOutputName("My Clip (raw).mp4", 2000L, 7000L);
        check(suggested.endsWith(".mp4") && !suggested.contains("/") && !suggested.equalsIgnoreCase("My Clip (raw).mp4"),
            "safe distinct suggestion: " + suggested);
        String fallback = MediaExportHelper.suggestOutputName(null, 0L, 5000L);
        check(fallback.endsWith(".mp4") && fallback.startsWith("buddy_clip_"), "null input suggestion");

        // 4. Cancellation-aware copy & independent read-back verification
        byte[] payload = "SYNTHETIC-MP4-BYTES-0123456789".repeat(1200).getBytes(StandardCharsets.UTF_8);
        Path staged = outDir.resolve("staged.mp4");
        Files.write(staged, payload);
        String expectedSha = MediaExportHelper.sha256File(staged);

        ByteArrayOutputStream dst = new ByteArrayOutputStream();
        AtomicBoolean notCancelled = new AtomicBoolean(false);
        MediaExportHelper.CopyResult cr = MediaExportHelper.copyWithCancel(
            new ByteArrayInputStream(payload), dst, payload.length, notCancelled, System.currentTimeMillis() + 5000L);
        check(cr.ok && cr.bytesWritten == payload.length && cr.sha256.equals(expectedSha), "copyWithCancel ok");

        Path destFile = outDir.resolve("final.mp4");
        Files.write(destFile, dst.toByteArray());
        MediaExportHelper.StreamVerification ok = MediaExportHelper.verifyCopiedFile(
            destFile, payload.length, expectedSha, "final_actual.mp4", notCancelled);
        check(ok.ok && ok.displayNameKnown && ok.displayName.equals("final_actual.mp4") && ok.byteCount == payload.length,
            "verifyCopiedFile ok");

        // Unknown provider display name preserved honestly
        MediaExportHelper.StreamVerification unkName = MediaExportHelper.verifyCopiedFile(
            destFile, payload.length, expectedSha, null, notCancelled);
        check(unkName.ok && !unkName.displayNameKnown && unkName.displayName.equals("unknown"),
            "verifyCopiedFile unknown name");

        // 5. Cancel aborts copy before finishing
        AtomicBoolean cancelled = new AtomicBoolean(true);
        ByteArrayOutputStream cancelDst = new ByteArrayOutputStream();
        MediaExportHelper.CopyResult cancelledRes = MediaExportHelper.copyWithCancel(
            new ByteArrayInputStream(payload), cancelDst, payload.length, cancelled, 0L);
        check(!cancelledRes.ok && cancelledRes.bytesWritten == 0 && cancelDst.size() == 0, "copy cancel no-write");

        // 6. Timeout aborts copy cleanly
        MediaExportHelper.CopyResult timeoutRes = MediaExportHelper.copyWithCancel(
            new ByteArrayInputStream(payload), new ByteArrayOutputStream(), payload.length, notCancelled, System.currentTimeMillis() - 10L);
        check(!timeoutRes.ok && timeoutRes.reason.toLowerCase().contains("timed out"), "copy timeout");

        // 7. Tampered, truncated, null, and oversized read-back fail verification
        byte[] tampered = payload.clone();
        tampered[10] ^= 0x01;
        Path badFile = outDir.resolve("tampered.mp4");
        Files.write(badFile, tampered);
        check(!MediaExportHelper.verifyCopiedFile(badFile, payload.length, expectedSha, "tampered.mp4", notCancelled).ok,
            "tampered rejected");

        Path shortFile = outDir.resolve("short.mp4");
        Files.write(shortFile, Arrays.copyOf(payload, payload.length - 10));
        check(!MediaExportHelper.verifyCopiedFile(shortFile, payload.length, expectedSha, "short.mp4", notCancelled).ok,
            "truncated rejected");

        check(!MediaExportHelper.verifyCopiedStream(null, payload.length, expectedSha, null, notCancelled).ok,
            "null stream rejected");

        check(!MediaExportHelper.verifyCopiedStream(
            new ByteArrayInputStream(payload), payload.length - 1, expectedSha, "big.mp4", notCancelled).ok,
            "oversized stream rejected");

        // 8. Truthful status formatting
        String okMsg = MediaExportHelper.trimStatusMessage(true, null, false, 5_000_000L, 120, 0, payload.length, expectedSha, "");
        check(okMsg.contains("unknown (provider did not report name)") && okMsg.contains("5.00 s") && okMsg.contains("0 audio tracks"),
            "status ok unknown name");
        String failMsg = MediaExportHelper.trimStatusMessage(false, "out.mp4", true, 0, 0, -1, 0, "", "Cancelled by user.");
        check(failMsg.contains("NOT verified") && failMsg.contains("Cancelled"), "status fail truthful");

        System.out.println("MediaExportHelperTest: " + checks + " checks passed");
    }
}
