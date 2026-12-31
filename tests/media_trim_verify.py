"""
Host-side synthetic MP4 trim/mute verification using preinstalled PyAV + Pillow.
Proves genuine re-encoded frame removal (no edit list hiding excluded frames),
zero audio tracks when muted, original file preservation, and ~5s duration.
Does NOT test Android MediaCodec runtime or HONOR X9c performance.
"""
import hashlib
import math
import struct
import sys
from pathlib import Path
import av
from PIL import Image


def sha256_file(path: Path) -> str:
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def make_synthetic_input(path: Path, width=320, height=180, fps=24, duration_s=10, sample_rate=48000):
    total_frames = fps * duration_s
    with av.open(str(path), mode="w") as container:
        vstream = container.add_stream("h264", rate=fps)
        vstream.width = width
        vstream.height = height
        vstream.pix_fmt = "yuv420p"
        vstream.options = {"crf": "18", "preset": "ultrafast"}

        astream = container.add_stream("aac", rate=sample_rate)
        astream.layout = "mono"

        for i in range(total_frames):
            t = i / fps
            if t < 2.0:
                color = (255, 0, 0)      # RED = excluded start [0, 2)
            elif t < 7.0:
                color = (0, 255, 0)      # GREEN = kept window [2, 7)
            else:
                color = (0, 0, 255)      # BLUE = excluded end [7, 10)
            img = Image.new("RGB", (width, height), color)
            frame = av.VideoFrame.from_image(img)
            for pkt in vstream.encode(frame):
                container.mux(pkt)
        for pkt in vstream.encode():
            container.mux(pkt)

        # Synthetic 440 Hz tone audio track (s16 mono)
        samples_per_frame = 1024
        total_samples = sample_rate * duration_s
        for start in range(0, total_samples, samples_per_frame):
            n = min(samples_per_frame, total_samples - start)
            pcm = b"".join(
                struct.pack("<h", int(12000 * math.sin(2.0 * math.pi * 440.0 * (start + k) / sample_rate)))
                for k in range(n)
            )
            aframe = av.AudioFrame(format="s16", layout="mono", samples=n)
            aframe.planes[0].update(pcm)
            aframe.sample_rate = sample_rate
            aframe.pts = start
            for pkt in astream.encode(aframe):
                container.mux(pkt)
        for pkt in astream.encode():
            container.mux(pkt)


def trim_and_mute(src: Path, dst: Path, start_s=2.0, end_s=7.0):
    with av.open(str(src), mode="r") as inp:
        v_in = inp.streams.video[0]
        fps = v_in.average_rate
        with av.open(str(dst), mode="w") as out:
            v_out = out.add_stream("h264", rate=fps)
            v_out.width = v_in.codec_context.width
            v_out.height = v_in.codec_context.height
            v_out.pix_fmt = "yuv420p"
            v_out.options = {"crf": "18", "preset": "ultrafast"}
            # Intentionally add NO audio stream (true mute)
            kept = 0
            for frame in inp.decode(video=0):
                if frame.time is None:
                    continue
                if start_s <= frame.time < end_s:
                    rgb = frame.to_image()
                    new_frame = av.VideoFrame.from_image(rgb)
                    for pkt in v_out.encode(new_frame):
                        out.mux(pkt)
                    kept += 1
            for pkt in v_out.encode():
                out.mux(pkt)
            return kept


def classify_rgb(r: float, g: float, b: float) -> str:
    if r > 150 and g < 90 and b < 90:
        return "RED"
    if g > 150 and r < 90 and b < 90:
        return "GREEN"
    if b > 150 and r < 90 and g < 90:
        return "BLUE"
    return f"OTHER({r:.0f},{g:.0f},{b:.0f})"


def verify_output(path: Path, expected_duration_s=5.0, tolerance_s=0.15):
    with av.open(str(path), mode="r") as c:
        audio_count = len(c.streams.audio)
        video_count = len(c.streams.video)
        assert video_count == 1, f"Expected 1 video stream, got {video_count}"
        assert audio_count == 0, f"Expected 0 audio streams (muted), got {audio_count}"
        packets = 0
        for pkt in c.demux(video=0):
            if pkt.size > 0:
                packets += 1
    with av.open(str(path), mode="r") as c:
        v = c.streams.video[0]
        duration_s = float(v.duration * v.time_base) if v.duration is not None else (
            float(c.duration) / av.time_base if c.duration else 0.0
        )
        counts = {"RED": 0, "GREEN": 0, "BLUE": 0, "OTHER": 0}
        decoded = 0
        for frame in c.decode(video=0):
            img = frame.to_image().resize((16, 16))
            px = list(img.get_flattened_data() if hasattr(img, "get_flattened_data") else img.getdata())
            r = sum(p[0] for p in px) / len(px)
            g = sum(p[1] for p in px) / len(px)
            b = sum(p[2] for p in px) / len(px)
            cls = classify_rgb(r, g, b)
            counts[cls if cls in counts else "OTHER"] += 1
            decoded += 1
    assert abs(duration_s - expected_duration_s) <= tolerance_s, (
        f"Duration {duration_s:.3f}s outside {expected_duration_s} +/- {tolerance_s}s"
    )
    assert counts["RED"] == 0, f"Excluded START RED frames leaked: {counts}"
    assert counts["BLUE"] == 0, f"Excluded END BLUE frames leaked: {counts}"
    assert counts["OTHER"] == 0, f"Unexpected frame colors: {counts}"
    assert counts["GREEN"] == decoded and decoded > 0, f"Expected all GREEN frames: {counts}"
    assert packets == decoded, f"Packet count ({packets}) != decoded frames ({decoded}); possible hidden frames"
    return {
        "duration_s": round(duration_s, 3),
        "video_streams": video_count,
        "audio_streams": audio_count,
        "packets": packets,
        "decoded_frames": decoded,
        "colors": counts,
    }


def main():
    out_dir = Path(sys.argv[1]) if len(sys.argv) > 1 else Path(".")
    out_dir.mkdir(parents=True, exist_ok=True)
    src = out_dir / "synthetic_input.mp4"
    dst = out_dir / "synthetic_trimmed_muted.mp4"
    make_synthetic_input(src)
    src_sha_before = sha256_file(src)
    with av.open(str(src), mode="r") as c:
        in_audio = len(c.streams.audio)
        in_video = len(c.streams.video)
    assert in_video == 1 and in_audio == 1, f"Input must have 1V+1A, got {in_video}V+{in_audio}A"

    kept = trim_and_mute(src, dst, 2.0, 7.0)
    src_sha_after = sha256_file(src)
    assert src_sha_before == src_sha_after, "Original input file was modified!"

    report = verify_output(dst, expected_duration_s=5.0)
    print(f"MEDIA TRIM VERIFY PASS (host PyAV, not Android MediaCodec):")
    print(f"  input={src.name} ({in_video}V+{in_audio}A, sha256_unchanged=True)")
    print(f"  output={dst.name} kept={kept} report={report}")


if __name__ == "__main__":
    main()
