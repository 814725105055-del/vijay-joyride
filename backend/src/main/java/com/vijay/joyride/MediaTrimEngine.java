package com.vijay.joyride;

import android.content.Context;
import android.graphics.ImageFormat;
import android.media.Image;
import android.media.MediaCodec;
import android.media.MediaCodecInfo;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.media.MediaMetadataRetriever;
import android.media.MediaMuxer;
import android.net.Uri;
import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Minimal Android-native video trim/mute engine (API 30+, zero third-party deps).
 * Re-encodes video strictly inside [startUs, endUs) so frames outside the window
 * are dropped rather than hidden behind an MP4 edit list. Audio is omitted entirely
 * when spec.muteAudio is true.
 *
 * NOTE: Compile-verified against android-35 SDK only. Android device/emulator
 * runtime execution is NOT TESTED in this environment. Always verify staged and
 * final destination MP4 outputs independently before reporting success.
 */
final class MediaTrimEngine {
    static final class Report {
        final boolean ok;
        final long durationUs;
        final int videoFrames;
        final int audioTracks;
        final String reason;
        Report(boolean ok, long durationUs, int videoFrames, int audioTracks, String reason) {
            this.ok = ok;
            this.durationUs = durationUs;
            this.videoFrames = videoFrames;
            this.audioTracks = audioTracks;
            this.reason = reason;
        }
    }

    static final long DEFAULT_TIMEOUT_MS = 120_000L;
    private static final long TIMEOUT_US = 10_000L;
    private static final int DEFAULT_BITRATE = 4_000_000;
    private static final int DEFAULT_FPS = 30;
    private static final int DEFAULT_IFRAME_SEC = 1;
    private static final long DURATION_TOLERANCE_US = 400_000L;

    private MediaTrimEngine() {}

    /** Read actual video duration in ms using MediaMetadataRetriever, or -1 if unavailable. */
    static long probeDurationMs(Context context, Uri uri) {
        if (uri == null) return -1L;
        MediaMetadataRetriever mmr = new MediaMetadataRetriever();
        try {
            mmr.setDataSource(context, uri);
            String d = mmr.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION);
            if (d == null || d.trim().isEmpty()) return -1L;
            long val = Long.parseLong(d.trim());
            return val > 0 ? val : -1L;
        } catch (RuntimeException e) {
            return -1L;
        } finally {
            try { mmr.release(); } catch (IOException | RuntimeException ignored) {}
        }
    }

    static Report trimAndMute(Context context, Uri inputUri, File outputFile, MediaTrimSpec spec, AtomicBoolean cancelled) {
        return trimAndMute(context, inputUri, outputFile, spec, cancelled, DEFAULT_TIMEOUT_MS);
    }

    /**
     * Re-encodes video frames inside [spec.startUs(), spec.endUs()) into a brand new MP4 file.
     * Deletes outputFile on cancellation, timeout, unsupported format, or error. Never modifies inputUri.
     */
    static Report trimAndMute(
        Context context,
        Uri inputUri,
        File outputFile,
        MediaTrimSpec spec,
        AtomicBoolean cancelled,
        long timeoutMs
    ) {
        if (inputUri == null || outputFile == null || spec == null || cancelled == null) {
            return new Report(false, 0, 0, -1, "Missing trim arguments.");
        }
        if (!spec.muteAudio) {
            return new Report(false, 0, 0, -1, "Audio pass-through is deferred to a later milestone; mute-only is supported.");
        }
        long deadlineMs = System.currentTimeMillis() + Math.max(10_000L, timeoutMs);
        MediaExtractor extractor = new MediaExtractor();
        MediaCodec decoder = null;
        MediaCodec encoder = null;
        MediaMuxer muxer = null;
        boolean muxerStarted = false;
        int outVideoTrack = -1;
        int encodedFrames = 0;
        long lastOutPtsUs = 0;
        try {
            extractor.setDataSource(context, inputUri, null);
            int videoTrack = findTrack(extractor, "video/");
            if (videoTrack < 0) return new Report(false, 0, 0, -1, "No video track found.");
            MediaFormat inFormat = extractor.getTrackFormat(videoTrack);
            String mime = inFormat.containsKey(MediaFormat.KEY_MIME) ? inFormat.getString(MediaFormat.KEY_MIME) : null;
            int width = inFormat.containsKey(MediaFormat.KEY_WIDTH) ? inFormat.getInteger(MediaFormat.KEY_WIDTH) : 0;
            int height = inFormat.containsKey(MediaFormat.KEY_HEIGHT) ? inFormat.getInteger(MediaFormat.KEY_HEIGHT) : 0;
            int fps = inFormat.containsKey(MediaFormat.KEY_FRAME_RATE)
                ? inFormat.getInteger(MediaFormat.KEY_FRAME_RATE) : DEFAULT_FPS;
            if (!MediaExportHelper.isSupportedCodecAndDimensions(mime, width, height, fps)) {
                return new Report(false, 0, 0, -1, "Unsupported video codec, odd dimensions, resolution, or frame rate.");
            }
            if (inFormat.containsKey(MediaFormat.KEY_DURATION)) {
                long inDurUs = inFormat.getLong(MediaFormat.KEY_DURATION);
                if (spec.endUs() > inDurUs + 100_000L) {
                    return new Report(false, 0, 0, -1, "End time exceeds input video duration.");
                }
            }

            extractor.selectTrack(videoTrack);
            extractor.seekTo(spec.startUs(), MediaExtractor.SEEK_TO_PREVIOUS_SYNC);

            inFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            decoder = MediaCodec.createDecoderByType(mime);
            if (!supportsColorFormat(decoder.getCodecInfo(), mime,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) {
                return new Report(false, 0, 0, -1, "Device decoder does not advertise YUV420Flexible support.");
            }
            decoder.configure(inFormat, null, null, 0);
            decoder.start();

            encoder = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
            MediaCodecInfo.CodecCapabilities encCaps = encoder.getCodecInfo()
                .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC);
            if (!supportsColorFormat(encoder.getCodecInfo(), MediaFormat.MIMETYPE_VIDEO_AVC,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible)) {
                return new Report(false, 0, 0, -1, "Device H.264 encoder does not advertise YUV420Flexible support.");
            }
            MediaCodecInfo.VideoCapabilities videoCaps = encCaps.getVideoCapabilities();
            if (videoCaps != null && !videoCaps.isSizeSupported(width, height)) {
                return new Report(false, 0, 0, -1, "Device H.264 encoder does not support " + width + "x" + height + ".");
            }

            MediaFormat outFormat = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            outFormat.setInteger(MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible);
            outFormat.setInteger(MediaFormat.KEY_BIT_RATE, DEFAULT_BITRATE);
            outFormat.setInteger(MediaFormat.KEY_FRAME_RATE, fps);
            outFormat.setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, DEFAULT_IFRAME_SEC);
            encoder.configure(outFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE);
            encoder.start();

            if (outputFile.exists() && !outputFile.delete()) {
                return new Report(false, 0, 0, -1, "Could not clear previous staging file.");
            }
            muxer = new MediaMuxer(outputFile.getAbsolutePath(), MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4);

            MediaCodec.BufferInfo decInfo = new MediaCodec.BufferInfo();
            MediaCodec.BufferInfo encInfo = new MediaCodec.BufferInfo();
            boolean inputDone = false, decoderDone = false, encoderDone = false, sentEncoderEos = false;
            long startUs = spec.startUs(), endUs = spec.endUs();

            while (!encoderDone) {
                checkAbort(cancelled, deadlineMs);

                if (!inputDone) {
                    int inIdx = decoder.dequeueInputBuffer(TIMEOUT_US);
                    if (inIdx >= 0) {
                        ByteBuffer inBuf = decoder.getInputBuffer(inIdx);
                        if (inBuf == null) throw new IOException("Decoder input buffer unavailable.");
                        int sampleSize = extractor.readSampleData(inBuf, 0);
                        long sampleTimeUs = extractor.getSampleTime();
                        if (sampleSize < 0 || sampleTimeUs > endUs + 500_000L) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                            inputDone = true;
                        } else {
                            int flags = extractor.getSampleFlags();
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTimeUs, flags);
                            extractor.advance();
                        }
                    }
                }

                if (!decoderDone) {
                    int decOutIdx = decoder.dequeueOutputBuffer(decInfo, TIMEOUT_US);
                    if (decOutIdx >= 0) {
                        boolean isEos = (decInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                        boolean keep = !isEos && decInfo.size > 0
                            && decInfo.presentationTimeUs >= startUs
                            && decInfo.presentationTimeUs < endUs;
                        if (keep) {
                            Image img = decoder.getOutputImage(decOutIdx);
                            if (img == null) {
                                throw new IOException("Decoder returned no accessible Image for YUV420 trim.");
                            }
                            try {
                                if (img.getFormat() != ImageFormat.YUV_420_888 || img.getPlanes().length != 3) {
                                    throw new IOException("Unsupported decoded pixel format: " + img.getFormat());
                                }
                                int encInIdx = -1;
                                while (encInIdx < 0) {
                                    checkAbort(cancelled, deadlineMs);
                                    encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US);
                                    if (encInIdx < 0) {
                                        int tmpOut = encoder.dequeueOutputBuffer(encInfo, TIMEOUT_US);
                                        if (tmpOut == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                                            if (muxerStarted) throw new IOException("Encoder output format changed twice.");
                                            outVideoTrack = muxer.addTrack(encoder.getOutputFormat());
                                            muxer.start();
                                            muxerStarted = true;
                                        } else if (tmpOut >= 0) {
                                            ByteBuffer eb = encoder.getOutputBuffer(tmpOut);
                                            boolean cfg = (encInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                                            if (!cfg && encInfo.size > 0 && muxerStarted && eb != null) {
                                                eb.position(encInfo.offset);
                                                eb.limit(encInfo.offset + encInfo.size);
                                                muxer.writeSampleData(outVideoTrack, eb, encInfo);
                                                lastOutPtsUs = Math.max(lastOutPtsUs, encInfo.presentationTimeUs);
                                                encodedFrames++;
                                            }
                                            encoder.releaseOutputBuffer(tmpOut, false);
                                        }
                                    }
                                }
                                ByteBuffer dst = encoder.getInputBuffer(encInIdx);
                                if (dst == null) throw new IOException("Encoder input buffer unavailable.");
                                int written = copyYuv420ToBuffer(img, dst);
                                long outPtsUs = Math.max(0L, decInfo.presentationTimeUs - startUs);
                                encoder.queueInputBuffer(encInIdx, 0, written, outPtsUs, 0);
                            } finally {
                                img.close();
                            }
                        }
                        decoder.releaseOutputBuffer(decOutIdx, false);
                        if (isEos || decInfo.presentationTimeUs >= endUs) {
                            decoderDone = true;
                        }
                    }
                } else if (!sentEncoderEos) {
                    int encInIdx = encoder.dequeueInputBuffer(TIMEOUT_US);
                    if (encInIdx >= 0) {
                        encoder.queueInputBuffer(encInIdx, 0, 0, lastOutPtsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM);
                        sentEncoderEos = true;
                    }
                }

                int encOutIdx = encoder.dequeueOutputBuffer(encInfo, TIMEOUT_US);
                if (encOutIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (muxerStarted) throw new IOException("Encoder output format changed twice.");
                    outVideoTrack = muxer.addTrack(encoder.getOutputFormat());
                    muxer.start();
                    muxerStarted = true;
                } else if (encOutIdx >= 0) {
                    ByteBuffer encBuf = encoder.getOutputBuffer(encOutIdx);
                    boolean config = (encInfo.flags & MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0;
                    if (!config && encInfo.size > 0 && muxerStarted && encBuf != null) {
                        encBuf.position(encInfo.offset);
                        encBuf.limit(encInfo.offset + encInfo.size);
                        muxer.writeSampleData(outVideoTrack, encBuf, encInfo);
                        lastOutPtsUs = Math.max(lastOutPtsUs, encInfo.presentationTimeUs);
                        encodedFrames++;
                    }
                    boolean eos = (encInfo.flags & MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0;
                    encoder.releaseOutputBuffer(encOutIdx, false);
                    if (eos) encoderDone = true;
                }
            }
            if (encodedFrames <= 0 || !muxerStarted) {
                throw new IOException("No video frames remained in the requested trim window.");
            }
            muxer.stop();
            muxerStarted = false;
            muxer.release();
            muxer = null;
            return verifyOutput(outputFile, spec);
        } catch (Exception e) {
            cleanupFile(outputFile);
            return new Report(false, 0, encodedFrames, -1, e.getMessage() == null ? "Trim failed." : e.getMessage());
        } finally {
            try { if (decoder != null) { decoder.stop(); decoder.release(); } } catch (RuntimeException ignored) {}
            try { if (encoder != null) { encoder.stop(); encoder.release(); } } catch (RuntimeException ignored) {}
            try { if (muxer != null) { if (muxerStarted) muxer.stop(); muxer.release(); } } catch (RuntimeException ignored) {}
            extractor.release();
        }
    }

    /** Independently opens an app-private staged MP4 with a fresh MediaExtractor. */
    static Report verifyOutput(File outputFile, MediaTrimSpec spec) {
        if (outputFile == null || !outputFile.isFile() || outputFile.length() == 0L) {
            return new Report(false, 0, 0, -1, "Staged MP4 file is missing or empty.");
        }
        MediaExtractor probe = new MediaExtractor();
        try {
            probe.setDataSource(outputFile.getAbsolutePath());
            return probeTrackAndTiming(probe, spec);
        } catch (IOException | RuntimeException e) {
            return new Report(false, 0, 0, -1, "Independent MP4 probe failed: " + e.getMessage());
        } finally {
            probe.release();
        }
    }

    /** Independently opens a user-selected destination SAF URI with a fresh MediaExtractor. */
    static Report verifyUriOutput(Context context, Uri uri, MediaTrimSpec spec) {
        if (uri == null || spec == null) {
            return new Report(false, 0, 0, -1, "Missing output URI or trim specification.");
        }
        MediaExtractor probe = new MediaExtractor();
        try {
            probe.setDataSource(context, uri, null);
            return probeTrackAndTiming(probe, spec);
        } catch (IOException | RuntimeException e) {
            return new Report(false, 0, 0, -1, "Independent destination MP4 probe failed: " + e.getMessage());
        } finally {
            probe.release();
        }
    }

    private static Report probeTrackAndTiming(MediaExtractor probe, MediaTrimSpec spec) {
        int videoTracks = 0, audioTracks = 0;
        long durationUs = 0L;
        int videoIdx = -1;
        for (int i = 0; i < probe.getTrackCount(); i++) {
            MediaFormat f = probe.getTrackFormat(i);
            String mime = f.getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith("video/")) {
                videoTracks++;
                videoIdx = i;
                if (f.containsKey(MediaFormat.KEY_DURATION)) durationUs = f.getLong(MediaFormat.KEY_DURATION);
            } else if (mime != null && mime.startsWith("audio/")) {
                audioTracks++;
            }
        }
        if (videoTracks != 1) return new Report(false, durationUs, 0, audioTracks, "Expected exactly 1 video track.");
        if (spec.muteAudio && audioTracks != 0) return new Report(false, durationUs, 0, audioTracks, "Muted export still contains an audio track.");
        probe.selectTrack(videoIdx);
        int samples = 0;
        long firstPtsUs = -1L, lastPtsUs = -1L;
        while (true) {
            long pts = probe.getSampleTime();
            if (pts < 0) break;
            if (firstPtsUs < 0) firstPtsUs = pts;
            lastPtsUs = pts;
            samples++;
            if (!probe.advance()) break;
        }
        if (samples <= 0) return new Report(false, durationUs, 0, audioTracks, "Output MP4 contains zero video samples.");
        long expectedUs = spec.durationMs() * 1000L;
        long spanUs = Math.max(0L, lastPtsUs - firstPtsUs);
        if (Math.abs(durationUs - expectedUs) > DURATION_TOLERANCE_US) {
            return new Report(false, durationUs, samples, audioTracks, "Output duration outside expected window.");
        }
        if (spanUs > expectedUs + DURATION_TOLERANCE_US) {
            return new Report(false, durationUs, samples, audioTracks, "Video sample span exceeds trimmed window.");
        }
        return new Report(true, durationUs, samples, audioTracks, "Verified exported MP4.");
    }

    private static void checkAbort(AtomicBoolean cancelled, long deadlineMs) throws IOException {
        if (cancelled.get()) throw new IOException("Export cancelled by user.");
        if (System.currentTimeMillis() > deadlineMs) throw new IOException("Export timed out.");
    }

    private static boolean supportsColorFormat(MediaCodecInfo info, String mime, int format) {
        try {
            MediaCodecInfo.CodecCapabilities caps = info.getCapabilitiesForType(mime);
            for (int f : caps.colorFormats) {
                if (f == format) return true;
            }
        } catch (RuntimeException ignored) {}
        return false;
    }

    private static int findTrack(MediaExtractor extractor, String prefix) {
        for (int i = 0; i < extractor.getTrackCount(); i++) {
            String mime = extractor.getTrackFormat(i).getString(MediaFormat.KEY_MIME);
            if (mime != null && mime.startsWith(prefix)) return i;
        }
        return -1;
    }

    /** Copies YUV_420_888 planes into packed I420 layout respecting row/pixel strides. */
    private static int copyYuv420ToBuffer(Image image, ByteBuffer dst) throws IOException {
        dst.clear();
        int width = image.getWidth(), height = image.getHeight();
        Image.Plane[] planes = image.getPlanes();
        int written = 0;
        for (int p = 0; p < 3; p++) {
            Image.Plane plane = planes[p];
            ByteBuffer src = plane.getBuffer();
            if (src == null) throw new IOException("Decoder plane buffer is null.");
            int rowStride = plane.getRowStride();
            int pixelStride = plane.getPixelStride();
            int planeW = (p == 0) ? width : width / 2;
            int planeH = (p == 0) ? height : height / 2;
            int requiredBytes = planeW * planeH;
            if (dst.remaining() < requiredBytes) {
                throw new IOException("Encoder input buffer smaller than frame size.");
            }
            for (int row = 0; row < planeH; row++) {
                int rowStart = row * rowStride;
                if (pixelStride == 1) {
                    int pos = src.position();
                    int oldLimit = src.limit();
                    src.position(rowStart);
                    src.limit(rowStart + planeW);
                    dst.put(src);
                    src.limit(oldLimit);
                    src.position(pos);
                } else {
                    for (int col = 0; col < planeW; col++) {
                        dst.put(src.get(rowStart + col * pixelStride));
                    }
                }
                written += planeW;
            }
        }
        return written;
    }

    private static void cleanupFile(File f) {
        if (f != null && f.exists()) { f.delete(); }
    }
}
