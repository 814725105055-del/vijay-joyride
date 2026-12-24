"""Local, aggregate-only benchmark of pinned multilingual Whisper model weights.
Only public research recordings / explicitly consented non-personal fixtures.
This script never downloads anything, opens a microphone or controls Android.
"""
import argparse
import json
import hashlib
import pathlib
import re
import resource
import statistics
import subprocess
import tempfile
import time
import unicodedata
import wave

PINNED = {
 "small.pt":"9ecf779972d90ba49c06d968637d720dd632c55bbf19d441fb42bf17a411e794",
 "tiny.pt":"65147644a518d12f04e32d6f3b26facc3f8dd46e5390956a9424a650c0ce22b9",
 "base.pt":"ed3a0b6b1c0edf879ad9b11b1af5a0e6ab5db9205f891f668f8b0e6c6326e34e",
 "tiny.ggml.f16":"a38bcb31dcd68cf7d9a630e2148ccf0656f95ac87c5bcbc4064a689f383b2059",
 "base.ggml.f16":"46efeef38ca82aca008ed8edf3cc8e0865b4c793b38ae69d69d11b3aaf00f1b8",
}
def digest(p):
    with p.open("rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()
def verified_model(model, expected_id):
    if digest(model) != PINNED[expected_id]:
        raise ValueError("model checksum mismatch; refusing load")
def units(s, mode):
    s=unicodedata.normalize("NFC",s).casefold()
    if mode=="translate": return re.findall(r"\w+",s)
    return [c for c in s if unicodedata.category(c)[0] in "LMN"]
def dist(a,b):
    row=list(range(len(b)+1))
    for i,x in enumerate(a,1):
        new=[i]
        for j,y in enumerate(b,1): new.append(min(new[-1]+1,row[j]+1,row[j-1]+(x!=y)))
        row=new
    return row[-1]
def percentile95(xs):
    vals=sorted(xs)
    return vals[max(0, (len(vals)*95+99)//100-1)]
def validated_rows(manifest, mode):
    rows = json.loads(manifest.read_text(encoding="utf-8"))
    if not isinstance(rows,list) or not 1 <= len(rows) <= 30:
        raise ValueError("manifest must have 1–30 samples")
    key="english" if mode=="translate" else "tamil"
    seen=set()
    result=[]
    for r in rows:
        raw=pathlib.Path(r["audio"])
        if raw.is_absolute() or len(raw.parts)!=1:
            raise ValueError("audio must be a local basename")
        p=manifest.parent/raw
        if p.is_symlink() or not p.is_file() or digest(p)!=r["audio_sha256"]:
            raise ValueError("sample missing, symlinked, or checksum mismatch")
        if r["audio_sha256"] in seen: raise ValueError("duplicate audio")
        seen.add(r["audio_sha256"])
        with wave.open(str(p),"rb") as w:
            if (w.getframerate(),w.getnchannels(),w.getsampwidth(),w.getcomptype())!=(16000,1,2,"NONE"):
                raise ValueError("expected 16kHz mono PCM16 WAV")
            duration=w.getnframes()/w.getframerate()
        ref=units(r[key],mode)
        if not 0 < duration <= 30 or not ref: raise ValueError("invalid duration/reference")
        result.append((p,ref,duration))
    return result
def main():
    p=argparse.ArgumentParser(description=__doc__)
    p.add_argument("--model",type=pathlib.Path,required=True)
    p.add_argument("--model-id",choices=PINNED,required=True)
    p.add_argument("--manifest",type=pathlib.Path,required=True)
    p.add_argument("--output",type=pathlib.Path,required=True)
    p.add_argument("--mode",choices=("translate","transcribe"),default="translate")
    p.add_argument("--threads",type=int,default=4)
    p.add_argument("--cpp-cli",type=pathlib.Path,help="Pinned locally built whisper-cli, required for GGML")
    args=p.parse_args()
    if not 1<=args.threads<=8: p.error("threads must be 1–8")
    verified_model(args.model,args.model_id)
    rows=validated_rows(args.manifest,args.mode)
    is_cpp=".ggml." in args.model_id
    if is_cpp != bool(args.cpp_cli): p.error("GGML requires --cpp-cli; .pt uses Python reference")
    load_seconds=None
    if is_cpp:
        executable=args.cpp_cli.resolve()
        if not executable.is_file(): p.error("local CLI not found")
    else:
        import whisper
        import torch
        if whisper.__version__!="20250625": p.error("expected Whisper release 20250625")
        torch.set_num_threads(args.threads)
        torch.set_num_interop_threads(1)
        start=time.perf_counter()
        model=whisper.load_model(str(args.model.resolve()),device="cpu")
        load_seconds=time.perf_counter()-start
        if not model.is_multilingual: p.error("expected multilingual model")
    elapsed=[]; edits=total=exact=empty=0
    per_sample_rates=[]
    for audio,ref,duration in rows:
        start=time.perf_counter()
        if is_cpp:
            with tempfile.TemporaryDirectory() as temp:
                prefix=pathlib.Path(temp)/"out"
                cmd=[str(executable),"-m",str(args.model.resolve()),"-f",str(audio.resolve()),
                     "-l","ta","-t",str(args.threads),"-ng","-nt","-np","-bs","1","-bo","1",
                     "-nf","-otxt","-of",str(prefix)]
                if args.mode=="translate": cmd.append("-tr")
                subprocess.run(cmd,check=True,timeout=120,stdout=subprocess.PIPE,stderr=subprocess.PIPE)
                hyp_text=prefix.with_suffix(".txt").read_text(encoding="utf-8")
        else:
            hyp_text=model.transcribe(str(audio.resolve()),language="ta",task=args.mode,fp16=False,
                 temperature=0,condition_on_previous_text=False,verbose=None)["text"]
        elapsed.append(time.perf_counter()-start)
        hyp=units(hyp_text,args.mode)
        e=dist(ref,hyp)
        edits+=e; total+=len(ref); exact+=ref==hyp; empty+=not hyp
        per_sample_rates.append(e/len(ref))
    audio_seconds=sum(r[2] for r in rows)
    report={"model_id":args.model_id,"sha256":digest(args.model),"model_bytes":args.model.stat().st_size,
      "manifest_sha256":digest(args.manifest),"samples":len(rows),"audio_seconds":round(audio_seconds,3),
      "mode":args.mode,"threads":args.threads,"model_load_seconds":load_seconds,
      "elapsed_seconds":round(sum(elapsed),3),"median_seconds":round(statistics.median(elapsed),3),
      "p95_seconds":round(percentile95(elapsed),3),"aggregate_real_time_factor":round(sum(elapsed)/audio_seconds,4),
      "peak_rss_kib":resource.getrusage(resource.RUSAGE_CHILDREN if is_cpp else resource.RUSAGE_SELF).ru_maxrss,
      "exact_matches":exact,"empty_outputs":empty,"reference_units":total,"edit_units":edits,
      "reference_edit_rate":round(edits/total,4),"median_sample_edit_rate":round(statistics.median(per_sample_rates),4),
      "time_definition":"cold per utterance including CLI model load" if is_cpp else "warm reference model, decode plus file load",
      "metric":"English word edit rate (not semantic accuracy)" if args.mode=="translate" else "Tamil normalized Unicode letter/mark/number codepoint edit rate",
      "limits":"Linux x86_64 CPU only. No real-user dictation, noise/code-switch, human semantic review or phone test."}
    args.output.write_text(json.dumps(report,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(report,indent=2))
if __name__=="__main__": main()
