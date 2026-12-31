package com.vijay.joyride;

import java.util.Locale;
import java.util.regex.Pattern;

/**
 * Validated, immutable specification for a local video trim/mute export.
 * Enforces separate .mp4 output, bounded duration, and safe filename rules.
 */
final class MediaTrimSpec {
    static final long MIN_DURATION_MS = 100L;
    static final long MAX_DURATION_MS = 10L * 60L * 1000L;
    private static final Pattern ILLEGAL_CHARS = Pattern.compile("[\\p{Cntrl}:*?\"<>|]");

    final long startMs;
    final long endMs;
    final boolean muteAudio;
    final String outputFileName;
    final MediaPixelTransform.Layout layout;
    final boolean moodyGreen;
    final String caption;
    boolean enhanced(){return MediaPixelTransform.enhanced(layout,moodyGreen,caption);}

    private MediaTrimSpec(long startMs, long endMs, boolean muteAudio, String outputFileName, MediaPixelTransform.Layout layout, boolean moodyGreen, String caption) {
        this.startMs = startMs;
        this.endMs = endMs;
        this.muteAudio = muteAudio;
        this.outputFileName = outputFileName;
        this.layout=layout;this.moodyGreen=moodyGreen;this.caption=caption;
    }

    long durationMs() { return endMs - startMs; }
    long startUs() { return startMs * 1000L; }
    long endUs() { return endMs * 1000L; }

    static MediaTrimSpec of(long startMs, long endMs, boolean muteAudio, String outputFileName, String inputFileName) {
        return of(startMs,endMs,muteAudio,outputFileName,inputFileName,MediaPixelTransform.Layout.ORIGINAL,false,"");
    }
    static MediaTrimSpec of(long startMs,long endMs,boolean muteAudio,String outputFileName,String inputFileName,
                            MediaPixelTransform.Layout layout,boolean grade,String caption){
        if(layout==null)throw new IllegalArgumentException("Select an output layout.");
        caption=MediaPixelTransform.caption(caption);
        if(endMs>24L*60*60*1000)throw new IllegalArgumentException("Trim timestamps exceed 24 hours.");
        if (startMs < 0) throw new IllegalArgumentException("Start time cannot be negative.");
        if (endMs <= startMs) throw new IllegalArgumentException("End time must be greater than start time.");
        long duration = endMs - startMs;
        if (duration < MIN_DURATION_MS) throw new IllegalArgumentException("Trim duration must be at least 100 ms.");
        if (duration > MAX_DURATION_MS) throw new IllegalArgumentException("Trim duration cannot exceed 10 minutes.");
        if (outputFileName == null || outputFileName.trim().isEmpty()) {
            throw new IllegalArgumentException("Output filename is required.");
        }
        String name = outputFileName.trim();
        if (name.length() > 80 || name.contains("/") || name.contains("\\") || name.contains("..")
            || name.startsWith(".") || ILLEGAL_CHARS.matcher(name).find()) {
            throw new IllegalArgumentException("Invalid output filename.");
        }
        if (!name.toLowerCase(Locale.ROOT).endsWith(".mp4")) {
            throw new IllegalArgumentException("Output file must end with .mp4.");
        }
        if (inputFileName != null && name.equalsIgnoreCase(inputFileName.trim())) {
            throw new IllegalArgumentException("Output filename must differ from the original input file.");
        }
        if(MediaPixelTransform.enhanced(layout,grade,caption)&&duration>MediaPixelTransform.MAX_ENHANCED_MS)
            throw new IllegalArgumentException("Enhanced edit is limited to 60 seconds.");
        return new MediaTrimSpec(startMs, endMs, muteAudio, name,layout,grade,caption);
    }
}
