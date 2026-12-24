"""Prepare a deterministic, local-only Tamil→English FLEURS test subset.
Input: published FLEURS test TSVs and Tamil test archive, pinned to the release
in WHISPER_PROVENANCE.md. No network, no audio redistribution.
"""
import argparse
import csv
import hashlib
import json
from pathlib import Path
import random
import re
import shutil
import subprocess
import tarfile
import wave

HASHES = {
    "ta_in-test.tsv":"9ecedf850940ae13b75c1eecee692c581a44b7f560feecd9a53eaf5a3e838be7",
    "en_us-test.tsv":"74c046239374deeb60fa63f258f907388093a32bcaa3140965f70ef05c79f7ca",
    "ta_in-test.tar.gz":"244344ef4ca6ee0d9a0a4815686ab633ec2e8d0b70dcb7f63d53033266b99d6e",
}

def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()

def read_rows(path):
    with path.open(encoding="utf-8", newline="") as f:
        return list(csv.reader(f, delimiter="\t"))

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--source", type=Path, required=True)
    p.add_argument("--out", type=Path, required=True)
    p.add_argument("--count", type=int, default=30)
    a = p.parse_args()
    if a.out.exists(): p.error("output directory must not already exist")
    if not 1 <= a.count <= 30: p.error("choose 1–30")
    for name, expected in HASHES.items():
        if digest(a.source / name) != expected:
            p.error(f"input checksum mismatch: {name}")
    refs = {}
    for row in read_rows(a.source / "en_us-test.tsv"):
        if len(row) >= 3 and row[2].strip():
            refs.setdefault(row[0], row[2])
    # Non-personal published read speech; only 2–12s, unique matching prompt IDs.
    candidates = {}
    for row in read_rows(a.source / "ta_in-test.tsv"):
        if (len(row) == 7 and row[0] in refs and
            re.fullmatch(r"[0-9]+\.wav", row[1]) and row[5].isdigit() and
            32000 <= int(row[5]) <= 192000):
            candidates.setdefault(row[0], row)
    keys = sorted(candidates)
    random.Random(20261224).shuffle(keys)
    selected = [candidates[k] for k in keys[:a.count]]
    if len(selected) != a.count: p.error("insufficient distinct prompts")
    wanted = {"test/" + r[1]: (i, r) for i, r in enumerate(selected)}
    a.out.mkdir(parents=True)
    records = {}
    with tarfile.open(a.source / "ta_in-test.tar.gz", "r|gz") as tar:
        for member in tar:
            if member.name not in wanted: continue
            i, r = wanted[member.name]
            if i in records or not member.isfile() or member.size > 2_000_000:
                raise ValueError("invalid or duplicate selected archive member")
            file = a.out / f"sample_{i:02d}.wav"
            original = file.with_suffix(".source.wav")
            with tar.extractfile(member) as src, original.open("wb") as dst:
                shutil.copyfileobj(src, dst)
            # Normalize container only; no denoising, speech generation or speed changes.
            subprocess.run(["ffmpeg","-nostdin","-v","error","-i",str(original),
                            "-ac","1","-ar","16000","-c:a","pcm_s16le",str(file)],
                           check=True, timeout=30, stdout=subprocess.DEVNULL)
            original.unlink()
            with wave.open(str(file), "rb") as wav:
                if (wav.getframerate(), wav.getnchannels(), wav.getsampwidth(), wav.getcomptype()) != (16000,1,2,"NONE"):
                    raise ValueError("unexpected waveform format")
                seconds = wav.getnframes() / wav.getframerate()
            if not 2 <= seconds <= 12:
                raise ValueError("sample duration differs from manifest")
            records[i] = {"audio":file.name, "english":refs[r[0]], "tamil":r[2],
                          "duration_seconds":seconds, "audio_sha256":digest(file)}
    if len(records) != a.count: raise ValueError("missing selected audio")
    manifest = [records[i] for i in range(a.count)]
    (a.out / "manifest.json").write_text(json.dumps(manifest, ensure_ascii=False, indent=2)+"\n", encoding="utf-8")
    print(json.dumps({"samples":len(manifest),"audio_seconds":sum(x["duration_seconds"] for x in manifest),
        "selection_seed":20261224,"manifest_sha256":digest(a.out/"manifest.json")},indent=2))
if __name__ == "__main__":
    main()
