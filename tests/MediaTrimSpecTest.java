package com.vijay.joyride;

public final class MediaTrimSpecTest {
    private static int checks;
    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("FAIL: " + label);
        checks++;
    }
    private static void rejects(long startMs, long endMs, boolean mute, String out, String in, String label) {
        try {
            MediaTrimSpec.of(startMs, endMs, mute, out, in);
            throw new AssertionError("Expected rejection: " + label);
        } catch (IllegalArgumentException expected) {
            checks++;
        }
    }

    public static void main(String[] args) {
        MediaTrimSpec spec = MediaTrimSpec.of(2000L, 7000L, true, "trimmed.mp4", "original.mp4");
        check(spec.durationMs() == 5000L, "durationMs");
        check(spec.startUs() == 2_000_000L, "startUs");
        check(spec.endUs() == 7_000_000L, "endUs");
        check(spec.muteAudio, "muteAudio");
        check(spec.outputFileName.equals("trimmed.mp4"), "outputFileName");

        rejects(-1, 5000, true, "out.mp4", "in.mp4", "negative start");
        rejects(5000, 5000, true, "out.mp4", "in.mp4", "zero duration");
        rejects(6000, 5000, true, "out.mp4", "in.mp4", "reversed range");
        rejects(0, 50, true, "out.mp4", "in.mp4", "too short");
        rejects(0, 600_001, true, "out.mp4", "in.mp4", "too long");
        rejects(0, 5000, true, "out.avi", "in.mp4", "wrong ext");
        rejects(0, 5000, true, "../out.mp4", "in.mp4", "path traversal");
        rejects(0, 5000, true, "same.mp4", "SAME.MP4", "overwrite input");
        rejects(0, 5000, true, "", "in.mp4", "blank output");

        System.out.println("MediaTrimSpecTest: " + checks + " checks passed");
    }
}
