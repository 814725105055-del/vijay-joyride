"""Evaluate a user-supplied MIT Whisper model locally; never download weights.
Requires openai-whisper and ffmpeg installed separately. No personal data.
Manifest JSON: [{"audio":"sample.wav","english":"I will come tomorrow"}].
"""
import argparse
import json
import pathlib
import re
import time

def words(s):
    return re.findall(r"\w+", s.casefold())

def edit_distance(a, b):
    prev = list(range(len(b)+1))
    for i, x in enumerate(a, 1):
        cur = [i]
        for j, y in enumerate(b, 1):
            cur.append(min(cur[-1]+1, prev[j]+1, prev[j-1]+(x != y)))
        prev = cur
    return prev[-1]

def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument("--model", type=pathlib.Path, required=True, help="Approved local multilingual tiny/base/small .pt file, never a model name")
    p.add_argument("--manifest", type=pathlib.Path, required=True)
    p.add_argument("--output", type=pathlib.Path, required=True)
    args = p.parse_args()
    if not args.model.is_file(): p.error("local model file does not exist; no automatic download")
    rows = json.loads(args.manifest.read_text(encoding="utf-8"))
    if not rows: p.error("manifest must contain consented non-personal Tamil voice samples")
    for row in rows:
        path = (args.manifest.parent / row["audio"]).resolve()
        if not path.is_file() or not words(row["english"]): p.error("missing audio or reference")
    import whisper
    start = time.perf_counter()
    model = whisper.load_model(str(args.model.resolve()), device="cpu")
    load_seconds = time.perf_counter()-start
    edits = total = exact = 0
    elapsed = 0.
    for row in rows:
        path = (args.manifest.parent / row["audio"]).resolve()
        t = time.perf_counter()
        result = model.transcribe(str(path), language="ta", task="translate", fp16=False,
                                  temperature=0, condition_on_previous_text=False)
        elapsed += time.perf_counter()-t
        truth, hyp = words(row["english"]), words(result["text"])
        edits += edit_distance(truth, hyp)
        total += len(truth)
        exact += truth == hyp
    # Only aggregate metrics; no audio file names, recognized text or user IDs saved.
    report = {"samples":len(rows), "model_bytes":args.model.stat().st_size,
              "model_load_seconds":load_seconds, "inference_seconds":elapsed,
              "normalized_exact_matches":exact, "word_edit_rate_vs_single_reference":edits/total,
              "note":"Single-reference edit rate is not semantic translation quality. CPU host only; phone latency not measured."}
    args.output.write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(report,indent=2))
if __name__ == "__main__":
    main()
